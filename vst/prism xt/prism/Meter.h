#pragma once
namespace prism {
// Single producer and single consumer. Drop frames when the editor is closed.
struct Meter {
    static constexpr int length = 512;
    std::array<Stereo, length> samples{};
    int cursor = 0, voices = 0;
    float load = 0;
    std::atomic<bool> ready{false};
    void capture(const float *l, const float *r, int size, int count, float cpu) {
        if (ready.load(std::memory_order_acquire))
            return;
        for (int i = 0; i < size; i++) {
            samples[cursor++] = {l[i], r[i]};
            if (cursor == length) {
                voices = count;
                load = cpu;
                cursor = 0;
                ready.store(true, std::memory_order_release);
                return;
            }
        }
    }
};
struct Visual {
    std::array<Stereo, Meter::length> samples{};
    std::array<float, 2 * Meter::length> spectrum{};
    juce::dsp::FFT fft{9};
    int voices = 0;
    float cpu = 0, correlation = 0, rms = 0;
    void read(Meter &meter) {
        if (!meter.ready.load(std::memory_order_acquire))
            return;
        samples = meter.samples;
        voices = meter.voices;
        cpu = .9f * cpu + .1f * meter.load;
        meter.ready.store(false, std::memory_order_release);
        double a = 0, b = 0, lr = 0;
        spectrum.fill(0);
        for (int i = 0; i < Meter::length; i++) {
            auto s = samples[i];
            spectrum[i] = (s.l + s.r) * .25f * (1 - std::cos(2 * pi * i / Meter::length));
            a += s.l * s.l;
            b += s.r * s.r;
            lr += s.l * s.r;
        }
        fft.performFrequencyOnlyForwardTransform(spectrum.data());
        correlation = float(lr / std::sqrt(a * b + 1e-24));
        rms = float(std::sqrt((a + b) / (2 * Meter::length)));
    }
    void paint(juce::Graphics &g, int width, int y, int count, float cents, float spread) {
        g.setColour(juce::Colour(0xff151d34));
        g.fillRoundedRectangle(18.f, float(y), float(width - 36), 86, 8);
        juce::Path triangle;
        triangle.addTriangle(42, y + 69, 74, y + 14, 106, y + 69);
        g.setColour(juce::Colour(0xff95f4ff));
        g.strokePath(triangle, juce::PathStrokeType(1.6f));
        for (int i = 0; i < count; i++) {
            float t = count == 1 ? .5f : float(i) / (count - 1);
            g.setColour(juce::Colour::fromHSV(.49f + .39f * t, .55f, .95f, .3f + unit(6 * rms)));
            g.drawLine(74, y + 42, 130 + width * .12f * spread,
                       y + 42 + (t - .5f) * (8 + 68 * unit(cents / 55)), 1.5f);
        }
        for (int i = 0; i < 50; i++) {
            int bin = std::min(255, int(std::pow(255.f, i / 49.f)));
            float h = unit((std::log10(.0001f + spectrum[bin]) + 3) * .22f) * 66;
            g.setColour(juce::Colour::fromHSV(.49f + i * .006f, .55f, .95f, 1.f));
            g.fillRect(width * .34f + i * width * .005f, y + 75 - h, width * .004f, h);
        }
        g.setColour(juce::Colour(0xaa82eff1));
        for (auto v : samples)
            g.fillRect(width * .66f + std::clamp(82 * (v.l - v.r), -35.f, 35.f),
                       y + 43 - std::clamp(60 * (v.l + v.r), -38.f, 38.f), 1.6f, 1.6f);
        g.setFont(14.f);
        g.drawMultiLineText("NOTES  " + juce::String(voices) + "\nCORR   " +
                                juce::String(correlation, 2) + "\nDSP     " + juce::String(cpu, 1) +
                                " %",
                            int(width * .76), y + 24, int(width * .22));
    }
};
} // namespace prism
