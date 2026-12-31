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

#ifndef OBXF_SRC_ANALOG_LAB_H
#define OBXF_SRC_ANALOG_LAB_H

#include "LabRender.h"
#include "Dens8LabLayout.h"
#include "../../common/MacroHandle.h"
#include "Dens8MacroPanel.h"
#include "../../common/LabAnalysis.h"
#include "../../common/PresetLibrary.h"

class AnalogLab final : public juce::Component, private juce::ListBoxModel, private juce::Timer
{
    using String = juce::String;
    using Node = Utils::PatchTreeNode::ptr_t;
    const juce::Colour ink{0xff111719}, panel{0xff1d272a}, white{0xfff1eee4}, muted{0xffa2b4b4},
        amber{0xffffbb68}, mint{0xff6aded0};
    ObxfAudioProcessor &owner;
    juce::LookAndFeel_V4 theme;
    juce::TextEditor search;
    juce::ComboBox filter;
    juce::ListBox list;
    juce::TextButton expert, cancel, apply, playA, playB, showMacros;
    Dens8MacroPanel macroPanel;
    std::array<juce::TextButton, 5> stars;
    struct Entry
    {
        Node node;
        String id, bank;
    };
    std::vector<Entry> library;
    std::vector<int> rows;
    int selected{-1};
    juce::MemoryBlock candidate;
    std::unique_ptr<Program> patch;
    juce::File folder;
    PresetLibrary::Ratings ratings;
    juce::StringArray recent;
    LabAnalysis analysis;
    double measuredRate{};
    String status;
    juce::TextButton comparison;
    bool compareEdge{false};

    using M = Dens8Macros;
    std::array<MacroHandle, M::knobs> handles;
    juce::Slider depth;
    juce::TextButton confirm, discard;
    Dens8LabLayout::Fields fields = Dens8LabLayout::fullFields();
    bool compact{}, browsing{}, analysing{};
    int inspected{M::index("FilterCutoff")}, zoomPercent{100};
    juce::TextButton browse, previous, next, analyse, full;
    struct PresetTitle final : juce::Label
    {
        void paint(juce::Graphics &g) override
        {
            g.fillAll(findColour(backgroundColourId));
            g.setColour(findColour(textColourId));
            g.setFont(getFont());
            g.drawText(getText(), getLocalBounds().reduced(8, 0), juce::Justification::centredLeft,
                       true);
        }
    } patchTitle;
    juce::ComboBox zoom;
    std::array<juce::Slider, M::knobs> levels;
    std::vector<std::pair<juce::Component *, juce::Rectangle<int>>> fullBounds;
    int editing{-1}, hover{-1}, pending{-1}, knob{-1}, slot{-1}, original{};
    float startValue{};
    String notice;
    std::array<float, M::count> renderedBase{};
    M::State renderedMacros;

    auto &macros() const { return owner.getParamCoordinator().macros; }
    auto *parameter(int t) const { return owner.getParamCoordinator().getParameter(M::ids[t]); }
    void invalidateAudio()
    {
        if (measuredRate == 0)
            return;
        owner.labPreview.stop();
        measuredRate = 0;
        status.clear();
    }
    void finishEdit()
    {
        if (editing >= 0)
            parameter(std::exchange(editing, -1))->endChangeGesture();
    }
    void clearDrop()
    {
        hover = pending = -1;
        notice.clear();

        depth.setVisible(false);
        confirm.setVisible(false);
        discard.setVisible(false);
        arrange();
    }
    void dragMacro(int m, const juce::MouseEvent &event, bool released)
    {
        hover = -1;
        notice.clear();
        repaint();
        if (pending >= 0 || selected >= 0 || macroPanel.isVisible() || (compact && browsing))
            return;
        hover = MacroHandle::destination(event, *this, [this](auto visit) {
            for (auto &field : fields)
                visit(field.target, field.bounds);
        });
        if (hover < 0)
            return;
        inspected = hover;
        knob = m;
        slot = M::slotFor(hover, [&](int row) { return macros().routes[m][row].load(); });
        notice = "M" + String(m + 1) + "   /   ";
        if (slot < 0)
        {
            notice += "All 8 slots used. Clear a route in MACROS.";
            hover = -1;
            return;
        }
        original = macros().routes[m][slot].load();
        notice += parameter(hover)->getName(32);
        if (!released)
            return;
        pending = std::exchange(hover, -1);
        depth.setValue(original ? M::depth(original) : (event.mods.isShiftDown() ? -25 : 25),
                       juce::dontSendNotification);
        confirm.setButtonText(original ? "Update" : "Assign");
        confirm.setEnabled(true);
        depth.setVisible(true);
        confirm.setVisible(true);
        discard.setVisible(true);
        arrange();
    }
    void commitDrop()
    {
        if (pending < 0 || selected >= 0 || depth.getValue() == 0)
            return;
        bool ok = macros().routes[knob][slot].load() == original &&
                  macros().assign(knob, slot, pending, (int)depth.getValue());
        clearDrop();
        if (!ok)
        {
            notice = "Routes changed. Drag again.";
            return;
        }
        invalidateAudio();
        owner.updateHostDisplay(
            juce::AudioProcessor::ChangeDetails().withNonParameterStateChanged(true));
    }

    int getNumRows() override { return static_cast<int>(rows.size()); }
    int rating(const String &id) const
    {
        auto it = ratings.find(id);
        return it == ratings.end() ? 0 : it->second;
    }

    void paintListBoxItem(int row, juce::Graphics &g, int w, int h, bool active) override
    {
        if (row < 0 || row >= getNumRows())
            return;
        const auto &entry = library[rows[row]];
        if (active)
            g.fillAll(juce::Colour(0xff294744));
        g.setColour(active ? mint : white);
        g.setFont(juce::FontOptions(15.f));
        g.drawFittedText(entry.node->displayName, 10, 1, w - 62, 22,
                         juce::Justification::centredLeft, 1);
        g.setColour(muted);
        g.setFont(juce::FontOptions(12.f));
        g.drawFittedText(entry.bank, 10, 22, w - 18, h - 24, juce::Justification::centredLeft, 1);
        if (int n = rating(entry.id))
        {
            g.setColour(amber);
            g.drawText(String::charToString(0x2605) + " " + String(n), w - 48, 2, 40, 21,
                       juce::Justification::centredRight);
        }
    }

    void resetCandidate()
    {
        finishEdit();
        clearDrop();
        owner.labPreview.stop();
        selected = -1;
        patch.reset();
        candidate.reset();
        measuredRate = 0;
        status.clear();
    }

    void refresh()
    {
        list.deselectAllRows();
        resetCandidate();
        rows.clear();
        const auto query = search.getText().trim();
        int mode = filter.getSelectedId();
        for (int i = 0; i < (int)library.size(); ++i)
        {
            const auto &entry = library[i];
            if (mode == 2 && !recent.contains(entry.id))
                continue;
            if (PresetLibrary::matches(query, entry.node->displayName, entry.bank, rating(entry.id),
                                       std::max(0, mode - 2)))
                rows.push_back(i);
        }
        if (mode == 2)
            std::stable_sort(rows.begin(), rows.end(), [this](int a, int b) {
                return recent.indexOf(library[a].id) < recent.indexOf(library[b].id);
            });
        list.updateContent();
        timerCallback();
    }

    void selectedRowsChanged(int row) override
    {
        resetCandidate();
        if (row >= 0 && row < getNumRows())
        {
            selected = rows[row];
            auto temp = std::make_unique<Program>();
            if (library[selected].node->file.loadFileAsData(candidate) &&
                owner.getStateManager().loadFromMemoryBlockOntoProgram(candidate, *temp))
                patch = std::move(temp);
            else
                status = "Cannot read this preset";
        }
        timerCallback();
    }

    void audition(bool a)
    {
        auto &preview = owner.labPreview;
        const double rate = preview.sampleRate();
        auto *source = patch ? &candidate : nullptr;
        juce::AudioBuffer<float> other;
        if ((selected >= 0 && !patch) ||
            !LabRender::render(owner, source, a && !compareEdge, rate, preview.staging(),
                               a && compareEdge) ||
            (compareEdge && !LabRender::render(owner, source, false, rate, other, !a)))
        {
            status = "Stop transport and enable audio to preview";
            repaint();
            return;
        }
        auto &audio = preview.staging();
        if (compareEdge)
            LabRender::matchLevels(audio, other);
        int start = 0;
        float peak = 0;
        for (int pos = 0; pos + 2048 <= audio.getNumSamples(); pos += 1024)
        {
            float magnitude = audio.getMagnitude(0, pos, 2048);
            if (magnitude > peak)
            {
                start = pos;
                peak = magnitude;
            }
        }
        analysis.analyse(audio.getReadPointer(0, start));
        measuredRate = rate;
        status = compareEdge ? (a ? "A  /  EDGE off" : "B  /  Current EDGE")
                             : (a ? "A  /  ENV off" : "B  /  Current ENV");
        renderedMacros = macros().snapshot();
        for (int t = 0; t < M::count; ++t)
            renderedBase[t] = parameter(t)->getValue();
        preview.publish();
        repaint();
    }

    void commit()
    {
        if (!patch || selected < 0 || owner.labPreview.sampleRate() <= 0)
            return;
        auto &entry = library[selected];
        juce::MemoryBlock check;
        if (!entry.node->file.loadFileAsData(check) || check != candidate)
        {
            status = "File changed. Select the preset again.";
            return;
        }
        owner.labPreview.stop();
        if (!owner.getUtils().loadPatch(entry.node))
        {
            status = "Cannot load this preset";
            return;
        }
        if (!PresetLibrary::remember(folder.getChildFile("Recent.txt"), recent, entry.id))
            juce::AlertWindow::showMessageBoxAsync(juce::MessageBoxIconType::WarningIcon, "DENS8",
                                                   "Could not save recent presets.");
        close();
    }

    void timerCallback() override
    {
        for (auto &handle : handles)
            handle.setEnabled(selected < 0);
        if (selected < 0 && measuredRate > 0)
        {
            auto current = macros().snapshot();
            if (current.routes != renderedMacros.routes || current.levels != renderedMacros.levels)
                invalidateAudio();
            for (int t = 0; t < M::count; ++t)
                if (renderedBase[t] != parameter(t)->getValue())
                    invalidateAudio();
        }
        updateTitle();
        for (int m = 0; m < M::knobs; ++m)
            if (!levels[m].isMouseButtonDown())
                levels[m].setValue(macros().levels[m]->get() * 100., juce::dontSendNotification);
        previous.setEnabled(!rows.empty() && pending < 0);
        next.setEnabled(previous.isEnabled());
        bool ready = owner.labPreview.sampleRate() > 0;
        playA.setEnabled(ready && (selected < 0 || patch));
        playB.setEnabled(playA.isEnabled());
        apply.setEnabled(ready && patch != nullptr);
        cancel.setEnabled(compact || selected >= 0);
        showMacros.setEnabled(selected < 0 && pending < 0);
        if (macroPanel.isVisible())
            macroPanel.refresh();
        for (int i = 0; i < 5; ++i)
        {
            stars[i].setEnabled(selected >= 0);
            stars[i].setColour(juce::TextButton::textColourOffId,
                               selected >= 0 && rating(library[selected].id) > i ? amber : muted);
        }
        repaint();
    }

    float value(const String &id) const
    {
        if (patch)
            return id == "Dens8Edge" ? patch->macroState.edge : patch->getValueById(id);
        auto *param = owner.getParamCoordinator().getParameter(id);
        return param ? param->getValue() : 0.f;
    }
    String display(const String &id) const
    {
        auto *param = owner.getParamCoordinator().getParameter(id);
        return param ? param->getText(value(id), 32).replace("-0.00 ", "0.00 ") : "-";
    }

    void updateTitle()
    {
        const auto name = selected >= 0 ? library[selected].node->displayName
                                        : owner.getActiveProgram().getName();
        if (patchTitle.getText() == name)
            return;
        patchTitle.setText(name, juce::dontSendNotification);
        patchTitle.setTooltip(name);
    }

    void stepPreset(int delta)
    {
        const int count = getNumRows();
        if (!count)
            return;
        browsing = true;
        arrange();
        int row = list.getSelectedRow();
        if (row < 0)
        {
            auto current = owner.getActiveProgram().getName();
            for (int i = 0; i < count; ++i)
                if (library[rows[i]].node->displayName == current)
                {
                    row = i;
                    break;
                }
        }
        if (row < 0 && delta < 0)
            row = 0;
        row = (row + delta + count) % count;
        list.selectRow(row);
        list.scrollToEnsureRowIsOnscreen(row);
    }

    void dismissBrowser()
    {
        list.deselectAllRows();
        browsing = false;
        arrange();
    }

    void arrange()
    {
        if (fullBounds.empty())
            return;
        const bool routing = macroPanel.isVisible();
        const bool drawer = compact && browsing && !routing;
        const bool editingPage = compact && !drawer && !routing;
        const bool presets = !routing && (!compact || drawer);
        const bool assigning = pending >= 0;
        showMacros.setEnabled(selected < 0 && !assigning);
        cancel.setEnabled(compact || selected >= 0);
        fields = !compact      ? Dens8LabLayout::fullFields()
                 : editingPage ? Dens8LabLayout::smallFields(analysing)
                               : Dens8LabLayout::Fields{};
        for (auto *c : std::array<juce::Component *, 5>{&list, &search, &filter, &cancel, &apply})
            c->setVisible(presets);
        for (auto &star : stars)
            star.setVisible(presets);
        for (auto *b : {&previous, &next, &browse})
        {
            b->setVisible(compact && !routing);
            b->setEnabled(!assigning);
        }
        browse.setButtonText(drawer ? "Close" : "Browse");
        if (list.getRowHeight() != (compact ? 41 : 43))
            list.setRowHeight(compact ? 41 : 43);
        analyse.setVisible(editingPage);
        analyse.setEnabled(!assigning);
        analyse.setButtonText(analysing ? "Envelopes" : "Analysis");
        full.setVisible(compact && !routing);
        patchTitle.setVisible(compact);
        showMacros.setVisible(!drawer);
        showMacros.setButtonText(routing ? "BACK TO LAB" : compact ? "Routing" : "MACROS");
        for (auto *b : {&playA, &playB, &comparison})
            b->setVisible(!compact || !routing);
        for (int m = 0; m < M::knobs; ++m)
        {
            handles[m].setVisible(!routing && !assigning && !drawer);
            levels[m].setVisible(editingPage && !assigning);
            handles[m].setButtonText("  M" + String(m + 1) +
                                     (compact ? "   " + String(M::names[m]) : String()));
        }
        if (!compact)
        {
            for (const auto &[control, bounds] : fullBounds)
                control->setBounds(bounds);
        }
        else
        {
            zoom.setBounds(662, 8, 102, 32);
            expert.setBounds(772, 8, 80, 32);
            previous.setBounds(187, 8, 33, 32);
            next.setBounds(529, 8, 33, 32);
            patchTitle.setBounds(routing ? 187 : 225, 8, routing ? 327 : 300, 32);
            browse.setBounds(570, 8, 84, 32);
            macroPanel.setBounds(0, 48, 864, 384);
            showMacros.setBounds(routing ? 522 : 609, routing ? 8 : 385, routing ? 132 : 113, 35);
            full.setBounds(730, 385, 122, 35);
            analyse.setBounds(486, 385, 115, 35);
            playA.setBounds(12, 385, 137, 35);
            playB.setBounds(157, 385, 121, 35);
            comparison.setBounds(286, 385, 135, 35);
            search.setBounds(12, 50, 295, 32);
            filter.setBounds(12, 88, 295, 30);
            list.setBounds(12, 124, 295, 208);
            for (int i = 0; i < 5; ++i)
                stars[i].setBounds(12 + i * 60, 338, 55, 31);
            cancel.setBounds(478, 385, 106, 35);
            apply.setBounds(592, 385, 130, 35);
            for (int m = 0; m < M::knobs; ++m)
            {
                handles[m].setBounds(12 + 212 * m, 305, 204, 30);
                levels[m].setBounds(12 + 212 * m, 337, 204, 31);
            }
            depth.setBounds(249, 315, 346, 40);
            confirm.setBounds(603, 316, 108, 37);
            discard.setBounds(719, 316, 133, 37);
        }
        updateTitle();
        repaint();
    }

    void paintCompact(juce::Graphics &g)
    {
        auto text = [&](String s, int x, int y, int w, float size, juce::Colour colour,
                        juce::Justification align = juce::Justification::centredLeft) {
            g.setColour(colour);
            g.setFont(juce::FontOptions(size));
            g.drawFittedText(s, x, y, w, 22, align, 1);
        };
        auto card = [&](juce::Rectangle<int> r) {
            g.setColour(panel);
            g.fillRoundedRectangle(r.toFloat(), 6.f);
        };
        text("DENS8", 12, 13, 75, 22, amber);
        text(macroPanel.isVisible() ? "ROUTING"
             : selected >= 0        ? "PREVIEW"
                                    : "ANALOG LAB",
             91, 13, 94, 13, mint);
        g.setColour(panel);
        g.fillRect(12, 375, 840, 2);
        if (macroPanel.isVisible())
            return;
        if (browsing)
        {
            card({320, 50, 532, 319});
            text(selected >= 0 ? "PREVIEW" : "BROWSE PRESETS", 338, 68, 475, 14, mint);
            text(selected >= 0 ? library[selected].node->displayName : "Select a sound to audition",
                 338, 100, 490, 21, white);
            if (selected >= 0)
                text(library[selected].bank, 338, 128, 486, 14, muted);
            text(status.isEmpty() ? "A / B    /    Apply preset to keep your selection" : status,
                 338, 324, 492, 14, mint);
            if (measuredRate > 0)
                analysis.draw(g, {340, 184, 223, 115}, {586, 184, 243, 115}, measuredRate, mint,
                              amber);
            else
                text("Cancel returns to your edits", 338, 228, 480, 16, muted);
            return;
        }
        if (analysing)
        {
            card({12, 137, 416, 131});
            card({436, 137, 416, 131});
            text("WAVEFORM", 25, 142, 180, 13, mint);
            text("SPECTRUM", 449, 142, 180, 13, amber);
            if (measuredRate > 0)
                analysis.draw(g, {25, 173, 390, 80}, {449, 173, 390, 80}, measuredRate, mint,
                              amber);
            else
                text("Play A or B to analyse", 28, 196, 340, 15, muted);
        }
        else
            for (int group = 0; group < 2; ++group)
            {
                const int x = 12 + 424 * group;
                const auto colour = group ? amber : mint;
                const String id = group ? "AmpEnv" : "FilterEnv";
                card({x, 137, 416, 131});
                text(group ? "AMP ENV" : "FILTER ENV", x + 12, 142, 155, 14, colour);
                const float a = x + 26 + 95 * value(id + "Attack");
                const float d = a + 12 + 83 * value(id + "Decay");
                const float r = x + 387 - 140 * value(id + "Release");
                const float sustain = 213 - 41 * value(id + "Sustain");
                juce::Path path;
                path.startNewSubPath(x + 13, 214);
                path.lineTo(a, 167);
                path.lineTo(d, sustain);
                path.lineTo(r, sustain);
                path.lineTo(x + 403, 214);
                g.setColour(colour);
                g.strokePath(path, juce::PathStrokeType(1.8f));
                path.closeSubPath();
                g.setColour(colour.withAlpha(.10f));
                g.fillPath(path);
            }
        const auto offsets = macros().snapshot().offsets();
        constexpr const char *names[]{"Detune", "EDGE", "Cutoff", "Resonance", "Env amount"};
        constexpr const char *sections[]{"OSC 2", "MIX", "FILTER", "FILTER", "FILTER ENV"};
        for (int i = 0; i < M::count; ++i)
        {
            const auto [t, r] = fields[i];
            if (r.isEmpty())
                continue;
            const int x = r.getX(), y = r.getY();
            auto *p = parameter(t);
            const float base = p->getValue(), now = M::adjusted(base, offsets[t]);
            if (i < 5)
            {
                card(r);
                text(sections[i], x + 10, y + 5, 143, 12, muted);
                text(names[i], x + 10, y + 30, 66, 14, white);
                text(display(M::ids[t]), x + 76, y + 30, 78, 16, white,
                     juce::Justification::centredRight);
            }
            else
                text(String::charToString("ADSR"[(i - 5) % 4]) + "  " + display(M::ids[t]), x + 4,
                     y + 2, 91, 14, white);
            const float left = x + 10.f, w = r.getWidth() - 20.f, line = r.getBottom() - 12.f;
            g.setColour(muted.withAlpha(.3f));
            g.drawLine(left, line, left + w, line, 3.f);
            g.setColour(mint);
            g.drawLine(left, line, left + w * base, line, 3.f);
            g.fillEllipse(left + w * base - 3, line - 3, 6, 6);
            if (now != base)
            {
                g.setColour(amber);
                g.fillEllipse(left + w * now - 3.5f, line - 3.5f, 7, 7);
            }
            if (t == hover || t == pending || t == editing)
            {
                g.setColour(mint);
                g.drawRoundedRectangle(r.reduced(1).toFloat(), 5, 1.5f);
            }
        }
        auto *p = parameter(inspected);
        const float base = p->getValue();
        text(p->getName(36), 14, 275, 166, 14, white);
        text("BASE   " + p->getText(base, 25), 187, 275, 167, 14, mint);
        text("NOW   " + p->getText(M::adjusted(base, offsets[inspected]), 25), 360, 275, 170, 14,
             amber);
        text(pending >= 0          ? "Set depth, then assign"
             : notice.isNotEmpty() ? notice
             : status.isNotEmpty() ? status
                                   : "Drag M1-M4 to assign",
             533, 275, 318, 14, muted, juce::Justification::centredRight);
        if (pending >= 0)
            text(notice, 14, 324, 230, 15, mint);
    }

  public:
    std::function<void(float)> requestZoom;
    std::function<void()> onClose;
    bool draggingControl() const { return editing >= 0 || isMouseButtonDownAnywhereWithinLab(); }
    void setZoomDisplay(int percent)
    {
        zoomPercent = percent;
        zoom.setText(String(percent) + "%", juce::dontSendNotification);
    }
    void resized() override
    {
        compact = Dens8LabLayout::compact(getWidth(), getHeight());
        if (!compact)
            browsing = false;
        else if (selected >= 0)
            browsing = true;
        if (pending >= 0)
            analysing = false;
        arrange();
    }
    explicit AnalogLab(ObxfAudioProcessor &p, juce::File prefs = Utils::getDocumentFolder())
        : owner(p), macroPanel(p), folder(std::move(prefs))
    {
        setOpaque(true);
        setLookAndFeel(&theme);
        theme.setColour(juce::TextButton::buttonColourId, juce::Colour(0xff304144));
        theme.setColour(juce::ComboBox::backgroundColourId, panel);
        theme.setColour(juce::TextEditor::backgroundColourId, panel);
        auto button = [this](juce::TextButton &b, String label, int x, int y, int width, auto fn) {
            addAndMakeVisible(b);
            b.setButtonText(label);
            b.setBounds(x, y, width, 34);
            b.onClick = fn;
        };
        for (int m = 0; m < M::knobs; ++m)
        {
            auto &handle = handles[m];
            addAndMakeVisible(handle);
            handle.setBounds(354 + m * 80, 375, 74, 32);
            handle.setButtonText("  M" + String(m + 1));
            handle.setColour(juce::TextButton::buttonColourId, juce::Colour(0xff256b60));
            handle.move = [this, m](const auto &e, bool up) { dragMacro(m, e, up); };
            handle.cancel = [this] { clearDrop(); };
            handle.onClick = [this, m] {
                setMacroView(true);
                macroPanel.selectMacro(m);
            };
        }
        addChildComponent(depth);
        MacroControls::depth(depth, 100);
        depth.setTextValueSuffix("%");
        depth.setBounds(600, 375, 278, 32);
        depth.onValueChange = [this] { confirm.setEnabled(depth.getValue() != 0); };
        button(confirm, "Assign", 888, 374, 92, [this] { commitDrop(); });
        button(discard, "Cancel edit", 988, 374, 88, [this] { clearDrop(); });
        clearDrop();
        addChildComponent(macroPanel);
        macroPanel.setBounds(0, 64, 1100, 480);
        button(showMacros, "MACROS", 829, 17, 120,
               [this] { setMacroView(!macroPanel.isVisible()); });
        showMacros.setColour(juce::TextButton::buttonColourId, juce::Colour(0xff256b60));
        button(expert, "EXPERT", 962, 17, 114, [this] { close(); });
        button(cancel, "Cancel", 24, 550, 118, [this] { dismissBrowser(); });
        button(apply, "Apply preset", 150, 550, 170, [this] { commit(); });
        apply.setColour(juce::TextButton::buttonColourId, juce::Colour(0xff256b60));
        button(comparison, "Compare ENV", 674, 550, 128, [this] {
            compareEdge = !compareEdge;
            comparison.setButtonText(compareEdge ? "Compare EDGE" : "Compare ENV");
            playA.setButtonText(compareEdge ? "A    /    EDGE  0%" : "A    /    ENV  0%");
            invalidateAudio();
            repaint();
        });
        button(playA, "A    /    ENV  0%", 354, 550, 152, [this] { audition(true); });
        button(playB, "B    /    AS IS", 514, 550, 152, [this] { audition(false); });
        for (int i = 0; i < 5; ++i)
            button(stars[i], String::charToString(0x2605), 24 + i * 60, 505, 56, [this, i] {
                if (selected < 0)
                    return;
                if (!PresetLibrary::rate(folder.getChildFile("Favorites.txt"), ratings,
                                         library[selected].id, i + 1))
                    status = "Could not save rating";
                else if (filter.getSelectedId() > 2 &&
                         rating(library[selected].id) < filter.getSelectedId() - 2)
                    refresh();
                list.repaint();
                timerCallback();
            });
        addAndMakeVisible(search);
        search.setBounds(24, 76, 296, 34);
        search.setTextToShowWhenEmpty("Search preset or folder", muted);
        search.onTextChange = [this] { refresh(); };
        search.onEscapeKey = [this] {
            if (compact)
                dismissBrowser();
            else
                close();
        };
        addAndMakeVisible(filter);
        filter.setBounds(24, 117, 296, 32);
        filter.addItem("All presets", 1);
        filter.addItem("Recent", 2);
        for (int i = 1; i <= 5; ++i)
            filter.addItem(i == 1 ? String("Favorites") : String(i) + " stars and up", i + 2);
        filter.setSelectedId(1, juce::dontSendNotification);
        filter.onChange = [this] { refresh(); };
        addAndMakeVisible(list);
        list.setBounds(24, 158, 296, 337);
        list.setColour(juce::ListBox::backgroundColourId, panel);
        list.setRowHeight(43);
        list.setModel(this);
        addAndMakeVisible(zoom);
        zoom.setTitle("Interface size");
        zoom.setTooltip("DENS8 v0.7  /  Interface size");
        zoom.setBounds(251, 17, 90, 34);
        for (int percent : {75, 85, 100, 125, 150})
            zoom.addItem(String(percent) + "%", percent);
        zoom.addSeparator();
        zoom.addItem("Save current as default", 1);
        zoom.onChange = [this] {
            const int id = zoom.getSelectedId();
            setZoomDisplay(zoomPercent);
            if (id == 1)
                owner.getUtils().setDefaultZoomFactor(zoomPercent * .01f);
            else if (id > 1 && requestZoom)
                requestZoom(id * .01f);
        };
        setZoomDisplay(100);
        for (auto *control : getChildren())
            fullBounds.emplace_back(control, control->getBounds());
        button(browse, "Browse", 0, 0, 80, [this] {
            if (browsing)
                dismissBrowser();
            else
            {
                browsing = true;
                arrange();
            }
        });
        button(previous, String::charToString(0x2039), 0, 0, 32, [this] { stepPreset(-1); });
        button(next, String::charToString(0x203a), 0, 0, 32, [this] { stepPreset(1); });
        button(analyse, "Analysis", 0, 0, 100, [this] {
            analysing = !analysing;
            arrange();
        });
        button(full, "Full size", 0, 0, 110, [this] {
            if (requestZoom)
                requestZoom(1.f);
        });
        addChildComponent(patchTitle);
        patchTitle.setFont(juce::FontOptions(15.f));
        patchTitle.setColour(juce::Label::backgroundColourId, panel);
        patchTitle.setColour(juce::Label::textColourId, white);
        for (int m = 0; m < M::knobs; ++m)
        {
            auto &level = levels[m];
            addChildComponent(level);
            level.setTitle("M" + String(m + 1) + " level");
            level.setSliderStyle(juce::Slider::LinearHorizontal);
            level.setRange(0., 100., .1);
            level.setTextBoxStyle(juce::Slider::TextBoxRight, false, 59, 23);
            level.setTextValueSuffix("%");
            level.setScrollWheelEnabled(false);
            level.setColour(juce::Slider::trackColourId, mint);
            level.setColour(juce::Slider::thumbColourId, mint);
            macroPanel.bindLevel(level, m);
        }
        arrange();
    }
    ~AnalogLab() override
    {
        stopTimer();
        owner.labPreview.stop();
        finishEdit();
        list.setModel(nullptr);
        setLookAndFeel(nullptr);
    }
    int viewIndex() const { return !isVisible() ? 0 : macroPanel.isVisible() ? 2 : 1; }
    int editorState() const
    {
        if (isVisible() && selected >= 0)
            return 4;
        if (isVisible() &&
            (editing >= 0 || pending >= 0 || hover >= 0 || isMouseButtonDownAnywhereWithinLab()))
            return 5;
        return 1 + viewIndex();
    }
    bool isMouseButtonDownAnywhereWithinLab() const
    {
        return isMouseOverOrDragging(true) &&
               juce::ModifierKeys::currentModifiers.isAnyMouseButtonDown();
    }
    void setMacroView(bool visible)
    {
        macros().selectView(visible ? 2 : 1);
        finishEdit();
        macroPanel.setVisible(visible);
        browsing = false;
        clearDrop();
        if (visible)
            macroPanel.refresh();
    }
    void open(bool routing = false)
    {
        setMacroView(routing);
        library.clear();
        std::array<juce::File, 4> roots;
        for (auto location :
             {Utils::SYSTEM_FACTORY, Utils::LOCAL_FACTORY, Utils::USER, Utils::EMBEDDED})
            roots[location] = Utils::getPatchFolderFor(location);
#ifdef OBXF_FACTORY_PATCH_DIR
        roots[Utils::SYSTEM_FACTORY] = juce::File(OBXF_FACTORY_PATCH_DIR);
#endif
        for (auto &node : owner.getUtils().patchesAsLinearList)
        {
            if (!node || node->isFolder)
                continue;
            auto relative = node->file.getRelativePathFrom(roots.at(node->locationType))
                                .replaceCharacter('\\', '/');
            auto bank = String(Utils::toString(node->locationType));
            if (node->locationType == Utils::LOCAL_FACTORY)
                bank = "Local factory";
            if (relative.containsChar('/'))
                bank += "  /  " + relative.upToLastOccurrenceOf("/", false, false);
            library.push_back({node, String((int)node->locationType) + "/" + relative, bank});
        }
        folder.createDirectory();
        ratings = PresetLibrary::readRatings(folder.getChildFile("Favorites.txt"));
        recent = juce::StringArray::fromLines(folder.getChildFile("Recent.txt").loadFileAsString());
        search.setText({}, false);
        filter.setSelectedId(1, juce::dontSendNotification);
        refresh();
        setVisible(true);
        toFront(false);
        startTimerHz(8);
    }
    void close()
    {
        macros().selectView(0);
        stopTimer();
        resetCandidate();
        setVisible(false);
        if (onClose)
            onClose();
    }
    bool keyPressed(const juce::KeyPress &key) override
    {
        if (key != juce::KeyPress::escapeKey)
            return false;
        if (pending >= 0 || notice.isNotEmpty())
        {
            clearDrop();
            return true;
        }
        if (compact && browsing)
            dismissBrowser();
        else if (compact && macroPanel.isVisible())
            setMacroView(false);
        else
            close();
        return true;
    }
    void mouseMove(const juce::MouseEvent &event) override
    {
        bool editable =
            selected < 0 && !macroPanel.isVisible() &&
            std::any_of(
                fields.begin(), fields.end(),
                [&](const auto &field) { return field.bounds.contains(event.getPosition()); });
        setMouseCursor(editable ? juce::MouseCursor::UpDownLeftRightResizeCursor
                                : juce::MouseCursor::NormalCursor);
    }
    void mouseDown(const juce::MouseEvent &event) override
    {
        if (selected >= 0 || macroPanel.isVisible() || !event.mods.isLeftButtonDown())
            return;
        finishEdit();
        for (auto &field : fields)
            if (field.bounds.contains(event.getPosition()))
            {
                inspected = editing = field.target;
                repaint();
                auto *p = parameter(editing);
                startValue = p->getValue();
                p->beginChangeGesture();
                return;
            }
    }
    void mouseDrag(const juce::MouseEvent &event) override
    {
        if (editing < 0)
            return;
        auto *p = parameter(editing);
        float distance = event.getDistanceFromDragStartX() - event.getDistanceFromDragStartY();
        float next = juce::jlimit(
            0.f, 1.f, startValue + distance / (event.mods.isShiftDown() ? 2000.f : 200.f));
        if (next != p->getValue())
        {
            invalidateAudio();
            p->setValueNotifyingHost(next);
            repaint();
        }
    }
    void mouseUp(const juce::MouseEvent &) override { finishEdit(); }

    void paint(juce::Graphics &g) override
    {
        g.fillAll(ink);
        if (compact)
            return paintCompact(g);
        auto text = [&](String s, int x, int y, int w, float size, juce::Colour colour) {
            g.setColour(colour);
            g.setFont(juce::FontOptions(size));
            g.drawFittedText(s, x, y, w, 24, juce::Justification::centredLeft, 1);
        };
        auto card = [&](int x, int y, int w, int h) {
            g.setColour(panel);
            g.fillRoundedRectangle((float)x, (float)y, (float)w, (float)h, 8.f);
        };
        text("DENS8", 24, 22, 95, 24, amber);
        text("ANALOG LAB", 128, 23, 130, 17, white);

        text(selected >= 0 ? "PREVIEW" : "CURRENT", 354, 23, 90, 13, mint);
        text(patch ? library[selected].node->displayName : owner.getActiveProgram().getName(), 450,
             21, 365, 20, white);
        if (macroPanel.isVisible())
        {
            text("MACRO ROUTING", 24, 555, 290, 15, mint);
            text(status, 812, 555, 264, 15, muted);
            return;
        }
        g.setColour(panel);
        g.fillRect(24, 62, 1052, 2);
        auto stage = [&](int i, String title, String label, String id, String label2, String id2) {
            int x = 354 + i * 184;
            card(x, 76, 170, 112);
            text("0" + String(i + 1) + "    " + title, x + 12, 87, 146, 16, amber);
            text(label, x + 12, 120, 62, 13, muted);
            if (i == 1)
                text(String(juce::roundToInt(100 * value(id))) + " / " +
                         String(juce::roundToInt(100 * value("Osc2Mix"))) + "%",
                     x + 64, 120, 101, 14, white);
            else
                text(display(id), x + 74, 120, 89, 14, white);
            text(label2, x + 12, 148, 62, 13, muted);
            text(display(id2), x + 74, 148, 89, 14, white);
            if (i < 3)
                text(String::charToString(0x203a), x + 172, 117, 12, 19, mint);
        };
        stage(0, "OSC", "Pitch", "Osc1Pitch", "Detune", "Osc2Detune");
        stage(1, "MIX", "1 / 2", "Osc1Mix", "EDGE", "Dens8Edge");
        stage(2, "FILTER", "Cutoff", "FilterCutoff", "Res", "FilterResonance");
        stage(3, "AMP", "Level", "Volume", "Release", "AmpEnvRelease");
        auto envelope = [&](int x, String title, String prefix, juce::Colour colour) {
            card(x, 202, 354, 164);
            text(title, x + 15, 212, 154, 15, colour);
            if (prefix == "FilterEnv")
                text("Amount  " + display("FilterEnvAmount"), x + 190, 212, 154, 14, white);
            float left = x + 18.f, a = left + 12 + 72 * value(prefix + "Attack"),
                  d = a + 12 + 72 * value(prefix + "Decay");
            float end = x + 335.f, r = end - 12 - 72 * value(prefix + "Release"),
                  s = 311 - 64 * value(prefix + "Sustain");
            juce::Path line;
            line.startNewSubPath(left, 311);
            line.lineTo(a, 247);
            line.lineTo(d, s);
            line.lineTo(r, s);
            line.lineTo(end, 311);
            g.setColour(colour);
            g.strokePath(line, juce::PathStrokeType(2.f));
            line.closeSubPath();
            g.setColour(colour.withAlpha(.09f));
            g.fillPath(line);
            int i = 0;
            for (String part : {"Attack", "Decay", "Sustain", "Release"})
            {
                text(part.substring(0, 1) + "  " + display(prefix + part), x + 13 + i * 84, 328, 80,
                     13, white);
                ++i;
            }
        };
        envelope(354, "FILTER ENV", "FilterEnv", mint);
        envelope(722, "AMP ENV", "AmpEnv", amber);
        if (selected < 0)
        {
            auto offsets = macros().snapshot().offsets();
            for (auto &field : fields)
            {
                auto r = field.bounds.reduced(4, 0).toFloat();
                int t = field.target;
                float base = parameter(t)->getValue(), now = M::adjusted(base, offsets[t]);
                float y = r.getBottom() - 3;
                g.setColour(muted.withAlpha(.3f));
                g.drawHorizontalLine((int)y, r.getX(), r.getRight());
                g.setColour(mint);
                g.fillEllipse(r.getX() + base * r.getWidth() - 2.5f, y - 2.5f, 5.f, 5.f);
                if (now != base)
                {
                    g.setColour(amber);
                    g.fillEllipse(r.getX() + now * r.getWidth() - 3, y - 3, 6.f, 6.f);
                }
                if (t == hover || t == pending || t == editing)
                {
                    g.setColour(mint);
                    g.drawRoundedRectangle(field.bounds.toFloat(), 4.f, 1.5f);
                }
            }
        }
        if (pending >= 0)
            text(notice, 354, 379, 240, 15, mint);
        else
            text(selected >= 0         ? "Preview only   /   Cancel to edit current sound"
                 : notice.isNotEmpty() ? notice
                                       : "Drag values to edit   /   Drop M1-M4 to assign",
                 682, 379, 394, 14, notice.isEmpty() ? muted : amber);
        if (selected < 0)
        {
            text("BASE", 948, 212, 54, 13, mint);
            text("NOW", 1010, 212, 54, 13, amber);
        }
        card(354, 415, 722, 120);
        text("WAVEFORM", 370, 419, 220, 13, mint);
        text(measuredRate == 0 ? String("SPECTRUM")
                               : "SPECTRUM    /    0 - " +
                                     String(juce::jmin(12., measuredRate * .00049), 1) + " kHz",
             740, 419, 300, 13, amber);
        if (measuredRate > 0)
            analysis.draw(g, {371, 449, 316, 74}, {740, 449, 318, 74}, measuredRate, mint, amber);
        else
            text("Play A or B to analyse the preview", 565, 456, 335, 16, muted);
        text(owner.labPreview.sampleRate() <= 0 ? "Stop transport and enable audio to preview"
             : status.isEmpty()                 ? "C4    /    MIDI 60     +     600 ms"
                                                : status,
             812, 555, 264, 15, muted);
    }
};

class Dens8LabFrame final : public juce::Component
{
    juce::TooltipWindow tips{this, 500};
    bool deferred{};

  public:
    AnalogLab lab;
    explicit Dens8LabFrame(ObxfAudioProcessor &p) : lab(p)
    {
        setOpaque(true);
        addChildComponent(lab);
        lab.onClose = [this] { setVisible(false); };
    }
    void paint(juce::Graphics &g) override { g.fillAll(juce::Colour(0xff111719)); }
    void fit(juce::Rectangle<int> area, int zoom)
    {
        setBounds(area);
        lab.setZoomDisplay(zoom);
    }
    void resized() override
    {
        deferred = lab.draggingControl();
        if (deferred || getLocalBounds().isEmpty())
            return;
        lab.setBounds(Dens8LabLayout::canvas(getWidth(), getHeight()));
        lab.setTransform(Dens8LabLayout::fit(getWidth(), getHeight()));
    }
    void flushResize()
    {
        if (deferred && !lab.draggingControl())
            resized();
    }
};
#endif
