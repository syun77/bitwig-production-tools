// SPDX-License-Identifier: GPL-3.0-or-later
#ifndef PHAZ_AUDIO_MACRO_HANDLE_H
#define PHAZ_AUDIO_MACRO_HANDLE_H
#include <juce_gui_basics/juce_gui_basics.h>

class MacroHandle final : public juce::TextButton
{
    bool dragging = false, cancelled = false;

  public:
    std::function<void(const juce::MouseEvent &, bool)> move;
    std::function<void()> cancel;
    template <class Visit>
    static int destination(const juce::MouseEvent &event, juce::Component &surface, Visit visit)
    {
        const auto point = event.getEventRelativeTo(&surface).getPosition();
        int result = -1;
        visit([&](int target, juce::Rectangle<int> bounds) {
            if (bounds.contains(point))
                result = target;
        });
        return result;
    }
    MacroHandle()
    {
        setMouseCursor(juce::MouseCursor::DraggingHandCursor);
        setWantsKeyboardFocus(true);
        setMouseClickGrabsKeyboardFocus(true);
    }
    void paintButton(juce::Graphics &g, bool over, bool down) override
    {
        juce::TextButton::paintButton(g, over, down);
        g.setColour(
            findColour(getToggleState() ? textColourOnId : textColourOffId).withAlpha(.75f));
        for (int x : {8, 12})
            for (int y : {-4, 0, 4})
                g.fillEllipse((float)x, getHeight() * .5f + y - 1, 2.f, 2.f);
    }
    void mouseDown(const juce::MouseEvent &e) override
    {
        dragging = cancelled = false;
        juce::TextButton::mouseDown(e);
    }
    void mouseDrag(const juce::MouseEvent &e) override
    {
        if (cancelled || !e.mods.isLeftButtonDown())
            return;
        juce::TextButton::mouseDrag(e);
        if (!dragging && e.getDistanceFromDragStart() < 4)
            return;
        dragging = true;
        if (move)
            move(e, false);
    }
    void mouseUp(const juce::MouseEvent &e) override
    {
        if (dragging && !cancelled && move)
            move(e, true);
        if (dragging || cancelled)
            setState(buttonNormal);
        else
            juce::TextButton::mouseUp(e);
        dragging = cancelled = false;
    }
    bool keyPressed(const juce::KeyPress &k) override
    {
        if (dragging && k == juce::KeyPress::escapeKey)
        {
            cancelled = true;
            if (cancel)
                cancel();
            return true;
        }
        return juce::TextButton::keyPressed(k);
    }
};

#endif
