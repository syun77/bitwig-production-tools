// Run against a private copy of the factory library, never the user's favorites.
#include "ui/PluginEditor.h"
#include "ui/PresetBrowser.h"
#include "ui/FmLab.h"
#include <iostream>

static void check(bool ok, const char* what) {
    if (!ok) throw std::runtime_error(what);
    std::cout << "PASS " << what << std::endl;
}

int main() {
    ScopedJuceInitialiser_GUI gui;
    auto synth = std::make_unique<DexedAudioProcessor>();
    auto temp = File::getCurrentWorkingDirectory().getChildFile("test-library");
    synth->dexedCartDir = temp.getChildFile("Cartridges");
    ZipFile zip(File::getCurrentWorkingDirectory().getChildFile("../assets/builtin_pgm.zip"));
    check(zip.uncompressTo(synth->dexedCartDir).wasOk(), "factory banks");
    synth->activeFileCartridge = File();
    synth->setupStartupCart();
    synth->setCurrentProgram(31);
    synth->activeProgram.setName("TEST EDIT");
    auto* factory = dynamic_cast<AudioParameterInt*>(synth->getParameters().getLast());
    check(factory && factory->getName(64)=="PHAZ6 Factory Request", "factory parameter");
    auto request = [&](int number) {
        factory->setValueNotifyingHost(factory->convertTo0to1(static_cast<float>(number)));
        synth->serviceFactoryRequest();
        if (factory->get() != 0) throw std::runtime_error("factory request not acknowledged");
    };
    auto edited = synth->activeProgram;
    request(1056);
    request(1057);
    check(synth->getCurrentProgram()==31 && !memcmp(edited.getRawData(),synth->activeProgram.getRawData(),156),
          "restore edited program across banks");
    for (int bank=0;bank<33;++bank) {
        auto file = bank==0 ? String("Dexed_01.syx") : "SynprezFM_"+String(bank).paddedLeft('0',2)+".syx";
        Cartridge expected;
        if (expected.load(synth->dexedCartDir.getChildFile(file))!=0) throw std::runtime_error("bank missing");
        for (int slot=0;slot<32;++slot) {
            request(1+bank*32+slot);
            auto voice=expected.unpackProgram(slot);
            if (synth->getCurrentProgram()!=slot || memcmp(voice.getRawData(),synth->activeProgram.getRawData(),156)
                || memcmp(expected.getRawVoice(),synth->currentCart.getRawVoice(),4096))
                throw std::runtime_error("factory voice mismatch");
        }
    }
    check(true, "all 1056 factory requests and complete bank contents");
    synth->setupStartupCart();
    synth->setCurrentProgram(31);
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
    snapshot("bar.png");
    click("Browse presets");
    TextEditor* search = nullptr;
    Array<ListBox*> lists;
    for (auto* c : browser->getChildren()) {
        if (auto* t=dynamic_cast<TextEditor*>(c)) search=t;
        if (auto* l=dynamic_cast<ListBox*>(c)) lists.add(l);
    }
    check(search && lists.size()==3 && lists[2]->getListBoxModel()->getNumRows()==1056, "3 columns / 1056 voices");
    snapshot("browser.png");
    click(">");
    check(synth->getCurrentProgram()==0 && synth->activeFileCartridge.getFileName()=="SynprezFM_01.syx","bank boundary");
    browser->keyPressed(KeyPress(KeyPress::escapeKey));
    check(synth->getCurrentProgram()==31 && synth->activeProgram.getName().trim()=="TEST EDIT", "restore edited voice");
    click("Browse presets");
    search->setText("SynprezFM_02",false); search->onTextChange();
    check(lists[2]->getListBoxModel()->getNumRows()==32, "bank search");
    search->keyPressed(KeyPress(KeyPress::downKey));
    check(synth->activeFileCartridge.getFileName()=="SynprezFM_02.syx", "filtered navigation");
    click("Star");
    check(temp.getChildFile("Favorites.txt").loadFileAsString().contains("SynprezFM_02"),"favorite");
    click("Starred");
    click("Preview");
    check(synth->keyboardState.isNoteOn(1,60),"audition");
    click("Use preset");
    check(!synth->keyboardState.isNoteOn(1,60) && synth->getCurrentProgram()==0,"commit and note off");
    click("Browse presets");
    search->setText("no-such-voice",false); search->onTextChange();
    click("Random");
    check(lists[2]->getListBoxModel()->getNumRows()==0,"empty result");
    click("Cancel");
    FmLab* lab = nullptr;
    for (auto* c : browser->getParentComponent()->getChildren())
        if (auto* pane = dynamic_cast<FmLab*>(c)) lab=pane;
    check(lab && lab->isVisible(), "default lab view");
    click("EXPERT");
    check(!lab->isVisible(), "expert view");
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
    synth->releaseResources();
}
