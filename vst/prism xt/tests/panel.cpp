#include "SurgeSynthProcessor.h"
#include "../prism/Bridge.h"
#include "../prism/Panel.h"
#include <iostream>
int main() {
    juce::ScopedJuceInitialiser_GUI session;
    SurgeSynthProcessor proc;
    auto &bridge = *proc.prismBridge;
    juce::Component parent;
    parent.setVisible(true);
    prism::Panel panel(bridge, parent);
    parent.addChildComponent(panel);
    panel.setBounds(0, 0, 900, 600);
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
        auto image = panel.createComponentSnapshot(panel.getLocalBounds());
        juce::File file = juce::File::getCurrentWorkingDirectory().getChildFile(name);
        juce::FileOutputStream out(file);
        out.setPosition(0);
        out.truncate();
        return juce::PNGImageFormat().writeImageToStream(image, out);
    };
    if (!snapshot("easy.png"))
        return 2;
    panel.expert.onClick();
    panel.pages.setSelectedId(10, juce::sendNotificationSync);
    if (!panel.drawing() || !snapshot("motion.png"))
        return 3;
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
