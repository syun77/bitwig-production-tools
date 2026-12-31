// Per-note spectral decay for PHAZ6 — GPL-3.0
#pragma once
#include <algorithm>
#include <cmath>

struct PluckVoice {
    // Time for the cutoff to fall from the attack bandwidth to the played pitch.
    static float seconds(float control) { return .025f*std::pow(160.f,control); }

    float age=0, pole=1, first=0, second=0, step=0, target=1;
    void advance(float duration,float pitchStep,float rate,int n) {
        // Freqlut supplies Q24 cycles/sample. Each voice keeps its own attack.
        pole=target;
        target=1;
        if(duration>0) {
            const float fundamental=std::clamp(pitchStep/16777216.f,20.f/rate,.45f);
            const float start=std::min(.45f,18000.f/rate);
            const float t=std::min(8.f,age/duration);
            const float cutoff=std::max(.04f*fundamental,
                start*std::pow(std::min(1.f,fundamental/start),t));
            target=1.f-std::exp(-6.2831853f*cutoff);
        }
        age+=n/rate;
        step=(target-pole)/n;
    }
    float filter(float x) {
        pole+=step;
        first+=pole*(x-first);
        second+=pole*(first-second);
        return second;
    }
};
