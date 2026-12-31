// PHAZ6 FM Lab — GPL-3.0
#pragma once
#include "PluginProcessor.h"
#include "parameter/Model.h"
#include <juce_dsp/juce_dsp.h>

// Display order is OP1..6. The DX engine evaluates OP6 first. An additive
// intermediate bus can have multiple writers, or feed multiple readers.
struct LabRouting {
    int inputs[6]{}, carriers = 0, feedback = -1, feedbackEnd = -1;
    explicit LabRouting(int algorithm) {
        int bus[3]{};
        auto& ops = FmCore::routing(algorithm - 1).ops;
        for (int i=5; i>=0; --i) {
            int flags=ops[5-i], out=flags&3;
            inputs[i] = bus[(flags>>4)&3];
            if (!out) carriers |= 1<<i;
            else bus[out] = (flags & OUT_BUS_ADD ? bus[out] : 0) | (1<<i);
            if (flags & FB_IN) feedback=i;
            if (flags & FB_OUT) feedbackEnd=i;
        }
    }
    bool carrier(int i) const { return (carriers & (1<<i)) != 0; }
};

class FmLab final : public Component, private Timer {
    using SA = AudioProcessorValueTreeState::SliderAttachment;
    using BA = AudioProcessorValueTreeState::ButtonAttachment;
    struct Fader : Slider {
        std::unique_ptr<SA> link;
        void bind(DexedApvts& tree, const MetaParameterID& id) {
            link.reset();
            setName(id.name);
            setTitle(id.displayName());
            link = std::make_unique<SA>(tree, id.name, *this);
        }
    };
    const Colour base{0xff11191f}, face{0xff202d35}, screen{0xff10191f}, line{0xff35444e},
                 white{0xfff2f4f2}, muted{0xffb3c3cc}, mod{0xffffa36b}, car{0xff68e3c9};
    DexedAudioProcessor& synth;
    DexedApvts& tree;
    LookAndFeel_V4 theme;
    TextButton reload, lessons[3], nodes[6], power[6], mode, dry, wet;
    ComboBox algo, key;
    Fader level[6], coarse, fine, detune, feedback, rates[4], levels[4];
    std::unique_ptr<BA> switches[6], modeLink;

    int selected=1, lesson=0;
    LabRouting route{1};
    int lastAlgorithm=0;
    juce::dsp::FFT fft{11};
    std::array<float,4096> bins{};
    std::array<float,2048> samples{};
    bool measured=false;
    int value(const MetaParameterID& id) const {
        return roundToInt(tree.getRawParameterValue(id.name)->load());
    }
    Colour colour(int i) const { return route.carrier(i) ? car : mod; }
    static String jp(const char* s) { return String::fromUTF8(s); }
    String freq(int i) const {
        int c=value(IDs::frequencyCoarse.op(i)), f=value(IDs::frequencyFine.op(i));
        if (value(IDs::mode.op(i))) return String(std::pow(10.,(c&3)+f*.01),1)+" Hz";
        return String::fromUTF8("× ")+String((c ? (double)c : .5)*(1+f*.01),2);
    }
    void button(TextButton& b, String text, int x,int y,int w,int h,std::function<void()> action) {
        addAndMakeVisible(b);
        b.setBounds(x,y,w,h);
        b.setButtonText(text);
        b.setColour(TextButton::buttonColourId,face);
        b.setColour(TextButton::textColourOffId,white);
        b.setColour(TextButton::textColourOnId,base);
        b.setColour(TextButton::buttonOnColourId,car);
        b.setMouseClickGrabsKeyboardFocus(false);
        b.onClick=std::move(action);
    }
    void slider(Fader& s,int x,int y,int w) {
        addAndMakeVisible(s);
        s.setBounds(x,y,w,22);
        s.setSliderStyle(Slider::LinearHorizontal);
        s.setTextBoxStyle(Slider::NoTextBox,false,0,0);
        s.setColour(Slider::backgroundColourId,line);
        s.setScrollWheelEnabled(false);
    }
    void tint(Fader& s,Colour c) {
        s.setColour(Slider::thumbColourId,c);
        s.setColour(Slider::trackColourId,c.withAlpha(.78f));
    }
    void selectOp(int i) {
        selected=i;
        coarse.bind(tree,IDs::frequencyCoarse.op(i));
        fine.bind(tree,IDs::frequencyFine.op(i));
        detune.bind(tree,IDs::detune.op(i));
        modeLink.reset();
        modeLink=std::make_unique<BA>(tree,IDs::mode.op(i).name,mode);
        for (int j=0;j<4;++j) {
            rates[j].bind(tree,IDs::egRate.op(i).idx(j));
            levels[j].bind(tree,IDs::egLevel.op(i).idx(j));
        }
        refreshColours();
    }
    void refreshColours() {
        for (int i=0;i<6;++i) {
            auto c=colour(i);
            nodes[i].setColour(TextButton::buttonColourId,i==selected?c:line);
            nodes[i].setColour(TextButton::textColourOffId,i==selected?base:c);
            power[i].setColour(TextButton::buttonOnColourId,c);
            tint(level[i],c);
        }
        for (auto* s : {&coarse,&fine,&detune}) tint(*s,colour(selected));
        for (int j=0;j<4;++j) {
            tint(rates[j],colour(selected));
            tint(levels[j],colour(selected));
        }
        repaint();
    }
    void updateRouting() {
        int a=jlimit(1,32,value(IDs::algorithm));
        if (lastAlgorithm==a) return;
        lastAlgorithm=a;
        route=LabRouting(a);
        algo.setSelectedId(a,dontSendNotification);
        refreshColours();
    }
    void timerCallback() override {
        if (!isShowing()) return;
        refreshDisplay();
    }
public:
    void refreshDisplay() {
        updateRouting();
        for (int i=0;i<6;++i) power[i].setButtonText(power[i].getToggleState()?"ON":"OFF");
        mode.setButtonText(mode.getToggleState()?"FIXED":"RATIO");
        if (synth.labReady.load(std::memory_order_acquire)) {
            auto frame=synth.labSamples;
            if (synth.labPreviewFrame)
                for (int i=0;i<6;++i)
                    gain[i]=jlimit(0.f,1.f,std::sqrt(synth.labAmp[5-i]/259037922.f));
            synth.labReady.store(false,std::memory_order_release);
            if (FloatVectorOperations::findMinAndMax(frame.data(),2048).getLength()>0.0001f) {
                measured=true;
                samples=frame;
                bins.fill(0);
                for (int i=0;i<2048;++i)
                    bins[i]=samples[i]*(.5f-.5f*std::cos(MathConstants<float>::twoPi*i/2047.f));
                fft.performFrequencyOnlyForwardTransform(bins.data(),true);
            }
        }
        repaint();
    }
private:
    void audition(bool withFM) {
        synth.labRequest.store((withFM?1:-1)*(33+key.getSelectedId()*12));
    }
    void lessonSelect(int l) {
        lesson=l;
        for (int i=0;i<3;++i) lessons[i].setToggleState(i==l,dontSendNotification);
        if (l!=2 && route.carrier(selected)) {
            for(int i=0;i<6;++i) if(!route.carrier(i)) {selectOp(i); break;}
        }
        repaint();
    }
    void label(Graphics& g, String s, int x,int y,int w, Colour c, float size=14,
               Justification align=Justification::centredLeft) const {
        g.setColour(c); g.setFont(size); g.drawText(s,x,y,w,20,align);
    }
    void box(Graphics& g,int x,int y,int w,int h,Colour c) const {
        g.setColour(c);g.fillRoundedRectangle((float)x,(float)y,(float)w,(float)h,7);
    }
    void graph(Graphics& g) {
        for(int i=0;i<6;++i) {
            int x=78+142*i;
            for(int k=i+1;k<6;++k) if(route.inputs[i] & (1<<k)) {
                float from=78+142*k, to=x, h=117-6*(k-i);
                Path p; p.startNewSubPath(from,125);
                p.cubicTo(from,h,to,h,to,119);
                g.setColour((i==selected||k==selected)?mod:muted.withAlpha(.66f));
                g.strokePath(p,PathStrokeType((i==selected||k==selected)?2.4f:1.4f));
                g.fillPath(arrow(to,124));
            }
            if(route.feedback==i) {
                String fb=route.feedbackEnd==i?"FB":"FB "+String(route.feedbackEnd+1)+String::fromUTF8("→")+String(i+1);
                label(g,fb,x+7,101,60,mod,11);
            }
        }
        for(int i=0;i<6;++i) {
            int x=11+142*i;
            Colour c=colour(i);
            box(g,x,126,134,126,face);
            if(i==selected) {
                g.setColour(c);
                g.drawRoundedRectangle(x+.5f,126.5f,133,125,7,1.5f);
            }
            label(g,route.carrier(i)?"CARRIER":"MOD",x+9,164,68,c,12);
            label(g,String((int)level[i].getValue()),x+75,164,49,white,15,Justification::centredRight);
            label(g,freq(i),x+10,211,112,white,14);
            if(route.carrier(i)) {
                label(g,"OUT",x+88,211,36,car,12,Justification::centredRight);
                g.setColour(car);g.drawVerticalLine(x+67,251,263);
            }
            g.setColour(line);g.fillRect(x+10,236,114,3);
            g.setColour(c);g.fillRect(x+10,236,roundToInt(114*gain[i]),3);
        }
        g.setColour(car.withAlpha(.6f));g.drawHorizontalLine(263,78,789);
        label(g,"OUT",798,253,44,car,11);
    }
    static Path arrow(float x,float y) {
        Path p;p.addTriangle(x-4,y-6,x+4,y-6,x,y);return p;
    }
    void scope(Graphics& g) {
        box(g,594,275,261,237,face);
        label(g,"OUTPUT",607,284,100,white,15);
        label(g,measured?"LAST SIGNAL":"PLAY A NOTE",703,284,138,car,11,Justification::centredRight);
        for(int y : {311,411}) {
            box(g,606,y,237,74,screen);
            g.setColour(line);
            for(int j=1;j<8;++j)g.drawVerticalLine(606+j*29,y+2,y+72);
            g.drawHorizontalLine(y+37,607,841);
        }
        label(g,jp("波形"),608,386,100,muted,12);
        label(g,jp("周波数分布"),608,487,120,muted,12);
        double sr=synth.getSampleRate()>0?synth.getSampleRate():44100.;
        double upper=jmin(12000.,sr*.49);
        label(g,"0 - "+String(upper/1000.,1)+" kHz",720,487,120,muted,12,Justification::centredRight);
        if(!measured) return;
        Path wave;
        float peak=jmax(.001f,FloatVectorOperations::findMinAndMax(samples.data(),2048).getLength()*.5f);
        int start=1;
        while(start<900 && !(samples[start-1]<=0 && samples[start]>0)) ++start;
        for(int j=0;j<930;++j) {
            float y=348-jlimit(-33.f,33.f,30*samples[start+j]/peak);
            if(!j) wave.startNewSubPath(608,y); else wave.lineTo(608+j*.25f,y);
        }
        g.setColour(car);g.strokePath(wave,PathStrokeType(1.3f));
        for(int j=0;j<77;++j) {
            int lo=1+(int)(upper*2048/sr*std::pow(j/77.,2));
            int hi=1+(int)(upper*2048/sr*std::pow((j+1)/77.,2));
            float a=FloatVectorOperations::findMaximum(bins.data()+lo,jmax(1,hi-lo));
            int h=roundToInt(jlimit(0.f,68.f,68+Decibels::gainToDecibels(a/512.f)));
            g.setColour(mod);g.fillRect(609+3*j,482-h,2,h);
        }
    }
    float gain[6]{};
public:
    explicit FmLab(DexedAudioProcessor& p):synth(p),tree(p.parameters) {
        setOpaque(true);
        setLookAndFeel(&theme);
        theme.setColour(ComboBox::backgroundColourId,face);
        theme.setColour(ComboBox::textColourId,white);
        theme.setColour(ComboBox::outlineColourId,line);
        theme.setColour(ComboBox::arrowColourId,muted);
        const char* titles[]={"01   明るさ","02   周波数比","03   音の変化"};
        for (int i=0;i<3;++i)button(lessons[i],jp(titles[i]),11+119*i,7,114,32,[this,i]{lessonSelect(i);});
        for (int i=1;i<=32;++i) algo.addItem("ALGO  "+String(i).paddedLeft('0',2),i);
        addAndMakeVisible(algo);algo.setBounds(384,7,116,32);
        algo.onChange=[this]{
            auto* a=tree.getParameter(IDs::algorithm.name);
            a->beginChangeGesture();a->setValueNotifyingHost(a->convertTo0to1((float)algo.getSelectedId()));a->endChangeGesture();
            updateRouting();
        };
        slider(feedback,615,12,202);feedback.bind(tree,IDs::feedback);tint(feedback,mod);
        for(int i=0;i<6;++i) {
            int x=11+142*i;
            button(nodes[i],"OP "+String(i+1),x+8,134,67,28,[this,i]{selectOp(i);});
            button(power[i],"ON",x+79,134,47,28,[]{});
            power[i].setClickingTogglesState(true);
            switches[i]=std::make_unique<BA>(tree,IDs::on.op(i).name,power[i]);
            slider(level[i],x+5,186,124);
            level[i].bind(tree,IDs::outputLevel.op(i));
        }
        button(mode,"RATIO",132,284,80,26,[]{});
        mode.setClickingTogglesState(true);
        slider(coarse,18,356,194);slider(fine,18,410,194);slider(detune,18,464,194);
        for(int j=0;j<4;++j) {
            slider(rates[j],251+j*82,425,80);slider(levels[j],251+j*82,475,80);
        }
        button(reload,jp("音色を再読込"),298,528,117,36,[this]{
            Component::SafePointer<FmLab> safe(this);
            const int slot=synth.getCurrentProgram();
            const File source=synth.activeFileCartridge;
            AlertWindow::showOkCancelBox(MessageBoxIconType::QuestionIcon,jp("音色を再読込"),
                jp("編集中の値を破棄して、現在のバンクの音色に戻しますか？"),
                jp("再読込"),jp("キャンセル"),this,ModalCallbackFunction::create([safe,slot,source](int ok){
                    if (ok && safe && safe->synth.getCurrentProgram()==slot && safe->synth.activeFileCartridge==source) {
                        safe->synth.setCurrentProgram(slot);
                        safe->synth.updateHostDisplay();
                    }
                }));
        });
        key.addItem("A2",1);key.addItem("A3",2);key.addItem("A4",3);key.setSelectedId(2,dontSendNotification);
        addAndMakeVisible(key);key.setBounds(425,528,84,36);
        button(dry,jp("A   変調なし"),518,528,159,36,[this]{audition(false);});
        button(wet,jp("B   今の音"),685,528,170,36,[this]{audition(true);});
        wet.setColour(TextButton::buttonColourId,car);wet.setColour(TextButton::textColourOffId,base);
        updateRouting();selectOp(1);lessonSelect(0);
        refreshDisplay();startTimerHz(24);
    }
    ~FmLab() override {stopTimer();setLookAndFeel(nullptr);}
    void meter(int i,float v) { gain[i]=jlimit(0.f,1.f,v); }
    void paint(Graphics& g) override {
        g.fillAll(base);
        const int i=selected;
        auto c=colour(i);
        label(g,"FEEDBACK",522,13,94,muted,13);
        label(g,String((int)feedback.getValue()),821,13,34,white,16);
        bool carrier=route.carrier(i);
        String tip=carrier?jp("緑の LEVEL で音量を調整。オレンジの OP を選ぶと、音色の変化を試せます。"):
                       jp("オレンジの LEVEL を 0 から上げ、変調が深くなると倍音がどう変わるか聴いてみましょう。");
        if (lesson==0 && route.carriers==63)
            tip=jp("ALGO 32 は全てキャリアです。ALGO 05 に切り替えると、2つずつの組で変調を試せます。");
        if(lesson==1) tip=mode.getToggleState()?jp("FIXED は鍵盤を変えても周波数が一定。RATIO にすると音程に追従します。"):
            jp("COARSE を 2 にして、FINE を 0 から動かすと整数比から離れます。金属的な響きを探してみましょう。");
        if(lesson==2) tip=carrier?jp("L2 を下げて R2 を上げると音が早く減衰。R4 を上げると鍵盤を離した後の変化が速くなります。"):
            jp("L1 を高く、L2 を低く設定。R2 を上げると打鍵直後の変調が早く弱まります。");
        label(g,tip,14,47,842,white,14);
        label(g,jp("緑  音を出す"),14,70,106,car,13);
        label(g,jp("オレンジ  音色を変える"),121,70,200,mod,13);
        label(g,jp("各 OP のスライダー ＝ LEVEL"),320,70,230,muted,13);
        label(g,jp("OP 番号で編集対象を選択"),551,71,300,muted,13,Justification::centredRight);
        graph(g);
        box(g,11,275,212,237,face);
        label(g,"OP "+String(i+1)+"   /   "+(carrier?"OUT":"MOD"),22,287,108,c,14);
        auto field=[&](String text,String val,int y,bool focus) {
            label(g,text,24,y,109,focus?c:muted,13);
            label(g,val,103,y,104,white,15,Justification::centredRight);
        };
        field("COARSE",String((int)coarse.getValue()),333,lesson==1);
        field("FINE",String((int)fine.getValue()),387,lesson==1);
        field("DETUNE",String((int)detune.getValue()),441,false);
        label(g,freq(i),24,310,180,c,16);
        box(g,231,275,355,237,face);
        label(g,"OP "+String(i+1)+"   /   ENVELOPE",245,284,190,c,14);
        label(g,jp("R 速さ  /  L 到達点"),414,284,157,muted,12,Justification::centredRight);
        box(g,244,310,329,83,screen);
        float last=385-.68f*levels[3].getValue();
        Path path;path.startNewSubPath(252,last);
        float widths[4]{},total=0;
        for(int j=0;j<4;++j) {widths[j]=22+99-rates[j].getValue();total+=widths[j];}
        float xpos=252;
        for(int j=0;j<4;++j) {
            xpos+=310*widths[j]/total;
            float y=385-.68f*levels[j].getValue();
            g.setColour(line);g.drawVerticalLine((int)xpos,314,389);
            g.setColour(c);g.fillEllipse(xpos-3,y-3,6,6);
            path.lineTo(xpos,y);
            int x=257+j*82;
            label(g,"R"+String(j+1),x,404,32,muted,12);
            label(g,String((int)rates[j].getValue()),x+32,404,35,white,14,Justification::centredRight);
            label(g,"L"+String(j+1),x,455,32,muted,12);
            label(g,String((int)levels[j].getValue()),x+32,455,35,white,14,Justification::centredRight);
        }
        g.setColour(c);g.strokePath(path,PathStrokeType(1.8f));
        scope(g);
        label(g,jp("同じ音程で聴き比べ"),14,526,280,white,15);
        label(g,jp("A はキャリアのみ。設定は変わりません。"),14,549,284,muted,12);
    }
};
