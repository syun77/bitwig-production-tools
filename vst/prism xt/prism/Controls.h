#pragma once
#include "Layers.h"
#include <string>
namespace prism {
constexpr const char *names[] = {"Air", "Main", "Body", "Core", "Sub", "Noise"};
struct Controls {
    Patch patch;
    float enabled = 1, voices = 12, curve = 1;
    float size = .45f, width = .6f, density = .6f, bright = .6f, warmth = .25f, air = .35f;
    float punch = .15f, motion = 0, dream = .16f, power = .15f, filter = .9f, output = .65f;
    float unison = 1, detune = 1, stereo = 1, gain = 1;
    float drive = 0, compress = 0, eq = 0, dimension = 0, bassWidth = 0, trebleWidth = 1;
    float delay = 0, reverb = 0, duck = .5f, clip = .1f, autoGain = 1;
    float division = 0, shape = 0, retrigger = 1, volDepth = 1, cutDepth = 0, pitchDepth = 0,
          widthDepth = 0;
    float points[8] = {0, .12f, .6f, .9f, 1, 1, 1, 1};
    float mono = 0, pluck = 0;
    template <class F> void visit(F f) {
        f("Engine", "Prism", enabled, 0, 1, 1);
        auto macro = [&](const char *name, float &v) { f("Easy", name, v, 0, 1, 0); };
        macro("Size", size);
        macro("Width", width);
        macro("Density", density);
        macro("Bright", bright);
        macro("Warmth", warmth);
        macro("Air", air);
        macro("Punch", punch);
        macro("Motion", motion);
        macro("Dream", dream);
        macro("Power", power);
        macro("Filter", filter);
        macro("Output", output);
        auto &s = patch.saw;
        f("Saw", "Voices", voices, 1, 32, 1);
        f("Saw", "Curve", curve, 0, 3, 1);
        f("Saw", "Cents", s.cents, 0, 100, 0);
        auto saw = [&](const char *n, float &v) { f("Saw", n, v, 0, 1, 0); };
        saw("Spread", s.spread);
        saw("Center", s.center);
        saw("Phase", s.phase);
        saw("Random", s.random);
        saw("Drift", s.drift);
        saw("Blend", s.blend);
        saw("Octave Mix", s.octave);
        saw("Brightness", s.bright);
        saw("Softness", s.soft);
        for (int i = 0; i < layers; i++) {
            auto &l = patch.layer[i];
            auto n = names[i];
            f(n, "Level", l.level, 0, 1, 0);
            f(n, "Pan", l.pan, -1, 1, 0);
            f(n, "Octave", l.octave, -3, 3, 1);
            f(n, "Detune", l.detune, 0, 2, 0);
            f(n, "Width", l.width, 0, 2, 0);
            f(n, "HP Hz", l.hp, 10, 16000, 0);
            f(n, "LP Hz", l.lp, 40, 20000, 0);
            f(n, "Attack s", l.attack, .001f, 2, 0);
            f(n, "Release s", l.release, .005f, 5, 0);
            f(n, "Mute", l.mute, 0, 1, 1);
            f(n, "Solo", l.solo, 0, 1, 1);
        }
        f("Smart", "Unison", unison, 0, 1, 1);
        f("Smart", "Detune", detune, 0, 1, 1);
        f("Smart", "Stereo", stereo, 0, 1, 1);
        f("Smart", "Gain", gain, 0, 1, 1);
        f("Smart", "Mono", mono, 0, 1, 1);
        f("FX", "Drive", drive, 0, 1, 0);
        f("FX", "Compress", compress, 0, 1, 0);
        f("FX", "EQ", eq, -1, 1, 0);
        f("FX", "Dimension", dimension, 0, 1, 0);
        f("FX", "Low Width", bassWidth, 0, 2, 0);
        f("FX", "High Width", trebleWidth, 0, 2, 0);
        f("FX", "Delay", delay, 0, 1, 0);
        f("FX", "Reverb", reverb, 0, 1, 0);
        f("FX", "Duck", duck, 0, 1, 0);
        f("FX", "Clip", clip, 0, 1, 0);
        f("FX", "Auto Gain", autoGain, 0, 1, 1);
        f("Motion", "Division", division, 0, 5, 1);
        f("Motion", "Shape", shape, 0, 3, 1);
        f("Motion", "Retrigger", retrigger, 0, 1, 1);
        f("Motion", "Volume", volDepth, 0, 1, 0);
        f("Motion", "Filter", cutDepth, 0, 1, 0);
        f("Motion", "Pitch", pitchDepth, -12, 12, 0);
        f("Motion", "Width", widthDepth, 0, 1, 0);
        for (int i = 0; i < 8; i++)
            f("Motion", ("Point " + std::to_string(i + 1)).c_str(), points[i], 0, 1, 0);
        // Append only: saved Prism states use positional values.
        f("FX", "Pluck", pluck, 0, 100, 1);
    }
    Patch sound() const {
        Patch p = patch;
        auto &s = p.saw;
        s.voices = int(voices);
        s.curve = int(curve);
        s.cents *= .55f + size;
        s.spread = unit(s.spread * (.4f + width));
        s.blend = unit(s.blend * (.5f + .8f * density));
        s.bright = unit(s.bright * (.4f + bright));
        s.soft = unit(s.soft + .35f * warmth);
        p.layer[Air].level *= .25f + 2 * air;
        p.layer[Noise].level *= .2f + 2 * air;
        p.layer[Body].level *= .5f + warmth + size;
        p.layer[Core].level *= .5f + density;
        p.updateSolo();
        return p;
    }
};
} // namespace prism
