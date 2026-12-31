// SPDX-License-Identifier: GPL-3.0-or-later
#ifndef PHAZ_AUDIO_MACRO_ROUTES_H
#define PHAZ_AUDIO_MACRO_ROUTES_H
#include <array>
#include <cstdint>

template <int Targets, int Limit> struct MacroRoutes
{
    static_assert(Targets > 0 && Targets <= 64);
    static constexpr int knobs = 4, slots = 8, maxRoute = Targets * 2 * Limit;
    static constexpr int target(int code)
    {
        return code > 0 && code <= maxRoute ? (code - 1) / (2 * Limit) : -1;
    }
    static constexpr int depth(int code)
    {
        if (target(code) < 0)
            return 0;
        int d = (code - 1) % (2 * Limit);
        return d < Limit ? d - Limit : d - Limit + 1;
    }
    static constexpr int encode(int t, int d)
    {
        if (t < 0 || t >= Targets || d == 0 || d < -Limit || d > Limit)
            return 0;
        return 1 + 2 * Limit * t + d + (d < 0 ? Limit : Limit - 1);
    }

    template <class Read> static int slotFor(int wanted, Read read)
    {
        int empty = -1;
        for (int j = 0; j < slots; ++j)
        {
            int t = target(read(j));
            if (t == wanted)
                return j;
            if (t < 0 && empty < 0)
                empty = j;
        }
        return empty;
    }

    template <class Read> static std::array<float, Targets> sum(const float *levels, Read read)
    {
        std::array<float, Targets> delta{};
        for (int m = 0; m < knobs; ++m)
        {
            if (levels[m] == 0)
                continue;
            uint64_t seen = 0;
            for (int j = 0; j < slots; ++j)
            {
                int code = read(m, j), t = target(code);
                if (t < 0 || (seen & (1ULL << t)))
                    continue;
                seen |= 1ULL << t;
                delta[t] += levels[m] * depth(code);
            }
        }
        return delta;
    }
};
#endif
