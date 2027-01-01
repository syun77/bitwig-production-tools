#pragma once
#include "Engine.h"
#include <juce_dsp/juce_dsp.h>
#include "Meter.h"
namespace prism {
struct Bridge {
    struct Entry {
        juce::String page, label;
        float *value;
        juce::AudioParameterFloat *param;
    };
    Engine engine;
    Meter meter;
    std::vector<Entry> entries;
    juce::AudioParameterFloat *mode = nullptr;
    explicit Bridge(juce::AudioProcessor &proc) {
        auto group = std::make_unique<juce::AudioProcessorParameterGroup>("prism", "Prism XT", " / ");
        engine.c.visit(
            [&](const char *page, const char *name, float &v, float min, float max, float step) {
                juce::String title = "PX " + juce::String(page) + " " + name;
                auto param = std::make_unique<juce::AudioParameterFloat>(
                    juce::ParameterID(title.replace(" ", "_"), 1), title,
                    juce::NormalisableRange<float>(min, max, step), v);
                entries.push_back({page, name, &v, param.get()});
                group->addChild(std::move(param));
            });
        mode = entries.front().param;
        proc.addParameterGroup(std::move(group));
    }
    void save(juce::MemoryBlock &block) {
        juce::MemoryOutputStream out(block, true);
        for (auto &e : entries)
            out.writeFloat(e.param->convertTo0to1(e.param->get()));
        out.writeInt((int)entries.size());
        out.writeInt(0x50585431);
    }
    int load(const void *data, int bytes) {
        if (bytes < 8)
            return bytes;
        auto end = static_cast<const char *>(data) + bytes;
        juce::MemoryInputStream tail(end - 8, 8, false);
        int count = tail.readInt();
        if (tail.readInt() != 0x50585431 || count <= 0 || count > (bytes - 8) / 4) {
            mode->setValueNotifyingHost(0);
            return bytes;
        }
        int n = bytes - 8 - 4 * count;
        juce::MemoryInputStream in(end - 8 - 4 * count, 4 * count, false);
        for (auto &e : entries) {
            float v = count-- > 0
                          ? in.readFloat()
                          : static_cast<juce::AudioProcessorParameter *>(e.param)->getDefaultValue();
            e.param->setValueNotifyingHost(
                std::isfinite(v)
                    ? unit(v)
                    : static_cast<juce::AudioProcessorParameter *>(e.param)->getDefaultValue());
        }
        return n;
    }
    void run(juce::AudioBuffer<float> &out, juce::MidiBuffer &midi, juce::AudioPlayHead *head) {
        auto start = juce::Time::getHighResolutionTicks();
        juce::ScopedNoDenormals guard;

        out.clear();
        for (auto &e : entries)
            *e.value = e.param->get();
        if (head)
            if (auto pos = head->getPosition()) {
                if (auto bpm = pos->getBpm())
                    if (*bpm > 0)
                        engine.motion.bpm = *bpm;
                if (engine.c.retrigger < .5f && pos->getIsPlaying())
                    if (auto beat = pos->getPpqPosition())
                        engine.motion.sync(*beat, engine.c);
            }
        engine.update();
        auto it = midi.begin();
        auto l = out.getWritePointer(0), r = out.getWritePointer(1);
        for (int i = 0; i < out.getNumSamples(); ++i) {
            while (it != midi.end() && (*it).samplePosition <= i) {
                auto event = *it;
                ++it;
                if (event.numBytes != 3)
                    continue;
                auto m = event.getMessage();
                int ch = m.getChannel() - 1;
                if (ch < 0)
                    continue;
                if (m.isNoteOn())
                    engine.on(m.getNoteNumber(), ch, m.getFloatVelocity());
                else if (m.isNoteOff())
                    engine.off(m.getNoteNumber(), ch);
                else if (m.isPitchWheel())
                    engine.bend[ch] = std::exp2((m.getPitchWheelValue() - 8192) / 49152.f);
                else if (m.isControllerOfType(64))
                    engine.pedal(ch, m.getControllerValue() >= 64);
                else if (m.isAllSoundOff()) {
                    engine.reset();
                    engine.active = true;
                } else if (m.isAllNotesOff()) {
                    engine.pedal(ch, false);
                    for (auto &note : engine.notes)
                        if (note.channel == ch)
                            note.gate = false;
                    engine.balance();
                }
            }
            auto x = engine.tick();
            l[i] = x.l;
            r[i] = x.r;
        }
        double elapsed =
            juce::Time::highResolutionTicksToSeconds(juce::Time::getHighResolutionTicks() - start);
        if (out.getNumSamples())
            meter.capture(l, r, out.getNumSamples(), engine.sounding,
                          float(100 * elapsed / (out.getNumSamples() * engine.inv)));
        midi.clear();
    }
};
} // namespace prism
