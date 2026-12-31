// PHAZ6 EXPERT — GPL-3.0
#pragma once
#include "MacroPanel.h"
#include "OperatorEditor.h"

// Transparent except for the drawer. Knob gestures still belong to OperatorEditor.
class ExpertMacros final : public MacroSurface, private Timer {
    LookAndFeel_V4 theme;
    OperatorEditor* ops[6]{};
    TextButton done;
    void eachDestination(const Visitor& visit) const override {
        for(int op=0;op<6;++op) {
            for(int field=0;field<9;++field) {
                auto& knob=ops[op]->macroControl(field);
                if(!knob.isVisible() || !knob.isEnabled()) continue;
                // Adjacent envelope controls overlap by six pixels in the original layout.
                auto bounds=getLocalArea(&knob,knob.getLocalBounds());
                visit(op*9+field,field ? bounds.reduced(3) : bounds);
            }
        }
    }
    bool editing() const { return matrix.isVisible() && draggingMacro<0; }
    void panelChanged() override {
        done.setVisible(editing());
        repaint();
    }
    void timerCallback() override {
        if(!isVisible()) return;
        if(done.isVisible()!=editing()) panelChanged();
        if(editing()) matrix.refresh();
        repaint(0,0,getWidth(),editing()?306:436);
    }
public:
    ExpertMacros(DexedAudioProcessor& p,std::unique_ptr<OperatorEditor> (&operators)[6],
                 MacroHandle (&handles)[4]) : MacroSurface(p,true) {
        setInterceptsMouseClicks(false,true);
        setLookAndFeel(&theme);
        theme.setColour(ComboBox::backgroundColourId,Colour(0xff202d35));
        theme.setColour(ComboBox::outlineColourId,Colour(0xff35444e));
        for(int i=0;i<6;++i) ops[i]=operators[i].get();
        for(int m=0;m<4;++m) connectSource(handles[m],m);
        addChildComponent(matrix);
        matrix.setBounds(11,341,844,237);
        addChildComponent(done);
        done.setBounds(775,310,78,27);
        done.setButtonText("Done");
        done.setColour(TextButton::buttonColourId,Colour(0xff206558));
        done.onClick=[this]{matrix.setVisible(false); panelChanged();};
        startTimerHz(24);
    }
    ~ExpertMacros() override { stopTimer(); setLookAndFeel(nullptr); }
    void dismiss() { matrix.setVisible(false); endDrag(); }
    void paint(Graphics& g) override {
        if(!editing()) return;
        g.setColour(Colour(0xff101722));
        g.fillRect(0,306,getWidth(),getHeight()-306);
        g.setColour(Colour(0xff68e3c9));
        g.setFont(15.f);
        g.drawText("MACROS",16,309,96,28,Justification::centredLeft);
        g.setColour(Colours::white);
        g.drawText(String::fromUTF8("M1〜M4 を LEVEL または EG のノブにドラッグ"),111,309,645,28,Justification::centredLeft);
    }
    void paintOverChildren(Graphics& g) override {
        if(draggingMacro>=0) drawDestinations(g);
        else drawModulation(g);
    }
    bool hitTest(int x,int y) override {
        return (editing() && y>=306) || Component::hitTest(x,y);
    }
};
