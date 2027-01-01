#pragma once
#include "Controls.h"
#include <vector>
namespace prism {
struct Line {
    std::vector<Stereo> data;
    int pos = 0, valid = 0;
    void init(int size) {
        data.assign(size + 2, {});
        pos = 0;
    }
    void push(Stereo x) {
        valid = std::min(valid + 1, int(data.size()));
        data[pos] = x;
        if (++pos == int(data.size()))
            pos = 0;
    }
    Stereo read(float offset) const {
        if (valid <= int(offset))
            return {};
        int a = pos - int(offset);
        if (a < 0)
            a += int(data.size());
        int b = a == 0 ? int(data.size()) - 1 : a - 1;
        return data[a] + (data[b] - data[a]) * (offset - int(offset));
    }
};
struct Rack {
    Stereo tone{}, bass{}, mid{};
    float env[3]{}, low = 0, high = 0, phase = 0, sr = 48000;
    Line history, room[4];
    void reset() {
        tone = bass = mid = {};
        phase = 0;
        for (auto &level : env)
            level = 0;
        history.valid = 0;
        for (auto &line : room)
            line.valid = 0;
    }
    void prepare(float rate) {
        *this = Rack{};
        sr = rate;
        low = pole(160, 1 / sr);
        high = pole(3200, 1 / sr);
        history.init(int(sr * .45f));
        int i = 0;
        for (auto &line : room)
            line.init(int(sr * (.029f + .00631f * i++)));
    }
    Stereo band(Stereo x, int i, float amount) {
        float peak = std::max(std::abs(x.l), std::abs(x.r));
        env[i] += (peak - env[i]) * std::min(1.f, (peak > env[i] ? 500.f : 12.f) / sr);
        return x * ((1 + .3f * amount) / (1 + amount * std::max(0.f, env[i] - .08f) * 5));
    }
    static Stereo saturate(Stereo x, float amount, bool compensate) {
        if (amount == 0)
            return x;
        float g = 1 + 4 * amount;
        Stereo y{std::tanh(g * x.l), std::tanh(g * x.r)};
        return x * (1 - amount) + y * (amount / (compensate ? g : 1.f));
    }
    Stereo tick(Stereo x, const Controls &c, float cutoff = 1) {
        float a = c.filter * cutoff;
        tone = tone + (x - tone) * (.005f + .995f * a * a);
        bool ag = c.autoGain > .5f;
        x = saturate(tone, unit(c.drive + .25f * c.warmth), ag);
        bass = bass + (x - bass) * low;
        mid = mid + (x - mid) * high;
        float comp = unit(c.compress + c.power * .6f);
        auto lo = band(bass, 0, comp).width(c.bassWidth) * (1 - .5f * c.eq);
        auto hi = band(x - mid, 2, comp).width(c.trebleWidth) * (1 + .5f * c.eq);
        x = lo + band(mid - bass, 1, comp) + hi;
        phase += .32f / sr;
        if (phase > 1)
            phase -= 1;
        float offset = .002f * std::sin(2 * pi * phase);
        Stereo chorus{history.read(sr * (.012f + offset)).l, history.read(sr * (.016f - offset)).r};
        Stereo echo = history.read(.375f * sr);
        history.push(x + Stereo{echo.r, echo.l} * (.45f * c.delay));
        x = x + chorus * (c.dimension * .5f) + echo * (c.delay * .5f);
        Stereo wet;
        for (auto &line : room) {
            Stereo t = line.read(float(line.data.size() - 1));
            line.push(x + Stereo{t.r, -t.l} * (.52f + .3f * c.dream));
            wet = wet + t * .25f;
        }
        float mask = 1 / (1 + c.duck * 12 * (std::abs(x.l) + std::abs(x.r)));
        x = x + wet * (mask * unit(c.reverb + c.dream * .65f));
        x = saturate(x, unit(c.clip + c.power * .45f), ag);
        return c.mono > .5f ? x.width(0) : x;
    }
};
} // namespace prism
