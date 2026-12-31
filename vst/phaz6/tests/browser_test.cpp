// Run against a private copy of the factory library, never the user's favorites.
#include "ui/PluginEditor.h"
#include "ui/PresetBrowser.h"
#include "ui/FmLab.h"
#include "ui/ExpertMacros.h"
#include <iostream>
#include "KeysEffects.h"

static void check(bool ok, const char* what) {
    if (!ok) throw std::runtime_error(what);
    std::cout << "PASS " << what << std::endl;
}

#include "render_factory.h"

int main() {
    ScopedJuceInitialiser_GUI gui;
    auto synth = std::make_unique<DexedAudioProcessor>();
    // Exercise both supported layouts without relying on the VST3 host bus negotiation.
    for(int channels : {1,2}) {
        auto& fx=synth->effects;
        fx.prepare(48000);
        AudioBuffer<float> block(channels,127);
        for(auto* param:fx.amount) param->setValueNotifyingHost(1.f);
        fx.reset();
        float tail=0;
        for(int b=0;b<400;++b) {
            block.clear();
            if(!b) for(int ch=0;ch<channels;++ch) block.setSample(ch,0,.5f);
            fx.process(block);
            float peak=block.getMagnitude(0,block.getNumSamples());
            if(!std::isfinite(peak) || peak>2.f) throw std::runtime_error("unstable FX");
            if(b>100) tail=std::max(tail,peak);
        }
        check(tail>1.e-4f,"FX tail");
        fx.bypass->setValueNotifyingHost(1.f);
        for(int b=0;b<8;++b) { block.clear(); fx.process(block); }
        check(block.getMagnitude(0,127)==0.f,"bypass fades tails to silence");
        fx.bypass->setValueNotifyingHost(0.f);
        for(int b=0;b<200;++b) {
            block.clear();
            fx.process(block);
            if(block.getMagnitude(0,127)!=0.f) throw std::runtime_error("stale echo after reset");
        }
        check(true,"no stale echo when FX re-enabled");
        for(int i=0;i<Phaz6Effects::count;++i)
            fx.amount[i]->setValueNotifyingHost(fx.amount[i]->convertTo0to1(Phaz6Effects::initial(i)));
        fx.reset();
    }
    using FX=Phaz6Effects;
    auto& inserts=synth->effects;
    auto setFx=[&](int index,int value){
        auto* param=inserts.amount[index];
        param->setValueNotifyingHost(param->convertTo0to1((float)value));
    };
    auto response=[&](int index,int value,float hz,float amplitude) {
        setFx(index,value);
        inserts.reset();
        AudioBuffer<float> signal(2,48000);
        for(int i=0;i<48000;++i) {
            float x=amplitude*std::sin(juce::MathConstants<double>::twoPi*hz*i/48000);
            for(int ch=0;ch<2;++ch) signal.setSample(ch,i,x);
        }
        inserts.process(signal);
        setFx(index,0);
        return signal.getRMSLevel(0,24000,24000)*std::sqrt(2.f)/amplitude;
    };
    for(int i=FX::low;i<=FX::high;++i) {
        float hz=i==FX::low ? 40 : i==FX::mid ? 1500 : 15000;
        check(response(i,-6,hz,.1f)<.56f && response(i,6,hz,.1f)>1.8f,"EQ cut and boost");
    }
    check(response(FX::compressor,100,440,.025f)>1.4f &&
          response(FX::compressor,100,440,.8f)<.8f,"compressor makeup and reduction");
    check(response(FX::phaser,100,600,.2f)<.96f,"phaser comb response");
    inserts.reset();
    auto temp = File::getCurrentWorkingDirectory().getChildFile("test-library");
    temp.createDirectory();
    auto favoritesFile=temp.getChildFile("Favorites.txt");
    check(favoritesFile.replaceWithText("missing.syx#7\nDexed_01.syx#1"),"private favorites fixture");
    synth->dexedCartDir = temp.getChildFile("Cartridges");
    ZipFile zip(File::getCurrentWorkingDirectory().getChildFile("../assets/builtin_pgm.zip"));
    check(zip.uncompressTo(synth->dexedCartDir).wasOk(), "factory banks");
    auto renderMode=SystemStats::getEnvironmentVariable("PHAZ6_RENDER","");
    if(renderMode=="dry" || renderMode=="wet") {
        renderFactory(*synth,temp,renderMode=="dry");
        return 0;
    }
    synth->activeFileCartridge = File();
    synth->setupStartupCart();
    synth->setCurrentProgram(31);
    synth->effects.restore({});
    synth->activeProgram.setName("TEST EDIT");
    AudioParameterInt* factory=nullptr;
    for(auto* param:synth->getParameters())
        if(param->getName(64)=="PHAZ6 Factory Request") factory=dynamic_cast<AudioParameterInt*>(param);
    check(factory && factory->getName(64)=="PHAZ6 Factory Request", "factory parameter");
    auto request = [&](int number) {
        factory->setValueNotifyingHost(factory->convertTo0to1(static_cast<float>(number)));
        for (int tick=0; tick<10; ++tick) synth->serviceFactoryRequest();
        if (factory->get() != 0) throw std::runtime_error("factory request not acknowledged");
    };
    using M=Phaz6Macros;
    for(int n=1;n<=M::maxRoute;++n)
        if(M::encode(M::target(n),M::depth(n))!=n || M::depth(n)==0)
            throw std::runtime_error("invalid macro encoding");
    check(M::target(0)==-1 && M::depth(0)==0,"10692 routes and empty slot");
    M::Snapshot matrix{};
    matrix[0]=50; matrix[1]=1; matrix[2]=M::encode(9,18);
    synth->macros.restore(matrix);
    uint8_t base[156]{}, out[156]{};
    base[100]=52;
    float amount[4]={50,100,0,0};
    M::render(base,out,matrix,amount);
    check(out[100]==61 && base[100]==52,"OP2 level +18 at 50%");
    auto multi=matrix;
    multi[12]=M::encode(9,-99);
    M::render(base,out,multi,amount);
    check(out[100]==0,"sum and clamp low");
    multi[12]=M::encode(9,99);
    M::render(base,out,multi,amount);
    check(out[100]==99,"sum and clamp high");
    auto edited = synth->activeProgram;
    request(1056);
    check(synth->macros.read()==M::Snapshot{},"factory clears macros");
    request(1056); // same select received twice must not replace the edited snapshot
    request(1057);
    request(1057);
    check(synth->getCurrentProgram()==31 && !memcmp(edited.getRawData(),synth->activeProgram.getRawData(),156),
          "restore edited program across banks");
    for (int n : {41, 305, 783, 784, 982}) {
        request(n);
        request(n);
        request(1057);
        check(synth->getCurrentProgram()==31 && !memcmp(edited.getRawData(),synth->activeProgram.getRawData(),156),
              "duplicate bell selection restores name, slot and edit");
    }
    check(synth->macros.read()==matrix,"factory restore macros after repeated bells");
    using Levels=Phaz6Effects::Levels;
    auto levels=[&]{return synth->effects.snapshot().levels;};
    const Levels globalFx{8,17,12,24,1,-4,0,18,39,17,63,49,3};
    const Levels pianoFx{0,5,0,19,0,0,0,7,0,7,36,52,4};
    auto editedFx=pianoFx;
    editedFx.back()=1; // Even a type-only edit must prevent duplicate suppression.
    synth->effects.recall({globalFx});
    request(33);
    check(levels()==pianoFx && inserts.amount[FX::pluck]->get()==80,"MCP piano FX and Pluck");
    request(33);
    request(1057);
    check(levels()==globalFx && synth->macros.read()==matrix,"duplicate MCP request restores FX and macros");
    request(33);
    synth->effects.recall({editedFx});
    request(33);
    check(levels()==pianoFx,"reselect resets edited Keys FX");
    request(1057);
    check(levels()==editedFx,"restore edited Keys FX");
    setFx(FX::pluck,42);
    request(33);
    check(inserts.amount[FX::pluck]->get()==80,"PIANO 3 factory Pluck");
    request(1057);
    check(inserts.amount[FX::pluck]->get()==42,"restore Pluck after selection");
    MemoryBlock savedKeys;
    synth->getStateInformation(savedKeys);
    request(34);
    request(1);
    auto firstFx=levels();
    check(firstFx!=globalFx && firstFx[FX::harm]>0,"non-Keys loads its own FX");
    synth->setStateInformation(savedKeys.getData(),(int)savedKeys.getSize());
    check(levels()==editedFx && inserts.amount[FX::pluck]->get()==42,"saved project retains edited Keys FX and Pluck");
    request(1);
    check(levels()==firstFx,"new selection after project restore");
    int matched=0, plucked=0;
    std::array<int,5> modes{};
    for (int bank=0;bank<33;++bank) {
        auto file = bank==0 ? String("Dexed_01.syx") : "SynprezFM_"+String(bank).paddedLeft('0',2)+".syx";
        Cartridge expected;
        if (expected.load(synth->dexedCartDir.getChildFile(file))!=0) throw std::runtime_error("bank missing");
        for (int slot=0;slot<32;++slot) {
            request(1+bank*32+slot);
            auto voice=expected.unpackProgram(slot);
            auto* packed=expected.getRawVoice()+slot*128;
            auto* preset=FactoryEffects::lookup(packed);
            if(!preset || levels()!=preset->levels || levels()[FX::harm]<=0
                || inserts.amount[FX::pluck]->get()!=preset->decay)
                throw std::runtime_error("factory FX mismatch");
            if(preset->decay>0) ++plucked;
            ++modes.at(levels().back());
            if(auto* old=KeysEffects::lookup(packed)) {
                ++matched;
                if(!std::equal(old->begin(),old->end(),preset->levels.begin()))
                    throw std::runtime_error("legacy Keys mix changed");
            }
            if (synth->getCurrentProgram()!=slot || memcmp(voice.getRawData(),synth->activeProgram.getRawData(),156)
                || memcmp(expected.getRawVoice(),synth->currentCart.getRawVoice(),4096))
                throw std::runtime_error("factory voice mismatch");
        }
    }
    check(true, "all 1056 factory requests and complete bank contents");
    check(plucked==543,"543 Pluck decays and 513 explicit resets");
    check(matched==85,"original 85 Keys mixes preserved");
    check(*std::min_element(modes.begin(),modes.end())>0,"all five Harmonizer modes used");
    std::array<char,128> unknown{};
    check(!FactoryEffects::lookup(unknown.data()),"unknown SYX has no factory settings");
    synth->setupStartupCart();
    synth->setCurrentProgram(31);
    synth->effects.restore({});
    synth->activeProgram.setName("TEST EDIT");
    std::unique_ptr<AudioProcessorEditor> editor(synth->createEditor());
    PresetBrowser* browser = nullptr;
    for (auto* parent : editor->getChildren())
        for (auto* child : parent->getChildren())
            if (auto* b = dynamic_cast<PresetBrowser*>(child)) browser = b;
    check(browser && browser->getHeight()==54, "bar");
    auto click = [&](String label) {
        for (auto* child : browser->getChildren())
            if (auto* b = dynamic_cast<TextButton*>(child); b && b->getButtonText()==label) {
                b->onClick(); return;
            }
        throw std::runtime_error("missing button");
    };
    auto snapshot = [&](String file) {
        auto img = editor->createComponentSnapshot(editor->getLocalBounds());
        MemoryOutputStream out;
        check(PNGImageFormat().writeImageToStream(img,out), "render UI");
        check(temp.getChildFile(file).replaceWithData(out.getData(),out.getDataSize()), "save snapshot");
    };
    synth->macros.restore(matrix);
    snapshot("bar.png");
    click("FX");
    EffectsPanel* effectsPanel=nullptr;
    for(auto* child:browser->getChildren())
        if(auto* e=dynamic_cast<EffectsPanel*>(child)) effectsPanel=e;
    check(effectsPanel && effectsPanel->isVisible(),"FX panel");
    const int example[FX::count]={20,35,22,29,-3,2,4,38,45,44,68,30,50};
    for(int i=0;i<FX::count;++i) {
        auto* knob=dynamic_cast<Slider*>(effectsPanel->getChildComponent(i));
        check(knob && knob->getValue()==FX::initial(i),"FX initial value");
        knob->setValue(example[i],sendNotificationSync);
        check(synth->effects.amount[i]->get()==example[i],"FX knob to host");
    }
    snapshot("effects.png");
    auto savedMix=levels();
    const auto savedMatrix=synth->macros.read();
    auto stageButton=[&](int stage) -> TextButton& {
        for(auto* c:effectsPanel->getChildren())
            if(c->getName()=="Bypass "+String(FX::stageNames[stage])) return dynamic_cast<TextButton&>(*c);
        throw std::runtime_error("missing stage bypass");
    };
    for(int i=0;i<FX::stageCount;++i) {
        auto& b=stageButton(i);
        b.onClick();
        check(b.getToggleState() && inserts.stageBypass[i]->get(),"FM LAB stage bypass");
    }
    for(int i:{FX::Drive,FX::Comp,FX::Chorus,FX::Reverb,FX::Pluck}) stageButton(i).onClick();
    snapshot("individual-bypass.png");
    click("FX ON");
    check(inserts.bypass->get() && effectsPanel->isVisible(),"bypass without closing FX");
    snapshot("bypass.png");
    click("EXPERT");
    check(effectsPanel->isVisible(),"FX available in EXPERT");
    click("FX OFF");
    check(!inserts.bypass->get() && levels()==savedMix && synth->macros.read()==savedMatrix,
          "EXPERT restores all FX and macros");
    for(int i=0;i<FX::stageCount;++i) {
        auto& b=stageButton(i);
        bool off=i==FX::EQ || i==FX::Phaser || i==FX::Delay || i==FX::Harm;
        check(b.getToggleState()==off && inserts.stageBypass[i]->get()==off,"global preserves individual bypass");
        if(off) b.onClick();
        check(!inserts.stageBypass[i]->get(),"EXPERT enables stage");
    }
    inserts.stageBypass[FX::Delay]->setValueNotifyingHost(1.f);
    effectsPanel->select(0);
    check(stageButton(FX::Delay).getToggleState(),"host to bypass button");
    stageButton(FX::Delay).onClick();
    snapshot("effects-expert.png");
    for(int i=0;i<FX::count;++i) {
        setFx(i,FX::initial(i));
        check(dynamic_cast<Slider*>(effectsPanel->getChildComponent(i))->getValue()==FX::initial(i),"host to FX knob");
    }
    click("FM LAB");
    click("FX");
    check(browser->getHeight()==54 && !effectsPanel->isVisible(),"close effects");
    inserts.bypass->setValueNotifyingHost(1.f);
    inserts.stageBypass[FX::EQ]->setValueNotifyingHost(1.f);
    browser->syncView();
    click("Browse");
    TextEditor* search = nullptr;
    Array<ListBox*> lists;
    for (auto* c : browser->getChildren()) {
        if (auto* t=dynamic_cast<TextEditor*>(c)) search=t;
        if (auto* l=dynamic_cast<ListBox*>(c)) lists.add(l);
    }
    check(search && lists.size()==3 && lists[2]->getListBoxModel()->getNumRows()==1056, "3 columns / 1056 voices");
    snapshot("browser.png");
    auto selectRow=[&](int column,int row) {
        auto* list=lists[column];
        MouseEvent e(Desktop::getInstance().getMainMouseSource(),{120.f,12.f},ModifierKeys::leftButtonModifier,
                     0,0,0,0,0,list,list,Time::getCurrentTime(),{120,12},Time::getCurrentTime(),1,false);
        list->getListBoxModel()->listBoxItemClicked(row,e);
    };
    selectRow(1,4);
    check(lists[2]->getListBoxModel()->getNumRows()==85,"Keys category count");
    for(int i=0;i<85;++i) {
        selectRow(2,i);
        if(levels()[FX::harm]<=0)
            throw std::runtime_error("missing browser Keys FX");
    }
    check(inserts.bypass->get() && inserts.stageBypass[FX::EQ]->get(),"bypass persists while browsing Keys");
    inserts.stageBypass[FX::EQ]->setValueNotifyingHost(0.f);
    click("FX OFF");
    check(!inserts.bypass->get(),"FX on from preset browser");
    click("Cancel");
    check(levels()==FactoryEffects::neutral,"cancel clears preset FX");
    click("Browse");
    auto toggleRow=[&](int row,int score=1) {
        auto* list=lists[2];
        MouseEvent event(Desktop::getInstance().getMainMouseSource(),{14.f+19*(score-1),12},ModifierKeys::leftButtonModifier,
                         0,0,0,0,0,list,list,Time::getCurrentTime(),{16,12},Time::getCurrentTime(),1,false);
        list->getListBoxModel()->listBoxItemClicked(row,event);
    };
    auto favoritesButton=[&](int count) {click(String::charToString(0x2605)+"  Favorites  "+String(count));};
    ComboBox* minimum=nullptr;
    for(auto* child:browser->getChildren())
        if(auto* combo=dynamic_cast<ComboBox*>(child)) minimum=combo;
    check(minimum && minimum->getNumItems()==6,"all ratings and five thresholds");
    auto threshold=[&](int n){ minimum->setSelectedId(n+1,sendNotificationSync); };
    auto count=[&]{return lists[2]->getListBoxModel()->getNumRows();};
    threshold(5);
    check(count()==1,"legacy favorite reads as five stars");
    toggleRow(0,5);
    check(count()==0,"remove legacy by clicking fifth star");
    threshold(0);
    for(int n=1;n<=5;++n) toggleRow(n-1,n);
    for(int n=1;n<=5;++n) {
        threshold(n);
        check(count()==6-n,"minimum star filter");
    }
    threshold(0);
    snapshot("ratings.png");
    check(synth->getCurrentProgram()==31 && synth->macros.read()==matrix &&
          synth->activeProgram.getName().trim()=="TEST EDIT","star without loading a voice");
    click("Cancel");
    click("Browse");
    favoritesButton(5);
    check(count()==5,"all five ratings survive reopening");
    threshold(4);
    check(count()==2,"favorites and four-star threshold");
    threshold(0);
    toggleRow(0,4);
    threshold(4);
    check(count()==3,"re-rate one to four");
    threshold(0);
    snapshot("favorites.png");
    search->setText("no-such-voice",false); search->onTextChange();
    check(lists[2]->getListBoxModel()->getNumRows()==0,"search within favorites");
    search->setText("",false); search->onTextChange();
    for(int n=5;n>=2;--n) toggleRow(n-1,n);
    toggleRow(0,4);
    check(lists[2]->getListBoxModel()->getNumRows()==0 && favoritesFile.loadFileAsString()=="missing.syx#7",
          "unstar without losing unavailable banks");
    favoritesButton(0);
    click(">");
    check(synth->getCurrentProgram()==0 && synth->activeFileCartridge.getFileName()=="SynprezFM_01.syx","bank boundary");
    check(levels()==pianoFx && inserts.amount[FX::pluck]->get()==80,"browser piano FX and Pluck");
    browser->keyPressed(KeyPress(KeyPress::escapeKey));
    check(inserts.amount[FX::pluck]->get()==0,"browser cancel restores Pluck");
    check(synth->macros.read()==matrix,"browser cancel restores macros");
    check(synth->getCurrentProgram()==31 && synth->activeProgram.getName().trim()=="TEST EDIT", "restore edited voice");
    click("Browse");
    search->setText("SynprezFM_02",false); search->onTextChange();
    check(lists[2]->getListBoxModel()->getNumRows()==32, "bank search");
    search->keyPressed(KeyPress(KeyPress::downKey));
    check(synth->activeFileCartridge.getFileName()=="SynprezFM_02.syx", "filtered navigation");
    click("Rate 3");
    check(temp.getChildFile("Favorites.txt").loadFileAsString().contains("SynprezFM_02"),"favorite");
    check(favoritesFile.loadFileAsString().contains("#0\t3"),"header saves three stars");
    click("Rate 5");
    check(!favoritesFile.loadFileAsString().contains("#0\t3"),"header changes rating");
    click("Rate 5");
    check(favoritesFile.loadFileAsString()=="missing.syx#7","header clears rating");
    click("Preview");
    check(synth->keyboardState.isNoteOn(1,60),"audition");
    click("Use preset");
    check(!synth->keyboardState.isNoteOn(1,60) && synth->getCurrentProgram()==0,"commit and note off");
    click("Browse");
    search->setText("no-such-voice",false); search->onTextChange();
    click("Random");
    check(lists[2]->getListBoxModel()->getNumRows()==0,"empty result");
    click("Cancel");
    FmLab* lab = nullptr;
    for (auto* c : browser->getParentComponent()->getChildren())
        if (auto* pane = dynamic_cast<FmLab*>(c)) lab=pane;
    check(lab && lab->isVisible(), "default lab view");
    click("EXPERT");
    check(!lab->isVisible() && synth->expertView->get(), "expert button updates host");
    auto hostView = [&](bool expert) {
        auto macrosBefore=synth->macros.read();
        auto voiceBefore=synth->activeProgram;
        synth->expertView->setValueNotifyingHost(expert ? 1.0f : 0.0f);
        dynamic_cast<DexedAudioProcessorEditor&>(*editor).timerCallback();
        check(lab->isVisible()!=expert && macrosBefore==synth->macros.read()
              && !memcmp(voiceBefore.getRawData(),synth->activeProgram.getRawData(),156),
              "host switches view without voice or macro changes");
    };
    hostView(false);
    hostView(true);
    click("FM LAB");
    auto labClick = [&](String name) {
        for (auto* child : lab->getChildren())
            if (auto* b=dynamic_cast<TextButton*>(child); b && b->getButtonText()==name) {
                b->onClick(); return;
            }
        throw std::runtime_error("missing lab control");
    };
    auto setSlider=[&](String id,int v) {
        for (auto* child : lab->getChildren())
            if(auto* s=dynamic_cast<Slider*>(child);s && s->getName()==id) {
                s->setValue(v,sendNotificationSync);
                check(synth->parameters.getRawParameterValue(id)->load()==v,id.toRawUTF8());
                return;
            }
        throw std::runtime_error("missing lab slider");
    };
    for (int a=1;a<=32;++a) {
        LabRouting r(a);
        if(!r.carriers || r.feedback<0) throw std::runtime_error("missing output or feedback");
        for(int i=0;i<6;++i) {
            bool used=false;
            for(int mask:r.inputs) if(mask&(1<<i)) used=true;
            if(used==r.carrier(i)) throw std::runtime_error("disconnected operator");
        }
    }
    check(LabRouting(5).carriers==21 && LabRouting(32).carriers==63 && LabRouting(16).carriers==1, "32 routings and carrier masks");
    for(int i=0;i<6;++i) {
        labClick("OP "+String(i+1));
        setSlider(IDs::frequencyFine.op(i).name,10+i);
        setSlider(IDs::outputLevel.op(i).name,72+i);
        setSlider(IDs::egRate.op(i).idx(1).name,50+i);
        setSlider(IDs::egLevel.op(i).idx(1).name,65+i);
    }
    for(auto* c:lab->getChildren())
        if(auto* menu=dynamic_cast<ComboBox*>(c);menu && menu->getNumItems()==32)
            menu->setSelectedId(5,sendNotificationSync);
    check(synth->activeProgram.getRawData()[134]==4,"algorithm selection");
    labClick("OP 2");
    synth->setRateAndBufferSizeDetails(48000,128);
    synth->prepareToPlay(48000,128);
    MemoryBlock before,after;
    synth->getStateInformation(before);
    auto audition=[&](const char* name){
        labClick(String::fromUTF8(name));
        MidiBuffer events;
        AudioBuffer<float> block(2,128);
        std::vector<float> output;
        for(int b=0;b<800;++b){
            block.clear();
            synth->processBlock(block,events);
            auto* in=block.getReadPointer(0);
            output.insert(output.end(),in,in+128);
            if(b==20) lab->refreshDisplay();
        }
        check(std::all_of(output.begin(),output.end(),[](float v){return std::isfinite(v);}) &&
              *std::max_element(output.begin(),output.end())>.001f, name);
        check(synth->labRemaining<=0,"bounded preview");
        return output;
    };
    auto a=audition("A   変調なし");
    auto b=audition("B   今の音");
    check(a!=b,"different dry and FM audio");
    synth->getStateInformation(after);
    check(before==after,"A/B preserves state");
    snapshot("lab.png");
    synth->macros.restore(matrix);
    labClick("MACROS");
    lab->refreshDisplay();
    snapshot("macros.png");
    auto changed=audition("B   今の音");
    check(changed!=b && synth->labPatch[100]==synth->activeProgram.getRawData()[100]+9,"effective preview");
    MacroPanel* panel=nullptr;
    Array<MacroHandle*> handles;
    for(auto* child:lab->getChildren()) {
        if(auto* m=dynamic_cast<MacroPanel*>(child)) panel=m;
        if(auto* h=dynamic_cast<MacroHandle*>(child)) handles.add(h);
    }
    check(panel && handles.size()==4,"four macro drag handles");
    panel->setVisible(false);
    auto drag=[&](MacroHandle& src,Point<int> dest,bool shift=false,bool cancel=false,const char* shot=nullptr) {
        auto start=src.getLocalBounds().getCentre().toFloat();
        auto end=src.getLocalPoint(lab,dest).toFloat();
        auto event=[&](Point<float> pos,bool moved,bool release){
            return MouseEvent(Desktop::getInstance().getMainMouseSource(),pos,
                ModifierKeys((release?0:ModifierKeys::leftButtonModifier)|(shift?ModifierKeys::shiftModifier:0)),
                0,0,0,0,0,&src,&src,Time::getCurrentTime(),start,Time::getCurrentTime(),1,moved);
        };
        auto previous=synth->macros.read();
        src.mouseDown(event(start,false,false));
        src.mouseDrag(event(end,true,false));
        if(shot) snapshot(shot);
        if(previous!=synth->macros.read()) throw std::runtime_error("write before release");
        if(cancel) src.keyPressed(KeyPress(KeyPress::escapeKey));
        src.mouseUp(event(end,true,true));
        lab->refreshDisplay();
    };
    synth->effects.recall({FactoryEffects::neutral});
    auto beforeFxDrag=synth->macros.read();
    click("FX");
    check(browser->macroHandles[0].isVisible(),"FM LAB exposes FX macro handles");
    const int column[FX::count]={0,6,7,8,1,2,3,4,5,0,1,2,8};
    auto fxPoint=[&](int i){return Point<int>(53+95*column[i],i<FX::harm ? 78 : 266);};
    for(int mode=0;mode<2;++mode) {
        click(mode ? "EXPERT" : "FM LAB");
        for(int m=0;m<4;++m) {
            synth->macros.restore(beforeFxDrag);
            for(int i=0;i<FX::count;++i) {
                drag(browser->macroHandles[m],fxPoint(i));
                if(synth->macros.read()[M::fxIndex(m,i)]!=(FX::isEq(i)?3:20))
                    throw std::runtime_error("incorrect FX destination");
            }
            check(effectsPanel->activeMacro()==m,"13 FX destinations for selected macro");
        }
    }
    synth->macros.restore(beforeFxDrag);
    setFx(FX::reverb,17);
    drag(browser->macroHandles[0],fxPoint(FX::reverb),false,true);
    drag(browser->macroHandles[0],{14,140});
    check(synth->macros.read()==beforeFxDrag,"FX escape and outside");
    drag(browser->macroHandles[0],fxPoint(FX::reverb),false,false,"fx-drag.png");
    drag(browser->macroHandles[0],fxPoint(FX::low),true);
    drag(browser->macroHandles[0],fxPoint(FX::chorus));
    drag(browser->macroHandles[0],fxPoint(FX::reverb),true);
    auto modFx=synth->macros.read();
    check(modFx[M::fxIndex(0,FX::reverb)]==20 && modFx[M::fxIndex(0,FX::low)]==-3,
          "duplicate FX drop preserved and shift negative");
    check(modFx[2]==beforeFxDrag[2],"FX keeps OP assignment");
    auto fxSlider=[&](String name)->Slider& {
        for(auto* c:effectsPanel->getChildren()) if(c->getName()==name) return dynamic_cast<Slider&>(*c);
        throw std::runtime_error("missing FX slider");
    };
    fxSlider("Depth Reverb").setValue(36,sendNotificationSync);
    fxSlider("FX Macro").setValue(75,sendNotificationSync);
    modFx=synth->macros.read();
    check(FX::effective(FX::reverb,17,modFx)==44 && inserts.amount[FX::reverb]->get()==17,
          "FX depth and amount edit without base mutation");
    browser->syncView();
    snapshot("fx-macro.png");
    click("FM LAB");
    snapshot("fx-macro-lab.png");
    browser->macroHandles[1].onClick();
    check(effectsPanel->activeMacro()==1,"click selects FX macro");
    drag(browser->macroHandles[1],fxPoint(FX::reverb),true);
    synth->macros.set(10,100);
    check(FX::effective(FX::reverb,17,synth->macros.read())==24,"multiple FX macros combine");
    browser->macroHandles[0].onClick();
    fxSlider("Depth Reverb").setValue(0,sendNotificationSync);
    check(synth->macros.read()[M::fxIndex(0,FX::reverb)]==0,"clear single FX link");
    synth->macros.restore(modFx);
    click("Browse");
    click(">");
    check(synth->macros.read()==M::Snapshot{},"factory clears FX assignments");
    click("Cancel");
    check(synth->macros.read()==modFx,"browser cancel restores FX assignments");
    request(33);
    request(1057);
    check(synth->macros.read()==modFx,"MCP restore keeps FX assignments");
    setFx(FX::reverb,0);
    synth->macros.restore(beforeFxDrag);
    drag(*handles[1],{220,197},false,false,"drag-level.png");
    check(panel->isVisible() && synth->macros.read()[12]==M::encode(9,10),"M2 to OP2 level");
    drag(panel->handle(1),{370,435},true,false,"drag-rate.png");
    check(synth->macros.read()[13]==M::encode(11,-10),"Assign M2 to OP2 Rate 2 negative");
    snapshot("drop.png");
    auto saved=synth->macros.read();
    drag(*handles[1],{220,197},true);
    drag(*handles[3],{500,485},false,true);
    drag(*handles[3],{5,5});
    check(synth->macros.read()==saved && panel->getAlpha()==1.f,"duplicate, escape, outside");
    for(int op=0;op<6;++op) {
        labClick("OP "+String(op+1));
        for(int field=0;field<9;++field) {
            synth->macros.restore({});
            int m=(op+field)%4;
            Point<int> dest=field==0 ? Point<int>(78+142*op,197)
                : Point<int>(291+82*((field-1)%4),field<5?436:486);
            drag(*handles[m],dest);
            if(M::target(synth->macros.read()[10*m+2])!=op*9+field)
                throw std::runtime_error("wrong OP or envelope destination");
        }
    }
    check(true,"54 drag targets across all four macros");
    M::Snapshot filled{};
    for(int j=0;j<8;++j) filled[2+j]=M::encode(j,-24);
    synth->macros.restore(filled);
    drag(*handles[0],{220,197});
    check(synth->macros.read()==filled,"full slots never overwritten");
    synth->macros.restore({});
    drag(*handles[1],{220,197});
    auto labEdit=synth->macros.read();
    click("EXPERT");
    ExpertMacros* expert=nullptr;
    OperatorEditor* op1=nullptr;
    auto* frame=browser->getParentComponent();
    for(auto* child:frame->getChildren()) {
        if(auto* e=dynamic_cast<ExpertMacros*>(child)) expert=e;
        if(auto* op=dynamic_cast<OperatorEditor*>(child); op && op->getTitle()=="Operator 1") op1=op;
    }
    check(expert && op1 && expert->isVisible() && browser->macroHandles[0].isVisible(),"expert handles visible");
    check(frame->getComponentAt(264,147)==&op1->macroControl(0),"expert overlay passes through to output knob");
    snapshot("expert.png");
    drag(browser->macroHandles[1],{264,93},true,false,"expert-drag.png");
    auto both=synth->macros.read();
    check(both[12]==labEdit[12] && both[13]==M::encode(0,-10),"expert extends FM LAB assignment");
    snapshot("expert-drop.png");
    MacroPanel* drawer=nullptr;
    for(auto* child:expert->getChildren())
        if(auto* m=dynamic_cast<MacroPanel*>(child)) drawer=m;
    check(drawer && drawer->isVisible(),"expert depth editor");
    drag(drawer->handle(1),{684,404},true);
    check(synth->macros.read()[14]==M::encode(49,-10),"expert Assign to OP6 Rate4");
    auto expertEdit=synth->macros.read();
    click("FM LAB");
    handles[1]->onClick();
    check(panel->isVisible() && !drawer->isVisible() && !browser->macroHandles[1].isVisible()
          && expertEdit==synth->macros.read(),"FM LAB receives expert edits");
    drag(*handles[1],{220,197},true);
    check(expertEdit==synth->macros.read(),"cross-view duplicate preserved");
    click("EXPERT");
    for(int op=0;op<6;++op) {
        for(int field=0;field<9;++field) {
            synth->macros.restore({});
            int m=(op+field)%4;
            // Physical knob centres in EXPERT, independent of the target binding.
            int x=2+288*(op%3)+(field==0 ? 262 : 22+28*((field-1)%4));
            int y=1+218*(op/3)+(field==0 ? 93 : field<5 ? 186 : 145);
            drag(browser->macroHandles[m],{x,y},true);
            if(synth->macros.read()[10*m+2]!=M::encode(op*9+field,-10))
                throw std::runtime_error("expert knob mismatch");
        }
    }
    check(true,"EXPERT 54 knob destinations");
    auto savedExpert=synth->macros.read();
    drag(browser->macroHandles[2],{264,94},false,true);
    drag(browser->macroHandles[2],{65,42});
    op1->setAdsrMode(true);
    drag(browser->macroHandles[2],{24,146});
    op1->setAdsrMode(false);
    check(synth->macros.read()==savedExpert,"expert cancel, unsupported and disabled knobs");
    click("Browse");
    check(!drawer->isVisible() && !browser->macroHandles[0].isVisible(),"preset browser closes drawer");
    click("Cancel");
    check(browser->macroHandles[0].isVisible(),"restore expert toolbar");
    M::Snapshot visual{};
    visual[0]=65; visual[1]=1;
    visual[2]=M::encode(9,-48); visual[3]=M::encode(11,43); visual[4]=M::encode(15,-39);
    visual[10]=50; visual[12]=M::encode(9,17); visual[13]=M::encode(0,24);
    synth->macros.restore(visual);
    MacroDisplay view(*synth);
    auto diff=view.data[9];
    check(diff.low==jmax(0,diff.base-48) && diff.high==jmin(99,diff.base+17)
          && diff.now==jmax(0,diff.base-23) && diff.mask==3,"combined range and signed delta");
    auto noMotion=visual;
    noMotion[0]=noMotion[10]=0;
    synth->macros.restore(noMotion);
    auto rest=MacroDisplay(*synth).data[9];
    check(rest.delta()==0 && rest.low==diff.low && rest.high==diff.high,"zero retains mapped range");
    synth->macros.restore(visual);
    snapshot("expert-delta.png");
    click("FM LAB");
    labClick("OP 2");
    lab->refreshDisplay();
    snapshot("lab-delta.png");
    handles[0]->onClick();
    snapshot("macro-delta.png");
    check(synth->macros.read()==visual,"readouts leave macro parameters unchanged");
    // Every Keys preset has a stereo effect. The FM core itself is mono.
    FileOutputStream keysAudio(temp.getChildFile("keys.f32"));
    keysAudio.setPosition(0);
    keysAudio.truncate();
    int rendered=0;
    for(int n=1;n<=1056;++n) {
        request(n);
        if(!KeysEffects::lookup(synth->currentCart.getRawVoice()+128*synth->getCurrentProgram())) continue;
        AudioBuffer<float> audio(2,128);
        MidiBuffer notes;
        float width=0.f;
        for(int block=0;block<300;++block) {
            audio.clear();
            notes.clear();
            if(block==0) notes.addEvent(MidiMessage::noteOn(1,60,(uint8_t)90),0);
            if(block==120) notes.addEvent(MidiMessage::noteOff(1,60),0);
            synth->processBlock(audio,notes);
            for(int ch=0;ch<2;++ch)
                if(!keysAudio.write(audio.getReadPointer(ch),128*sizeof(float)))
                    throw std::runtime_error("Keys render write failed");
            for(int j=0;j<128;++j) {
                float diff=std::abs(audio.getSample(0,j)-audio.getSample(1,j));
                if(!std::isfinite(diff)) throw std::runtime_error("invalid Keys output");
                width=std::max(width,diff);
            }
        }
        if(width<1.e-7f) throw std::runtime_error("silent Keys FX at request "+std::to_string(n));
        ++rendered;
    }
    check(rendered==85,"all 85 Keys render with stereo FX");
    panel->setVisible(false);
    request(33);
    browser->sync();
    click("FX");
    setFx(FX::pluck,55);
    setFx(FX::harm,42);
    setFx(FX::width,74);
    setFx(FX::strength,38);
    synth->effects.harmType->setValueNotifyingHost(.5f);
    drag(browser->macroHandles[0],fxPoint(FX::harm));
    drag(browser->macroHandles[0],fxPoint(FX::width));
    fxSlider("FX Macro").setValue(65,sendNotificationSync);
    synth->labRequest.store(60);
    AudioBuffer<float> demo(2,128);
    MidiBuffer empty;
    auto& scope=synth->harmonizer.scope;
    for(int b=0;b<80;++b) {
        demo.clear();
        synth->processBlock(demo,empty);
        if(b<72 && scope.ready.load()) effectsPanel->select(0);
    }
    check(scope.ready.load() && std::any_of(scope.added.begin(),scope.added.end(),
          [](float v){return std::abs(v)>1.e-5f;}),"FM LAB preview includes harmonizer partials");
    effectsPanel->select(0);
    browser->syncView();
    snapshot("harmonizer.png");
    click("EXPERT");
    snapshot("harmonizer-expert.png");
    click("FX");
    check(!scope.open.load(),"closed harmonizer stops display capture");
    synth->releaseResources();
}
