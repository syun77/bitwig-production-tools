#pragma once
#include "Presets.h"
namespace prism {
struct Panel : juce::Component, private juce::Timer {
    Bridge &bridge;
    Visual visual;
    juce::TextButton easy{"EASY"}, expert{"EXPERT"}, legacy{"SURGE"}, back{"PRISM XT"};
    juce::ComboBox pages, presets;
    juce::TextButton varyButton{"VARY"}, compare{"A / B"};
    std::vector<float> previous;
    uint32_t seed = 0;
    void change(Bridge::Entry &e, float value) {
        if (e.param->get() == value)
            return;
        e.param->beginChangeGesture();
        e.param->setValueNotifyingHost(e.param->convertTo0to1(value));
        e.param->endChangeGesture();
    }
    void remember() {
        previous.clear();
        for (auto &e : bridge.entries)
            previous.push_back(e.param->get());
        compare.setEnabled(true);
    }
    void loadPreset(int id) {
        remember();
        auto patch = factory(id);
        size_t i = 0;
        patch.visit([&](const char *, const char *, float &v, float, float, float) {
            change(bridge.entries[i++], v);
        });
        seed = 0;
        timerCallback();
    }
    struct Dial : juce::Slider {
        Bridge::Entry &e;
        juce::String title;
        Dial(Bridge::Entry &item) : e(item), title(e.label) {
            auto range = e.param->getNormalisableRange();
            setRange(range.start, range.end, range.interval);
            setName(e.page + " " + e.label);
            juce::StringArray labels;
            if (e.label == "Pluck") {
                textFromValueFunction = [](double v) {
                    return v <= 0 ? juce::String("OFF") : juce::String(int(v)) + " / " +
                        juce::String(juce::roundToInt(1000 * PluckVoice::seconds(float(v) * .01f))) + "ms";
                };
                valueFromTextFunction = [](const juce::String &s) { return s.getDoubleValue(); };
            }
            if (e.label == "Division")
                labels = {"1/4", "1/8", "1/16", "1/4 T", "1/8 T", "1/16 T"};
            if (e.label == "Shape")
                labels = {"Pump", "Sine", "Gate", "Draw"};
            if (e.label == "Curve")
                labels = {"Linear", "Center", "Outer", "Random"};
            if (range.interval == 1 && range.start == 0 && range.end == 1)
                labels = {"Off", "On"};
            if (!labels.isEmpty()) {
                textFromValueFunction = [labels](double v) { return labels[int(v)]; };
                valueFromTextFunction = [labels](const juce::String &s) {
                    return double(std::max(0, labels.indexOf(s, true)));
                };
            }
            if (e.label.endsWith("Hz") || e.label.endsWith(" s"))
                setSkewFactor(.35);
            setSliderStyle(RotaryHorizontalVerticalDrag);
            setTextBoxStyle(TextBoxBelow, false, 72, 19);
            setNumDecimalPlacesToDisplay(range.interval == 1 ? 0 : 3);
            setColour(rotarySliderFillColourId, juce::Colour(0xff70e7ed));
            setColour(rotarySliderOutlineColourId, juce::Colour(0xff34405b));
            setColour(thumbColourId, juce::Colour(0xffeca6ff));
            setColour(textBoxTextColourId, juce::Colours::white);
            setColour(textBoxOutlineColourId, juce::Colours::transparentBlack);
            setDoubleClickReturnValue(
                true, e.param->convertFrom0to1(
                          static_cast<juce::AudioProcessorParameter *>(e.param)->getDefaultValue()));
            onDragStart = [this] { e.param->beginChangeGesture(); };
            onDragEnd = [this] { e.param->endChangeGesture(); };
            onValueChange = [this] {
                bool single = !isMouseButtonDown();
                if (single)
                    e.param->beginChangeGesture();
                e.param->setValueNotifyingHost(e.param->convertTo0to1((float)getValue()));
                if (single)
                    e.param->endChangeGesture();
            };
            refresh();
        }
        void refresh() {
            if (!isMouseButtonDown())
                setValue(e.param->get(), juce::dontSendNotification);
        }
    };
    std::vector<std::unique_ptr<Dial>> dials;
    bool simple = true;
    Panel(Bridge &b, juce::Component &parent) : bridge(b) {
        for (auto t : {&easy, &expert, &legacy})
            addAndMakeVisible(t);
        parent.addChildComponent(back);
        for (auto page :
             {"Saw", "Air", "Main", "Body", "Core", "Sub", "Noise", "Smart", "FX", "Motion"})
            pages.addItem(page, pages.getNumItems() + 1);
        pages.setSelectedId(1, juce::dontSendNotification);
        addAndMakeVisible(pages);
        easy.onClick = [this] {
            simple = true;
            layout();
        };
        expert.onClick = [this] {
            simple = false;
            layout();
        };
        pages.onChange = [this] {
            simple = false;
            layout();
        };
        legacy.onClick = [this] { switchMode(0); };
        back.onClick = [this] { switchMode(1); };
        for (auto &e : b.entries) {
            dials.emplace_back(std::make_unique<Dial>(e));
            addChildComponent(*dials.back());
        }
        for (auto name :
             {"Init", "Kawaii Future Bass", "Melodic Dubstep", "Trance", "Progressive House"})
            presets.addItem(name, presets.getNumItems() + 1);
        presets.setTextWhenNothingSelected("Load sound...");
        presets.onChange = [this] {
            int id = presets.getSelectedId();
            if (id > 0)
                loadPreset(id - 1);
            presets.setSelectedId(0, juce::dontSendNotification);
        };
        varyButton.onClick = [this] {
            remember();
            uint32_t state = ++seed;
            for (auto &e : bridge.entries)
                if (e.page == "Easy" && e.label != "Output")
                    change(e, vary(e.param->get(), state));
            timerCallback();
        };
        compare.setEnabled(false);
        compare.onClick = [this] {
            if (previous.empty())
                return;
            size_t i = 0;
            for (auto &e : bridge.entries) {
                float v = e.param->get();
                change(e, previous[i]);
                previous[i++] = v;
            }
            timerCallback();
        };
        addAndMakeVisible(presets);
        addAndMakeVisible(varyButton);
        addAndMakeVisible(compare);
        startTimerHz(24);
    }
    void switchMode(float v) {
        bridge.mode->beginChangeGesture();
        bridge.mode->setValueNotifyingHost(v);
        bridge.mode->endChangeGesture();
        timerCallback();
    }
    void timerCallback() override {
        bool enabled = bridge.mode->get() > .5f;
        setVisible(enabled);
        back.setVisible(!enabled);
        if (enabled) {
            visual.read(bridge.meter);
            for (auto &d : dials)
                if (d->isVisible())
                    d->refresh();
            repaint();
        }
    }
    void resized() override {
        back.setBounds(getWidth() - 102, getHeight() - 26, 100, 24);
        presets.setBounds(164, 16, std::max(100, getWidth() - 584), 28);
        varyButton.setBounds(getWidth() - 158, 49, 70, 24);
        compare.setBounds(getWidth() - 84, 49, 64, 24);
        int x = getWidth() - 410;
        for (auto t : {&easy, &expert, &legacy}) {
            t->setBounds(x, 16, 78, 28);
            x += 82;
        }
        pages.setBounds(x, 16, 148, 28);
        layout();
    }
    void layout() {
        pages.setVisible(!simple);
        int index = 0, w = (getWidth() - 36) / 6, h = (getHeight() - 222) / 3;
        for (auto &d : dials) {
            auto &e = d->e;
            bool level = simple && e.label == "Level";
            bool show = simple ? (e.page == "Easy" || level) : e.page == pages.getText();
            if ((e.page == "Noise" && e.label == "Octave") ||
                ((e.page == "Core" || e.page == "Sub" || e.page == "Noise") && e.label == "Detune") ||
                ((e.page == "Core" || e.page == "Sub") && e.label == "Width"))
                show = false;
            d->setVisible(show);
            if (!show)
                continue;
            d->title = level ? e.page + " level" : e.label;
            d->setBounds(18 + index % 6 * w, 106 + index / 6 * h, w, h - 26);
            ++index;
        }
        easy.setToggleState(simple, juce::dontSendNotification);
        expert.setToggleState(!simple, juce::dontSendNotification);
        repaint();
    }
    bool drawing() const { return !simple && pages.getText() == "Motion"; }
    void mouseDown(const juce::MouseEvent &event) override { mouseDrag(event); }
    void mouseDrag(const juce::MouseEvent &event) override {
        if (!drawing() || event.y < getHeight() - 99 || event.y > getHeight() - 13)
            return;
        int i = std::clamp((event.x - 18) * 8 / (getWidth() - 36), 0, 7);
        for (auto &e : bridge.entries)
            if (e.page == "Motion") {
                if (e.label == "Shape")
                    change(e, 3);
                if (e.label == "Point " + juce::String(i + 1))
                    change(e, unit((getHeight() - 13 - event.y) / 86.f));
            }
    }
    void paint(juce::Graphics &g) override {
        g.fillAll(juce::Colour(0xff101426));
        auto value = [this](juce::String key) {
            for (auto &e : bridge.entries)
                if (e.page == "Saw" && e.label == key)
                    return e.param->get();
            return 0.f;
        };
        if (drawing()) {
            float w = (getWidth() - 36) / 8.f;
            g.setColour(juce::Colour(0xff243854));
            g.fillRect(18, getHeight() - 99, getWidth() - 36, 86);
            g.setColour(juce::Colour(0xff82eff1));
            int i = 0;
            for (auto &e : bridge.entries)
                if (e.page == "Motion" && e.label.startsWith("Point")) {
                    float h = e.param->get() * 85;
                    g.fillRect(18.f + w * i++, getHeight() - 13.f - h, w - 2, h);
                }
        } else
            visual.paint(g, getWidth(), getHeight() - 99, int(value("Voices")), value("Cents"),
                         value("Spread"));
        g.setColour(juce::Colour(0xff82eff1));
        g.setFont(25.f);
        g.drawText("PRISM XT", 24, 10, 180, 38, juce::Justification::centredLeft);
        g.setColour(juce::Colour(0xffcbd2ea));
        g.setFont(14.f);
        auto hint = simple ? "MACROS   /   LAYER MIX" : pages.getText().toUpperCase();
        if (!simple && pages.getText() == "Saw")
            hint += "    Voices, Curve, Phase and Random apply to new notes";
        if (!simple && pages.getText() == "Motion")
            hint += "    Draw below   /   Set Easy Motion above zero";
        g.drawText(hint, 24, 48, getWidth() - 192, 24, juce::Justification::centredLeft);
        for (auto &d : dials)
            if (d->isVisible()) {
                auto bounds = d->getBounds();
                g.setColour(juce::Colour(0xff1b2139));
                g.fillRoundedRectangle(bounds.expanded(-4, 10).translated(0, -6).toFloat(), 10);
                g.setColour(juce::Colours::white);
                g.drawText(d->title, bounds.getX(), bounds.getY() - 16, bounds.getWidth(), 20,
                           juce::Justification::centred);
            }
    }
};
} // namespace prism
