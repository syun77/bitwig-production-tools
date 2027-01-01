#pragma once
#include <algorithm>
#include <cmath>

namespace morph
{
// Beat is a single step. The host's existing Gin oscillator owns the clock.
template<class ReadPoint>
float stepCurve(float phase, int count, float glide, ReadPoint read)
{
    const float x = (phase - std::floor(phase)) * count;
    const int i = std::min(int(x), count - 1);
    const float a = read(i);
    if (glide <= 0) return a;
    const float t = std::clamp(1.f + (x - i - 1.f) / glide, 0.f, 1.f);
    return a + (read((i + 1) % count) - a) * t * t * (3.f - 2.f * t);
}

class VowelFilter
{
    // Constant peak gain TPT state variable bandpasses, one pair per formant.
    struct Band
    {
        float z1[2]{}, z2[2]{};
        float tick(int ch, float x, float g, float k, float norm)
        {
            const float v = (z1[ch] + g * (x - z2[ch])) * norm;
            z2[ch] += 2.f * g * v;
            z1[ch] = 2.f * v - z1[ch];
            return k * v;
        }
    } bands[3];
    struct Coeff { float g[3], gain[3], k, mix; } current{};
    bool running = false;

public:
    // Stylised A I U E O. Frequencies in Hz and relative levels in dB.
    static constexpr float hz[5][3] = {
        {800, 1200, 2800}, {300, 2300, 3100}, {340, 820, 2250},
        {520, 1900, 2600}, {480, 950, 2600}
    };
    static constexpr float db[5][3] = {
        {0,-2,-7}, {0,-3,-5}, {0,-4,-10}, {0,-2,-6}, {0,-3,-9}
    };

    void process(float* left, float* right, int n, float rate, float pos, float q, float mix)
    {
        if (n <= 0 || (!running && mix <= 0)) return;
        const float x = std::clamp(pos, 0.f, 1.f) * 4.f;
        const int i = std::min(3, int(x));
        const float t = x - i;
        Coeff target{};
        target.k = 1.f / std::clamp(q, .5f, 12.f);
        target.mix = std::clamp(mix, 0.f, 1.f);
        for (int b = 0; b < 3; ++b)
        {
            const float f = hz[i][b] * std::pow(hz[i+1][b] / hz[i][b], t);
            target.g[b] = std::tan(3.14159265f * std::min(.45f, f / rate));
            target.gain[b] = std::pow(10.f, .05f * std::lerp(db[i][b], db[i+1][b], t));
        }
        // Gin smooths modulation at control rate. Ramp between successive blocks.
        if (!running) { current = target; current.mix = 0; }
        for (int s = 0; s < n; ++s)
        {
            const float frac = float(s+1) / n;
            const float k = std::lerp(current.k, target.k, frac);
            const float wet = std::lerp(current.mix, target.mix, frac);
            float l = 0, r = 0;
            for (int b = 0; b < 3; ++b)
            {
                const float g = std::lerp(current.g[b], target.g[b], frac);
                const float gain = std::lerp(current.gain[b], target.gain[b], frac);
                const float norm = 1.f / (1.f + g * (g + k));
                l += gain * bands[b].tick(0, left[s], g, k, norm);
                r += gain * bands[b].tick(1, right[s], g, k, norm);
            }
            left[s] += wet * (l - left[s]);
            right[s] += wet * (r - right[s]);
        }
        current = target;
        running = target.mix > 0;
        if (!running) *this = {};
    }
};
}
