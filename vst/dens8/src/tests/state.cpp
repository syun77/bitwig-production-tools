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

#include "ObxfProcessor.h"
#include "AnalogLab.h"

#include <catch2/catch2.hpp>

#include <array>
#include <atomic>
#include <cmath>
#include <limits>
#include <map>
#include <thread>

juce::AudioProcessorEditor *ObxfAudioProcessor::createEditor() { return nullptr; }
bool ObxfAudioProcessor::hasEditor() const { return false; }

namespace
{
using Values = std::map<juce::String, float>;

// params snap to steps of 1e-5
constexpr float tolerance{2e-5f};

Values paramValues(ObxfAudioProcessor &processor)
{
    Values result;

    for (auto *param : ObxfAudioProcessor::ObxfParams(processor))
        result[param->paramID] = param->convertTo0to1(param->get());

    return result;
}

Values editAllParams(ObxfAudioProcessor &processor, int seed)
{
    juce::Random random(seed);

    for (auto *param : ObxfAudioProcessor::ObxfParams(processor))
        param->setValueNotifyingHost(random.nextFloat());

    return paramValues(processor);
}

Values valuesIn(ObxfAudioProcessor &processor, const juce::XmlElement &program)
{
    Values result;

    for (auto *param : ObxfAudioProcessor::ObxfParams(processor))
        result[param->paramID] =
            static_cast<float>(program.getDoubleAttribute(param->paramID, -1.0));

    return result;
}

void requireSame(const Values &actual, const Values &expected)
{
    REQUIRE(actual.size() == expected.size());

    for (const auto &[id, value] : expected)
    {
        INFO(id);
        REQUIRE(actual.at(id) == Approx(value).margin(tolerance));
    }
}
} // namespace

TEST_CASE("Edits made before audio runs are saved", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;

    const auto edited = editAllParams(processor, 1);
    juce::MemoryBlock data;

    SECTION("In the DAW state")
    {
        processor.getStateInformation(data);
        const auto xml = juce::AudioProcessor::getXmlFromBinary(data.getData(),
                                                                static_cast<int>(data.getSize()));
        REQUIRE(xml);
        REQUIRE(xml->getChildByName("program"));
        requireSame(valuesIn(processor, *xml->getChildByName("program")), edited);
    }

    SECTION("In a patch")
    {
        processor.getUtils().getProgramStateInformation(data);
        const auto xml = juce::AudioProcessor::getXmlFromBinary(data.getData(),
                                                                static_cast<int>(data.getSize()));
        REQUIRE(xml);
        requireSame(valuesIn(processor, *xml), edited);
    }
}

TEST_CASE("A state restored before audio runs survives audio starting", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor source, restored;

    const auto edited = editAllParams(source, 2);
    juce::MemoryBlock data;
    source.getStateInformation(data);

    editAllParams(restored, 3);
    restored.setStateInformation(data.getData(), static_cast<int>(data.getSize()));
    requireSame(paramValues(restored), edited);

    restored.prepareToPlay(48000.0, 64);
    requireSame(paramValues(restored), edited);

    for (const auto &[id, value] : edited)
    {
        INFO(id);
        REQUIRE(restored.getActiveProgram().getValueById(id) == Approx(value).margin(tolerance));
    }
}

TEST_CASE("Mutating before audio runs keeps edits in the other sections", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;

    auto patch = std::make_shared<Utils::PatchTreeNode>();
    patch->file =
        juce::File(OBXF_FACTORY_PATCH_DIR).findChildFiles(juce::File::findFiles, true, "*.fxp")[0];
    processor.getUtils().patchesAsLinearList = {patch};

    const auto edited = editAllParams(processor, 4);

    processor.mutateSections.reset();
    processor.mutateSections.set(0);
    processor.mutatePatch();

    const auto mutated = paramValues(processor);
    REQUIRE(mutated != edited);

    for (const auto &info : ParameterList)
    {
        if (!info.meta.hasFeature(mutateSectionList[0]))
        {
            INFO(info.ID);
            REQUIRE(mutated.at(info.ID) == Approx(edited.at(info.ID)).margin(tolerance));
        }
    }

    processor.getParamCoordinator().getParameterUpdateHandler().undo();
    requireSame(paramValues(processor), edited);
}

TEST_CASE("Loading while the audio thread applies older edits gives the loaded values", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor source, processor;

    const auto saved = editAllParams(source, 5);
    juce::MemoryBlock data;
    source.getStateInformation(data);

    const Program initPatch;
    auto &updateHandler = processor.getParamCoordinator().getParameterUpdateHandler();
    std::atomic<bool> running{true};
    std::thread audio([&] {
        while (running)
        {
            updateHandler.updateParameters();
            std::this_thread::yield();
        }
    });

    int wrongLoads{0}, wrongInits{0};

    for (int i = 0; i < 300; ++i)
    {
        editAllParams(processor, 100 + i);
        processor.setStateInformation(data.getData(), static_cast<int>(data.getSize()));

        for (const auto &[id, value] : paramValues(processor))
        {
            if (std::abs(value - saved.at(id)) > tolerance)
            {
                ++wrongLoads;
                break;
            }
        }

        editAllParams(processor, 1000 + i);
        processor.getUtils().initializePatch();

        for (const auto &[id, value] : paramValues(processor))
        {
            if (std::abs(value - initPatch.getValueById(id)) > tolerance)
            {
                ++wrongInits;
                break;
            }
        }
    }

    running = false;
    audio.join();
    updateHandler.updateParameters();

    REQUIRE(wrongLoads == 0);
    REQUIRE(wrongInits == 0);

    for (const auto &[id, value] : paramValues(processor))
    {
        INFO(id);
        REQUIRE(processor.getActiveProgram().getValueById(id) == Approx(value).margin(tolerance));
    }
}

TEST_CASE("MPE matrix edits and loads before audio runs are kept", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor source, processor;

    auto savedDepth = [](ObxfAudioProcessor &from) {
        juce::MemoryBlock data;
        from.getStateInformation(data);
        const auto xml = juce::AudioProcessor::getXmlFromBinary(data.getData(),
                                                                static_cast<int>(data.getSize()));
        const auto *row = xml->getChildByName("program")
                              ->getChildByName("VoiceMatrix")
                              ->getChildByAttribute("idx", "3");
        return row ? row->getDoubleAttribute("depth") : 0.0;
    };

    const MatrixRow row{MatrixSource::Lift, MatrixTarget::FilterCutoff, -0.75f};
    source.pushMatrixRowUpdate(3, row);
    REQUIRE(savedDepth(source) == Approx(-0.75));

    juce::MemoryBlock data;
    source.getStateInformation(data);

    // more edits than any queue would hold
    for (int i = 0; i < 2000; ++i)
        processor.pushMatrixRowUpdate(3, {MatrixSource::Lift, MatrixTarget::Osc1Vol, 0.5f});

    processor.setStateInformation(data.getData(), static_cast<int>(data.getSize()));
    REQUIRE(savedDepth(processor) == Approx(-0.75));

    juce::AudioBuffer<float> buffer(2, 64);
    juce::MidiBuffer midi;
    processor.prepareToPlay(48000.0, 64);
    processor.processBlock(buffer, midi);

    const auto &engineRow = processor.getSynth().getMotherboard()->voiceMatrix.rows[3];
    REQUIRE(engineRow.source == row.source);
    REQUIRE(engineRow.target == row.target);
    REQUIRE(engineRow.depth == row.depth);
    REQUIRE(savedDepth(processor) == Approx(-0.75));
}

TEST_CASE("Init Patch clears the MPE matrix", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;

    juce::AudioBuffer<float> buffer(2, 64);
    juce::MidiBuffer midi;
    processor.prepareToPlay(48000.0, 64);

    const auto &engineRow = processor.getSynth().getMotherboard()->voiceMatrix.rows[3];

    processor.pushMatrixRowUpdate(3, {MatrixSource::Lift, MatrixTarget::FilterCutoff, 0.5f});
    processor.processBlock(buffer, midi);
    REQUIRE(engineRow.isActive());

    processor.getUtils().initializePatch();
    REQUIRE_FALSE(processor.matrixRows.get(3).isActive());

    processor.processBlock(buffer, midi);
    REQUIRE_FALSE(engineRow.isActive());
}

namespace
{
constexpr std::array outOfRange{-1.0,
                                -0.05,
                                2.0,
                                5.0,
                                20.0,
                                1e30,
                                -1e30,
                                std::numeric_limits<double>::infinity(),
                                std::numeric_limits<double>::quiet_NaN()};

std::unique_ptr<juce::XmlElement> stateOf(ObxfAudioProcessor &processor)
{
    juce::MemoryBlock data;
    processor.getStateInformation(data);
    return juce::AudioProcessor::getXmlFromBinary(data.getData(), static_cast<int>(data.getSize()));
}

void loadState(ObxfAudioProcessor &processor, const juce::XmlElement &xml)
{
    juce::MemoryBlock data;
    juce::AudioProcessor::copyXmlToBinary(xml, data);
    processor.setStateInformation(data.getData(), static_cast<int>(data.getSize()));
}

bool playsFiniteAudio(ObxfAudioProcessor &processor)
{
    juce::AudioBuffer<float> buffer(2, 256);
    juce::MidiBuffer midi;
    midi.addEvent(juce::MidiMessage::noteOn(1, 60, 0.8f), 0);
    midi.addEvent(juce::MidiMessage::pitchWheel(1, 16383), 32);
    midi.addEvent(juce::MidiMessage::noteOff(1, 60, 0.5f), 200);
    processor.processBlock(buffer, midi);

    for (int c = 0; c < buffer.getNumChannels(); ++c)
        for (int i = 0; i < buffer.getNumSamples(); ++i)
            if (!std::isfinite(buffer.getSample(c, i)))
                return false;

    return true;
}

void requireNormalized(ObxfAudioProcessor &processor)
{
    for (const auto &[id, value] : processor.getActiveProgram().values)
    {
        INFO(id << " = " << value.load());
        REQUIRE((value.load() >= 0.f && value.load() <= 1.f));
    }
}
} // namespace

TEST_CASE("Out-of-range parameter values in a saved state are clamped", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;
    processor.prepareToPlay(48000.0, 256);

    const auto good = stateOf(processor);
    good->getChildByName("program")->setAttribute(juce::String(SynthParam::ID::Filter4PoleMode),
                                                  1.0);
    good->getChildByName("program")->setAttribute(juce::String(SynthParam::ID::Filter4PoleXpander),
                                                  1.0);

    for (const auto &info : ParameterList)
    {
        for (const auto value : outOfRange)
        {
            INFO(info.ID << " = " << value);

            auto bad = *good;
            bad.getChildByName("program")->setAttribute(info.ID, value);
            loadState(processor, bad);

            requireNormalized(processor);
            REQUIRE(processor.getActiveProgram().getValueById(info.ID) == (value > 0 ? 1.f : 0.f));
            REQUIRE(playsFiniteAudio(processor));
        }
    }
}

TEST_CASE("Out-of-range parameter values from the host are clamped", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;
    processor.prepareToPlay(48000.0, 256);

    for (auto *param : ObxfAudioProcessor::ObxfParams(processor))
    {
        const auto before = param->convertTo0to1(param->get());

        for (const auto value : outOfRange)
        {
            INFO(param->paramID << " = " << value);
            param->setValueNotifyingHost(static_cast<float>(value));
            REQUIRE(playsFiniteAudio(processor));

            float sent{-1.f};
            auto &handler = processor.getParamCoordinator().getParameterUpdateHandler();
            handler.addParameterCallback(param->paramID, "test",
                                         [&sent](float v, bool) { sent = v; });
            handler.updateParameters(true);
            handler.removeParameterCallback(param->paramID, "test");
            REQUIRE((sent >= 0.f && sent <= 1.f));

            requireNormalized(processor);
        }

        param->setValueNotifyingHost(before);
    }
}

TEST_CASE("Out-of-range MPE matrix depths in a saved state are clamped", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;
    processor.prepareToPlay(48000.0, 256);
    processor.pushMatrixRowUpdate(3, {MatrixSource::Strike, MatrixTarget::OscPitch, 0.5f});

    const auto good = stateOf(processor);

    for (const auto value : outOfRange)
    {
        INFO(value);

        auto bad = *good;
        bad.getChildByName("program")
            ->getChildByName("VoiceMatrix")
            ->getChildByAttribute("idx", "3")
            ->setAttribute("depth", value);
        loadState(processor, bad);

        REQUIRE(std::abs(processor.matrixRows.get(3).depth) <= 1.f);
        REQUIRE(playsFiniteAudio(processor));
    }
}

TEST_CASE("Out-of-range pitch bend ranges in a saved state are clamped", "[state]")
{
    juce::ScopedJuceInitialiser_GUI juceInitialiser;
    ObxfAudioProcessor processor;

    const auto good = stateOf(processor);
    const auto value = GENERATE(-1000000, 1000000);

    auto bad = *good;
    auto *extra = bad.getChildByName("dawExtraState")->getFirstChildElement();
    extra->setAttribute("lockPitchBend", true);

    for (const auto *name :
         {"mpePitchBendRange", "lockedPitchBendDownRange", "lockedPitchBendUpRange"})
        extra->setAttribute(name, value);

    loadState(processor, bad);

    const auto mpeRange = processor.getMidiHandler().mpePitchBendRange.load();
    REQUIRE(mpeRange == (value < 0 ? 0 : MAX_MPE_BEND_RANGE));
    REQUIRE(processor.lockedPBDownRange == (value < 0 ? 0 : MAX_BEND_RANGE));
    REQUIRE(processor.lockedPBUpRange == (value < 0 ? 0 : MAX_BEND_RANGE));
}

TEST_CASE("DENS8 keeps its settings and user content separate", "[dens8]")
{
    const auto root = juce::SystemStats::getEnvironmentVariable("DENS8_DOCUMENT_FOLDER", "");
    if (root.isEmpty() || !root.endsWith("/test-data"))
        return;

    auto folder = juce::File(root).getChildFile("PHAZ6 Audio/DENS8");
    REQUIRE(Utils::getDocumentFolder() == folder);
    REQUIRE(Utils::getPatchFolderFor(Utils::USER) == folder.getChildFile("Patches"));
    REQUIRE(Utils::getLocalFactoryFolder().getFullPathName().endsWith("PHAZ6 Audio/DENS8"));
    {
        Utils settings;
        settings.setDefaultZoomFactor(1.25f);
    }
    REQUIRE(folder.getChildFile("settings.xml").existsAsFile());
    REQUIRE(folder.getChildFile("Themes").isDirectory());
    REQUIRE(folder.getChildFile("MIDI Mappings").isDirectory());
    REQUIRE(Utils().getDefaultZoomFactor() == 1.25f);
}

TEST_CASE("Lab renders live edits and FXP without changing session state", "[lab]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor processor;
    processor.prepareToPlay(48000, 128);
    auto *cutoff = processor.getParamCoordinator().getParameter("FilterCutoff");
    cutoff->setValueNotifyingHost(.37f);
    processor.getParamCoordinator().getParameter("FilterEnvAmount")->setValueNotifyingHost(.75f);
    juce::MemoryBlock before, after, fxp;
    processor.getStateInformation(before);
    juce::AudioBuffer<float> a, b;
    REQUIRE(LabRender::render(processor, nullptr, true, 48000, a));
    REQUIRE(LabRender::render(processor, nullptr, false, 48000, b));
    REQUIRE(a.getMagnitude(0, a.getNumSamples()) > .0001f);
    REQUIRE(b.getMagnitude(0, b.getNumSamples()) > .0001f);
    a.addFrom(0, 0, b, 0, 0, a.getNumSamples(), -1.f);
    REQUIRE(a.getMagnitude(0, 0, a.getNumSamples()) > .0001f);
    auto &preview = processor.labPreview;
    auto file =
        juce::File(OBXF_FACTORY_PATCH_DIR).findChildFiles(juce::File::findFiles, true, "*.fxp")[0];
    REQUIRE(file.loadFileAsData(fxp));
    REQUIRE(LabRender::render(processor, &fxp, false, 48000, preview.staging()));
    preview.publish();
    juce::AudioBuffer<float> output(2, 8192);
    output.clear();
    preview.mix(output, 48000, false);
    REQUIRE(output.getMagnitude(0, 8192) > 0);
    preview.stop();
    output.clear();
    preview.mix(output, 48000, false);
    REQUIRE(output.getMagnitude(0, 8192) == 0);
    preview.staging().makeCopyOf(b);
    preview.publish();
    preview.mix(output, 48000, true);
    preview.mix(output, 48000, false);
    REQUIRE(output.getMagnitude(0, 8192) == 0);
    processor.getStateInformation(after);
    REQUIRE(before == after);
}

TEST_CASE("Lab distinguishes same-named patches and remembers ratings independently", "[lab]")
{
    juce::TemporaryFile stars, history;
    REQUIRE(stars.getFile().replaceWithText("factory/A.fxp"));
    auto ratings = PresetLibrary::readRatings(stars.getFile());
    REQUIRE(ratings["factory/A.fxp"] == 5);
    REQUIRE(PresetLibrary::rate(stars.getFile(), ratings, "user/A.fxp", 3));
    REQUIRE(ratings["user/A.fxp"] == 3);
    REQUIRE(ratings["factory/A.fxp"] == 5);
    REQUIRE(PresetLibrary::matches("USER", "A", "User", 3, 2));
    REQUIRE_FALSE(PresetLibrary::matches("A", "A", "User", 3, 4));
    juce::StringArray recent;
    for (int i = 0; i < 34; ++i)
        REQUIRE(PresetLibrary::remember(history.getFile(), recent, juce::String(i)));
    REQUIRE(PresetLibrary::remember(history.getFile(), recent, "4"));
    REQUIRE(recent.size() == 32);
    REQUIRE(recent[0] == "4");
}


namespace
{
juce::MouseEvent labMouse(juce::Component &source, juce::Point<float> start, juce::Point<float> pos,
                          bool shift = false)
{
    return {juce::Desktop::getInstance().getMainMouseSource(),
            pos,
            juce::ModifierKeys(juce::ModifierKeys::leftButtonModifier |
                               (shift ? juce::ModifierKeys::shiftModifier : 0)),
            0,
            0,
            0,
            0,
            0,
            &source,
            &source,
            juce::Time::getCurrentTime(),
            start,
            juce::Time::getCurrentTime(),
            1,
            pos != start};
}
void editLab(AnalogLab &lab, juce::Point<float> start)
{
    lab.mouseDown(labMouse(lab, start, start));
    auto drag = labMouse(lab, start, start.translated(0, -10));
    lab.mouseDrag(drag);
    lab.mouseUp(drag);
}
void dropLab(AnalogLab &lab, juce::Point<int> destination, bool escape = false)
{
    auto *handle = dynamic_cast<MacroHandle *>(lab.getComponentAt(380, 390));
    REQUIRE(handle);
    if (!handle->isEnabled())
        return;
    juce::Point<float> start{24, 15};
    auto drag = labMouse(*handle, start, handle->getLocalPoint(&lab, destination).toFloat());
    handle->mouseDown(labMouse(*handle, start, start));
    handle->mouseDrag(drag);
    if (escape)
        REQUIRE(handle->keyPressed(juce::KeyPress(juce::KeyPress::escapeKey)));
    handle->mouseUp(drag);
}
} // namespace

TEST_CASE("Lab browser cancels without losing edits or ratings and commits only on Apply", "[lab]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor processor;
    processor.prepareToPlay(48000, 128);
    juce::AudioBuffer<float> audio(2, 128);
    audio.clear();
    processor.labPreview.mix(audio, 48000, false);
    auto &utils = processor.getUtils();
    utils.patchesAsLinearList.clear();
    auto files =
        juce::File(OBXF_FACTORY_PATCH_DIR).findChildFiles(juce::File::findFiles, true, "*.fxp");
    files.sort();
    for (int i = 0; i < std::min(16, files.size()); ++i)
    {
        auto node = std::make_shared<Utils::PatchTreeNode>();
        node->file = files[i];
        node->isFolder = false;
        node->displayName = files[i].getFileNameWithoutExtension();
        node->locationType = Utils::SYSTEM_FACTORY;
        node->index = i;
        utils.patchesAsLinearList.push_back(node);
    }
    juce::TemporaryFile temporary;
    auto prefs = temporary.getFile();
    AnalogLab lab(processor, prefs);
    lab.setBounds(0, 0, 1100, 600);
    lab.open();
    juce::ListBox *list = nullptr;
    auto click = [&](juce::String name) {
        for (auto *c : lab.getChildren())
            if (auto *b = dynamic_cast<juce::TextButton *>(c); b && b->getButtonText() == name)
            {
                REQUIRE(b->isEnabled());
                b->onClick();
                return;
            }
        FAIL("Button missing: " << name);
    };
    for (auto *c : lab.getChildren())
        if (auto *box = dynamic_cast<juce::ListBox *>(c))
            list = box;
    REQUIRE(list);
    processor.getParamCoordinator().getParameter("FilterCutoff")->setValueNotifyingHost(.321f);
    juce::MemoryBlock before, after;
    processor.getStateInformation(before);
    list->selectRow(1);
    REQUIRE(lab.editorState() == 4);
    editLab(lab, {780, 130});
    dropLab(lab, {780, 130});
    REQUIRE(processor.getParamCoordinator().getParameter("FilterCutoff")->getValue() == Approx(.321f));
    click(juce::String::charToString(0x2605));
    click("A    /    ENV  0%");
    click("B    /    AS IS");
    if (auto *path = std::getenv("DENS8_LAB_SNAPSHOT"))
    {
        auto img = lab.createComponentSnapshot(lab.getLocalBounds());
        juce::FileOutputStream stream{juce::File(path)};
        stream.setPosition(0);
        stream.truncate();
        REQUIRE(juce::PNGImageFormat().writeImageToStream(img, stream));
    }
    click("Cancel");
    REQUIRE(list->getSelectedRow() == -1);
    click("B    /    AS IS");
    juce::MidiBuffer midi;
    audio.clear();
    processor.setRateAndBufferSizeDetails(48000,128);
    processor.processBlock(audio,midi);
    REQUIRE(audio.getMagnitude(0,128)>0);

    click("EXPERT");
    REQUIRE_FALSE(lab.isVisible());
    processor.getStateInformation(after);
    REQUIRE(before == after);
    REQUIRE(PresetLibrary::readRatings(prefs.getChildFile("Favorites.txt")).size() == 1);
    REQUIRE_FALSE(prefs.getChildFile("Recent.txt").existsAsFile());
    lab.open();
    REQUIRE(lab.isVisible());
    list->selectRow(1);
    click("Apply preset");
    REQUIRE_FALSE(lab.isVisible());
    REQUIRE(processor.lastLoadedProgram == 1);
    REQUIRE(prefs.getChildFile("Recent.txt").loadFileAsString().isNotEmpty());
    prefs.getChildFile("Recent.txt").deleteFile();
    prefs.getChildFile("Favorites.txt").deleteFile();
}

TEST_CASE("Cutoff macro ramps independently of host and matrix", "[macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    p.setRateAndBufferSizeDetails(48000, 128);
    p.prepareToPlay(48000, 128);
    auto &co = p.getParamCoordinator();
    auto &m = co.macros;
    auto *cutoff = co.getParameter("FilterCutoff");
    cutoff->setValueNotifyingHost(.25f);
    auto *board = p.getSynth().getMotherboard();
    REQUIRE(board->voiceMatrix.setModulation("Strike", SynthParam::ID::FilterCutoff, .4f, 0));
    board->recalculateAllMatrices();
    auto matrix = board->voiceMatrix.toElement()->toString();
    juce::MidiBuffer midi;
    juce::AudioBuffer<float> buffer(2, 128);
    auto tick = [&] {
        buffer.clear();
        p.processBlock(buffer, midi);
    };
    tick();
    m.routes[0][0] = Dens8Macros::encode(0, 50);
    m.levels[0]->setValueNotifyingHost(1);
    tick();
    REQUIRE(m.ramps[0].getCurrentValue() == Approx(.5f * 128 / 960));
    for (int i = 0; i < 8; ++i)
        tick();
    REQUIRE(m.ramps[0].getCurrentValue() == Approx(.5f));
    REQUIRE(cutoff->getValue() == Approx(.25f).margin(.00001));
    REQUIRE(p.getActiveProgram().getValueById("FilterCutoff") == Approx(.25f).margin(.00001));
    m.routes[0][0] = 0;
    for (int i = 0; i < 8; ++i)
        tick();
    REQUIRE(m.ramps[0].getCurrentValue() == 0);
    REQUIRE(board->voiceMatrix.toElement()->toString() == matrix);
}

TEST_CASE("Macro sums clip once, follow base automation and re-evaluate matrix", "[macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    p.setRateAndBufferSizeDetails(48000, 128);
    p.prepareToPlay(48000, 128);
    auto &co = p.getParamCoordinator();
    auto &m = co.macros;
    auto *board = p.getSynth().getMotherboard();
    REQUIRE(board->voiceMatrix.setModulation("Strike", SynthParam::ID::Osc2Detune, .2f, 0));
    board->recalculateAllMatrices();
    auto *detune = co.getParameter("Osc2Detune");
    detune->setValueNotifyingHost(.2f);
    juce::AudioBuffer<float> buf(2, 128);
    juce::MidiBuffer midi;
    auto check = [&](float expected) {
        for (int i = 0; i < 8; ++i)
        {
            buf.clear();
            p.processBlock(buf, midi);
        }
        REQUIRE(board->matrixBases.get(MatrixTarget::Osc2Detune) ==
                Approx(expected).margin(.00001));
    };
    check(.2f);
    REQUIRE(m.assign(0, 7, 1, 80));
    REQUIRE_FALSE(m.assign(0, 0, 1, 50));
    REQUIRE(m.assign(1, 2, 1, 60));
    REQUIRE(m.assign(2, 1, 1, -90));
    for (auto *level : m.levels)
        level->setValueNotifyingHost(1);
    check(.7f);
    m.levels[2]->setValueNotifyingHost(0);
    check(1);
    m.levels[0]->setValueNotifyingHost(0);
    m.levels[1]->setValueNotifyingHost(0);
    m.levels[2]->setValueNotifyingHost(1);
    check(0);
    m.levels[2]->setValueNotifyingHost(.5f);
    detune->setValueNotifyingHost(.8f);
    check(.35f);
    m.assign(2, 1, -1, 0);
    check(.8f);
    REQUIRE(detune->getValue() == Approx(.8f).margin(.00001));
}

TEST_CASE("Macro state survives DAW and FXP, legacy and unknown versions reset", "[macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    auto &m = p.getParamCoordinator().macros;
    REQUIRE(p.getParameters().size() == (int)ParameterList.size() + m.knobs + 2 + (int)m.outputs.size());
    for (int i = 0; i < m.knobs; ++i)
        REQUIRE(p.getParameters()[(int)ParameterList.size() + i] == m.levels[i]);
    for (int i = 0; i < 4; ++i)
    {
        REQUIRE(m.levels[i]->get() == 0);
        m.levels[i]->setValueNotifyingHost(.2f * (i + 1));
        for (int j = 0; j < 8; ++j)
            REQUIRE(m.assign(i, j, (i * 3 + j) % 12, j % 2 ? -100 : 100));
    }
    m.edge->setValueNotifyingHost(.45f);
    REQUIRE(m.assign(3, 7, Dens8Macros::edgeIndex, -80));
    auto expected = m.snapshot();
    auto verify = [&] {
        REQUIRE(m.snapshot().edge == expected.edge);
        REQUIRE(m.snapshot().levels == expected.levels);
        REQUIRE(m.snapshot().routes == expected.routes);
    };
    juce::MemoryBlock daw, fxp;
    p.getStateInformation(daw);
    juce::TemporaryFile temp(".fxp");
    REQUIRE(p.getUtils().savePatch(temp.getFile()));
    REQUIRE(temp.getFile().loadFileAsData(fxp));
    m.restore({});
    p.setStateInformation(daw.getData(), (int)daw.getSize());
    verify();
    m.restore({});
    REQUIRE(p.getStateManager().loadFromMemoryBlock(fxp));
    verify();
    Program program;
    REQUIRE(p.getStateManager().loadFromMemoryBlockOntoProgram(fxp, program));
    REQUIRE(program.macroState.routes == expected.routes);
    auto xml = juce::AudioProcessor::getXmlFromBinary(daw.getData(), (int)daw.getSize());
    auto *node = xml->getChildByName("program");
    auto *extra = node->getChildByName("Dens8Macros");
    REQUIRE(extra);
    extra->setAttribute("version", 1);
    auto old = Dens8Macros::State::read(*node);
    REQUIRE(old.edge == 0);
    REQUIRE(old.routes[3][7] == 0);
    REQUIRE(old.routes[0] == expected.routes[0]);
    extra->setAttribute("version", 99);
    REQUIRE(Dens8Macros::State::read(*node).routes == Dens8Macros::State{}.routes);
    node->removeChildElement(extra, true);
    xml->setAttribute("ob-xf_version", humanReadableVersion(0x2025'12'13));
    juce::AudioProcessor::copyXmlToBinary(*xml, daw);
    p.setStateInformation(daw.getData(), (int)daw.getSize());
    expected = {};
    verify();
    REQUIRE(p.getStateManager().loadFromMemoryBlock(fxp));
    auto file =
        juce::File(OBXF_FACTORY_PATCH_DIR).findChildFiles(juce::File::findFiles, true, "*.fxp")[0];
    REQUIRE(p.getUtils().loadPatch(file));
    verify();
}

TEST_CASE("Macro panel controls, preview and zero-level identity", "[macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    p.setRateAndBufferSizeDetails(48000, 128);
    p.prepareToPlay(48000, 128);
    auto &co = p.getParamCoordinator();
    auto &m = co.macros;
    co.getParameter("FilterCutoff")->setValueNotifyingHost(.31f);
    co.getParameter("FilterEnvAmount")->setValueNotifyingHost(.2f);
    juce::AudioBuffer<float> reference, preview;
    std::srand(1);
    REQUIRE(LabRender::render(p, nullptr, false, 48000, reference));
    AnalogLab lab(p);
    lab.setBounds(0, 0, 1100, 600);
    lab.open();
    auto click = [](juce::Component &panel, juce::String name) {
        for (auto *child : panel.getChildren())
            if (auto *button = dynamic_cast<juce::TextButton *>(child);
                button && button->getButtonText() == name)
            {
                REQUIRE(button->isEnabled());
                button->onClick();
                return;
            }
        FAIL("Button missing: " << name);
    };
    click(lab, "MACROS");
    Dens8MacroPanel *panel = nullptr;
    for (auto *child : lab.getChildren())
        if (auto *c = dynamic_cast<Dens8MacroPanel *>(child))
            panel = c;
    REQUIRE(panel);
    REQUIRE(panel->isVisible());
    click(*panel, "Add starter routes");
    for (int i = 0; i < 4; ++i)
        REQUIRE(Dens8Macros::target(m.routes[i][0]) == i);
    std::srand(1);
    REQUIRE(LabRender::render(p, nullptr, false, 48000, preview));
    auto equal = [&] {
        for (int ch = 0; ch < 2; ++ch)
            if (std::memcmp(reference.getReadPointer(ch), preview.getReadPointer(ch),
                            sizeof(float) * reference.getNumSamples()))
                return false;
        return true;
    };
    REQUIRE(equal());
    for (auto *child : panel->getChildren())
        if (auto *k = dynamic_cast<juce::Slider *>(child); k && k->getName() == "Brightness")
            k->setValue(65, juce::sendNotificationSync);
    REQUIRE(m.levels[0]->get() == Approx(.65));
    std::srand(1);
    REQUIRE(LabRender::render(p, nullptr, false, 48000, preview));
    REQUIRE_FALSE(equal());
    m.assign(0, 1, 4, -30);
    m.assign(0, 2, 5, 20);
    m.assign(0, 3, 7, -25);
    panel->refresh();
    if (auto *path = std::getenv("DENS8_MACRO_SNAPSHOT"))
    {
        auto img = lab.createComponentSnapshot(lab.getLocalBounds());
        juce::FileOutputStream stream{juce::File(path)};
        stream.setPosition(0);
        stream.truncate();
        REQUIRE(juce::PNGImageFormat().writeImageToStream(img, stream));
    }
    click(*panel, "Zero knobs");
    std::srand(1);
    REQUIRE(LabRender::render(p, nullptr, false, 48000, preview));
    REQUIRE(equal());
    click(lab, "BACK TO LAB");
    REQUIRE_FALSE(panel->isVisible());
    click(lab, "EXPERT");
}


TEST_CASE("LAB edits base values and confirms macro drops", "[lab][macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor processor;
    processor.setRateAndBufferSizeDetails(48000, 128);
    processor.prepareToPlay(48000, 128);
    auto &co = processor.getParamCoordinator();
    auto &macros = co.macros;
    juce::AudioBuffer<float> audio(2, 128);
    audio.clear();
    processor.labPreview.mix(audio, 48000, false);
    AnalogLab lab(processor);
    lab.setBounds(0, 0, 1100, 600);
    lab.open();
    struct Listener : juce::AudioProcessorParameter::Listener
    {
        int begins{}, ends{}, changes{};
        void parameterGestureChanged(int, bool begin) override { ++(begin ? begins : ends); }
        void parameterValueChanged(int, float) override { ++changes; }
    };
    const juce::Point<float> points[] = {
        {780, 130}, {410, 160}, {766, 340}, {1020, 340}, {780, 160}, {590, 220}, {400, 340},
        {480, 340}, {560, 340}, {650, 340}, {850, 340},  {930, 340}, {600, 160}};
    for (int i = 0; i < Dens8Macros::count; ++i)
    {
        auto *param = co.getParameter(Dens8Macros::ids[i]);
        param->setValueNotifyingHost(.35f);
        Listener listener;
        param->addListener(&listener);
        editLab(lab, points[i]);
        param->removeListener(&listener);
        REQUIRE(listener.begins == 1);
        REQUIRE(listener.ends == 1);
        REQUIRE(listener.changes == 1);
        REQUIRE(param->getValue() == Approx(.4f).margin(.0001));
    }
    auto click = [&](juce::String label) {
        for (auto *child : lab.getChildren())
            if (auto *b = dynamic_cast<juce::TextButton *>(child);
                b && b->getButtonText() == label && b->isVisible())
            {
                REQUIRE(b->isEnabled());
                b->onClick();
                return;
            }
        FAIL("Missing " << label);
    };
    auto snapshot = [&](juce::String name) {
        if (auto *dir = std::getenv("DENS8_EDIT_SNAPSHOTS"))
        {
            auto image = lab.createComponentSnapshot(lab.getLocalBounds());
            juce::FileOutputStream stream(juce::File(dir).getChildFile(name + ".png"));
            stream.setPosition(0);
            stream.truncate();
            REQUIRE(juce::PNGImageFormat().writeImageToStream(image, stream));
        }
    };
    click("Compare ENV");
    click("A    /    EDGE  0%");
    click("B    /    AS IS");
    snapshot("edge07");
    click("Compare EDGE");
    dropLab(lab, {600, 160});
    click("Assign");
    REQUIRE(macros.routes[0][0].load() == Dens8Macros::encode(Dens8Macros::edgeIndex, 25));
    REQUIRE(macros.assign(0, 0, -1, 0));
    auto *depth = dynamic_cast<juce::Slider *>(lab.getComponentAt(700, 390));
    REQUIRE_FALSE(depth);
    dropLab(lab, {780, 130}, true);
    dropLab(lab, {25, 25});
    dropLab(lab, {780, 130});
    REQUIRE(macros.routes[0][0].load() == 0);
    click("Cancel edit");
    REQUIRE(macros.routes[0][0].load() == 0);
    dropLab(lab, {780, 130});
    depth = dynamic_cast<juce::Slider *>(lab.getComponentAt(700, 390));
    REQUIRE(depth);
    REQUIRE(lab.editorState() == 5);
    depth->setValue(40, juce::sendNotificationSync);
    snapshot("drop06");
    click("Assign");
    REQUIRE(macros.routes[0][0].load() == Dens8Macros::encode(0, 40));
    auto *cutoff = co.getParameter("FilterCutoff");
    cutoff->setValueNotifyingHost(.35f);
    macros.levels[0]->setValueNotifyingHost(.5f);
    auto now = [&] {
        return Dens8Macros::adjusted(cutoff->getValue(), macros.snapshot().offsets()[0]);
    };
    REQUIRE(now() == Approx(.55f));
    editLab(lab, points[0]);
    REQUIRE(now() == Approx(.6f));
    click("B    /    AS IS");
    snapshot("edit06");
    lab.mouseDown(labMouse(lab, points[0], points[0]));
    lab.mouseDrag(labMouse(lab, points[0], points[0].translated(0, -10)));
    lab.mouseDrag(labMouse(lab, points[0], points[0].translated(0, -20)));
    lab.mouseUp(labMouse(lab, points[0], points[0].translated(0, -20)));
    REQUIRE(now() == Approx(.7f));
    processor.labPreview.mix(audio, 48000, false);
    REQUIRE(audio.getMagnitude(0, 128) == 0);
    cutoff->setValueNotifyingHost(.4f);
    macros.levels[0]->setValueNotifyingHost(0);
    REQUIRE(now() == Approx(.4f));
    dropLab(lab, {780, 130});
    REQUIRE(depth->getValue() == 40);
    depth->setValue(-30, juce::sendNotificationSync);
    click("Update");
    REQUIRE(macros.routes[0][0].load() == Dens8Macros::encode(0, -30));
    REQUIRE(macros.routes[0][1].load() == 0);
    dropLab(lab, {780, 130});
    macros.assign(0, 0, 0, 15);
    click("Update");
    REQUIRE(macros.routes[0][0].load() == Dens8Macros::encode(0, 15));
    for (int i = 1; i < 8; ++i)
        REQUIRE(macros.assign(0, i, i, 25));
    auto before = macros.snapshot();
    dropLab(lab, {560, 340});
    REQUIRE_FALSE(depth->isVisible());
    REQUIRE(macros.snapshot().routes == before.routes);
    dropLab(lab, {780, 130});
    REQUIRE(lab.keyPressed(juce::KeyPress(juce::KeyPress::escapeKey)));
    REQUIRE(lab.isVisible());
    REQUIRE_FALSE(depth->isVisible());
}

TEST_CASE("DENS8 publishes read-only routes independently of the view", "[lab][macro]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor processor;
    auto &m = processor.getParamCoordinator().macros;
    REQUIRE(m.view->getIndex() == 0);
    REQUIRE(m.outputs[0]->getValue() == 0);
    for (int i = 0; i < m.knobs; ++i)
        for (int j = 0; j < m.slots; ++j)
        {
            auto *out = m.outputs[1 + i * m.slots + j];
            REQUIRE_FALSE(out->isAutomatable());
            REQUIRE(m.assign(i, j, j + 4, i % 2 == 0 ? -100 : 100));
            out->setValue(0);
            REQUIRE(juce::roundToInt(out->getValue() * m.maxRoute) ==
                    m.encode(j + 4, i % 2 == 0 ? -100 : 100));
        }
    const auto before = m.snapshot();
    AnalogLab lab(processor);
    lab.setBounds(0, 0, 1100, 600);
    lab.open(true);
    REQUIRE(m.view->getIndex() == 2);
    REQUIRE(lab.editorState() == 3);
    lab.setMacroView(false);
    REQUIRE(m.view->getIndex() == 1);
    REQUIRE(lab.editorState() == 2);
    lab.close();
    REQUIRE(m.view->getIndex() == 0);
    REQUIRE(m.snapshot().routes == before.routes);
    REQUIRE(m.snapshot().levels == before.levels);
}

TEST_CASE("EDGE preview uses matched levels and bypasses macro contributions", "[edge][lab]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    p.setRateAndBufferSizeDetails(48000, 128);
    p.prepareToPlay(48000, 128);
    auto &m = p.getParamCoordinator().macros;
    auto compare = [&](const char *name, std::initializer_list<int> notes) {
        INFO(name);
        REQUIRE(p.getUtils().loadPatch(juce::File(OBXF_FACTORY_PATCH_DIR).getChildFile(name)));
        REQUIRE(m.edge->get() == 0);
        juce::AudioBuffer<float> dry, a, b, repeat;
        REQUIRE(LabRender::render(p, nullptr, false, 48000, dry, false, notes));
        REQUIRE(m.assign(0, 0, Dens8Macros::edgeIndex, 100));
        m.levels[0]->setValueNotifyingHost(1);
        REQUIRE(LabRender::render(p, nullptr, false, 48000, a, true, notes));
        REQUIRE(LabRender::render(p, nullptr, false, 48000, b, false, notes));
        REQUIRE(LabRender::render(p, nullptr, false, 48000, repeat, false, notes));
        for (int ch = 0; ch < 2; ++ch)
        {
            auto bytes = sizeof(float) * a.getNumSamples();
            REQUIRE(std::memcmp(dry.getReadPointer(ch), a.getReadPointer(ch), bytes) == 0);
            REQUIRE(std::memcmp(repeat.getReadPointer(ch), b.getReadPointer(ch), bytes) == 0);
            REQUIRE(std::memcmp(a.getReadPointer(ch), b.getReadPointer(ch), bytes) != 0);
        }
        const float peakA = a.getMagnitude(0, a.getNumSamples());
        const float peakB = b.getMagnitude(0, b.getNumSamples());
        REQUIRE(LabRender::activeRms(a) > .0001);
        REQUIRE(LabRender::activeRms(b) > .0001);
        LabRender::matchLevels(a, b);
        const auto db = 20 * std::log10(LabRender::activeRms(a) / LabRender::activeRms(b));
        std::cout << name << " raw peaks " << peakA << " " << peakB << " matched dB " << db << "\n";
        REQUIRE(std::abs(db) < .5);
        REQUIRE(m.edge->get() == 0);
    };
    compare("Basses/A Modern Day Warrior.fxp", {36});
    compare("Brass/Brass Section Chords.fxp", {48, 55, 60, 64});
    compare("Leads/2077 Lead.fxp", {96});
}

TEST_CASE("EDGE matches scalar residual on each SIMD lane across blocks", "[edge]")
{
    GroupRows rows{};
    auto board = std::make_unique<Motherboard>();
    Voice *voices[4]{};
    float prev[4]{};
    float amounts[Voice::blockSize]{};
    for (int i = 0; i < 4; ++i)
    {
        voices[i] = &board->voices[i];
        voices[i]->blockSubSamples = 32 - i;
    }
    for (int subs : {1, 2})
    {
        for (int i = 0; i < 32; ++i)
        {
            amounts[i] = i / 31.f;
            for (int j = 0; j < 4; ++j)
                rows.out[i][j] = (i - 15.f) * (j + 1) / 12.f;
        }
        rows.applyEdge(voices, 4, amounts, subs);
        for (int i = 0; i < 32; ++i)
            for (int j = 0; j < 4; ++j)
            {
                if (i >= voices[j]->blockSubSamples)
                    continue;
                float a = amounts[i / subs], x = (i - 15.f) * (j + 1) / 12.f;
                auto root = [a](float z) { return std::sqrt(1.f + .36f * a * a * (z * z)); };
                float sum = x + prev[j];
                float mean = sum / (root(x) + root(prev[j]));
                float reference = (1.f + .18f * a) * (x + .6f * (mean - .5f * sum));
                REQUIRE(rows.out[i][j] == Approx(reference).margin(1.e-6));
                prev[j] = x;
            }
    }
}

TEST_CASE("EDGE smooths automation under full resonance and polyphony", "[edge]")
{
    juce::ScopedJuceInitialiser_GUI init;
    for (int rate : {44100, 48000, 96000})
        for (int n : {64, 512})
        {
            ObxfAudioProcessor p;
            p.setRateAndBufferSizeDetails(rate, n);
            p.prepareToPlay(rate, n);
            auto &co = p.getParamCoordinator();
            co.getParameter("Polyphony")->setValueNotifyingHost(1);
            co.getParameter("Unison")->setValueNotifyingHost(0);
            co.getParameter("FilterResonance")->setValueNotifyingHost(1);
            auto *board = p.getSynth().getMotherboard();
            juce::AudioBuffer<float> audio(2, n);
            juce::MidiBuffer midi;
            for (int i = 0; i < 32; ++i)
                midi.addEvent(juce::MidiMessage::noteOn(1, 36 + i, .75f), 0);
            float peak = 0;
            for (int i = 0; i < 50; ++i)
            {
                const float target = i % 2 ? 0.f : 1.f;
                const float last = board->edge.getCurrentValue();
                co.macros.edge->setValueNotifyingHost(target);
                audio.clear();
                p.processBlock(audio, midi);
                midi.clear();
                REQUIRE(board->getTotalVoiceCount() == 32);
                REQUIRE(board->edge.getCurrentValue() ==
                        Approx(last + (target - last) * n / (.02 * rate)).margin(.0001));
                for (int ch = 0; ch < 2; ++ch)
                    for (int s = 0; s < n; ++s)
                    {
                        auto sample = audio.getSample(ch, s);
                        if (!std::isfinite(sample))
                            FAIL("non-finite EDGE output");
                        peak = std::max(peak, std::abs(sample));
                    }
            }
            REQUIRE(peak > 0);
        }
}

TEST_CASE("Compact LAB keeps controls, previews and assignments across sizes", "[lab][compact]")
{
    juce::ScopedJuceInitialiser_GUI init;
    ObxfAudioProcessor p;
    p.setRateAndBufferSizeDetails(48000, 128);
    p.prepareToPlay(48000, 128);
    juce::AudioBuffer<float> audio(2, 128);
    audio.clear();
    p.labPreview.mix(audio, 48000, false);
    auto &utils = p.getUtils();
    utils.patchesAsLinearList.clear();
    auto files =
        juce::File(OBXF_FACTORY_PATCH_DIR).findChildFiles(juce::File::findFiles, true, "*.fxp");
    files.sort();
    for (int i = 0; i < 12; ++i)
    {
        auto node = std::make_shared<Utils::PatchTreeNode>();
        node->file = files[i];
        node->isFolder = false;
        node->displayName = files[i].getFileNameWithoutExtension();
        if (!i)
            node->displayName += "   /   A very long preset name for testing the compact header";
        node->locationType = Utils::SYSTEM_FACTORY;
        node->index = i;
        utils.patchesAsLinearList.push_back(node);
    }
    REQUIRE(utils.loadPatch(
        juce::File(OBXF_FACTORY_PATCH_DIR).getChildFile("Basses/A Modern Day Warrior.fxp")));
    auto &co = p.getParamCoordinator();
    auto &m = co.macros;
    m.levels[0]->setValueNotifyingHost(.5f);
    REQUIRE(m.assign(0, 0, 0, 40));
    co.getParameter("FilterCutoff")->setValueNotifyingHost(.35f);
    m.edge->setValueNotifyingHost(.32f);
    Dens8LabFrame frame(p);
    auto &lab = frame.lab;
    auto size = [&](int zoom) {
        frame.fit({0, 0, int(std::lround(11.5 * zoom)), int(std::lround(5.76 * zoom))}, zoom);
    };
    lab.requestZoom = [&](float z) { size(juce::roundToInt(z * 100)); };
    size(75);
    frame.setVisible(true);
    lab.open();
    auto click = [&](juce::String label) {
        for (auto *child : lab.getChildren())
            if (auto *button = dynamic_cast<juce::TextButton *>(child);
                button && button->isVisible() && button->getButtonText() == label)
            {
                REQUIRE(button->isEnabled());
                button->onClick();
                return;
            }
        FAIL("Missing " << label);
    };
    auto capture = [&](juce::String name) {
        for (auto *child : lab.getChildren())
            if (child->isVisible())
                REQUIRE(lab.getLocalBounds().contains(child->getBounds()));
        if (const auto *dir = std::getenv("DENS8_EDIT_SNAPSHOTS"))
        {
            auto image = frame.createComponentSnapshot(frame.getLocalBounds());
            juce::FileOutputStream stream(juce::File(dir).getChildFile(name + ".png"));
            stream.setPosition(0);
            stream.truncate();
            REQUIRE(juce::PNGImageFormat().writeImageToStream(image, stream));
        }
    };
    auto snapshot = [&] {
        std::vector<float> values;
        for (auto *param : p.getParameters())
            values.push_back(param->getValue());
        return values;
    };
    auto before = snapshot();
    auto routes = m.snapshot().routes;
    REQUIRE(lab.getWidth() == 864);
    capture("compact75");
    REQUIRE(Dens8LabLayout::compact(1039, 600));
    REQUIRE(Dens8LabLayout::compact(1200, 539));
    REQUIRE_FALSE(Dens8LabLayout::compact(1040, 540));
    auto letterbox =
        Dens8LabLayout::canvas(1000, 400).toFloat().transformedBy(Dens8LabLayout::fit(1000, 400));
    REQUIRE(letterbox.getCentreX() == Approx(500.f));
    REQUIRE(letterbox.getCentreY() == Approx(200.f));
    REQUIRE(letterbox.getWidth() == Approx(800.f));
    click("Analysis");
    click("B    /    AS IS");
    capture("analysis75");
    click("Envelopes");
    click("Browse");
    click(juce::String::charToString(0x203a));
    REQUIRE(lab.editorState() == 4);
    for (auto *child : lab.getChildren())
        if (auto *list = dynamic_cast<juce::ListBox *>(child))
            list->selectRow(0);
    REQUIRE(lab.editorState() == 4);
    click("B    /    AS IS");
    capture("browse75");
    auto *title = dynamic_cast<juce::Label *>(lab.getComponentAt(258, 23));
    REQUIRE(title);
    REQUIRE(title->getTooltip().contains("very long preset"));
    click(juce::String::charToString(0x2039));
    REQUIRE(lab.editorState() == 4);
    REQUIRE_FALSE(title->getTooltip().contains("very long preset"));
    size(100);
    REQUIRE(lab.editorState() == 4);
    size(85);
    REQUIRE(lab.editorState() == 4);
    click("Cancel");
    REQUIRE(lab.editorState() == 2);
    click("Routing");
    REQUIRE(lab.viewIndex() == 2);
    capture("routing85");
    click("BACK TO LAB");
    capture("compact85");
    click("Full size");
    REQUIRE(lab.getWidth() == 1100);
    capture("full100");
    REQUIRE(snapshot() == before);
    REQUIRE(m.snapshot().routes == routes);
    juce::ComboBox *zoom = nullptr;
    for (auto *child : lab.getChildren())
        if (child->getTitle() == "Interface size")
            zoom = dynamic_cast<juce::ComboBox *>(child);
    REQUIRE(zoom);
    zoom->setSelectedId(75, juce::sendNotificationSync);
    REQUIRE(lab.getWidth() == 864);
    const auto root = juce::SystemStats::getEnvironmentVariable("DENS8_DOCUMENT_FOLDER", "");
    if (root.endsWith("/test-data"))
    {
        const auto saved = utils.getDefaultZoomFactor();
        zoom->setSelectedId(1, juce::sendNotificationSync);
        REQUIRE(utils.getDefaultZoomFactor() == Approx(.75f));
        size(100);
        REQUIRE(utils.getDefaultZoomFactor() == Approx(.75f));
        utils.setDefaultZoomFactor(saved);
    }
    for (int z : {75, 85, 100})
    {
        size(z);
        std::set<int> visited;
        for (auto field :
             z == 100 ? Dens8LabLayout::fullFields() : Dens8LabLayout::smallFields(false))
        {
            if (field.bounds.isEmpty())
                continue;
            auto *param = co.getParameter(Dens8Macros::ids[field.target]);
            param->setValueNotifyingHost(.35f);
            const auto pos = field.bounds.getCentre();
            REQUIRE(lab.getComponentAt(pos) == &lab);
            editLab(lab, pos.toFloat());
            REQUIRE(param->getValue() == Approx(.4f).margin(.0001));
            visited.insert(field.target);
        }
        REQUIRE(visited.size() == Dens8Macros::count);
    }
    size(75);
    juce::Point<float> start{230, 80};
    lab.mouseDown(labMouse(lab, start, start));
    size(100);
    REQUIRE(lab.getWidth() == 864);
    auto fine = labMouse(lab, start, start.translated(0, -10), true);
    lab.mouseDrag(fine);
    REQUIRE(m.edge->get() == Approx(.405f).margin(.0001));
    lab.mouseUp(fine);
    frame.flushResize();
    REQUIRE(lab.getWidth() == 1100);
    size(75);
    for (int i = 0; i < 4; ++i)
    {
        auto *level = dynamic_cast<juce::Slider *>(lab.getComponentAt(70 + 212 * i, 350));
        REQUIRE(level);
        level->setValue(20 * (i + 1), juce::sendNotificationSync);
        REQUIRE(m.levels[i]->get() == Approx(.2 * (i + 1)));
    }
    auto *handle = dynamic_cast<MacroHandle *>(lab.getComponentAt(46, 318));
    REQUIRE(handle);
    auto drop = [&] {
        juce::Point<float> from{30, 15};
        auto drag = labMouse(*handle, from,
                             handle->getLocalPoint(&lab, juce::Point<int>(222, 82)).toFloat());
        handle->mouseDown(labMouse(*handle, from, from));
        handle->mouseDrag(drag);
        handle->mouseUp(drag);
        REQUIRE(lab.editorState() == 5);
    };
    drop();
    REQUIRE(lab.keyPressed(juce::KeyPress(juce::KeyPress::escapeKey)));
    REQUIRE(m.snapshot().routes == routes);
    drop();
    auto *slider = dynamic_cast<juce::Slider *>(lab.getComponentAt(390, 331));
    REQUIRE(slider);
    slider->setValue(-45, juce::sendNotificationSync);
    capture("assign75");
    size(100);
    REQUIRE(lab.editorState() == 5);
    size(75);
    click("Assign");
    REQUIRE(m.routes[0][1].load() == Dens8Macros::encode(Dens8Macros::edgeIndex, -45));
    click("Routing");
    auto *panel = dynamic_cast<Dens8MacroPanel *>(lab.getComponentAt(2, 50));
    REQUIRE(panel);
    auto *hit = panel->getComponentAt(66, 310);
    REQUIRE(hit);
    auto *last = dynamic_cast<juce::ComboBox *>(hit);
    if (!last)
        last = hit->findParentComponentOfClass<juce::ComboBox>();
    REQUIRE(last);
    last->setSelectedId(4, juce::sendNotificationSync);
    REQUIRE(m.routes[0][7].load() == Dens8Macros::encode(2, 25));
    capture("routing75");
    click("BACK TO LAB");
    click("EXPERT");
    REQUIRE_FALSE(frame.isVisible());
}
