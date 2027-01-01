#include "../prism/Engine.h"
#include <cstdio>
#include <ctime>

// Compare otherwise identical patches. Zero loop counts are diagnostic only.
static double run(int rate, int keys, int voices, bool smart, bool octave, bool skip) {
    prism::Engine e;
    e.prepare(rate);
    e.c.voices = voices;
    e.c.unison = smart;
    if (!octave)
        e.c.patch.saw.octave = 0;
    e.update();
    for (int i = 0; i < keys; ++i)
        e.on(42 + i, 0, 40.f / 127);
    int loops = 0;
    for (auto &note : e.notes)
        for (auto &strip : note.strips) {
            if (skip)
                strip.osc.count = 0;
            loops += strip.osc.count;
        }
    constexpr int block = 256;
    int frames = rate / 2;
    double cpu[3]{};
    double sum = 0;
    for (int rep = -1; rep < 3; ++rep) {
        auto start = clock();
        for (int i = 0; i < frames; ++i) {
            if (!(i % block))
                e.update();
            auto x = e.tick();
            sum += x.l + x.r;
        }
        if (rep >= 0)
            cpu[rep] = 100. * (clock() - start) / CLOCKS_PER_SEC * rate / frames;
    }
    std::sort(cpu, cpu + 3);
    printf("%d keys=%d voices=%d smart=%d octave=%d loops=%d CPU=%.2f%% ns/frame=%.1f check=%.5f\n",
           rate, keys, voices, smart, octave, loops, cpu[1], cpu[1] * 1e7 / rate, sum);
    fflush(stdout);
    return cpu[1];
}
int main() {
    for (int rate : {48000, 96000}) {
        run(rate, 0, 32, false, true, false);
        run(rate, 4, 12, true, true, false);
        run(rate, 24, 32, true, true, false);
        run(rate, 24, 32, false, true, true);
        run(rate, 24, 12, false, true, false);
        run(rate, 24, 32, false, false, false);
        run(rate, 24, 32, false, true, false);
    }
}
