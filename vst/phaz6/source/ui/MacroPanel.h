// PHAZ6 FM LAB — GPL-3.0
#pragma once
#include "PluginProcessor.h"
#include "EffectsPanel.h"
#include "../../../common/MacroControls.h"

#include "../../../common/MacroHandle.h"

class MacroPanel final : public Component {
    using M = Phaz6Macros;
    DexedAudioProcessor& synth;
    Slider knobs[4], depths[8];
    ComboBox names[4], targets[8];
    MacroHandle assign[4];
    TextButton clear[8];
    int focusRow=-1;
    String feedback;
    double feedbackUntil=0;
    Label values[8], hint;
    int active=0, startAlgorithm=0;
    M::Snapshot original{};
    int index(int row) const { return active*10+2+row; }
    void change(int row,int target,int depth) {
        if (target>=0 && depth!=0)
            for (int j=0;j<8;++j)
                if (row!=j && M::target(synth.macros.params[index(j)]->get())==target) {
                    refresh();
                    hint.setText("Already assigned to this macro",dontSendNotification);
                    return;
                }
        synth.macros.set(index(row),target<0 ? 0 : M::encode(target,depth));
        refresh();
    }
public:
    MacroHandle& handle(int m) { return assign[m]; }
    void selectMacro(int m) {
        if(!isVisible()) begin();
        active=m;
        focusRow=-1;
        feedbackUntil=0;
        refresh();
    }
    // Prefer an existing route even when there is an earlier empty slot.
    int slotFor(int m,int target) const {
        return M::slotFor(target,[&](int row){return synth.macros.params[m*10+2+row]->get();});
    }
    void drop(int m,int target,int depth) {
        selectMacro(m);
        focusRow=slotFor(m,target);
        if(focusRow<0) feedback="All 8 slots used. Clear a route first.";
        else if(synth.macros.params[index(focusRow)]->get()!=0)
            feedback="Already assigned. Adjust DEPTH to edit.";
        else {
            change(focusRow,target,depth);
            feedback="Assigned to M"+String(m+1)+"   /   Adjust DEPTH";
        }
        feedbackUntil=Time::getMillisecondCounterHiRes()+3000;
        refresh();
    }
    explicit MacroPanel(DexedAudioProcessor& processor) : synth(processor) {
        setWantsKeyboardFocus(true);
        for(int m=0;m<4;++m) {
            int x=12+139*(m%2), y=6+107*(m/2);
            auto& k=knobs[m];
            addAndMakeVisible(k);
            k.setBounds(x,y+24,130,52);
            k.setName("M"+String(m+1));
            MacroControls::knob(k,1);
            k.onDragStart=[this,m]{ synth.macros.params[m*10]->beginChangeGesture(); };
            k.onDragEnd=[this,m]{ synth.macros.params[m*10]->endChangeGesture(); };
            k.onValueChange=[this,m]{
                auto* p=synth.macros.params[m*10];
                if(knobs[m].isMouseButtonDown()) p->setValueNotifyingHost(p->convertTo0to1(knobs[m].getValue()));
                else synth.macros.set(m*10,(int)knobs[m].getValue());
                refresh();
            };
            auto& name=names[m];
            addAndMakeVisible(name);
            name.setBounds(x,y,130,23);
            name.addItem("M"+String(m+1),1);
            for(int n=1;n<(int)std::size(M::names);++n) name.addItem(M::names[n],n+1);
            name.onChange=[this,m]{ synth.macros.set(m*10+1,names[m].getSelectedId()-1); };
            auto& b=assign[m];
            addAndMakeVisible(b);
            b.setButtonText("Assign M"+String(m+1));
            b.setBounds(x,y+77,130,24);
            b.setColour(TextButton::buttonOnColourId,Colour(0xff68e3c9));
            b.setColour(TextButton::textColourOnId,Colour(0xff10191f));
            b.onClick=[this,m]{ selectMacro(m); };
        }
        for(int j=0;j<8;++j) {
            int y=27+j*25;
            auto& t=targets[j];
            addAndMakeVisible(t);
            t.setBounds(301,y,153,23);
            t.addItem("Unassigned",1);
            for(int id=0;id<54;++id) {
                int field=id%9;
                String label=field==0 ? String("Level") : (field<5 ? "Rate "+String(field) : "EG Level "+String(field-4));
                t.addItem("OP"+String(id/9+1)+"   "+label,id+2);
            }
            t.onChange=[this,j]{
                int d=(int)depths[j].getValue();
                change(j,targets[j].getSelectedId()-2,d ? d : 10);
            };
            auto& d=depths[j];
            addAndMakeVisible(d);
            d.setBounds(461,y,180,23);
            MacroControls::depth(d,99);
            d.onValueChange=[this,j]{
                int t=targets[j].getSelectedId()-2;
                if (t>=0 && (depths[j].getValue()!=0 || !depths[j].isMouseButtonDown()))
                    change(j,t,(int)depths[j].getValue());
            };
            d.onDragEnd=[this,j]{ if(depths[j].getValue()==0) change(j,-1,0); };
            addAndMakeVisible(values[j]);
            values[j].setBounds(644,y,160,23);
            values[j].setJustificationType(Justification::centred);
            addAndMakeVisible(clear[j]);
            clear[j].setButtonText("x");
            clear[j].setBounds(807,y,27,23);
            clear[j].onClick=[this,j]{ change(j,-1,0); };
        }
        addAndMakeVisible(hint);
        hint.setBounds(10,215,284,22);
        hint.setFont(Font(FontOptions(12.f)));
    }
    void begin() {
        original=synth.macros.read();
        startAlgorithm=synth.activeProgram.getRawData()[134];
        setVisible(true);
        refresh();
        if(isShowing()) grabKeyboardFocus();
    }
    bool keyPressed(const KeyPress& k) override {
        if(k!=KeyPress::escapeKey) return false;
        synth.macros.restore(original);
        setVisible(false);
        return true;
    }
    void refresh() {
        auto s=synth.macros.read();
        float a[4];
        for(int m=0;m<4;++m) {
            a[m]=s[m*10];
            if(!knobs[m].isMouseButtonDown()) knobs[m].setValue(a[m],dontSendNotification);
            names[m].setSelectedId(s[m*10+1]+1,dontSendNotification);
            assign[m].setToggleState(m==active,dontSendNotification);
        }
        const auto* base=synth.activeProgram.getRawData();
        uint8_t now[156],full[156];
        M::render(base,now,s,a);
        a[active]=100;
        M::render(base,full,s,a);
        for(int j=0;j<8;++j) {
            int code=s[index(j)], t=M::target(code);
            targets[j].setSelectedId(t+2,dontSendNotification);
            if(!depths[j].isMouseButtonDown()) depths[j].setValue(M::depth(code),dontSendNotification);
            depths[j].setEnabled(code!=0);
            clear[j].setEnabled(code!=0);
            String text;
            if(t>=0) {
                int pos=M::offset(t);
                int diff=now[pos]-base[pos];
                text=String((int)base[pos])+"  /  "+String((int)now[pos])+" ("+(diff>0?"+":"")+String(diff)+")  /  "+String((int)full[pos]);
                values[j].setColour(Label::textColourId,Colour(diff>0 ? 0xff55e6ff : diff<0 ? 0xffff97ce : 0xffeeeeee));
                if(full[pos]==0 || full[pos]==99) text+=" *";
            }
            values[j].setText(text,dontSendNotification);
        }
        hint.setText(Time::getMillisecondCounterHiRes()<feedbackUntil ? feedback : startAlgorithm!=base[134] ? "Algorithm changed — check OP roles" :
                     "Drag Assign M1-M4 to Level or EG",dontSendNotification);
        repaint();
    }
    int dragRow=-1, initialDepth=0;
    void startLevel(int op) {
        dragRow=-1;
        for(int j=0;j<8;++j) {
            int code=synth.macros.params[index(j)]->get();
            if(M::target(code)==op*9) { dragRow=j; break; }
            if(!code && dragRow<0) dragRow=j;
        }
        if(dragRow>=0) initialDepth=M::depth(synth.macros.params[index(dragRow)]->get());
    }
    void dragLevel(int op,int distance) {
        if(dragRow>=0) change(dragRow,op*9,jlimit(-99,99,initialDepth+distance));
    }
    int selectedMacro() const { return active; }
    void paint(Graphics& g) override {
        g.setColour(Colour(0xff202d35));
        g.fillRoundedRectangle(getLocalBounds().toFloat(),7);
        if(focusRow>=0 && Time::getMillisecondCounterHiRes()<feedbackUntil) {
            g.setColour(Colour(0xff68e3c9));
            g.drawRoundedRectangle(299.f,26.f+25*focusRow,537.f,25.f,4.f,1.5f);
        }
        g.setColour(Colour(0xffb3c3cc));
        g.setFont(13.f);
        g.drawText("M"+String(active+1)+"   TARGET",305,3,150,22,Justification::centredLeft);
        g.drawText("DEPTH",467,3,170,22,Justification::centredLeft);
        g.drawText(String::fromUTF8("BASE / NOW (Δ) / MAX"),640,3,170,22,Justification::centred);
    }
};

// Use the same rounding and clipping as the synthesizer. The dim range spans
// all assigned macros; the bright segment shows their combined current effect.
struct MacroDisplay {
    struct Range {
        int base=0, now=0, low=0, high=0, mask=0;
        int delta() const { return now-base; }
        Colour colour() const { return Colour(delta()<0 ? 0xffff90c8 : 0xff55e6ff); }
        String readout() const {
            return String(base)+String::fromUTF8(" → ")+String(now)+"  ("+(delta()>0?"+":"")+String(delta())+")";
        }
    };
    Range data[54]{};
    explicit MacroDisplay(DexedAudioProcessor& synth) {
        auto s=synth.macros.read();
        auto* base=synth.activeProgram.getRawData();
        float amounts[4]={float(s[0]),float(s[10]),float(s[20]),float(s[30])};
        uint8_t now[156];
        Phaz6Macros::render(base,now,s,amounts);
        for(int t=0;t<54;++t) {
            int p=Phaz6Macros::offset(t);
            data[t]={base[p],now[p],base[p],base[p],0};
        }
        for(int m=0;m<4;++m) for(int j=2;j<10;++j) {
            int code=s[10*m+j], t=Phaz6Macros::target(code);
            if(t<0 || (data[t].mask & (1<<m))) continue;
            auto& r=data[t];
            r.mask|=1<<m;
            int depth=Phaz6Macros::depth(code);
            if(depth>0) r.high=jmin(99,r.high+depth);
            else r.low=jmax(0,r.low+depth);
        }
    }
};

// Both editors use the same capture, preview, drop and cancellation behaviour.
class MacroSurface : public Component {
    DexedAudioProcessor& processor;
    const bool rotary;
public:
    EffectsPanel* fxTargets=nullptr;
protected:
    using Visitor=std::function<void(int,Rectangle<int>)>;
    virtual void eachDestination(const Visitor&) const=0;
    virtual void panelChanged() {}
    MacroSurface(DexedAudioProcessor& p,bool round) : processor(p), rotary(round) {}
    void connectSource(MacroHandle& source,int m) {
        source.onClick=[this,m]{
            if(fxTargets && fxTargets->isVisible()) { fxTargets->select(m); return; }
            matrix.selectMacro(m);
            panelChanged();
        };
        for(auto* handle : {&source,&matrix.handle(m)}) {
            handle->setTooltip(String::fromUTF8("LEVEL・EG・FX にドラッグ。クリックでマクロ選択"));
            handle->move=[this,m](const MouseEvent& e,bool up){dragMacro(m,e,up);};
            handle->cancel=[this]{endDrag();};
        }
    }
    void visibilityChanged() override {
        if(!isVisible()) {
            if(draggingMacro>=0) endDrag();
            matrix.setVisible(false);
            panelChanged();
        }
    }
    MacroPanel matrix{processor};
    int draggingMacro=-1, hoverTarget=-1, dropDepth=0;
    Point<int> pointer;
    void endDrag() {
        if(fxTargets) fxTargets->clearDrag();
        draggingMacro=hoverTarget=-1;
        matrix.setAlpha(1.f);
        panelChanged();
        repaint();
    }
    void dragMacro(int m,const MouseEvent& e,bool released) {
        if(fxTargets && fxTargets->isVisible()) {
            if(fxTargets->drag(m,e,released) || !isVisible()) {
                draggingMacro=hoverTarget=-1;
                matrix.setAlpha(1.f);
                panelChanged();
                repaint();
                return;
            }
        }
        draggingMacro=m;
        pointer=e.getEventRelativeTo(this).getPosition();
        hoverTarget=MacroHandle::destination(e,*this,[this](const Visitor& visit){
            eachDestination(visit);
        });
        if(hoverTarget>=0) {
            int v=processor.activeProgram.getRawData()[Phaz6Macros::offset(hoverTarget)];
            dropDepth=(e.mods.isShiftDown() || v>89) ? -10 : 10;
        }
        if(released) {
            int t=hoverTarget;
            endDrag();
            if(t>=0) matrix.drop(m,t,dropDepth);
            panelChanged();
        } else {
            if(matrix.isVisible()) matrix.setAlpha(0.f);
            panelChanged();
            repaint();
        }
    }
    void drawModulation(Graphics& g) {
        MacroDisplay display(processor);
        const auto cursor=getMouseXYRelative();
        int hover=-1;
        eachDestination([&](int t,Rectangle<int> bounds){
            const auto& r=display.data[t];
            if(!r.mask || (matrix.isVisible() && (rotary ? bounds.getBottom()>306 : t%9!=0))) return;
            if(bounds.contains(cursor)) hover=t;
            auto b=bounds.toFloat();
            auto angle=[](int v){return MathConstants<float>::pi*(1.25f+1.5f*v/99.f);};
            float radius=b.getWidth()*.5f-1.5f;
            auto point=[&](int v) {
                if(rotary) return b.getCentre().getPointOnCircumference(radius,angle(v));
                return Point<float>(b.getX()+10+(b.getWidth()-20)*v/99.f,b.getBottom()-4);
            };
            auto segment=[&](int from,int to,Colour colour,float w){
                if(from==to) return;
                Path path;
                if(rotary) path.addCentredArc(b.getCentreX(),b.getCentreY(),radius,radius,0,
                                              angle(jmin(from,to)),angle(jmax(from,to)),true);
                g.setColour(colour);
                if(rotary) g.strokePath(path,PathStrokeType(w,PathStrokeType::curved,PathStrokeType::rounded));
                else g.drawLine(Line<float>(point(from),point(to)),w);
            };
            MacroControls::range(r.low,r.base,r.high,r.now,r.colour(),segment);
            auto dot=[&](int value,float size,Colour colour){
                auto pos=point(value);
                g.setColour(Colour(0xff11191f));
                g.fillEllipse(pos.x-size-1,pos.y-size-1,2*size+2,2*size+2);
                g.setColour(colour);
                g.fillEllipse(pos.x-size,pos.y-size,2*size,2*size);
            };
            dot(r.base,1.7f,Colours::white);
            if(r.delta()) dot(r.now,2.4f,r.colour());
            if(!rotary && matrix.isVisible() && (r.mask & (1<<matrix.selectedMacro()))) {
                g.setColour(Colour(0xffe9cd75));
                g.drawRoundedRectangle(b,5,1.f);
            }
        });
        if(hover>=0) {
            auto& r=display.data[hover];
            String names;
            for(int m=0;m<4;++m) if(r.mask & (1<<m)) names+="M"+String(m+1)+" ";
            int x=jlimit(4,getWidth()-200,cursor.x-96), y=jmax(2,cursor.y-50);
            g.setColour(Colour(0xff101721));
            g.fillRoundedRectangle((float)x,(float)y,194,25,5);
            g.setColour(r.delta()?r.colour():Colours::white);
            g.setFont(14.f);
            g.drawText(names+"  "+r.readout(),x,y,194,25,Justification::centred);
        }
    }
    void drawDestinations(Graphics& g) {
        const auto accent=Colour(0xffffd477);
        eachDestination([&](int t,Rectangle<int> bounds){
            bool over=t==hoverTarget;
            g.setColour(accent.withAlpha(over ? .32f : .07f));
            if(rotary) g.fillEllipse(bounds.toFloat());
            else g.fillRoundedRectangle(bounds.toFloat(),5);
            g.setColour(accent.withAlpha(over ? 1.f : .62f));
            if(rotary) g.drawEllipse(bounds.toFloat(),over ? 2.5f : 1.2f);
            else g.drawRoundedRectangle(bounds.toFloat(),5,over ? 2.5f : 1.f);
        });
        String text="M"+String(draggingMacro+1)+"   ";
        if(hoverTarget<0) text+="Level / EG";
        else {
            int field=hoverTarget%9;
            text+="OP"+String(1+hoverTarget/9)+" ";
            text+=field==0 ? String("Level") : (field<5 ? "R"+String(field) : "L"+String(field-4));
            int row=matrix.slotFor(draggingMacro,hoverTarget);
            if(row<0) text+="   FULL";
            else if(int code=processor.macros.params[10*draggingMacro+2+row]->get())
                text+="   "+String(Phaz6Macros::depth(code))+" (set)";
            else text+=dropDepth>0 ? "   +10" : "   -10";
        }
        int x=jlimit(4,getWidth()-172,pointer.x+12);
        int y=jlimit(4,getHeight()-32,pointer.y-48);
        g.setColour(accent);
        g.fillRoundedRectangle((float)x,(float)y,168,28,6);
        g.setColour(Colour(0xff11191f));
        g.setFont(14.f);
        g.drawText(text,x+4,y+4,160,20,Justification::centred);
    }
};
