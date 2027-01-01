#include "SurgeSynthProcessor.h"
#include "../prism/Bridge.h"
#include "../prism/Panel.h"
#include <iostream>
// Dispatch component-local JUCE input without touching the system cursor.
static void mouse(juce::Component &component, juce::Point<float> from, juce::Point<float> to) {
    auto now = juce::Time::getCurrentTime();
    auto event = [&](juce::Point<float> pos, bool moved, bool up) {
        return juce::MouseEvent(juce::Desktop::getInstance().getMainMouseSource(), pos,
                                juce::ModifierKeys(up ? 0 : juce::ModifierKeys::leftButtonModifier),
                                0, 0, 0, 0, 0, &component, &component, now, from, now, 1, moved);
    };
    component.mouseDown(event(from, false, false));
    if (from != to)
        component.mouseDrag(event(to, true, false));
    component.mouseUp(event(to, from != to, true));
}

int main() {
    juce::ScopedJuceInitialiser_GUI session;
    SurgeSynthProcessor proc;
    auto &bridge = *proc.prismBridge;
    std::unique_ptr<juce::AudioProcessorEditor> editor(proc.createEditor());
    editor->setVisible(true);
    prism::Panel *view = nullptr;
    for (auto child : editor->getChildren())
        if (auto p = dynamic_cast<prism::Panel *>(child))
            view = p;
    if (!view)
        return 7;
    auto &panel = *view;
    std::cout << "geometry " << editor->getWidth() << "x" << editor->getHeight() << std::endl;
    proc.prepareToPlay(48000, 512);
    juce::AudioBuffer<float> audio(2, 512);
    juce::MidiBuffer notes;
    for (int k : {48, 55, 60, 64})
        notes.addEvent(juce::MidiMessage::noteOn(1, k, 0.8f), 0);
    for (int block = 0; block < 12; ++block) {
        proc.processBlock(audio, notes);
        panel.timerCallback();
    }
    if (panel.visual.voices != 4 || panel.visual.rms <= 0)
        return 6;
    if (!panel.isVisible() || panel.back.isVisible())
        return 1;
    auto snapshot = [&](const char *name) {
        auto image = editor->createComponentSnapshot(editor->getLocalBounds());
        juce::File file = juce::File::getCurrentWorkingDirectory().getChildFile(name);
        juce::FileOutputStream out(file);
        out.setPosition(0);
        out.truncate();
        return juce::PNGImageFormat().writeImageToStream(image, out);
    };
    if (!snapshot("easy.png"))
        return 2;
    auto *dial = panel.dials[1].get();
    auto centre = dial->getLocalBounds().getCentre();
    if (editor->getComponentAt(editor->getLocalPoint(dial, centre)) != dial)
        return 8;
    auto *param = bridge.entries[1].param;
    float original = param->get();
    mouse(*dial, centre.toFloat(), centre.toFloat().translated(0, -30));
    std::cout << "dragged " << original << " -> " << param->get() << std::endl;
    if (param->get() <= original)
        return 9;
    panel.change(bridge.entries[1], original);
    panel.timerCallback();
    if (std::abs(dial->getValue() - original) > .0001)
        return 10;
    panel.expert.onClick();
    panel.pages.setSelectedId(9, juce::sendNotificationSync);
    auto* pluck = panel.dials.back().get();
    if (!pluck->isVisible() || pluck->e.label != "Pluck" || pluck->getValue() != 0)
        return 12;
    pluck->setValue(35, juce::sendNotificationSync);
    if (pluck->e.param->get() != 35 || !snapshot("fx.png"))
        return 13;
    // A 122-entry state is identical up to the appended FX control.
    juce::MemoryBlock old;
    {
        juce::MemoryOutputStream out(old, false);
        for (size_t i = 0; i < 122; ++i) {
            auto* p = bridge.entries[i].param;
            out.writeFloat(p->convertTo0to1(p->get()));
        }
        out.writeInt(122);
        out.writeInt(0x50585431);
    }
    if (bridge.load(old.getData(), int(old.getSize())) != 0 || pluck->e.param->get() != 0)
        return 14;
    panel.pages.setSelectedId(10, juce::sendNotificationSync);
    if (!panel.drawing() || !snapshot("motion.png"))
        return 3;
    auto y = float(panel.getHeight() - 56);
    mouse(panel, {30, y}, {30 + (panel.getWidth() - 36) / 8.f, y - 21.5f});
    auto get = [&](const char *label) {
        for (auto &entry : bridge.entries)
            if (entry.page == "Motion" && entry.label == label)
                return entry.param->get();
        return -1.f;
    };
    if (get("Shape") != 3 || std::abs(get("Point 1") - .5f) > .015f ||
        std::abs(get("Point 2") - .75f) > .015f)
        return 11;
    panel.legacy.onClick();
    if (panel.isVisible() || !panel.back.isVisible())
        return 4;
    panel.back.onClick();
    panel.loadPreset(2);
    auto size = bridge.entries[1].param;
    float a = size->get();
    panel.varyButton.onClick();
    float b = size->get();
    panel.compare.onClick();
    if (a == b || size->get() != a)
        return 5;
    std::cout << "Panel OK\n";
}
