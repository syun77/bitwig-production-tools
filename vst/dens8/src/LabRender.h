/*
 * OB-Xd was originally written by Vadim Filatov, and then a version
 * was released under the GPL3 at https://github.com/reales/OB-Xd.
 * Subsequently, the product was continued by DiscoDSP and the copyright
 * holders as an excellent closed source product.
 *
 * This repository is a successor to OB-Xd version 2.11.
 * Copyright 2013-2025 by the authors as indicated in the original release,
 * and subsequent authors as per GitHub transaction log.
 *
 * OB-Xf is released under the GNU General Public Licence v3 or later
 * (GPL-3.0-or-later). The license is found in the file "LICENSE"
 * in the root of this repository or at:
 * https://www.gnu.org/licenses/gpl-3.0.en.html
 *
 * Source code is available at https://github.com/surge-synthesizer/OB-Xf
 */

#ifndef OBXF_SRC_LABRENDER_H
#define OBXF_SRC_LABRENDER_H

#include "ObxfProcessor.h"
#include "ParameterCoordinator.h"

struct LabRender
{
    // measure only active stereo windows so release silence does not bias the comparison
    static double activeRms(const juce::AudioBuffer<float> &audio)
    {
        double energy = 0;
        int samples = 0;
        for (int pos = 0; pos < audio.getNumSamples(); pos += 256)
        {
            const int n = std::min(256, audio.getNumSamples() - pos);
            const double l = audio.getRMSLevel(0, pos, n), r = audio.getRMSLevel(1, pos, n);
            if (std::max(l, r) > .0001)
            {
                energy += n * (l * l + r * r);
                samples += 2 * n;
            }
        }
        return samples ? std::sqrt(energy / samples) : 0.;
    }
    static void matchLevels(juce::AudioBuffer<float> &a, juce::AudioBuffer<float> &b)
    {
        const double x = activeRms(a), y = activeRms(b);
        if (std::min(x, y) <= .0001)
            return;
        a.applyGain(float(std::min(x, y) / x));
        b.applyGain(float(std::min(x, y) / y));
    }

    static bool render(ObxfAudioProcessor &processor, juce::MemoryBlock *candidate,
                       bool withoutEnvelope, double rate, juce::AudioBuffer<float> &out,
                       bool withoutEdge = false, std::initializer_list<int> notes = {60})
    {
        if (!(rate >= 8000 && rate <= 384000))
            return false;
        Program patch;
        std::unique_ptr<juce::XmlElement> xml;
        if (candidate)
        {
            if (!processor.getStateManager().loadFromMemoryBlockOntoProgram(*candidate, patch))
                return false;
            const void *data{};
            int length{};
            if (StateManager::getChunkFromFxpData(candidate->getData(), candidate->getSize(), data,
                                                  length))
                xml = juce::AudioProcessor::getXmlFromBinary(data, length);
        }

        auto engine = std::make_unique<SynthEngine>();
        auto *board = engine->getMotherboard();
        board->globalLFO.seedRandom(11);
        board->vibratoLFO.seedRandom(12);
        for (int i = 0; i < MAX_VOICES; ++i)
            board->voices[i].seedRandom(100 + 2 * i);
        engine->setSampleRate(static_cast<float>(rate));
        const auto state =
            candidate ? patch.macroState : processor.getParamCoordinator().macros.snapshot();
        const auto offsets = state.offsets();
        const auto &handlers = obxf::getHandlerMap();
        for (const auto &param : ParameterList)
        {
            const auto id = param.ID.toStdString();
            auto handler = handlers.find(id);
            if (handler == handlers.end())
                continue;
            auto *live = processor.getParamCoordinator().getParameter(param.ID);
            if (!live)
                return false;
            float value = candidate ? patch.getValueById(param.ID) : live->getValue();
            if (const int t = Dens8Macros::index(param.ID); t >= 0)
                value = Dens8Macros::adjusted(value, offsets[t]);
            if (withoutEnvelope && id == SynthParam::ID::FilterEnvAmount)
                value = 0;
            handler->second(*engine, value);
        }
        // HQ changes reset the oscillator phases, so seed after all handlers have run
        for (int i = 0; i < MAX_VOICES; ++i)
        {
            board->voices[i].oscs.seedOscillators(1234 + 2 * i);
            board->voices[i].noiseGen.seedWhiteNoise(1235 + 2 * i);
        }
        board->edge.setCurrentAndTargetValue(
            withoutEdge ? 0.f : Dens8Macros::adjusted(state.edge, offsets[Dens8Macros::edgeIndex]));
        auto current = candidate ? nullptr : processor.matrixRows.snapshot().toElement();
        board->voiceMatrix.fromElement(xml ? xml->getChildByName("VoiceMatrix") : current.get());
        board->recalculateAllMatrices();
        engine->setPlayHead(120.f, 0.f, true);
        for (auto note : notes)
            engine->processNoteOn(note, 80.f / 127.f, 0);
        const int end = juce::roundToInt(rate * 1.3), off = juce::roundToInt(rate * .6);
        out.setSize(2, end);
        out.clear();
        for (int pos = 0; pos < end;)
        {
            if (pos == off)
                for (auto note : notes)
                    engine->processNoteOff(note, 0.f, 0);
            int n = std::min(128, (pos < off ? off : end) - pos);
            engine->processBlock(out.getWritePointer(0, pos), out.getWritePointer(1, pos), n);
            pos += n;
        }
        const int fade = juce::roundToInt(rate * .025);
        out.applyGainRamp(end - fade, fade, 1.f, 0.f);
        return true;
    }
};
#endif
