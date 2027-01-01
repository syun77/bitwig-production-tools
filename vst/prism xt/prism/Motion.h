#pragma once
#include "Controls.h"
namespace prism {
struct Motion {
    double phase = 0, bpm = 120;
    float value = 1;
    double cycles(const Controls &c) const {
        constexpr double rates[] = {1, 2, 4, 1.5, 3, 6};
        return rates[int(c.division)];
    }
    void sync(double beat, const Controls &c) {
        double t = beat * cycles(c);
        phase = t - std::floor(t);
    }
    float tick(const Controls &c, float inv) {
        float t = float(phase), y;
        switch (int(c.shape)) {
        case 0:
            y = unit(t * 2.5f);
            y = y * y * (3 - 2 * y);
            break;
        case 1:
            y = .5f - .5f * std::cos(2 * pi * t);
            break;
        case 2:
            y = t < .5f ? 1 : 0;
            break;
        default: {
            int i = std::min(7, int(8 * t));
            y = c.points[i] + (c.points[(i + 1) % 8] - c.points[i]) * (8 * t - i);
        }
        }
        phase += cycles(c) * bpm / 60 * inv;
        phase -= std::floor(phase);
        value += (y - value) * std::min(1.f, inv * 650);
        return (1 - value) * c.motion;
    }
};
} // namespace prism
