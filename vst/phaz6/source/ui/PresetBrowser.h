// PHAZ6 0.3 — GPL-3.0. All file and UI work runs on the message thread.
#pragma once
#include "PluginProcessor.h"

class PresetBrowser final : public juce::Component, private juce::Timer {
    static constexpr auto ink = 0xff101722, panel = 0xff192432, mint = 0xff61e2c5;
    struct Bank { File file; Cartridge data; };
    struct Voice { String name, id; int category; };
    std::vector<Bank> banks;
    std::vector<Voice> voices;
    Array<int> results;
    StringArray favorites, recent;
    const StringArray categories {"All categories","Bass","Bell","Brass","Keys","Lead","Pad",
                                  "Pluck","Strings","FX","Percussion","Other"};
    static int classify(String name) {
        static const StringArray patterns {"BASS|BAS |SYNBA","BELL|CHIME|GLOCK","BRASS|HORN|TRUMP|TROMB",
            "PIAN|KEY|EP |ORGAN|RHOD|CLAV|PIANO|HARPSI","LEAD|SOLO","PAD|CHOIR|VOX",
            "PLUCK|GUIT|HARP|KOTO|BANJO","STR|VIOL|CELLO","FX|NOISE|WIND|RAIN",
            "DRUM|KICK|SNARE|TOM|PERC|HAT|CYMB"};
        for (int i = 0; i < patterns.size(); ++i)
            for (auto token : StringArray::fromTokens(patterns[i], "|", ""))
                if (name.containsIgnoreCase(token)) return i+1;
        return patterns.size()+1;
    }

    struct Column : ListBoxModel {
        StringArray labels, details;
        std::function<void(int)> select;
        std::function<void()> accept;
        ListBox list;
        Column() {
            list.setModel(this);
            list.setRowHeight(31);
            list.setColour(ListBox::backgroundColourId, Colour(panel));
            list.setWantsKeyboardFocus(false);
            list.setMouseClickGrabsKeyboardFocus(false);
        }
        ~Column() override { list.setModel(nullptr); }
        int getNumRows() override { return labels.size(); }
        void paintListBoxItem(int row, Graphics& g, int w, int h, bool selected) override {
            if (selected) g.fillAll(Colour(0xff28534f));
            g.setColour(selected ? Colour(mint) : Colour(0xffe0e9f4));
            g.setFont(15.f);
            const int right = details[row].isEmpty() ? 10 : 202;
            g.drawText(labels[row], 12, 0, w-12-right, h, Justification::centredLeft);
            g.setColour(Colour(0xffaabccc));
            g.setFont(13.f);
            if (details[row].isNotEmpty()) g.drawText(details[row], w-right, 0, right-12, h, Justification::centredRight);
        }
        void listBoxItemClicked(int row, const MouseEvent&) override { select(row); }
        void listBoxItemDoubleClicked(int, const MouseEvent&) override { if (accept) accept(); }
        void mark(int row) {
            list.updateContent();
            list.deselectAllRows();
            if (row >= 0) { list.selectRow(row); list.scrollToEnsureRowIsOnscreen(row); }
            list.repaint();
        }
    };
    struct Title : TextButton {
        std::function<void(int)> step;
        void mouseWheelMove(const MouseEvent&, const MouseWheelDetails& d) override {
            if (d.deltaY != 0 && !d.isInertial) step(d.deltaY > 0 ? -1 : 1);
        }
    };
    DexedAudioProcessor& synth;
    LookAndFeel_V4 theme;
    Column library, types, matches;
    Title title;
    TextButton view, expert;
    TextButton prev, next, star, random, browse, play, autoPlay, cancel, use;
    struct SearchBox : TextEditor {
        bool keyPressed(const KeyPress& key) override {
            if (key == KeyPress::upKey || key == KeyPress::downKey)
                return getParentComponent()->keyPressed(key);
            return TextEditor::keyPressed(key);
        }
    } search;
    int bankFilter = 0, category = 0, current = -1, originalSlot = 0;
    bool opened = false, changed = false;
    Cartridge originalCart;
    Program originalVoice;
    File originalFile;
    File prefs(String name) const { return synth.dexedCartDir.getParentDirectory().getChildFile(name + ".txt"); }

    void scan() {
        banks.clear(); voices.clear();
        library.labels = StringArray{"All banks","Favorites","Recent"};
        auto files = synth.dexedCartDir.findChildFiles(File::findFiles, true, "*.syx;*.SYX");
        files.sort();
        for (auto file : files) {
            Cartridge cart;
            if (file.getSize() != SYSEX_SIZE || cart.load(file) != 0) continue;
            banks.push_back({file,cart});
            library.labels.add(file.getFileNameWithoutExtension());
            for (int slot = 0; slot < 32; ++slot) {
                String name = cart.getProgramName(slot).trim();
                voices.push_back({name, file.getRelativePathFrom(synth.dexedCartDir) + "#" + String(slot), classify(name)});
            }
        }
        favorites = StringArray::fromLines(prefs("Favorites").loadFileAsString());
        recent = StringArray::fromLines(prefs("Recent").loadFileAsString());
        bankFilter = category = 0;
        library.mark(0); types.mark(0);
        sync();
        filter();
    }

    bool valid(int i) const { return i >= 0 && i < (int) voices.size(); }
    String bankName(int i) const { return banks[i/32].file.getFileNameWithoutExtension(); }
    void filter() {
        results.clear();
        matches.labels.clear(); matches.details.clear();
        const auto query = search.getText().trim();
        for (int i = 0; i < (int)voices.size(); ++i) {
            const auto& v = voices[i];
            if ((bankFilter >= 3 && i/32 != bankFilter-3) ||
                (bankFilter == 1 && !favorites.contains(v.id)) ||
                (bankFilter == 2 && !recent.contains(v.id)) ||
                (category && category != v.category)) continue;
            if (query.isNotEmpty() && !v.name.containsIgnoreCase(query) &&
                !bankName(i).containsIgnoreCase(query)) continue;
            if (bankFilter == 2) {
                int pos = 0;
                while (pos < results.size() && recent.indexOf(voices[results[pos]].id) < recent.indexOf(v.id)) ++pos;
                results.insert(pos, i);
            } else results.add(i);
        }
        for (int i : results) {
            matches.labels.add((favorites.contains(voices[i].id) ? String::charToString(0x2605) + "  " : "   ") + voices[i].name);
            matches.details.add(bankName(i) + "   /   " + String(i%32+1).paddedLeft('0',2));
        }
        matches.mark(results.indexOf(current));
        repaint();
    }
    void remember() {
        if (!valid(current)) return;
        recent = StringArray::fromLines(prefs("Recent").loadFileAsString());
        recent.removeString(voices[current].id);
        recent.insert(0, voices[current].id);
        while (recent.size() > 32) recent.remove(32);
        prefs("Recent").replaceWithText(recent.joinIntoString("\n"));
    }
    void favorite() {
        if (!valid(current)) return;
        favorites = StringArray::fromLines(prefs("Favorites").loadFileAsString());
        auto id = voices[current].id;
        if (favorites.contains(id)) favorites.removeString(id); else favorites.add(id);
        prefs("Favorites").replaceWithText(favorites.joinIntoString("\n"));
        sync(); filter();
    }
    void timerCallback() override {
        stopTimer();
        synth.keyboardState.noteOff(1,60,0.f);
    }
    void preview() {
        if (isTimerRunning()) timerCallback();
        if (synth.keyboardState.isNoteOn(1,60)) return;
        synth.keyboardState.noteOn(1,60,0.72f);
        startTimer(440);
    }
    void choose(int i) {
        if (!valid(i)) return;
        if (isTimerRunning()) timerCallback();
        auto& b = banks[i/32];
        if (current < 0 || current/32 != i/32) synth.loadCartridge(b.data);
        synth.activeFileCartridge = b.file;
        synth.setCurrentProgram(i%32);
        synth.updateHostDisplay();
        changed = true;
        sync();
        if (!opened) remember();
        if (autoPlay.getToggleState()) preview();
    }
    void move(int delta) {
        int count = opened ? results.size() : (int)voices.size();
        if (!count) return;
        int pos = opened ? results.indexOf(current) : current;
        if (pos < 0) pos = delta > 0 ? -1 : 0;
        pos = (pos+delta+count)%count;
        choose(opened ? results[pos] : pos);
    }
    void showPanel(bool show) {
        opened = show;
        for (auto* child : getChildren())
            if (child->getY() >= 54) child->setVisible(show);
        setSize(866, show ? 634 : 54);
    }
    void toggle() {
        if (opened) { close(true); return; }
        originalCart = synth.currentCart;
        originalVoice = synth.activeProgram;
        originalSlot = synth.getCurrentProgram();
        originalFile = synth.activeFileCartridge;
        changed = false;
        showPanel(true);
        search.clear();
        scan();
        toFront(false);
        if (isShowing()) search.grabKeyboardFocus();
    }
    void close(bool commit) {
        if (!opened) return;
        if (isTimerRunning()) timerCallback();
        if (changed && !commit) {
            synth.loadCartridge(originalCart);
            synth.activeFileCartridge = originalFile;
            synth.setCurrentProgram(originalSlot);
            synth.applyProgram(originalVoice);
            synth.updateHostDisplay();
        } else if (changed) remember();
        showPanel(false);
        sync();
        if (hasKeyboardFocus(true)) giveAwayKeyboardFocus();
    }
public:
    std::function<void(bool)> onView;
    explicit PresetBrowser(DexedAudioProcessor& p) : synth(p) {
        setLookAndFeel(&theme);
        setOpaque(true);
        auto button = [this](TextButton& b, String label, int x, int y, int w, std::function<void()> action) {
            addAndMakeVisible(b);
            b.setButtonText(label);
            b.setBounds(x,y,w,34);
            b.setColour(TextButton::buttonColourId, Colour(0xff263647));
            b.setColour(TextButton::buttonOnColourId, Colour(0xff206558));
            b.setColour(TextButton::textColourOffId, Colours::white);
            b.setMouseClickGrabsKeyboardFocus(false);
            b.onClick = std::move(action);
        };
        auto switchView = [this](bool lab) {
            if(opened) close(true);
            view.setToggleState(lab,dontSendNotification);
            expert.setToggleState(!lab,dontSendNotification);
            if (onView) onView(lab);
        };
        button(view,"FM LAB",92,10,70,[switchView]{ switchView(true); });
        button(expert,"EXPERT",165,10,70,[switchView]{ switchView(false); });
        view.setToggleState(true,dontSendNotification);
        button(prev,"<",244,10,32,[this]{move(-1);});
        button(title,"",279,10,218,[this]{toggle();});
        title.step = [this](int d){move(d);};
        button(next,">",500,10,32,[this]{move(1);});
        button(star,"Star",542,10,60,[this]{favorite();});
        button(random,"Random",606,10,90,[this]{
            int n = opened ? results.size() : (int)voices.size();
            if (n) move(n == 1 ? 1 : Random::getSystemRandom().nextInt(n-1)+1);
        });
        button(browse,"Browse",704,10,148,[this]{toggle();});
        button(play,"Preview",14,586,94,[this]{preview();});
        button(autoPlay,"Auto preview",114,586,128,[]{});
        autoPlay.setClickingTogglesState(true);
        button(cancel,"Cancel",646,586,96,[this]{close(false);});
        button(use,"Use preset",748,586,104,[this]{close(true);});
        use.setColour(TextButton::buttonColourId, Colour(0xff206558));
        addAndMakeVisible(search);
        search.setBounds(14,64,838,36);
        search.setTextToShowWhenEmpty("Search by preset or bank name", Colour(0xff9cabbc));
        search.setColour(TextEditor::backgroundColourId, Colour(panel));
        search.setColour(TextEditor::focusedOutlineColourId, Colour(mint));
        search.onTextChange = [this]{filter();};
        search.onEscapeKey = [this]{close(false);};
        search.onReturnKey = [this]{
            if (results.isEmpty()) return;
            if (!results.contains(current)) choose(results[0]);
            close(true);
        };
        for (auto* c : {&library,&types,&matches}) addAndMakeVisible(c->list);
        library.list.setBounds(14,136,204,436);
        types.list.setBounds(226,136,162,436);
        matches.list.setBounds(396,136,456,436);
        types.labels = categories;
        library.select = [this](int i){bankFilter=i; filter();};
        types.select = [this](int i){category=i; filter();};
        matches.select = [this](int i){if (isPositiveAndBelow(i,results.size())) choose(results[i]);};
        matches.accept = [this]{close(true);};
        showPanel(false);
        scan();
    }
    ~PresetBrowser() override {
        if (isTimerRunning()) timerCallback();
        setLookAndFeel(nullptr);
    }
    void sync() {
        current = -1;
        for (int b=0; b<(int)banks.size(); ++b) {
            if (synth.activeFileCartridge == banks[b].file ||
                (synth.activeFileCartridge == File() &&
                 memcmp(synth.currentCart.getRawVoice(),banks[b].data.getRawVoice(),4096)==0)) {
                current = b*32+synth.getCurrentProgram();
                break;
            }
        }
        String name = synth.activeProgram.getName().trim();
        if (valid(current)) name += "     /     " + bankName(current) + "   " + String(current%32+1).paddedLeft('0',2);
        title.setButtonText(name);
        star.setEnabled(valid(current));
        star.setToggleState(valid(current) && favorites.contains(voices[current].id), dontSendNotification);
        star.setButtonText(star.getToggleState() ? "Starred" : "Star");
        browse.setButtonText(opened ? "Done" : "Browse presets");
        if (opened) matches.mark(results.indexOf(current));
    }
    bool keyPressed(const KeyPress& k) override {
        if (!opened) return false;
        if (k == KeyPress::escapeKey) close(false);
        else if (k == KeyPress::returnKey) search.onReturnKey();
        else if (k == KeyPress::upKey) move(-1);
        else if (k == KeyPress::downKey) move(1);
        else if (k == KeyPress::spaceKey && !search.hasKeyboardFocus(false)) preview();
        else return false;
        return true;
    }
    void paint(Graphics& g) override {
        g.fillAll(Colour(ink));
        g.setColour(Colour(mint));
        g.setFont(Font(FontOptions(21.f,Font::bold)));

        g.drawText("PHAZ6",10,0,78,54,Justification::centredLeft);
        if (!opened) return;
        g.setFont(Font(FontOptions(13.f,Font::bold)));
        g.drawText("LIBRARY",18,103,190,32,Justification::centredLeft);
        g.drawText("CATEGORY",230,103,145,32,Justification::centredLeft);
        g.drawText("PRESETS     " + String(results.size()) + " / " + String(voices.size()),400,103,400,32,Justification::centredLeft);
        g.setColour(Colour(0xffafc0d1));
        g.setFont(14.f);
        g.drawText("Up / Down to select     Enter to use     Esc to revert",250,586,388,34,Justification::centred);
    }
};
