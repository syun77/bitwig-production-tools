#pragma once

#include "JuceHeader.h"
#include "PluginProcessor.h"
#include "component/DXComponents.h"
#include "component/VUMeter.h"
#include "component/EnvDisplay.h"
#include "util/AudioComponentContainer.h"

class OperatorEditor : public Component {
public:
    OperatorEditor (DexedAudioProcessor &processor, int num);
    ~OperatorEditor() override;

    // Order matches Phaz6Macros: output, R1..4, L1..4.
    DXSlider& macroControl(int field) const {
        jassert(field>=0 && field<9);
        if(field==0) return *outputControl;
        return field<5 ? *egRateSliders[field-1] : *egLevelSliders[field-5];
    }
    void updateGain(float v);
    void updateDisplay();
    void updateEnvPos(char pos);
    void mouseDown(const MouseEvent& e) override;
    void toggleOpSwitch();
    void setAdsrMode(bool mode);

    void paint (juce::Graphics& g) override;
    void resized() override;

private:
    DexedAudioProcessor &processor;
    int internalOp;

    String opNum;
    Image light;
    Image background;

    DXSlider* outputControl=nullptr; // owned by binder
    bool adsrMode = false;
    std::unique_ptr<DXSlider> egLevelSliders[4];
    std::unique_ptr<DXSlider> egRateSliders[4];
    std::unique_ptr<EnvDisplay> envDisplay;
    std::unique_ptr<ToggleButton> opSwitch;
    std::unique_ptr<ToggleButton> opMode;
    std::unique_ptr<VuMeter> vu;
    std::unique_ptr<juce::MouseListener> contextMenuAdapter;
    std::unique_ptr<AudioComponentContainer> binder;

    JUCE_DECLARE_NON_COPYABLE_WITH_LEAK_DETECTOR (OperatorEditor)
};
