#include "../prism/Presets.h"
#include "../prism/Engine.h"
#include <cassert>
#include <iostream>
using namespace prism;
int main() {
    uint32_t seed = 42;
    Saw a, b;
    SawSettings s;
    s.voices = 1;
    s.drift = s.random = s.octave = 0;
    s.bright = 1;
    s.soft = 0;
    a.start(s, seed);
    b.start(s, seed);
    float prev = 0;
    int cycles = 0;
    for (int i = 0; i < 48000; ++i) {
        auto x = a.tick(440, 1.f / 48000, s);
        assert(x.l == b.tick(440, 1.f / 48000, s).r);
        cycles += prev < 0 && x.l >= 0;
        prev = x.l;
    }
    assert(std::abs(cycles - 440) <= 1);
    for (int c = 0; c < 4; ++c) {
        s.curve = c;
        s.voices = 32;
        s.cents = 100;
        s.random = 1;
        a.start(s, seed);
        float diff = 0;
        for (int i = 0; i < 4096; ++i) {
            auto x = a.tick(220, 1.f / 44100, s);
            diff += std::abs(x.l - x.r);
        }
        assert(std::isfinite(diff) && diff > 1);
    }
    std::cout << "Prism Saw OK\n";
#include "layers.inc"
    Controls controls;
    auto original = controls.sound();
    controls.size = 1;
    assert(controls.sound().saw.cents > original.saw.cents && controls.patch.saw.cents == 22);
    std::cout << "Macros OK\n";
    Engine engine;
    engine.prepare(48000);
    engine.c.voices = 32;
    engine.update();
    for (int k = 60; k < 68; k++)
        engine.on(k, 0, .7f);
    assert(engine.notes[7].strips[Main].osc.count == 8 &&
           engine.notes[0].strips[Main].osc.count == 32);
    for (int i = 0; i < 1024; i++)
        assert(std::isfinite(engine.tick().l));
    assert(engine.compensation < .5f);
    engine.pedal(0, true);
    engine.off(60, 0);
    assert(engine.notes[0].gate);
    engine.pedal(0, false);
    assert(!engine.notes[0].gate);
    std::cout << "Smart OK\n";
    Rack rack;
    rack.prepare(44100);
    Controls fx;
    fx.reverb = fx.dimension = fx.delay = fx.mono = 1;
    float tail = 0;
    for (int i = 0; i < 220500; i++) {
        auto x = rack.tick(i ? Stereo{} : Stereo{1, 0}, fx);
        assert(x.l == x.r && std::isfinite(x.l));
        if (i > 1000)
            tail += std::abs(x.l);
        if (i > 200000)
            assert(std::abs(x.l) < .001f);
    }
    rack.tick({1.f, 1.f}, fx);
    rack.reset();
    for (int i = 0; i < 24000; i++)
        assert(rack.tick({}, fx).l == 0);
    assert(tail > 0);
    std::cout << "Rack OK\n";
    Motion m;
    fx.motion = 1;
    fx.division = 3;
    fx.shape = 3;
    for (int i = 0; i < 16000; i++)
        assert(m.tick(fx, inv) >= 0);
    assert(std::abs(m.phase - std::round(m.phase)) < .00001);
    m.sync(-.5, fx);
    assert(m.phase == .25);
    std::cout << "Motion OK\n";
    uint32_t first = 5, second = 5;
    assert(vary(.4f, first) == vary(.4f, second));
    for (int i = 0; i < 5; i++) {
        engine.c = factory(i);
        engine.prepare(48000);
        engine.update();
        engine.on(64, 0, 1);
        float power = 0;
        for (int j = 0; j < 12000; j++)
            power += std::abs(engine.tick().l);
        assert(power > 1 && std::isfinite(power));
    }
    std::cout << "Presets OK\n";
}
