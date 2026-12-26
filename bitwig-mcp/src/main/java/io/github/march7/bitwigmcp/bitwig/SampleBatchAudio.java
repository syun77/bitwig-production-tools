package io.github.march7.bitwigmcp.bitwig;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Meter the exact faded excerpts, then apply one fixed gain to each stereo pair. */
public final class SampleBatchAudio {
    public static final int RATE = 48000;
    public static final double CEILING = PresetBatchAudio.CEILING;

    public record Clip(float[] samples, double lufs, double peak) {
        public int frames() { return samples.length / 2; }
        public double maxTarget() { return lufs + CEILING - peak; }
    }

    public static Clip measure(float[] samples) throws IOException {
        int frames = samples.length / 2;
        if (frames < 32) throw new IOException("Excerpt too short to audition");
        double peak = 0;
        int fadeIn = Math.min(12, frames / 8);
        int fadeOut = Math.min(240, frames / 8);
        for (int i = 0; i < frames; i++) {
            double ramp = Math.min(1, Math.min((double)i / fadeIn, (double)(frames - 1 - i) / fadeOut));
            for (int c = 0; c < 2; c++) {
                float value = samples[i * 2 + c] *= (float)ramp;
                if (!Float.isFinite(value)) throw new IOException("Non-finite audio");
                peak = Math.max(peak, Math.abs(value));
            }
        }
        if (peak < 0.0001) throw new IOException("Excerpt is silent or too quiet");
        // Raise quiet material for the absolute gate. Pad the meter, never the output.
        var meter = new PresetAcoustics.Analyzer(RATE, 2048);
        for (int i = 0; i < frames; i++) meter.sample(samples[2*i] / peak, samples[2*i + 1] / peak);
        for (int i = frames; i < RATE * 4 / 10; i++) meter.sample(0, 0);
        Double loudness = meter.integrated();
        if (loudness == null) throw new IOException("Cannot measure excerpt loudness");
        double peakDb = 20 * Math.log10(peak);
        return new Clip(samples, loudness + peakDb, peakDb);
    }

    public static void write(Path wav, List<Clip> clips, int gap, double target) throws IOException {
        long frames = clips.stream().mapToLong(Clip::frames).sum() + (long)gap * (clips.size() - 1);
        byte[] silence = new byte[gap * 6];
        byte[] block = new byte[4096 * 6];
        try (var out = new BufferedOutputStream(Files.newOutputStream(wav))) {
            out.write(PresetBatchAudio.header(frames, RATE));
            for (int i = 0; i < clips.size(); i++) {
                if (i > 0) out.write(silence);
                var clip = clips.get(i);
                double gain = Math.pow(10, (target - clip.lufs()) / 20);
                for (int start = 0; start < clip.samples.length; start += block.length / 3) {
                    int count = Math.min(clip.samples.length - start, block.length / 3);
                    for (int j = 0; j < count; j++)
                        PresetBatchAudio.encode(block, j * 3, gain * clip.samples[start + j]);
                    out.write(block, 0, count * 3);
                }
            }
        }
    }
}
