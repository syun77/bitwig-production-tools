// PHAZ6 output effects — GPL-3.0
#pragma once
#include "PluginProcessor.h"

class EffectsPanel final : public juce::Component, private juce::Timer {
    using FX=Phaz6Effects;
    using M=Phaz6Macros;
    static constexpr int count=FX::count;
    DexedAudioProcessor& synth;
    juce::Slider depths[count], position;
    struct PowerButton final : juce::TextButton {
        juce::Colour accent;
        void paintButton(juce::Graphics& g,bool over,bool down) override {
            const bool off=getToggleState();
            const auto colour=off ? juce::Colour(0xfff2b764) : accent;
            const float opacity=off ? (down ? .7f : over ? 1.f : .9f)
                                    : (down ? .32f : over ? .22f : .105f);
            g.setColour(colour.withAlpha(opacity));
            g.fillRoundedRectangle(getLocalBounds().toFloat(),5.f);
            g.setColour(off ? juce::Colour(0xff101722) : colour);
            const float cy=getHeight()*.5f;
            juce::Path icon;
            icon.addCentredArc(11,cy,5,5,0,.65f,juce::MathConstants<float>::twoPi-.65f,true);
            icon.startNewSubPath(11,cy-6);
            icon.lineTo(11,cy);
            g.strokePath(icon,juce::PathStrokeType(1.6f));
            g.setFont(juce::Font(juce::FontOptions(13.f,juce::Font::bold)));
            g.drawText(getButtonText(),19,0,getWidth()-21,getHeight(),juce::Justification::centred);
        }
    } power[FX::stageCount];
    void syncPower() {
        for(int i=0;i<FX::stageCount;++i) {
            const bool off=synth.effects.stageBypass[i]->get();
            if(power[i].getToggleState()==off) continue;
            power[i].setToggleState(off,juce::dontSendNotification);
            repaint();
        }
    }
    int selected=0,hover=-1,dragging=-1;
    juce::ComboBox mode;
    std::unique_ptr<juce::ComboBoxParameterAttachment> modeBinding;
    static constexpr int bars=48;
    std::array<float,bars> original{},added{};
    static constexpr int top(int i) { return i<FX::harm ? 0 : 188; }
    // Goertzel bins on the editor timer only. The processor never waits for a frame.
    void updateSpectrum() {
        auto& scope=synth.harmonizer.scope;
        if(!scope.ready.load(std::memory_order_acquire)) return;
        constexpr int size=Harmonizer::frame;
        auto analyse=[](const auto& input,auto& levels) {
            int first=1;
            for(int i=0;i<bars;++i) {
                int last=first+1+(i*i)/110;
                float peak=0;
                for(int bin=first;bin<last;++bin) {
                    float coeff=2.f*std::cos(juce::MathConstants<float>::twoPi*bin/size);
                    float prev=0,older=0;
                    for(float v:input) {
                        float next=v+coeff*prev-older;
                        older=prev;
                        prev=next;
                    }
                    peak=juce::jmax(peak,prev*prev+older*older-coeff*prev*older);
                }
                float db=juce::Decibels::gainToDecibels(2.f*std::sqrt(peak)/size);
                levels[i]=juce::jmax(levels[i]*.81f,juce::jlimit(0.f,1.f,(db+75.f)/75.f));
                first=last;
            }
        };
        analyse(scope.dry,original);
        analyse(scope.added,added);
        scope.ready.store(false,std::memory_order_release);
        repaint(294,188,468,181);
    }
    int idx(int i) const { return M::fxIndex(selected,i); }
    void bind(juce::Slider& k,int i) {
        k.setSliderStyle(juce::Slider::LinearHorizontal);
        k.setTextBoxStyle(juce::Slider::NoTextBox,true,0,0);
        k.setColour(juce::Slider::trackColourId,juce::Colour(0xff5ddac5));
        k.setColour(juce::Slider::backgroundColourId,juce::Colour(0xff35495a));
        k.setColour(juce::Slider::thumbColourId,juce::Colours::white);
        k.setScrollWheelEnabled(false);
        k.setDoubleClickReturnValue(true,0);
        auto index=[this,i]{return i<0 ? selected*10 : idx(i);};
        k.onDragStart=[this,index]{synth.macros.params[index()]->beginChangeGesture();};
        k.onDragEnd=[this,index]{synth.macros.params[index()]->endChangeGesture();};
        k.onValueChange=[this,index,&k]{
            auto* p=synth.macros.params[index()];
            if(k.isMouseButtonDown()) p->setValueNotifyingHost(p->convertTo0to1((float)k.getValue()));
            else synth.macros.set(index(),(int)k.getValue());
            repaint();
        };
        addAndMakeVisible(k);
    }
    void timerCallback() override {
        if(!isVisible()) return;
        syncPower();
        updateSpectrum();
        auto s=synth.macros.read();
        if(!position.isMouseButtonDown()) position.setValue(s[selected*10],juce::dontSendNotification);
        for(int i=0;i<count;++i) if(!depths[i].isMouseButtonDown())
            depths[i].setValue(s[idx(i)],juce::dontSendNotification);
        if(s!=previous) {previous=s; repaint();}
    }
    M::Snapshot previous{};
    void visibilityChanged() override {
        clearDrag();
        synth.harmonizer.scope.open.store(isVisible());
        if(isVisible()) { timerCallback(); startTimerHz(24); }
        else stopTimer();
    }
    juce::Slider knobs[count];
    std::unique_ptr<juce::SliderParameterAttachment> bindings[count];
    static constexpr juce::uint32 accents[count]={0xffff976b,0xff61e2c5,0xff78baff,0xffc4a4ff,
        0xffffd384,0xffffd384,0xffffd384,0xffa4da86,0xff75d6ee,0xffb9a2ff,0xffb9a2ff,0xffb9a2ff,0xff82c7ff};
    static constexpr int slots[count]={0,6,7,8,1,2,3,4,5,0,1,2,8};
    static constexpr const char* labels[count]={"DRIVE","CHORUS","DELAY","REVERB","EQ LOW","EQ MID","EQ HIGH","COMP","PHASER","AMOUNT","WIDTH","STRENGTH","PLUCK"};
    static constexpr const char* details[count]={"Soft clip","0.33 Hz","300 / 375 ms","Room","Low 150 Hz","Mid 1.5 kHz","High 6 kHz","3 : 1","0.24 Hz","Mix","Range","Focus","Decay"};
public:
    ~EffectsPanel() override {
        stopTimer();
        synth.harmonizer.scope.open.store(false);
    }
    void select(int m) {
        selected=m;
        timerCallback();
        repaint();
    }
    int activeMacro() const { return selected; }
    void clearDrag() { dragging=hover=-1; repaint(); }
    bool drag(int m,const juce::MouseEvent& e,bool up) {
        const auto point=e.getEventRelativeTo(this).getPosition();
        if(!isVisible() || !getLocalBounds().contains(point)) {
            if(dragging>=0) clearDrag();
            return false;
        }
        dragging=m;
        hover=-1;
        for(int i=0;i<count;++i)
            if(knobs[i].getBounds().expanded(5,5).contains(point)) hover=i;
        if(up) {
            if(hover>=0) {
                int id=M::fxIndex(m,hover);
                if(synth.macros.params[id]->get()==0) {
                    int depth=FX::isEq(hover) ? 3 : 20;
                    const int base=synth.effects.amount[hover]->get();
                    if(base+depth>FX::maximum(hover) || (e.mods.isShiftDown() && base>FX::minimum(hover)))
                        depth=-depth;
                    synth.macros.set(id,depth);
                }
                select(m);
            }
            clearDrag();
        }
        repaint();
        return true;
    }
    explicit EffectsPanel(DexedAudioProcessor& p) : synth(p) {
        auto& effects=p.effects;
        setOpaque(true);
        for(int i=0;i<count;++i) {
            auto& k=knobs[i];
            k.setName(FX::names[i]);
            k.setSliderStyle(juce::Slider::RotaryHorizontalVerticalDrag);
            k.setTextBoxStyle(juce::Slider::NoTextBox,true,0,0);
            k.setColour(juce::Slider::rotarySliderFillColourId,juce::Colour(accents[i]));
            k.setColour(juce::Slider::rotarySliderOutlineColourId,juce::Colour(0xff344659));
            k.setColour(juce::Slider::thumbColourId,juce::Colours::white);
            k.setBounds(15+slots[i]*95,top(i)+40,76,77);
            k.onValueChange=[this]{repaint();};
            addAndMakeVisible(k);
            bindings[i]=std::make_unique<juce::SliderParameterAttachment>(*effects.amount[i],k);
            k.setDoubleClickReturnValue(true,FX::initial(i));
        }
        for(int i=0;i<count;++i) {
            auto& d=depths[i];
            d.setName("Depth "+juce::String(FX::names[i]));
            d.setRange(-FX::span(i),FX::span(i),1);
            d.setBounds(14+slots[i]*95,top(i)+155,78,22);
            bind(d,i);
        }
        for(int i=0;i<count;++i) {
            if(i==FX::mid || i==FX::high || i==FX::width || i==FX::strength) continue;
            const int stage=FX::stageFor[i];
            auto& b=power[stage];
            b.accent=juce::Colour(accents[i]);
            b.setName("Bypass "+juce::String(FX::stageNames[stage]));
            b.setButtonText(i==FX::harm ? "HARMONIZER" : i==FX::low ? "EQ" : labels[i]);
            b.setTooltip(b.getName()+" (amber = bypassed)");
            b.setMouseClickGrabsKeyboardFocus(false);
            if(i==FX::harm) b.setBounds(304,198,124,28);
            else b.setBounds(12+95*slots[i],top(i)+3,i==FX::low ? 272 : 82,22);
            b.onClick=[this,stage] {
                auto& param=*synth.effects.stageBypass[stage];
                param.beginChangeGesture();
                param.setValueNotifyingHost(param.get() ? 0.f : 1.f);
                param.endChangeGesture();
                syncPower();
            };
            addAndMakeVisible(b);
        }
        syncPower();
        position.setRange(0,100,1);
        position.setName("FX Macro");
        position.setBounds(100,378,200,26);
        bind(position,-1);
        knobs[FX::pluck].setTooltip("Pluck decay: shorter to the left, longer to the right. Zero disables the filter.");
        mode.addItemList(effects.harmType->choices,1);
        mode.setBounds(438,198,145,28);
        mode.setColour(juce::ComboBox::backgroundColourId,juce::Colour(0xff28374b));
        mode.setColour(juce::ComboBox::outlineColourId,juce::Colour(0xff496078));
        addAndMakeVisible(mode);
        modeBinding=std::make_unique<juce::ComboBoxParameterAttachment>(*effects.harmType,mode);
    }
    void paintOverChildren(juce::Graphics& g) override {
        const auto s=synth.macros.read();
        for(int i=0;i<count;++i) {
            auto b=knobs[i].getBounds().toFloat();
            const int base=synth.effects.amount[i]->get();
            auto angle=[&](int v) {
                const auto param=knobs[i].getRotaryParameters();
                return param.startAngleRadians+(param.endAngleRadians-param.startAngleRadians)
                    *(v-FX::minimum(i))/FX::span(i);
            };
            auto arc=[&](int end,juce::Colour c,float w) {
                if(end==base) return;
                juce::Path path;
                path.addCentredArc(b.getCentreX(),b.getCentreY(),35,35,0,
                    angle(juce::jmin(base,end)),angle(juce::jmax(base,end)),true);
                g.setColour(c);
                g.strokePath(path,juce::PathStrokeType(w));
            };
            int lo=base,hi=base;
            for(int m=0;m<4;++m) {
                int d=s[M::fxIndex(m,i)];
                lo+=juce::jmin(0,d); hi+=juce::jmax(0,d);
            }
            arc(juce::jmax(FX::minimum(i),lo),juce::Colour(0xff995075),3.f);
            arc(juce::jmin(FX::maximum(i),hi),juce::Colour(0xff31768e),3.f);
            int now=FX::effective(i,base,s);
            arc(now,juce::Colour(now<base ? 0xffff90c8 : 0xff55e6ff),3.f);
            if(power[FX::stageFor[i]].getToggleState()) {
                g.setColour(juce::Colour(0xff192432).withAlpha(.52f));
                g.fillRect(9+95*slots[i],top(i)+(i<FX::harm || i==FX::pluck ? 26 : 0),88,i<FX::harm || i==FX::pluck ? 153 : 179);
            }
            if(dragging>=0) {
                g.setColour(juce::Colour(0xffffd477).withAlpha(i==hover ? 1.f : .45f));
                g.drawEllipse(b,i==hover ? 3.f : 1.f);
            }
        }
    }
    void paint(juce::Graphics& g) override {
        const auto s=synth.macros.read();
        g.fillAll(juce::Colour(0xff101722));
        for(int i=0;i<count;++i) {
            juce::Graphics::ScopedSaveState saved(g);
            g.addTransform(juce::AffineTransform::translation(0.f,(float)top(i)));
            const int x=9+95*slots[i], value=juce::roundToInt(knobs[i].getValue());
            if(!FX::isEq(i) || i==FX::low) {
                g.setColour(juce::Colour(0xff192432));
                g.fillRoundedRectangle((float)x,0.f,i==FX::low ? 278.f : 88.f,181.f,7.f);
            }
            g.setColour(juce::Colour(accents[i]));
            g.setFont(juce::Font(juce::FontOptions(14.f,juce::Font::bold)));
            if(i>=FX::harm && i<FX::pluck) g.drawText(labels[i],x,6,88,20,juce::Justification::centred);
            g.setColour(juce::Colour(0xffa7bacb));
            g.setFont(12.f);
            g.drawText(details[i],x,25,88,16,juce::Justification::centred);
            g.setColour(juce::Colour(value ? 0xfff1f5fa : 0xff97a9bc));
            g.setFont(juce::Font(juce::FontOptions(14.f,juce::Font::bold)));
            auto text=FX::isEq(i) ? (value>0 ? juce::String("+") : juce::String())+juce::String(value)+" dB"
                                  : (value ? juce::String(value)+"%" : juce::String("OFF"));
            const int now=FX::effective(i,value,s);
            if(now!=value) {
                text=juce::String(value)+juce::String::fromUTF8(" → ")+juce::String(now)+(FX::isEq(i)?" dB":"%");
                g.setColour(juce::Colour(now<value ? 0xffff90c8 : 0xff55e6ff));
            }
            if(i==FX::pluck && now==value && value>0)
                text=juce::String(juce::roundToInt(1000.f*PluckVoice::seconds(.01f*value)))+" ms";
            g.drawText(text,x,114,88,20,juce::Justification::centred);
            int d=s[idx(i)];
            g.setColour(juce::Colour(d ? 0xff68e3c9 : 0xff859aab));
            g.setFont(12.f);
            juce::String depth;
            if(d) depth="M"+juce::String(selected+1)+"  "+(d>0?"+":"")+juce::String(d);
            else {
                for(int m=0;m<4;++m) if(s[M::fxIndex(m,i)]!=0)
                    depth+="M"+juce::String(m+1)+" ";
                if(depth.isEmpty()) depth=juce::String::fromUTF8("—");
            }
            g.drawText(depth,x,135,88,20,juce::Justification::centred);
        }
        g.setColour(juce::Colour(0xff192432));
        g.fillRoundedRectangle(294.f,188.f,468.f,181.f,7.f);
        g.setColour(juce::Colour(0xffb9a2ff));
        g.setFont(13.f);
        g.drawText("ADDED",685,198,70,28,juce::Justification::centred);
        g.setColour(juce::Colour(0xff61e2c5));
        g.drawText("FM",633,198,52,28,juce::Justification::centred);
        for(int i=0;i<bars;++i) {
            const float x=309+i*9.25f;
            g.setColour(juce::Colour(0xff28394c));
            g.fillRect(x,239.f,9.f,112.f);
            g.setColour(juce::Colour(0xff61e2c5));
            g.fillRect(x,351.f-112*original[i],4.f,112*original[i]);
            g.setColour(juce::Colour(0xffb9a2ff));
            g.fillRect(x+4.5f,351.f-112*added[i],3.f,112*added[i]);
        }
        g.setColour(juce::Colour(0xff68e3c9));
        g.setFont(juce::Font(juce::FontOptions(14.f,juce::Font::bold)));
        g.drawText("M"+juce::String(selected+1)+"   "+juce::String(s[selected*10])+"%",12,377,85,28,juce::Justification::centred);
        g.setColour(juce::Colour(0xffb3c3cc));
        g.setFont(13.f);
        g.drawText(dragging>=0 ? "M"+juce::String(dragging+1)+"  /  "+(hover>=0 ? labels[hover] : "Drop on a knob")
            : juce::String("Drag M1-M4 to a knob. Adjust depth below it. Double-click depth to clear."),
            312,377,542,28,juce::Justification::centredLeft);
    }
};
