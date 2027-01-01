#pragma once
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>

namespace prism {
constexpr float pi = 3.141592653589793f;
inline float unit(float x) { return std::clamp(x, 0.f, 1.f); }
inline float random01(uint32_t &s) {
    s = 1664525u * s + 1013904223u;
    return float(s >> 8) / 16777216.f;
}
struct Stereo {
    float l = 0, r = 0;
    Stereo operator*(float g) const { return {l * g, r * g}; }
    Stereo operator+(Stereo b) const { return {l + b.l, r + b.r}; }
    Stereo operator-(Stereo b) const { return {l - b.l, r - b.r}; }
    Stereo width(float w) const {
        float m = (l + r) * .5f, s = (l - r) * .5f * w;
        return {m + s, m - s};
    }
};
struct SawSettings {
    int voices = 12, curve = 0;
    float cents = 22, spread = .85f, center = .45f, phase = 0, random = .9f;
    float drift = .1f, blend = .8f, octave = .1f, bright = .8f, soft = .1f;
};
inline float distribution(float x, int curve, float rnd) {
    switch (curve) {
    case 1:
        return x * std::abs(x);
    case 2:
        return std::copysign(std::sqrt(std::abs(x)), x);
    case 3:
        return std::copysign(rnd, x);
    default:
        return x;
    }
}
// PolyBLEP corrects both sides of the saw discontinuity.
inline float ramp(float t, float dt) {
    float y = 2 * t - 1;
    if (t < dt) {
        float u = t / dt - 1;
        y += u * u;
    } else if (t > 1 - dt) {
        float u = (t - 1) / dt + 1;
        y -= u * u;
    }
    return y;
}
struct Saw {
    struct Voice {
        float phase, pitch, pan, rate, wander;
    };
    std::array<Voice, 32> voices{};
    int count = 0;
    Stereo low{};
    float norm = 1;
    void start(const SawSettings &s, uint32_t &seed) {
        count = std::clamp(s.voices, 1, 32);
        low = {};
        float rnd = 0;
        for (int i = 0; i < count; ++i) {
            // Keep a central voice. Alternate the detune signs for successive pairs.
            float x = i ? float((i + 1) / 2) / (count / 2) * (i % 2 ? 1 : -1) : 0;
            if (i % 2)
                rnd = random01(seed);
            float phase = s.phase + s.random * random01(seed);
            float pan = count == 2 ? (i ? 1.f : -1.f) : (count % 2 == 0 && i == count - 1 ? 0 : x);
            voices[i] = {phase - std::floor(phase), i ? distribution(x, s.curve, rnd) : 0, pan,
                         .13f + .37f * random01(seed), random01(seed)};
        }
        norm = 1 / std::sqrt(float(count));
    }
    Stereo tick(float hz, float invRate, const SawSettings &s) {
        Stereo mix;
        for (int i = 0; i < count; ++i) {
            auto &v = voices[i];
            v.wander += v.rate * invRate;
            if (v.wander >= 1)
                v.wander -= 1;
            float cents = v.pitch * s.cents + s.drift * 5 * (4 * std::abs(v.wander - .5f) - 1);
            float dt = hz * invRate * std::exp2(cents / 1200);
            if (dt >= .49f || dt <= 0)
                continue;
            float y = ramp(v.phase, dt);
            if (s.octave > 0 && dt < .245f)
                y += s.octave * ramp(2 * v.phase - (v.phase >= .5f), 2 * dt);
            v.phase += dt;
            if (v.phase >= 1)
                v.phase -= 1;
            float g = i ? s.blend * norm : (count == 1 ? 1 : (1 - s.blend) + s.center);
            float p = v.pan * s.spread;
            mix = mix + Stereo{1 - p, 1 + p} * (y * g);
        }
        low = low + (mix - low) * (.02f + .98f * s.bright * (1 - .95f * s.soft));
        return low;
    }
};
} // namespace prism
