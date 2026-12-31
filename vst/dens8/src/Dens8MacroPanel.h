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

#ifndef OBXF_SRC_DENS8MACROPANEL_H
#define OBXF_SRC_DENS8MACROPANEL_H

#include "ObxfProcessor.h"
#include "../../common/MacroControls.h"

class Dens8MacroPanel final : public juce::Component
{
    using M = Dens8Macros;
    using String = juce::String;
    ObxfAudioProcessor &owner;
    M &macros;
    int active{};
    bool compact{};
    std::array<bool, 4> dragging{};
    std::array<juce::Slider, 4> knobs;
    std::array<juce::TextButton, 4> select;
    std::array<juce::ComboBox, 8> targets;
    std::array<juce::Slider, 8> depths;
    std::array<juce::TextButton, 8> clear;
    juce::TextButton starter, zero;
    String hint;
    const juce::Colour mint{0xff6aded0}, amber{0xffffbb68}, white{0xfff1eee4}, muted{0xffa2b4b4},
        dark{0xff111719}, face{0xff1d272a};

    void changed()
    {
        owner.updateHostDisplay(
            juce::AudioProcessor::ChangeDetails().withNonParameterStateChanged(true));
        refresh();
    }
    void edit(int j, int target, int depth)
    {
        hint = macros.assign(active, j, target, depth) ? "" : "Already assigned on this knob";
        changed();
    }
    void setLevel(int m, float value)
    {
        auto *p = macros.levels[m];
        if (p->get() == value)
            return;
        if (!dragging[m])
            p->beginChangeGesture();
        p->setValueNotifyingHost(value);
        if (!dragging[m])
            p->endChangeGesture();
    }

  public:
    explicit Dens8MacroPanel(ObxfAudioProcessor &processor)
        : owner(processor), macros(processor.getParamCoordinator().macros)
    {
        setOpaque(true);
        for (int m = 0; m < 4; ++m)
        {
            auto &k = knobs[m];
            addAndMakeVisible(k);
            k.setName(M::names[m]);
            k.setTitle(M::names[m]);
            MacroControls::knob(k, .1);
            bindLevel(k, m);
            auto &b = select[m];
            addAndMakeVisible(b);
            b.setButtonText("Edit M" + String(m + 1));
            b.setColour(juce::TextButton::buttonOnColourId, juce::Colour(0xff256b60));
            b.onClick = [this, m] { selectMacro(m); };
        }
        for (int j = 0; j < 8; ++j)
        {
            auto &t = targets[j];
            addAndMakeVisible(t);
            t.setTitle("Target " + String(j + 1));
            t.addItem("Unassigned", 1);
            for (int i = 0; i < M::count; ++i)
                t.addItem(owner.getParamCoordinator().getParameter(M::ids[i])->getName(40), i + 2);
            t.onChange = [this, j] {
                int d = (int)depths[j].getValue();
                edit(j, targets[j].getSelectedId() - 2, d ? d : 25);
            };
            auto &d = depths[j];
            addAndMakeVisible(d);
            d.setTitle("Depth " + String(j + 1));
            MacroControls::depth(d, 100);
            d.setTextValueSuffix("%");
            d.setColour(juce::Slider::trackColourId, mint);
            d.onValueChange = [this, j] {
                auto &slider = depths[j];
                if (slider.getValue() != 0 || !slider.isMouseButtonDown())
                    edit(j, targets[j].getSelectedId() - 2, (int)slider.getValue());
            };
            d.onDragEnd = [this, j] {
                if (depths[j].getValue() == 0)
                    edit(j, -1, 0);
            };
            auto &b = clear[j];
            addAndMakeVisible(b);
            b.setButtonText("Clear");
            b.onClick = [this, j] { edit(j, -1, 0); };
        }
        addAndMakeVisible(starter);
        starter.setButtonText("Add starter routes");
        starter.onClick = [this] {
            constexpr int amount[] = {40, 25, 30, 35};
            for (int m = 0; m < 4; ++m)
            {
                auto &r = macros.routes[m];
                int slot = M::slotFor(m, [&](int j) { return r[j].load(); });
                if (slot >= 0 && !r[slot])
                    macros.assign(m, slot, m, amount[m]);
            }
            hint.clear();
            changed();
        };
        addAndMakeVisible(zero);
        zero.setButtonText("Zero knobs");
        zero.onClick = [this] {
            for (int m = 0; m < 4; ++m)
                setLevel(m, 0);
            refresh();
        };
    }
    void bindLevel(juce::Slider &slider, int m)
    {
        slider.onDragStart = [this, m] {
            dragging[m] = true;
            macros.levels[m]->beginChangeGesture();
        };
        slider.onDragEnd = [this, m] {
            dragging[m] = false;
            macros.levels[m]->endChangeGesture();
        };
        slider.onValueChange = [this, m, &slider] {
            setLevel(m, float(slider.getValue() * .01));
            repaint();
        };
    }
    void resized() override
    {
        compact = getWidth() < 1000;
        for (int m = 0; m < 4; ++m)
        {
            int x = compact ? 12 + 212 * m : 24 + 267 * m;
            knobs[m].setBounds(compact ? juce::Rectangle<int>(x + 90, 3, 108, 58)
                                       : juce::Rectangle<int>(x + 112, 12, 132, 72));
            select[m].setBounds(x + 9, compact ? 29 : 49, compact ? 78 : 90, 26);
        }
        for (int j = 0; j < 8; ++j)
        {
            int y = compact ? 88 + j * 30 : 145 + j * 36;
            targets[j].setBounds(compact ? 38 : 57, y, compact ? 204 : 224, 28);
            depths[j].setBounds(compact ? 250 : 298, y, compact ? 225 : 239, 28);
            clear[j].setBounds(compact ? 790 : 1018, y, 58, 28);
        }
        starter.setBounds(compact ? 12 : 24, compact ? 339 : 446, 190, 32);
        zero.setBounds(compact ? 211 : 236, compact ? 339 : 446, 132, 32);
    }
    void selectMacro(int m)
    {
        active = m;
        hint.clear();
        refresh();
    }
    void refresh()
    {
        auto s = macros.snapshot();
        for (int m = 0; m < 4; ++m)
        {
            if (!dragging[m])
                knobs[m].setValue(s.levels[m] * 100, juce::dontSendNotification);
            select[m].setToggleState(m == active, juce::dontSendNotification);
        }
        for (int j = 0; j < 8; ++j)
        {
            int code = s.routes[active][j];
            if (!targets[j].isPopupActive())
                targets[j].setSelectedId(M::target(code) + 2, juce::dontSendNotification);
            if (!depths[j].isMouseButtonDown())
                depths[j].setValue(M::depth(code), juce::dontSendNotification);
            depths[j].setEnabled(code != 0);
            clear[j].setEnabled(code != 0);
        }
        repaint();
    }
    void paint(juce::Graphics &g) override
    {
        g.fillAll(dark);
        auto text = [&](String s, int x, int y, int w, float size, juce::Colour colour) {
            g.setColour(colour);
            g.setFont(juce::FontOptions(size));
            g.drawFittedText(s, x, y, w, 24, juce::Justification::centredLeft, 1);
        };
        auto s = macros.snapshot();
        auto offsets = s.offsets();
        for (int m = 0; m < 4; ++m)
        {
            int x = compact ? 12 + 212 * m : 24 + 267 * m;
            g.setColour(m == active ? juce::Colour(0xff24413f) : face);
            g.fillRoundedRectangle(x, compact ? 1 : 6, compact ? 204 : 251, compact ? 61 : 82, 7);
            text(M::names[m], x + 10, compact ? 3 : 16, compact ? 82 : 108, compact ? 14 : 17,
                 m == active ? mint : white);
        }
        const int header = compact ? 63 : 105;
        text("M" + String(active + 1) + "   /   DESTINATION", compact ? 12 : 25, header, 220, 14,
             mint);
        text("DEPTH", compact ? 257 : 307, header, 140, 14, muted);
        text("BASE", compact ? 492 : 566, header, 122, 14, muted);
        if (!compact)
            text("RANGE", 700, header, 110, 14, muted);
        text("NOW", compact ? 639 : 881, header, 110, 14, amber);
        for (int j = 0; j < 8; ++j)
        {
            int y = targets[j].getY() + 2;
            text(String(j + 1), compact ? 14 : 28, y, 25, 15, muted);
            int t = M::target(s.routes[active][j]);
            if (t < 0)
                continue;
            auto *p = owner.getParamCoordinator().getParameter(M::ids[t]);
            float base = p->getValue(), now = M::adjusted(base, offsets[t]);
            text(p->getText(base, 28), compact ? 492 : 566, y, 125, 15, white);
            text(p->getText(now, 28), compact ? 639 : 881, y, 130, 15, amber);
            if (compact)
                continue;
            float low = base, high = base;
            for (auto &r : s.routes)
                for (int code : r)
                    if (M::target(code) == t)
                    {
                        float d = M::depth(code) * .01f;
                        low = std::max(0.f, low + std::min(d, 0.f));
                        high = std::min(1.f, high + std::max(d, 0.f));
                    }
            auto segment = [&](float a, float b, juce::Colour colour, float width) {
                g.setColour(colour);
                g.drawLine(700 + 155 * a, y + 12, 700 + 155 * b, y + 12, width);
            };
            segment(0, 1, face, 5);
            MacroControls::range(low, base, high, now, mint, segment);
            g.setColour(white);
            g.fillEllipse(697 + 155 * base, y + 9.f, 6.f, 6.f);
            g.setColour(amber);
            g.fillEllipse(696 + 155 * now, y + 8.f, 8.f, 8.f);
        }
        text(hint.isEmpty() ? "NOW sums all four knobs before per-voice modulation." : hint,
             compact ? 360 : 408, compact ? 343 : 450, compact ? 486 : 660, 15,
             hint.isEmpty() ? muted : amber);
    }
};
#endif
