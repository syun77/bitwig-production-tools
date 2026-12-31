// PHAZ6 output effects — GPL-3.0
#pragma once
#include "FactoryEffects.h"
#include "Macros.h"
#include <vector>
#include "ToneEffects.h"

struct Phaz6Effects {
    enum { drive, chorus, delay, reverb, low, mid, high, compressor, phaser, harm, width, strength, pluck, count };
    static constexpr const char* names[count] = {"Distortion","Chorus","Delay","Reverb","EQLow","EQMid","EQHigh","Compressor","Phaser","Amount","Width","Strength","Pluck"};
    juce::AudioParameterInt* amount[count]{};

    enum Stage { Drive, EQ, Comp, Phaser, Chorus, Delay, Reverb, Harm, Pluck, stageCount };
    static constexpr Stage stageFor[count]={Drive,Chorus,Delay,Reverb,EQ,EQ,EQ,Comp,Phaser,Harm,Harm,Harm,Pluck};
    static constexpr const char* stageNames[stageCount]={"Drive","EQ","Compressor","Phaser","Chorus","Delay","Reverb","Harmonizer","Pluck"};
    juce::AudioParameterBool* stageBypass[stageCount]{};
    juce::AudioParameterBool* bypass=nullptr;
    juce::AudioParameterChoice* harmType=nullptr;
    static int initial(int i) { return i==width || i==strength ? 50 : 0; }
    static bool isEq(int i) { return i>=low && i<=high; }
    using M=Phaz6Macros;
    static_assert(count==M::fxCount);
    static int minimum(int i) { return isEq(i) ? -12 : 0; }
    static int maximum(int i) { return isEq(i) ? 12 : 100; }
    static int span(int i) { return maximum(i)-minimum(i); }
    static int effective(int i,int base,const M::Snapshot& s) {
        int sum=0;
        for(int m=0;m<4;++m) sum+=s[m*10]*s[M::fxIndex(m,i)];
        return juce::jlimit(minimum(i),maximum(i),base+juce::roundToInt(sum*.01f));
    }
    float target(int i,const M::Snapshot& settings) const {
        // Mute the effective amount after macro routing, never the stored controls.
        // The existing ramps fade the inserts and clear their tails at zero.
        if((i<=harm || i==pluck) && (bypass->get() || stageBypass[stageFor[i]]->get())) return 0.f;
        return effective(i,amount[i]->get(),settings)*(isEq(i) ? 1.f : .01f);
    }
    void attach(juce::AudioProcessor& host, M& macros) {
        sources=&macros;
        for(int i=0;i<harm;++i) {
            auto label = juce::String("PHAZ6 FX ") + (isEq(i) ? juce::String("EQ ")+(names[i]+2) : juce::String(names[i]));
            amount[i] = new juce::AudioParameterInt(juce::ParameterID{label.removeCharacters(" "),1},label,isEq(i) ? -12 : 0,isEq(i) ? 12 : 100,0);
            host.addParameter(amount[i]);
        }
        // Append the signed depths after all legacy parameters. The original
        // packed OP routes keep their full range, IDs and automation values.
        auto attachDepths=[&](int first,int last) {
            for(int m=0;m<4;++m) for(int i=first;i<last;++i) {
                auto label="PHAZ6 Depth M"+juce::String(m+1)+" "+names[i];
                auto* depth=new juce::AudioParameterInt(juce::ParameterID{label.removeCharacters(" "),1},
                                                        label,-span(i),span(i),0);
                macros.params[M::fxIndex(m,i)]=depth;
                host.addParameter(depth);
            }
        };
        attachDepths(0,harm);
        for(int i=harm;i<pluck;++i) {
            auto label=juce::String("PHAZ6 Harm ")+names[i];
            amount[i]=new juce::AudioParameterInt(juce::ParameterID{label.removeCharacters(" "),1},
                                                 label,0,100,initial(i));
            host.addParameter(amount[i]);
        }
        harmType=new juce::AudioParameterChoice(juce::ParameterID{"PHAZ6HarmType",1},"PHAZ6 Harm Type",
            juce::StringArray{"Octave","Fifth","Shimmer","Metallic","Air"},0);
        host.addParameter(harmType);
        attachDepths(harm,pluck);
        // Append to keep all existing parameter indices stable.
        bypass=new juce::AudioParameterBool(juce::ParameterID{"PHAZ6FXBypass",1},"PHAZ6 FX Bypass",false);
        host.addParameter(bypass);
        auto attachSwitch=[&](int i) {
            auto label=juce::String("PHAZ6 Bypass ")+stageNames[i];
            stageBypass[i]=new juce::AudioParameterBool(juce::ParameterID{label.removeCharacters(" "),1},label,false);
            host.addParameter(stageBypass[i]);
        };
        for(int i=0;i<Pluck;++i) attachSwitch(i);
        amount[pluck]=new juce::AudioParameterInt(juce::ParameterID{"PHAZ6Pluck",1},"PHAZ6 Pluck",0,100,0);
        host.addParameter(amount[pluck]);
        attachDepths(pluck,count);
        attachSwitch(Pluck);
    }
    using Levels = FactoryEffects::Levels;
    static_assert(std::tuple_size<Levels>::value==pluck+1);
    // Comparison switches stay independent of factory preset selection.
    struct Snapshot { Levels levels; int decay=0; };
    Snapshot snapshot() const {
        Snapshot s{};
        for(int i=0;i<pluck;++i) s.levels[i]=amount[i]->get();
        s.levels.back()=harmType->getIndex();
        s.decay=amount[pluck]->get();
        return s;
    }
    void recall(const Snapshot& s) {
        auto set=[](juce::RangedAudioParameter* p,int current,int value) {
            if(current==value) return;
            p->beginChangeGesture();
            p->setValueNotifyingHost(p->convertTo0to1((float)value));
            p->endChangeGesture();
        };
        for(int i=0;i<pluck;++i) set(amount[i],amount[i]->get(),s.levels[i]);
        set(harmType,harmType->getIndex(),s.levels.back());
        set(amount[pluck],amount[pluck]->get(),s.decay);
        clearRequested.store(true);
    }
    juce::ValueTree save() const {
        juce::ValueTree state("effects");
        for(int i=0;i<count;++i) state.setProperty(names[i],amount[i]->get(),nullptr);
        juce::ValueTree stages("stageBypass");
        for(int i=0;i<stageCount;++i) stages.setProperty(stageNames[i],stageBypass[i]->get(),nullptr);
        state.addChild(stages,-1,nullptr);
        state.setProperty("bypass",bypass->get(),nullptr);
        state.setProperty("harmType",harmType->getIndex(),nullptr);
        return state;
    }
    void restore(const juce::ValueTree& state) {
        const auto stages=state.getChildWithName("stageBypass");
        for(int i=0;i<stageCount;++i)
            static_cast<juce::AudioProcessorParameter*>(stageBypass[i])->setValue(
                (bool)stages.getProperty(stageNames[i],false) ? 1.f : 0.f);
        static_cast<juce::AudioProcessorParameter*>(bypass)->setValue(
            (bool)state.getProperty("bypass",false) ? 1.f : 0.f);
        static_cast<juce::AudioProcessorParameter*>(harmType)->setValue(
            harmType->convertTo0to1((float)juce::jlimit(0,4,(int)state.getProperty("harmType",0))));
        for(int i=0;i<count;++i) {
            int value = juce::jlimit(isEq(i) ? -12 : 0,isEq(i) ? 12 : 100,(int)state.getProperty(names[i],initial(i)));
            static_cast<juce::AudioProcessorParameter*>(amount[i])->setValue(amount[i]->convertTo0to1((float)value));
        }
        clearRequested.store(true);
    }
    void prepare(double rate) {
        sampleRate = (float)rate;
        tone.prepare(sampleRate);
        mod.assign(juce::roundToInt(rate*.025)+4,0.f);
        echoL.assign(juce::roundToInt(rate*.300),0.f);
        echoR.assign(juce::roundToInt(rate*.375),0.f);
        juce::Reverb::Parameters p;
        p.roomSize=.55f; p.damping=.55f; p.wetLevel=.32f; p.dryLevel=0;
        room.setParameters(p);
        room.setSampleRate(rate);
        for(auto& s:mix) s.reset(rate,.015);
        reset();
    }
    void reset() {
        modPos=modFilled=leftPos=rightPos=0;
        std::fill(echoL.begin(),echoL.end(),0.f);
        std::fill(echoR.begin(),echoR.end(),0.f);
        phase=0;
        room.reset();
        tone.reset();
        auto settings=sources->read();
        for(int i=0;i<harm;++i) mix[i].setCurrentAndTargetValue(target(i,settings));
    }

    void process(juce::AudioBuffer<float>& buffer) {
        if(clearRequested.exchange(false)) reset();
        int n=buffer.getNumSamples();
        if(!n) return;
        const auto settings=sources->read();
        bool active[harm]{};
        for(int i=0;i<harm;++i) {
            mix[i].setTargetValue(target(i,settings));
            active[i]=mix[i].isSmoothing() || mix[i].getTargetValue()!=0;
        }
        if(std::none_of(active,active+harm,[](bool on){return on;})) return;
        float* l=buffer.getWritePointer(0);
        float* r=buffer.getNumChannels()>1 ? buffer.getWritePointer(1) : nullptr;
        if(active[drive]) {
            for(int i=0;i<n;++i) {
                float a=mix[drive].getNextValue(), x=l[i];
                float hot=x*(2.f+18.f*a);
                float out=x+a*(.52f*hot/(1.f+std::abs(hot))-x);
                l[i]=out;
                if(r) r[i]=out;
            }
        }
        // The synth and distortion produce identical channels. Run these inserts once.
        if(active[low] || active[mid] || active[high] || active[compressor] || active[phaser]) {
            for(int i=low;i<=high;++i)
                if(active[i]) tone.bands[i-low].process(l,n,mix[i],i-low,sampleRate);
            if(active[compressor]) tone.compress(l,n,mix[compressor]);
            if(active[phaser]) tone.phaseShift(l,n,mix[phaser]);
            if(r) std::copy_n(l,n,r);
        }
        if(active[chorus]) {
            for(int i=0;i<n;++i) {
                float a=.48f*mix[chorus].getNextValue(), x=l[i];
                float swing=phase*(2.f-std::abs(phase));
                phase+=4.f*.33f/sampleRate;
                if(phase>=2.f) phase-=4.f;
                l[i]+=a*(tap(.014f+.004f*swing)-x);
                if(r) r[i]+=a*(tap(.014f-.004f*swing)-x);
                mod[modPos]=x;
                if(++modPos==(int)mod.size()) modPos=0;
                if(modFilled<(int)mod.size()) ++modFilled;
            }
            if(mix[chorus].getCurrentValue()==0) modFilled=0;
        }
        if(active[delay]) {
            for(int i=0;i<n;++i) {
                float a=mix[delay].getNextValue();
                echo(l[i],a,echoL,leftPos);
                if(r) echo(r[i],a,echoR,rightPos);
            }
            if(mix[delay].getCurrentValue()==0) {
                std::fill(echoL.begin(),echoL.end(),0.f);
                std::fill(echoR.begin(),echoR.end(),0.f);
            }
        }
        if(active[reverb]) {
            float wl[128],wr[128];
            for(int start=0;start<n;start+=128) {
                int size=juce::jmin(128,n-start);
                std::copy_n(l+start,size,wl);
                if(r) {
                    std::copy_n(r+start,size,wr);
                    room.processStereo(wl,wr,size);
                } else room.processMono(wl,size);
                for(int i=0;i<size;++i) {
                    float a=mix[reverb].getNextValue();
                    l[start+i]+=a*(wl[i]-.45f*l[start+i]);
                    if(r) r[start+i]+=a*(wr[i]-.45f*r[start+i]);
                }
            }
            if(mix[reverb].getCurrentValue()==0) room.reset();
        }
    }
private:
    float tap(float seconds) const {
        float offset=seconds*sampleRate;
        int samples=(int)offset;
        if(samples>=modFilled) return 0.f;
        int i=modPos-samples;
        if(i<0) i+=(int)mod.size();
        int j=i==0 ? (int)mod.size()-1 : i-1;
        return mod[i]+(offset-samples)*(mod[j]-mod[i]);
    }
    static void echo(float& x,float a,std::vector<float>& ring,int& pos) {
        float repeat=ring[pos];
        ring[pos]=x+.36f*repeat;
        if(++pos==(int)ring.size()) pos=0;
        x+=a*(.65f*repeat-.25f*x);
    }
    std::atomic<bool> clearRequested{false};
    juce::SmoothedValue<float> mix[harm];
    M* sources=nullptr;
    ToneEffects tone;
    juce::Reverb room;
    std::vector<float> mod,echoL,echoR;
    float sampleRate=44100,phase=0;
    int modPos=0,modFilled=0,leftPos=0,rightPos=0;
};
