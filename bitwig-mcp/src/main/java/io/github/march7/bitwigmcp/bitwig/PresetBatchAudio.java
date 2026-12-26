package io.github.march7.bitwigmcp.bitwig;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements.*;

/** Two streaming passes, preserving stereo balance, timing and dynamics within each take. */
public final class PresetBatchAudio {
    public static final double CEILING = -1;
    public record Level(double lufs, double peak) {}
    public record Plan(int rate, long frames, int gap, double target, List<Level> levels) {}

    public static Plan plan(List<PresetPreview> takes, int gapMs, double target) throws IOException {
        int rate = takes.getFirst().measurements().sampleRate();
        int gap = (int)Math.round(rate * gapMs / 1000.);
        long frames = (long)gap * (takes.size()-1);
        for (var take : takes) {
            if (take.measurements().sampleRate() != rate) throw new IOException("Choose previews with the same sample rate");
            frames += take.measurements().frames();
        }
        if (frames > 512L*1024*1024/6) throw new IOException("Batch exceeds 512 MiB. Choose fewer presets");
        var levels = new ArrayList<Level>();
        for (var take : takes) {
            // Lift very quiet previews above the absolute loudness gate for measurement only.
            var level = process(take, -take.measurements().peakDbfs(), null);
            levels.add(level);
            target = Math.min(target, CEILING - level.peak() + level.lufs());
        }
        return new Plan(rate, frames, gap, target, levels);
    }

    public static void write(Path file, List<PresetPreview> takes, Plan plan) throws IOException {
        try (var out = new BufferedOutputStream(Files.newOutputStream(file))) {
            out.write(header(plan.frames(),plan.rate()));
            byte[] silence = new byte[plan.gap()*6];
            for (int i=0; i<takes.size(); i++) {
                if (i>0) out.write(silence);
                process(takes.get(i), plan.target()-plan.levels().get(i).lufs(), out);
            }
        }
    }

    private static Level process(PresetPreview take, double gainDb, OutputStream out) throws IOException {
        var m = take.measurements();
        if (!take.available(true)) throw new IOException("Preview changed. Refresh preview analysis");
        double gain = Math.pow(10, gainDb/20), peak = 0;
        var meter = new PresetAcoustics.Analyzer(m.sampleRate(), 2048);
        try (var file = new RandomAccessFile(take.wav(), "r")) {
            var wave = Wave.read(file);
            if (wave.rate()!=m.sampleRate() || wave.frames()!=m.frames()) throw new IOException("Preview metadata mismatch");
            file.seek(wave.offset());
            int width = wave.sampleBytes();
            byte[] input = new byte[4096*2*width], output = new byte[4096*6];
            for (long pos=0; pos<wave.frames(); pos+=4096) {
                int count = (int)Math.min(4096, wave.frames()-pos);
                file.readFully(input, 0, count*2*width);
                for (int i=0; i<count; i++) {
                    // Short boundary ramps prevent clicks even with a zero gap.
                    double fade = Math.min(1, Math.min((pos+i)/(.0005*wave.rate()),
                            (wave.frames()-1-pos-i)/(.005*wave.rate())));
                    double l = pcm(input, i*2*width, width)*fade*gain;
                    double r = pcm(input, (i*2+1)*width, width)*fade*gain;
                    if (out==null) {
                        meter.sample(l,r);
                        peak = Math.max(peak, Math.max(Math.abs(l),Math.abs(r)));
                    } else {
                        encode(output, i*6, l);
                        encode(output, i*6+3, r);
                    }
                }
                if (out!=null) out.write(output,0,count*6);
            }
        }
        if (!take.available(false)) throw new IOException("Preview changed during processing");
        if (out!=null) return null;
        Double loudness = meter.integrated();
        if (loudness==null) throw new IOException("Cannot measure preview loudness. Use at least 400 ms of audible audio");
        return new Level(loudness-gainDb, 20*Math.log10(peak)-gainDb);
    }

    static byte[] header(long frames, int rate) {
        int bytes = Math.toIntExact(frames*6);
        var header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(0x46464952).putInt(36+bytes).putInt(0x45564157).putInt(0x20746d66).putInt(16)
            .putShort((short)1).putShort((short)2).putInt(rate).putInt(rate*6)
            .putShort((short)6).putShort((short)24).putInt(0x61746164).putInt(bytes);
        return header.array();
    }

    static void encode(byte[] buffer, int offset, double sample) throws IOException {
        if (!(Math.abs(sample)<1)) throw new IOException("Unexpected clipping");
        int n = (int)Math.round(sample*8388608);
        buffer[offset]=(byte)n;
        buffer[offset+1]=(byte)(n>>8);
        buffer[offset+2]=(byte)(n>>16);
    }
}
