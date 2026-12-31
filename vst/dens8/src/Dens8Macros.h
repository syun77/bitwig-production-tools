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

#ifndef OBXF_SRC_DENS8MACROS_H
#define OBXF_SRC_DENS8MACROS_H

#include <juce_audio_processors/juce_audio_processors.h>
#include "../../common/MacroRoutes.h"

struct Dens8Macros : MacroRoutes<13, 100>, private juce::Timer
{
    static constexpr const char *names[] = {"Brightness", "Detune", "Attack", "Tail"};
    static constexpr const char *ids[] = {"FilterCutoff",     "Osc2Detune",      "AmpEnvAttack",
                                          "AmpEnvRelease",    "FilterResonance", "FilterEnvAmount",
                                          "FilterEnvAttack",  "FilterEnvDecay",  "FilterEnvSustain",
                                          "FilterEnvRelease", "AmpEnvDecay",     "AmpEnvSustain",
                                          "Dens8Edge"};
    static constexpr int count = std::size(ids);
    static constexpr int edgeIndex = count - 1;
    juce::AudioParameterFloat *edge{};
    struct State
    {
        float edge{};
        std::array<float, knobs> levels{};
        std::array<std::array<int, slots>, knobs> routes{};
        auto offsets() const
        {
            auto delta = sum(levels.data(), [this](int m, int j) { return routes[m][j]; });
            for (auto &x : delta)
                x *= .01f;
            return delta;
        }
        static State read(const juce::XmlElement &program)
        {
            State s;
            auto *xml = program.getChildByName("Dens8Macros");
            const int version = xml ? xml->getIntAttribute("version") : 0;
            if (version != 1 && version != 2)
                return s;
            if (version == 2)
            {
                float amount = static_cast<float>(xml->getDoubleAttribute("edge"));
                s.edge = std::isfinite(amount) ? juce::jlimit(0.f, 1.f, amount) : 0.f;
            }
            for (int m = 0; m < knobs; ++m)
            {
                auto key = "m" + juce::String(m + 1);
                float level = static_cast<float>(xml->getDoubleAttribute(key));
                s.levels[m] = std::isfinite(level) ? juce::jlimit(0.f, 1.f, level) : 0;
                for (int j = 0; j < slots; ++j)
                {
                    int code = xml->getIntAttribute(key + "r" + juce::String(j + 1));
                    if (target(code) >= 0 && (version == 2 || target(code) < edgeIndex) &&
                        std::none_of(s.routes[m].begin(), s.routes[m].begin() + j,
                                     [code](int c) { return target(c) == target(code); }))
                        s.routes[m][j] = code;
                }
            }
            return s;
        }
        void write(juce::XmlElement &program) const
        {
            auto *xml = program.createNewChildElement("Dens8Macros");
            xml->setAttribute("version", 2);
            xml->setAttribute("edge", edge);
            for (int m = 0; m < knobs; ++m)
            {
                auto key = "m" + juce::String(m + 1);
                xml->setAttribute(key, levels[m]);
                for (int j = 0; j < slots; ++j)
                    if (routes[m][j])
                        xml->setAttribute(key + "r" + juce::String(j + 1), routes[m][j]);
            }
        }
    };

    std::array<juce::AudioParameterFloat *, knobs> levels{};
    std::array<std::array<std::atomic<int>, slots>, knobs> routes{};
    std::array<juce::SmoothedValue<float>, edgeIndex> ramps;
    bool smoothing{false};

    static int index(const juce::String &id)
    {
        for (int t = 0; t < count; ++t)
            if (id == ids[t])
                return t;
        return -1;
    }
    // Output-only mirrors. Host writes must never mutate the routing matrix.
    struct Output final : juce::AudioParameterInt
    {
        const std::atomic<int> &source;
        const int limit;
        int last{0};
        Output(juce::String id, juce::String label, const std::atomic<int> &src, int maximum)
            : AudioParameterInt(juce::ParameterID{id, 3}, label, 0, maximum, 0,
                                juce::AudioParameterIntAttributes{}.withAutomatable(false)),
              source(src), limit(maximum)
        {
        }
        float getValue() const override { return float(source.load()) / limit; }
        void setValue(float) override {}
        void publish()
        {
            int current = source.load();
            if (current != last)
            {
                last = current;
                sendValueChangedMessageToListeners(float(current) / limit);
            }
        }
    };
    juce::AudioParameterChoice *view{};
    std::atomic<int> editorState{0}; // closed, expert, lab, macros, preview, editing
    std::array<Output *, 1 + knobs * slots> outputs{};
    ~Dens8Macros() override { stopTimer(); }
    void timerCallback() override
    {
        for (auto *output : outputs)
            output->publish();
    }
    void selectView(int index)
    {
        if (view && view->getIndex() != index)
            *view = index;
    }
    void attach(juce::AudioProcessor &host)
    {
        for (int m = 0; m < knobs; ++m)
        {
            auto number = juce::String(m + 1);
            levels[m] = new juce::AudioParameterFloat(juce::ParameterID{"Dens8Macro" + number, 2},
                                                      "DENS8 M" + number + " " + names[m],
                                                      juce::NormalisableRange<float>(0, 1), 0);
            host.addParameter(levels[m]);
        }
        view =
            new juce::AudioParameterChoice(juce::ParameterID{"Dens8View", 3}, "DENS8 View",
                                           juce::StringArray{"Expert", "Analog Lab", "Macros"}, 0);
        host.addParameter(view);
        outputs[0] = new Output("Dens8EditorState", "DENS8 Editor State", editorState, 5);
        host.addParameter(outputs[0]);
        for (int m = 0; m < knobs; ++m)
            for (int j = 0; j < slots; ++j)
            {
                auto number = juce::String(m + 1), row = juce::String(j + 1);
                auto &output = outputs[1 + m * slots + j];
                output = new Output("Dens8M" + number + "Route" + row,
                                    "DENS8 M" + number + " Route " + row, routes[m][j], maxRoute);
                host.addParameter(output);
            }
        edge = new juce::AudioParameterFloat(
            juce::ParameterID{"Dens8Edge", 4}, "DENS8 Edge", juce::NormalisableRange<float>(0, 1),
            0,
            juce::AudioParameterFloatAttributes()
                .withStringFromValueFunction(
                    [](float value, int) { return juce::String(value * 100.f, 1) + "%"; })
                .withValueFromStringFunction(
                    [](const juce::String &s) { return s.getFloatValue() * .01f; }));
        host.addParameter(edge);
        startTimerHz(15);
    }
    State snapshot() const
    {
        State s;
        s.edge = edge->get();
        for (int m = 0; m < knobs; ++m)
        {
            s.levels[m] = levels[m]->get();
            for (int j = 0; j < slots; ++j)
                s.routes[m][j] = routes[m][j].load();
        }
        return s;
    }
    bool assign(int m, int slot, int t, int depthValue)
    {
        if (m < 0 || m >= knobs || slot < 0 || slot >= slots)
            return false;
        int code = encode(t, depthValue);
        if (code)
        {
            int existing = slotFor(t, [&](int j) { return routes[m][j].load(); });
            if (existing >= 0 && existing != slot && target(routes[m][existing]) == t)
                return false;
        }
        routes[m][slot].store(code);
        return true;
    }
    void restore(const State &s)
    {
        if (edge->get() != s.edge)
            edge->setValueNotifyingHost(s.edge);
        for (int m = 0; m < knobs; ++m)
        {
            for (int j = 0; j < slots; ++j)
                routes[m][j].store(s.routes[m][j]);
            if (levels[m]->get() != s.levels[m])
                levels[m]->setValueNotifyingHost(s.levels[m]);
        }
    }
    static float adjusted(float base, float offset)
    {
        return juce::jlimit(0.f, 1.f, base + offset);
    }
    float prepare(double rate)
    {
        auto state = snapshot();
        auto offsets = state.offsets();
        for (int i = 0; i < edgeIndex; ++i)
        {
            ramps[i].reset(rate, .020);
            ramps[i].setCurrentAndTargetValue(offsets[i]);
        }
        smoothing = false;
        return adjusted(state.edge, offsets[edgeIndex]);
    }
    float beginBlock()
    {
        auto state = snapshot();
        auto offsets = state.offsets();
        smoothing = false;
        for (int i = 0; i < edgeIndex; ++i)
        {
            ramps[i].setTargetValue(offsets[i]);
            smoothing |= ramps[i].isSmoothing();
        }
        return adjusted(state.edge, offsets[edgeIndex]);
    }
    template <class Apply> void advance(int samples, Apply apply)
    {
        if (!smoothing)
            return;
        smoothing = false;
        for (int i = 0; i < edgeIndex; ++i)
        {
            auto &r = ramps[i];
            if (!r.isSmoothing())
                continue;
            apply(i, r.skip(samples));
            smoothing |= r.isSmoothing();
        }
    }
};
#endif
