#pragma once
#include "../../common/Pluck.h"
#include "Saw.h"

namespace prism {
constexpr int layers = 6;
enum LayerId { Air, Main, Body, Core, Sub, Noise };
struct Layer {
    float level = 0, pan = 0, octave = 0, detune = 1, width = 1;
    float hp = 20, lp = 20000, attack = .006f, release = .25f, mute = 0, solo = 0;
};
struct Patch {
    SawSettings saw;
    std::array<Layer, layers> layer{{{.17f, 0, 1, 1.35f, 1, 1800, 19000},
                                     {.75f, 0, 0, 1, 1, 100, 17000},
                                     {.22f, 0, -1, .5f, .5f, 60, 3000},
                                     {.18f, 0, 0, 0, 0, 80, 8000},
                                     {0, 0, -2, 0, 0, 20, 180},
                                     {.035f, 0, 0, 0, 1, 7000, 19000}}};
    bool solo = false;
    void updateSolo() {
        solo = false;
        for (auto &l : layer)
            solo |= l.solo > .5f;
    }
};
inline float pole(float hz, float inv) { return 1 - std::exp(-2 * pi * hz * inv); }
struct Strip {
    Saw osc;
    float phase = 0, env = 0, frequency = 0, hp = 0, lp = 0, up = 0, down = 0;
    Stereo highState{}, lowState{};
    void configure(const Layer &l, float hz, float inv) {
        frequency = hz * std::exp2(l.octave);
        hp = pole(l.hp, inv);
        lp = pole(l.lp, inv);
        up = inv / l.attack;
        down = inv / l.release;
    }
    Stereo tick(int id, const Layer &l, const SawSettings &base, bool gate, bool solo, float inv,
                float bend, uint32_t &seed) {
        env = unit(env + (gate ? up : -down));
        if (env == 0 || l.mute > .5f || (solo && l.solo <= .5f) || l.level == 0)
            return {};
        Stereo x;
        if (id == Noise) {
            x = {2 * random01(seed) - 1, 2 * random01(seed) - 1};
        } else if (id == Sub) {
            float dt = frequency * bend * inv;
            if (dt >= .49f)
                return {};
            phase += dt;
            phase -= std::floor(phase);
            float v = std::sin(phase * 2 * pi);
            x = {v, v};
        } else {
            auto s = base;
            s.cents *= l.detune;
            if (id == Core)
                s.drift = s.octave = 0;
            x = osc.tick(frequency * bend, inv, s);
        }
        highState = highState + (x - highState) * hp;
        lowState = lowState + (x - highState - lowState) * lp;
        auto y = lowState.width(l.width) * (env * l.level);
        return {y.l * unit(1 - l.pan), y.r * unit(1 + l.pan)};
    }
};
struct Note {
    StereoPluck pluck;
    int key = -1, channel = 0;
    bool gate = false, held = false;
    float velocity = 0, hz = 0, age = 0;
    uint32_t seed = 1;
    std::array<Strip, layers> strips;
    void configure(const Patch &p, float inv) {
        for (int i = 0; i < layers; i++)
            strips[i].configure(p.layer[i], hz, inv);
    }
    void start(int k, int ch, float vel, const Patch &p, float inv, uint32_t serial) {
        pluck = {};
        key = k;
        channel = ch;
        gate = true;
        held = false;
        velocity = vel;
        age = 0;
        seed = serial;
        hz = 440 * std::exp2((k - 69) / 12.f);
        for (int i = 0; i < layers; i++) {
            auto &strip = strips[i];
            strip = Strip{};
            auto s = p.saw;
            if (i == Core)
                s.voices = 1;
            if (i == Air || i == Body)
                s.voices = std::max(1, s.voices / 2);
            if (i < Sub)
                strip.osc.start(s, seed);
        }
        configure(p, inv);
    }
    Stereo tick(const Patch &p, float inv, float bend = 1, float scale = 1) {
        if (key < 0)
            return {};
        auto settings = p.saw;
        settings.cents *= scale;
        bool alive = false;
        Stereo x;
        for (int i = 0; i < layers; i++) {
            auto &strip = strips[i];
            x = x + strip.tick(i, p.layer[i], settings, gate, p.solo, inv, bend, seed);
            alive |= strip.env > 0 && p.layer[i].level > 0;
        }
        if (!gate && !alive)
            key = -1;
        age += inv;
        return x * velocity;
    }
};
} // namespace prism
