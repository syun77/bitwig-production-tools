// Per-note spectral decay from PHAZ6 — GPL-3.0
#pragma once
#include <algorithm>
#include <cmath>

struct PluckVoice {
    // Time for the cutoff to fall from the attack bandwidth to the played pitch.
    static float seconds(float control) { return .025f*std::pow(160.f,control); }

    struct Channel {
        float first=0, second=0;
        float filter(float x, float pole) {
            first+=pole*(x-first);
            second+=pole*(first-second);
            return second;
        }
    };
    Channel left;
    float age=0, pole=1, step=0, target=1;
    void advance(float duration,float cyclesPerSample,float rate,int n) {
        pole=target;
        target=1;
        if(duration>0) {
            const float fundamental=std::clamp(cyclesPerSample,20.f/rate,.45f);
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
        return left.filter(x,pole);
    }
};

// Per-note stereo processing. Share the cutoff ramp, never the audio history.
// Keep the 64-sample DX7 cadence independent of host block boundaries.
struct StereoPluck {
    PluckVoice envelope;
    PluckVoice::Channel right;
    int remaining = 0;
    bool filtering = false;

    void process(float& l, float& r, float duration, float hz, float invRate) {
        if (remaining == 0) {
            constexpr int quantum = 64;
            filtering = duration > 0 || envelope.target != 1.f;
            if (filtering)
                envelope.advance(duration, hz * invRate, 1.f / invRate, quantum);
            else
                envelope.age += quantum * invRate;
            remaining = quantum;
        }
        --remaining;
        if (filtering) {
            l = envelope.filter(l);
            r = right.filter(r, envelope.pole);
        }
    }
};
