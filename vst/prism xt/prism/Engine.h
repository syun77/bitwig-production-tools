#pragma once
#include "Rack.h"
#include "Motion.h"
namespace prism {
struct Engine {
    Controls c;
    Rack fx;
    Motion motion;
    Patch p;
    std::array<Note, 24> notes{};
    float pluckDuration = 0;
    float inv = 1.f / 48000;
    uint32_t serial = 0;
    std::array<float, 16> bend{};
    std::array<bool, 16> sustain{};
    bool active = false;
    float compensation = 1, target = 1;
    int sounding = 0;
    void balance() {
        sounding = 0;
        for (auto &n : notes)
            if (n.key >= 0 && n.gate)
                ++sounding;
        target = c.gain > .5f ? 1 / std::sqrt(float(std::max(1, sounding))) : 1;
    }
    void reset() {
        for (auto &n : notes)
            n.key = -1;
        fx.reset();
        motion = Motion{};
        sounding = 0;
        target = compensation = 1;
        sustain.fill(false);
        bend.fill(1);
        active = false;
    }
    void prepare(double sr) {
        inv = 1.f / sr;
        fx.prepare(sr);
        reset();
    }
    void update() {
        p = c.sound();
        pluckDuration = c.pluck > 0 ? PluckVoice::seconds(.01f * c.pluck) : 0;
        balance();
        for (auto &n : notes)
            if (n.key >= 0)
                n.configure(p, inv);
    }
    void on(int k, int ch, float vel) {
        if (c.retrigger > .5f)
            motion.phase = 0;
        Note *slot = &notes[0];
        for (auto &n : notes) {
            if (n.key < 0) {
                slot = &n;
                break;
            }
            if (n.gate < slot->gate || (n.gate == slot->gate && n.age > slot->age))
                slot = &n;
        }
        auto patch = p;
        if (c.unison > .5f) {
            int keys = 1;
            for (auto &n : notes)
                if (n.key >= 0 && n.gate)
                    ++keys;
            patch.saw.voices = std::min(p.saw.voices, keys == 1   ? 32
                                                      : keys == 2 ? 24
                                                                  : std::max(2, 64 / keys));
        }
        slot->start(k, ch, vel, patch, inv, ++serial);
        balance();
    }
    void off(int k, int ch) {
        for (auto &n : notes)
            if (n.key == k && n.channel == ch && n.gate && !n.held) {
                n.held = sustain[ch];
                n.gate = n.held;
                balance();
                break;
            }
    }
    void pedal(int ch, bool down) {
        sustain[ch] = down;
        if (!down)
            for (auto &n : notes)
                if (n.channel == ch && n.held)
                    n.gate = n.held = false;
        balance();
    }
    Stereo tick() {
        float amount = motion.tick(c, inv);
        float pitch = std::exp2(-amount * c.pitchDepth / 12);
        Stereo x;
        for (auto &n : notes)
            if (n.key >= 0) {
                float zone = unit((n.key - 30) / 54.f);
                auto y = n.tick(p, inv, bend[n.channel] * pitch, c.detune > .5f ? .35f + zone : 1.f);
                n.pluck.process(y.l, y.r, pluckDuration, n.hz * bend[n.channel] * pitch, inv);
                if (c.stereo > .5f)
                    y = y.width(.15f + zone);
                x = x + y * (1 + c.punch * std::exp(-n.age * 40));
            }
        compensation += (target - compensation) * std::min(1.f, inv * 100);
        x = x.width(1 - amount * c.widthDepth);
        return fx.tick(x * (.24f * compensation), c, 1 - amount * c.cutDepth) *
               (c.output * (1 - amount * c.volDepth));
    }
};
} // namespace prism
