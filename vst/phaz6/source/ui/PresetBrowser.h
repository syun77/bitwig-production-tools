// PHAZ6 0.3 — GPL-3.0. All file and UI work runs on the message thread.
#pragma once
#include "PluginProcessor.h"
#include "MacroPanel.h"
#include "EffectsPanel.h"
#include "../../../common/PresetLibrary.h"

class PresetBrowser final : public juce::Component, private juce::Timer {
    static constexpr auto ink = 0xff101722, panel = 0xff192432, mint = 0xff61e2c5;
    struct Bank { File file; Cartridge data; };
    struct Voice { String name, id; int category; };
    std::vector<Bank> banks;
    std::vector<Voice> voices;
    Array<int> results;
    StringArray recent;
    PresetLibrary::Ratings ratings;
    int rating(const String& id) const {
        auto it=ratings.find(id);
        return it==ratings.end()?0:it->second;
    }
    static void drawStar(Graphics& g,float x,float y,bool filled,bool over=false) {
        Path star;
        star.addStar({x,y},5,3.85f,7.8f);
        g.setColour(over ? Colour(0xffffeaab) : filled ? Colour(0xffffce65) : Colour(0xff71869a));
        if(filled || over) g.fillPath(star);
        else g.strokePath(star,PathStrokeType(1.1f,PathStrokeType::curved));
    }
    struct RatingButton final : TextButton {
        void paintButton(Graphics& g,bool over,bool down) override {
            drawStar(g,getWidth()*.5f,getHeight()*.5f,getToggleState(),over || down);
        }
    };
    RatingButton ratingButtons[5];
    ComboBox minimum;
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
        Array<int> stars;
        std::function<void(int,int)> setRating;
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
            const int right = details[row].isEmpty() ? 10 : 175;
            const int left=setRating ? 108 : 12;
            if(setRating)
                for(int n=0;n<5;++n) drawStar(g,14.f+19*n,h*.5f,n<stars[row]);
            g.setColour(selected ? Colour(mint) : Colour(0xffe0e9f4));
            g.drawText(labels[row], left, 0, w-left-right, h, Justification::centredLeft);
            g.setColour(Colour(0xffaabccc));
            g.setFont(13.f);
            if (details[row].isNotEmpty()) g.drawText(details[row], w-right, 0, right-12, h, Justification::centredRight);
        }
        void listBoxItemClicked(int row, const MouseEvent& e) override {
            if(!isPositiveAndBelow(row,labels.size())) return;
            if(setRating && e.x<100) {
                if(e.getNumberOfClicks()==1 && e.x>=5) setRating(row,1+(e.x-5)/19);
                return;
            }
            select(row);
        }
        void listBoxItemDoubleClicked(int, const MouseEvent& e) override {
            if(accept && !(setRating && e.x<100)) accept();
        }
        void mark(int row,bool scroll=true) {
            list.updateContent();
            list.deselectAllRows();
            if (row >= 0) { list.selectRow(row,!scroll); if(scroll) list.scrollToEnsureRowIsOnscreen(row); }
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
    TextButton view, expert, onlyFavorites, fxButton, fxPower;
    void syncPower() {
        const bool off=synth.effects.bypass->get();
        fxPower.setToggleState(off,dontSendNotification);
        fxPower.setButtonText(off ? "FX OFF" : "FX ON");
    }
    EffectsPanel fxPanel;
    void showEffects(bool show) {
        fxPanel.setVisible(show);
        fxButton.setToggleState(show,dontSendNotification);
        layoutHeader();
        setSize(866,show ? 466 : 54);
        if(show) toFront(false);
    }
    TextButton prev, next, random, browse, play, autoPlay, cancel, use;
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
    Phaz6Macros::Snapshot originalMacros{};
    Phaz6Effects::Snapshot originalFx{};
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
        ratings=PresetLibrary::readRatings(prefs("Favorites"));
        minimum.setSelectedId(1,dontSendNotification);
        recent = StringArray::fromLines(prefs("Recent").loadFileAsString());
        bankFilter = category = 0;
        library.mark(0); types.mark(0);
        sync();
        filter();
    }

    bool valid(int i) const { return i >= 0 && i < (int) voices.size(); }
    String bankName(int i) const { return banks[i/32].file.getFileNameWithoutExtension(); }
    void filter(bool scroll=true) {
        matches.stars.clear();
        int count=0;
        results.clear();
        matches.labels.clear(); matches.details.clear();
        const auto query = search.getText().trim();
        for (int i = 0; i < (int)voices.size(); ++i) {
            const auto& v = voices[i];
            int score=rating(v.id);
            if(score) ++count;
            if(!PresetLibrary::matches(query,v.name,bankName(i),score,minimum.getSelectedId()-1)) continue;
            if ((bankFilter >= 3 && i/32 != bankFilter-3) ||
                (bankFilter == 1 && !score) ||
                (bankFilter == 2 && !recent.contains(v.id)) ||
                (category && category != v.category)) continue;
            if (bankFilter == 2) {
                int pos = 0;
                while (pos < results.size() && recent.indexOf(voices[results[pos]].id) < recent.indexOf(v.id)) ++pos;
                results.insert(pos, i);
            } else results.add(i);
        }
        for (int i : results) {
            matches.stars.add(rating(voices[i].id));
            matches.labels.add(voices[i].name);
            matches.details.add(bankName(i) + "   /   " + String(i%32+1).paddedLeft('0',2));
        }
        onlyFavorites.setButtonText(String::charToString(0x2605)+"  Favorites  "+String(count));
        onlyFavorites.setToggleState(bankFilter==1,dontSendNotification);
        matches.mark(results.indexOf(current),scroll);
        repaint();
    }
    void remember() {
        if (!valid(current)) return;
        PresetLibrary::remember(prefs("Recent"),recent,voices[current].id);
    }
    void updateStar() {
        int score=valid(current) ? rating(voices[current].id) : 0;
        for(int n=0;n<5;++n) {
            ratingButtons[n].setEnabled(valid(current));
            ratingButtons[n].setToggleState(n<score,dontSendNotification);
        }
    }
    void rate(int i,int score) {
        if(!valid(i) || score<1 || score>5) return;
        if(!PresetLibrary::rate(prefs("Favorites"),ratings,voices[i].id,score)) {
            AlertWindow::showMessageBoxAsync(MessageBoxIconType::WarningIcon,"PHAZ6",
                String::fromUTF8("お気に入りを保存できませんでした。Favorites.txt の書き込み権限を確認してください。"));
            return;
        }
        updateStar();
        filter(false);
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
    bool compact() const { return (expert.getToggleState() || fxPanel.isVisible()) && !opened; }
    void layoutHeader() {
        const bool small=compact();
        view.setBounds(small?6:92,10,70,34);
        expert.setBounds(small?79:165,10,70,34);
        prev.setBounds(small?154:244,10,32,34);
        title.setBounds(small?189:279,10,small?128:180,34);
        next.setBounds(small?320:462,10,32,34);
        for(int n=0;n<5;++n)
            ratingButtons[n].setBounds((small?355:500)+n*(small?18:20),10,small?18:20,34);
        random.setBounds(small?448:605,10,small?58:63,34);
        browse.setBounds(small?509:673,10,small?61:77,34);
        fxButton.setBounds(small?573:755,10,34,34);
        fxButton.setVisible(!opened);
        fxPower.setBounds(small?610:793,10,60,34);
        browse.setButtonText(opened ? "Done" : "Browse");
        for(auto& handle:macroHandles) handle.setVisible(small);
        repaint();
    }
    void showPanel(bool show) {
        opened = show;
        layoutHeader();
        if(show && onOpen) onOpen();
        for (auto* child : getChildren())
            if (child->getY() >= 54 && child!=&fxPanel) child->setVisible(show);
        showEffects(false);
        setSize(866, show ? 634 : 54);
    }
    void toggle() {
        if (opened) { close(true); return; }
        originalCart = synth.currentCart;
        originalVoice = synth.activeProgram;
        originalMacros = synth.macros.read();
        originalFx = synth.effects.snapshot();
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
            synth.macros.restore(originalMacros);
            synth.effects.recall(originalFx);
            synth.updateHostDisplay();
        } else if (changed) remember();
        showPanel(false);
        sync();
        if (hasKeyboardFocus(true)) giveAwayKeyboardFocus();
    }
    void selectView(bool useExpert) {
        if(opened) close(true);
        auto& param = *synth.expertView;
        if(param.get()!=useExpert) {
            param.beginChangeGesture();
            param.setValueNotifyingHost(useExpert ? 1.0f : 0.0f);
            param.endChangeGesture();
        }
        syncView();
    }
public:
    // Host changes must never commit or cancel a pending preset preview.
    EffectsPanel& effectsPanel() { return fxPanel; }
    void syncView() {
        syncPower();
        for(int m=0;m<4;++m) macroHandles[m].setToggleState(
            fxPanel.isVisible() && fxPanel.activeMacro()==m,dontSendNotification);
        const bool useExpert = synth.expertView->get();
        if(expert.getToggleState()==useExpert && view.getToggleState()!=useExpert) return;
        view.setToggleState(!useExpert,dontSendNotification);
        expert.setToggleState(useExpert,dontSendNotification);
        layoutHeader();
        if(onView) onView(!useExpert);
    }
    std::function<void(bool)> onView;
    std::function<void()> onOpen;
    MacroHandle macroHandles[4];
    explicit PresetBrowser(DexedAudioProcessor& p) : synth(p), fxPanel(p) {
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
        addChildComponent(fxPanel);
        fxPanel.setBounds(0,54,866,412);
        button(fxButton,"FX",811,10,41,[this]{showEffects(!fxPanel.isVisible());});
        fxButton.setColour(TextButton::textColourOffId,Colour(mint));
        button(fxPower,"FX ON",793,10,60,[this]{
            auto& bypass=*synth.effects.bypass;
            bypass.beginChangeGesture();
            bypass.setValueNotifyingHost(bypass.get() ? 0.f : 1.f);
            bypass.endChangeGesture();
            syncPower();
        });
        fxPower.setColour(TextButton::buttonColourId,Colour(0xff206558));
        fxPower.setColour(TextButton::buttonOnColourId,Colour(0xfff2b764));
        fxPower.setColour(TextButton::textColourOnId,Colour(ink));
        fxPower.setTooltip("Bypass all FX including Harmonizer. Keep settings and macro assignments.");
        syncPower();
        button(view,"FM LAB",92,10,70,[this]{ selectView(false); });
        button(expert,"EXPERT",165,10,70,[this]{ selectView(true); });
        button(prev,"<",244,10,32,[this]{move(-1);});
        button(title,"",279,10,218,[this]{toggle();});
        title.step = [this](int d){move(d);};
        button(next,">",500,10,32,[this]{move(1);});
        for(int n=0;n<5;++n) {
            auto& b=ratingButtons[n];
            button(b,"Rate "+String(n+1),0,10,20,[this,n]{rate(current,n+1);});
            b.setTooltip(String(n+1)+String::fromUTF8("つ星（同じ星で解除）"));
        }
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
        search.setBounds(14,64,514,36);
        addAndMakeVisible(minimum);
        minimum.setBounds(536,65,143,34);
        minimum.addItem("All ratings",1);
        for(int n=1;n<=5;++n)
            minimum.addItem(String::charToString(0x2605)+"  "+String(n)+(n==5?" only":" and up"),n+1);
        minimum.setColour(ComboBox::backgroundColourId,Colour(panel));
        minimum.setColour(ComboBox::textColourId,Colour(0xffffce65));
        minimum.onChange=[this]{filter();};
        button(onlyFavorites,"Favorites",687,65,165,[this]{
            bankFilter=bankFilter==1 ? 0 : 1;
            library.mark(bankFilter);
            filter();
        });
        onlyFavorites.setColour(TextButton::textColourOffId,Colour(0xffffce65));
        onlyFavorites.setColour(TextButton::buttonOnColourId,Colour(0xff78501b));
        onlyFavorites.setColour(TextButton::textColourOnId,Colour(0xffffdf90));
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
        matches.setRating=[this](int row,int score){
            if(isPositiveAndBelow(row,results.size())) rate(results[row],score);
        };
        matches.accept = [this]{close(true);};
        for(int m=0;m<4;++m) {
            auto& handle=macroHandles[m];
            addChildComponent(handle);
            handle.setBounds(675+47*m,10,44,34);
            handle.setButtonText("  M"+String(m+1));
            handle.setColour(TextButton::buttonColourId,Colour(0xff203c42));
            handle.setColour(TextButton::buttonOnColourId,Colour(0xff21685e));
            handle.setColour(TextButton::textColourOnId,Colours::white);
            handle.setColour(TextButton::textColourOffId,Colour(mint));
        }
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
        updateStar();
        if (opened) matches.mark(results.indexOf(current));
    }
    bool keyPressed(const KeyPress& k) override {
        if (fxPanel.isVisible() && k==KeyPress::escapeKey) { showEffects(false); return true; }
        if (!opened) return false;
        if (k == KeyPress::escapeKey) close(false);
        else if (k == KeyPress::returnKey) search.onReturnKey();
        else if (k == KeyPress::upKey) move(-1);
        else if (k == KeyPress::downKey) move(1);
        else if (k == KeyPress::spaceKey && !search.hasKeyboardFocus(false)) preview();
        else return false;
        return true;
    }
    void paintOverChildren(Graphics& g) override {
        if(opened && results.isEmpty() && (bankFilter==1 || minimum.getSelectedId()>1)) {
            g.setColour(Colour(0xffafc0d1));
            g.setFont(14.f);
            g.drawText(String::fromUTF8("条件に合うプリセットがありません"),400,142,445,32,Justification::centred);
        }
    }
    void paint(Graphics& g) override {
        g.fillAll(Colour(ink));
        g.setColour(Colour(mint));
        g.setFont(Font(FontOptions(21.f,Font::bold)));

        if(!compact()) g.drawText("PHAZ6",10,0,78,54,Justification::centredLeft);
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
