// PHAZ6 FM LAB macros — GPL-3.0
#pragma once
#include <array>
#include <cmath>

#include "../../common/MacroRoutes.h"

struct Phaz6Macros : MacroRoutes<54,99> {
    static constexpr int fxCount=13, originalCount=40, count=originalCount+4*fxCount;
    static constexpr int fxIndex(int m,int i) { return i==12 ? originalCount+48+m : i<9 ? originalCount+m*9+i : originalCount+36+m*3+(i-9); }
    using Snapshot = std::array<int,count>;
    static constexpr const char* names[] = {"Default","Glass","Attack","Tail","Air","Brightness","Motion","Body","Metal","Soft","Bite","Space"};
    juce::AudioParameterInt* params[count]{};
    juce::SmoothedValue<float> ramp[4];
    uint8_t patch[156]{};

    void attach(juce::AudioProcessor& host) {
        for (int i=0; i<40; ++i) {
            int slot=i%10;
            auto label="PHAZ6 M"+juce::String(i/10+1)
                +(slot==0 ? juce::String(" Value") : slot==1 ? juce::String(" Name") : " Route "+juce::String(slot-1));
            int limit=slot==0 ? 100 : slot==1 ? int(std::size(names))-1 : maxRoute;
            auto id=label.removeCharacters(" ");
            params[i]=new juce::AudioParameterInt(juce::ParameterID{id,1},label,0,limit,0);
            host.addParameter(params[i]);
        }
    }
    static int offset(int t) { return (5-t/9)*21+(t%9 ? t%9-1 : 16); }

    Snapshot read() const {
        Snapshot s{};
        for (int i=0;i<count;++i) s[i]=params[i]->get();
        return s;
    }
    void set(int i,int value,bool notify=true) {
        auto* p=params[i];
        if (p->get()==value) return;
        float v=p->convertTo0to1((float)value);
        if (notify) {
            p->beginChangeGesture();
            p->setValueNotifyingHost(v);
            p->endChangeGesture();
        } else static_cast<juce::AudioProcessorParameter*>(p)->setValue(v);
    }
    void restore(const Snapshot& s,bool notify=true) {
        for (int i=count-1;i>=0;--i) set(i,s[i],notify);
    }
    void prepare(double rate) {
        for(int m=0;m<4;++m) {
            ramp[m].reset(rate,0.020);
            ramp[m].setCurrentAndTargetValue(params[m*10]->get());
        }
    }
    static void render(const uint8_t* base,uint8_t* out,const Snapshot& s,const float* amounts) {
        std::memcpy(out,base,156);
        auto delta=sum(amounts,[&](int m,int j){return s[m*10+2+j];});
        for(int t=0;t<54;++t) if(delta[t]!=0) {
            int pos=offset(t);
            out[pos]=(uint8_t)juce::jlimit(0,99,(int)std::lround(base[pos]+delta[t]/100.0f));
        }
    }
    bool update(const uint8_t* base,int samples) {
        auto s=read();
        float amounts[4];
        for(int m=0;m<4;++m) {
            ramp[m].setTargetValue(s[m*10]);
            amounts[m]=ramp[m].skip(samples);
        }
        uint8_t next[156];
        render(base,next,s,amounts);
        bool changed=std::memcmp(patch,next,156)!=0;
        if(changed) std::memcpy(patch,next,156);
        return changed;
    }
};
