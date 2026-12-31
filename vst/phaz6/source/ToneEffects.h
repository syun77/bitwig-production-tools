// PHAZ6 mono insert section, before stereo modulation — GPL-3.0
#pragma once

struct ToneEffects {
    struct Band {
        juce::SingleThreadedIIRFilter filter;
        float lastDb=100.f;

        void process(float* samples,int n,juce::SmoothedValue<float>& db,int band,float rate) {
            using C=juce::IIRCoefficients;
            for(int offset=0;offset<n;) {
                const int block=db.isSmoothing() ? juce::jmin(16,n-offset) : n-offset;
                const float level=db.skip(block);
                if(level==0.f && !db.isSmoothing()) {
                    reset();
                    return;
                }
                if(level!=lastDb) {
                    const float gain=juce::Decibels::decibelsToGain(level);
                    const float high=juce::jmin(6000.f,rate*.45f);
                    filter.setCoefficients(band==0 ? C::makeLowShelf(rate,150,.707,gain)
                        : band==1 ? C::makePeakFilter(rate,1500,.8,gain)
                                  : C::makeHighShelf(rate,high,.707,gain));
                    lastDb=level;
                }
                filter.processSamples(samples+offset,block);
                offset+=block;
            }
        }
        void reset() { filter.reset(); lastDb=100.f; }
    } bands[3];

    float attack=0,release=0,peak=0,gain=1,step=0;
    int remaining=0;
    float sweep=0,stages[4]{},minPole=0,maxPole=0,speed=0;

    void prepare(float rate) {
        attack=1.f-std::exp(-1.f/(.008f*rate));
        release=1.f-std::exp(-1.f/(.12f*rate));
        auto pole=[rate](float hz) {
            float t=std::tan(juce::MathConstants<float>::pi*hz/rate);
            return (1.f-t)/(1.f+t);
        };
        minPole=pole(juce::jmin(1800.f,.4f*rate));
        maxPole=pole(240.f);
        speed=4.f*.24f/rate;
    }
    void resetComp() { peak=step=0; gain=1; remaining=0; }
    void resetPhaser() { sweep=0; std::fill_n(stages,4,0.f); }
    void reset() {
        for(auto& b:bands) b.reset();
        resetComp();
        resetPhaser();
    }
    void compress(float* x,int n,juce::SmoothedValue<float>& control) {
        for(int i=0;i<n;++i) {
            const float amount=control.getNextValue();
            const float input=std::abs(x[i]);
            peak+=(input-peak)*(input>peak ? attack : release);
            // 3:1 above -18 dB, interpolate gain between control updates.
            if(!remaining) {
                const float ratio=juce::jmax(1.f,peak*7.943282f);
                const float target=ratio>1.f ? std::pow(ratio,-2.f/3.f) : 1.f;
                step=(target-gain)/16.f;
                remaining=16;
            }
            --remaining;
            gain+=step;
            x[i]*=1.f+amount*(1.58f*gain-1.f);
        }
        if(control.getCurrentValue()==0) resetComp();
    }
    void phaseShift(float* x,int n,juce::SmoothedValue<float>& control) {
        for(int i=0;i<n;++i) {
            const float wave=.5f+.5f*sweep*(2.f-std::abs(sweep));
            sweep+=speed;
            if(sweep>=2.f) sweep-=4.f;
            const float a=minPole+(maxPole-minPole)*wave;
            float v=x[i];
            for(auto& state:stages) {
                const float y=state-a*v;
                state=v+a*y;
                v=y;
            }
            x[i]+=.5f*control.getNextValue()*(v-x[i]);
        }
        if(control.getCurrentValue()==0) resetPhaser();
    }
};
