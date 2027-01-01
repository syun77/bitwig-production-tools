#pragma once
#include "Brostep.h"

class VowelBox : public gin::ParamBox
{
public:
    explicit VowelBox(WavetableAudioProcessor& p) : gin::ParamBox("Vowel")
    {
        setName("vowel");
        addControl(new gin::Knob(p.vowelPos), 0, 0);
        addControl(new gin::Knob(p.vowelQ), 0, 1);
        addControl(new gin::Knob(p.vowelMix), 1, 1);
    }
};

class GlideDisplay : public gin::StepLFOComponent
{
    WavetableAudioProcessor& proc;
public:
    explicit GlideDisplay(WavetableAudioProcessor& p)
        : gin::StepLFOComponent(Cfg::numStepLFOSteps), proc(p)
    {
        proc.stepGlide->addListener(this);
    }
    ~GlideDisplay() override { proc.stepGlide->removeListener(this); }

    void paintOverChildren(juce::Graphics& g) override
    {
        const float glide = proc.stepGlide->getUserValue() * .01f;
        if (glide <= 0) return;
        auto& steps = proc.stepLfoParams;
        auto rc = getLocalBounds().reduced(2);
        if (rc.isEmpty()) return;
        juce::Path curve;
        for (int x = 0; x <= rc.getWidth(); ++x)
        {
            float y = morph::stepCurve(float(x) / rc.getWidth(), steps.length->getUserValueInt(),
                glide, [&](int i) { return steps.level[i]->getUserValue(); });
            float py = rc.getY() + (1.f - y) * .5f * rc.getHeight();
            if (x == 0) curve.startNewSubPath(rc.getX(), py);
            else curve.lineTo(rc.getX() + x, py);
        }
        g.setColour(juce::Colours::white.withAlpha(isEnabled() ? .86f : .35f));
        g.strokePath(curve, juce::PathStrokeType(1.5f));
    }
};
