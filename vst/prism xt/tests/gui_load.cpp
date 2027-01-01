#include "../prism/Bridge.h"
#include "../prism/Panel.h"
#include "SurgeSynthProcessor.h"
#include <CoreFoundation/CoreFoundation.h>
#include <ctime>
#include <iostream>

static void pump(double seconds) { CFRunLoopRunInMode(kCFRunLoopDefaultMode, seconds, false); }
struct Probe : juce::Component {
    int paints = 0;
    void paint(juce::Graphics &) override { ++paints; }
};
static void measure(const char *name, Probe *front = nullptr, Probe *behind = nullptr) {
    pump(.5);
    if (front)
        front->paints = behind->paints = 0;
    double start = CFAbsoluteTimeGetCurrent();
    auto cpu = clock();
    pump(2);
    double elapsed = CFAbsoluteTimeGetCurrent() - start;
    std::cout << name << " CPU % " << 100. * (clock() - cpu) / CLOCKS_PER_SEC / elapsed;
    if (front)
        std::cout << " front/s " << front->paints / elapsed << " behind/s "
                  << behind->paints / elapsed;
    std::cout << std::endl;
}
int main() {
    juce::ScopedJuceInitialiser_GUI session;
    SurgeSynthProcessor proc;
    proc.prepareToPlay(48000, 256);
    measure("closed");
    for (int i = 0; i < 2; ++i) {
        std::unique_ptr<juce::AudioProcessorEditor> editor(proc.createEditor());
        prism::Panel *panel = nullptr;
        for (auto child : editor->getChildren())
            if (auto p = dynamic_cast<prism::Panel *>(child))
                panel = p;
        if (!panel)
            return 1;
        editor->centreWithSize(editor->getWidth(), editor->getHeight());
        editor->addToDesktop(juce::ComponentPeer::windowIsTemporary |
                             juce::ComponentPeer::windowIgnoresKeyPresses |
                             juce::ComponentPeer::windowIgnoresMouseClicks);
        editor->setVisible(true);
        Probe front, behind;
        behind.setBounds(2, 2, 4, 4);
        front.setBounds(2, 2, 4, 4);
        editor->addAndMakeVisible(behind, editor->getIndexOfChildComponent(panel));
        panel->addAndMakeVisible(front);
        pump(.6);
        std::cout << "opaque " << panel->isOpaque() << " showing " << panel->isShowing()
                  << std::endl;
        measure("open", &front, &behind);
        panel->setOpaque(true);
        measure("opaque", &front, &behind);
        panel->setOpaque(false);
        measure("original", &front, &behind);
        panel->setSize(0, 0);
        measure("zero area", &front, &behind);
        editor->setVisible(false);
        editor->removeFromDesktop();
        editor.reset();
        measure("closed");
    }
    proc.releaseResources();
}
