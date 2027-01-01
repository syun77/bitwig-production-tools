#pragma once
#include "Controls.h"
namespace prism {
inline Controls factory(int id) {
    Controls c;
    switch (id) {
    case 1: // Kawaii Future Bass
        c.air = .78f;
        c.bright = .86f;
        c.dream = .48f;
        c.motion = .63f;
        c.dimension = .22f;
        c.patch.saw.octave = .24f;
        c.patch.layer[Body].level = .14f;
        c.voices = 14;
        break;
    case 2: // Melodic Dubstep
        c.size = .76f;
        c.density = .96f;
        c.warmth = .55f;
        c.punch = .66f;
        c.power = .65f;
        c.patch.layer[Sub].level = .22f;
        c.voices = 18;
        c.drive = .35f;
        c.output = .54f;
        break;
    case 3: // Trance
        c.curve = 0;
        c.voices = 7;
        c.patch.saw.cents = 26;
        c.patch.saw.center = .72f;
        c.width = .85f;
        c.bright = .78f;
        c.delay = .32f;
        c.reverb = .32f;
        c.punch = .6f;
        break;
    case 4: // Progressive House
        c.voices = 10;
        c.patch.saw.cents = 17;
        c.motion = .54f;
        c.retrigger = 0;
        c.filter = .64f;
        c.cutDepth = .52f;
        c.warmth = .42f;
        c.dimension = .3f;
        c.delay = .18f;
        break;
    }
    return c;
}
inline float vary(float value, uint32_t &seed) { return unit(value + .24f * (random01(seed) - .5f)); }
} // namespace prism
