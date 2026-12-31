// SPDX-License-Identifier: GPL-3.0-or-later
#ifndef PHAZ_AUDIO_MACRO_CONTROLS_H
#define PHAZ_AUDIO_MACRO_CONTROLS_H
#include <juce_gui_basics/juce_gui_basics.h>
struct MacroControls
{
    static void knob(juce::Slider &slider, double step)
    {
        slider.setSliderStyle(juce::Slider::RotaryHorizontalVerticalDrag);
        slider.setRange(0, 100, step);
        slider.setTextBoxStyle(juce::Slider::TextBoxRight, false, 54, 22);
        slider.setTextValueSuffix("%");
        slider.setDoubleClickReturnValue(true, 0);
        slider.setColour(juce::Slider::rotarySliderFillColourId, juce::Colour(0xff68e3c9));
    }
    static void depth(juce::Slider &slider, int limit)
    {
        slider.setRange(-limit, limit, 1);
        slider.setTextBoxStyle(juce::Slider::TextBoxRight, false, 49, 21);
        slider.setScrollWheelEnabled(false);
    }
    template <class Value, class Draw>
    static void range(Value low, Value base, Value high, Value now, juce::Colour colour,
                      Draw segment)
    {
        segment(low, high, juce::Colour(0xff101721), 4.5f);
        segment(low, base, juce::Colour(0xff995075), 3.f);
        segment(base, high, juce::Colour(0xff31768e), 3.f);
        segment(base, now, colour, 3.f);
    }
};
#endif
