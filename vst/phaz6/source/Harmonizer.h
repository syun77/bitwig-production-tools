// PHAZ6 — GPL-3.0. Pitch-tracked partials follow the envelope of each FM voice.
#pragma once
#include <array>
#include <atomic>
#include <cmath>

struct Harmonizer {
    static constexpr int partials=4, frame=1024;
    static constexpr float ratios[5][partials]={
        {2,4,8,16}, {1.5f,3,6,12}, {3,4,6,8}, {2.4142f,3.732f,5.196f,7.4142f}, {5,8,12,16}
    };
    struct Voice {
        uint32_t phase[partials]{};
        float gain[partials]{}, power=0;
    };
    struct Scope {
        std::atomic<bool> open{false}, ready{false};
        std::array<float,frame> dry{},added{};
        int write=0;
        void push(const float* x,const float* y,int n) {
            if(!open.load(std::memory_order_relaxed) || ready.load(std::memory_order_acquire)) return;
            const int size=juce::jmin(n,frame-write);
            std::copy_n(x,size,dry.data()+write);
            std::copy_n(y,size,added.data()+write);
            if((write+=size)==frame) {
                write=0;
                ready.store(true,std::memory_order_release);
            }
        }
    } scope;
    float weights[partials]{}, follow=0;
    int type=0;
    bool active=false;
    void prepare(double rate,int quantum) {
        follow=1.f-std::exp(-quantum/(.006f*(float)rate));
        active=false;
    }
    void configure(int mode,float amount,float width,float strength) {
        type=mode;
        float total=0;
        for(int i=0;i<partials;++i) {
            const float reach=juce::jlimit(0.f,1.f,1.f+3.f*width-i);
            weights[i]=reach/(1.f+i*(.12f+1.25f*strength));
            total+=weights[i]*weights[i];
        }
        const float scale=.78f*amount/std::sqrt(total);
        for(auto& w:weights) w*=scale;
    }
    // Phase increments are in the synth's Q24 cycles/sample format.
    template<class Sine>
    void add(Voice& voice,float step,const float* input,float* out,int n,Sine sine) const {
        float power=0;
        for(int j=0;j<n;++j) power+=input[j]*input[j];
        voice.power+=follow*(power/n-voice.power);
        const float env=std::sqrt(juce::jmax(0.f,voice.power));
        for(int k=0;k<partials;++k) {
            const float freq=step*ratios[type][k];
            const float rolloff=juce::jlimit(0.f,1.f,(.48f-freq/16777216.f)*16.f);
            const float target=env*weights[k]*rolloff;
            float g=voice.gain[k];
            if(g==0 && target==0) continue;
            if(freq>=.5f*16777216.f || freq<=0) {voice.gain[k]=0; continue;}
            const float dg=(target-g)/n;
            const auto delta=(uint32_t)(freq+.5f);
            auto phase=voice.phase[k];
            for(int j=0;j<n;++j) {
                g+=dg;
                out[j]+=g*sine(phase);
                phase+=delta;
            }
            voice.phase[k]=phase;
            voice.gain[k]=target;
        }
    }
};
