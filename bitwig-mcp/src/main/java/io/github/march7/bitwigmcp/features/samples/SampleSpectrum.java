package io.github.march7.bitwigmcp.features.samples;

import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded stereo analysis. Level-independent features are used for similarity. */
final class SampleSpectrum {
    record Features(double centroid, double low, double high, double width, double attack,
                    double crest, double rms, double activity, double seconds,
                    Double tempo, String key, List<String> tags) {}

    private int rate, hop;
    private double[] mid, side, envelope;
    private double power, sidePower, peak;

    private double duration;

    boolean audible() { return mid.length >= 32 && power / mid.length >= 1e-10; }

    void start(int sampleRate, int frames, double duration) {
        this.duration = duration;
        power = sidePower = peak = 0;
        rate = sampleRate;
        hop = rate / 200; // approximately 5 ms
        mid = new double[frames];
        side = new double[frames];
        envelope = new double[(frames + hop - 1) / hop];
    }

    void accept(int i, double left, double right) {
        left = Double.isFinite(left) ? Math.clamp(left, -1, 1) : 0;
        right = Double.isFinite(right) ? Math.clamp(right, -1, 1) : 0;
        mid[i] = (left + right) / 2;
        side[i] = (left - right) / 2;
        double energy = (left * left + right * right) / 2;
        power += energy;
        sidePower += side[i] * side[i];
        peak = Math.max(peak, Math.max(Math.abs(left), Math.abs(right)));
        envelope[i / hop] += energy;
    }

    Features finish() {
        if (!audible()) return null;
        double max = Math.sqrt(Arrays.stream(envelope).max().orElseThrow());
        int onset = -1, attackEnd = -1, active = 0;
        for (int i = 0; i < envelope.length; i++) {
            envelope[i] = Math.sqrt(envelope[i]) / max;
            if (envelope[i] >= 0.05 && onset < 0) onset = i;
            if (envelope[i] >= 0.8 && attackEnd < 0) attackEnd = i;
            if (envelope[i] >= 0.1) active++;
        }
        double attack = (attackEnd - onset) * hop * 1000.0 / rate;
        double activity = (double) active / envelope.length;
        double width = Math.sqrt(sidePower / power);
        double rms = 10 * Math.log10(power / mid.length);
        double crest = 20 * Math.log10(peak) - rms;
        double seconds = (double) mid.length / rate;
        double[] signal = sidePower > power / 2 ? side : mid;
        int n = rate > 64000 ? 8192 : 4096;
        double[] re = new double[n], im = new double[n], chroma = new double[12];
        double low = 0, high = 0, total = 0, weighted = 0, tonal = 0;
        int windows = Math.min(32, 1 + signal.length / (n / 2));
        for (int w = 0; w < windows; w++) {
            // Always capture the strongest transient, even for a sparse clip.
            int center = w == 0 ? attackEnd * hop + hop / 2 : (int) ((w - 0.5) * signal.length / (windows - 1));
            for (int i = 0; i < n; i++) {
                int j = center + i - n / 2;
                re[i] = j < 0 || j >= signal.length ? 0 : signal[j] * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / n));
            }
            PresetWavMeasurements.fft(re, im);
            for (int i = 0; i <= n / 2; i++) re[i] = re[i] * re[i] + im[i] * im[i];
            for (int i = 1; i < n / 2; i++) {
                double hz = (double) i * rate / n;
                if (hz > 20000) break;
                double e = re[i];
                total += e;
                weighted += e * hz;
                if (hz < 200) low += e;
                if (hz > 4000) high += e;
                if (hz < 80 || hz > 1600 || e <= re[i - 1] || e <= re[i + 1]) continue;
                double shift = 0.5 * (re[i - 1] - re[i + 1]) / (re[i - 1] + re[i + 1] - 2 * e);
                double note = 69 + 12 * Math.log((i + shift) * rate / n / 440) / Math.log(2);
                if (Math.abs(note - Math.rint(note)) < 0.35) {
                    chroma[Math.floorMod((int) Math.round(note), 12)] += e;
                    tonal += e;
                }
            }
        }
        if (total <= 1e-15) return null;
        double centroid = weighted / total;
        low /= total;
        high /= total;
        var tags = new ArrayList<String>();
        if (centroid >= 2500) tags.add("bright");
        if (centroid <= 500) tags.add("dark");
        if (low >= 0.5) tags.add("bass_heavy");
        if (high >= 0.35) tags.add("airy");
        if (width >= 0.35) tags.add("wide");
        if (width <= 0.05) tags.add("narrow");
        if (attack <= 10) tags.add("fast_attack");
        if (attack >= 100) tags.add("slow_attack");
        if (crest >= 12) tags.add("punchy");
        if (activity >= 0.85) tags.add("sustained");
        return new Features(centroid, low, high, width, attack, crest, rms, activity, seconds,
            tempo(), seconds >= 0.4 && tonal / total > 0.24 ? key(chroma, tonal) : null, tags);
    }

    // Normalized autocorrelation of positive envelope changes, with a minimum of four attacks.
    private Double tempo() {
        if (mid.length < 2 * rate) return null;
        double[] flux = new double[envelope.length];
        int peaks = 0, last = -100;
        double norm = 0;
        for (int i = 0; i < flux.length; i++) {
            flux[i] = Math.max(0, envelope[i] - (i == 0 ? 0 : envelope[i - 1]));
            norm += flux[i] * flux[i];
            if (flux[i] > 0.12 && i - last >= 15) { peaks++; last = i; }
        }
        if (peaks < 4) return null;
        double best = 0.32;
        Double bpm = null;
        for (int b = 70; b <= 190; b++) {
            // Reject periodic subdivisions that do not fit a whole number of four-beat bars.
            double bars = duration * b / 240;
            if (Math.abs(bars - Math.rint(bars)) > 0.025) continue;
            double lag = 60.0 * rate / (hop * b);
            double sum = 0;
            for (int i = 0; i + lag + 1 < flux.length; i++) {
                int k = (int) (i + lag);
                sum += flux[i] * (flux[k] + (flux[k + 1] - flux[k]) * (i + lag - k));
            }
            double score = sum / norm;
            if (score > best) { best = score; bpm = (double) b; }
        }
        return bpm;
    }

    // Only label clear major/minor triads. A pitched one-shot alone cannot establish a key.
    private static String key(double[] chroma, double sum) {
        String[] names = "C C# D D# E F F# G G# A A# B".split(" ");
        for (int i = 0; i < 12; i++) {
            for (int third = 3; third <= 4; third++) {
                double root = chroma[i], middle = chroma[(i + third) % 12], fifth = chroma[(i + 7) % 12];
                if (Math.min(root, Math.min(middle, fifth)) > 0.12 * sum && root + middle + fifth > 0.78 * sum)
                    return names[i] + (third == 3 ? "m" : "maj");
            }
        }
        return null;
    }
}
