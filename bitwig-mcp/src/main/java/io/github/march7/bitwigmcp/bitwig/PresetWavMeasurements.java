package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public record PresetWavMeasurements(int sampleRate, int bitDepth, long frames, double durationSeconds,
        double peakDbfs, double rmsDbfs, double sideMidDb, double onsetSeconds,
        double attackSeconds, double releaseSeconds, boolean releaseReachesEnd, List<Double> bandEnergyRatios,
        PresetAcoustics acoustics) {
    public PresetWavMeasurements(int rate,int bits,long frames,double duration,double peak,double rms,double stereo,
            double onset,double attack,double release,boolean truncated,List<Double> bands) {
        this(rate,bits,frames,duration,peak,rms,stereo,onset,attack,release,truncated,bands,null);
    }

    private static final int FFT_SIZE = 2048;

    public static PresetWavMeasurements read(Path path, double noteOffSeconds) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            Wave wave = Wave.read(file);
            double duration = (double) wave.frames / wave.rate;
            if (noteOffSeconds >= duration) {
                throw new IOException("note_off_seconds must precede the end of the WAV");
            }
            file.seek(wave.offset);
            var spectrum = new Spectrum(wave.rate);
            var envelope = new ArrayList<Double>();
            int blockFrames = Math.max(1, wave.rate / 100);
            byte[] bytes = new byte[blockFrames * 2 * wave.sampleBytes];
            double peak = 0;
            double energy = 0;
            double mid = 0;
            double side = 0;
            for (long remaining = wave.frames; remaining > 0;) {
                int count = (int) Math.min(remaining, blockFrames);
                file.readFully(bytes, 0, count * 2 * wave.sampleBytes);
                double blockEnergy = 0;
                for (int index = 0; index < count * 2 * wave.sampleBytes; index += 2 * wave.sampleBytes) {
                    double left = pcm(bytes, index, wave.sampleBytes);
                    double right = pcm(bytes, index + wave.sampleBytes, wave.sampleBytes);
                    peak = Math.max(peak, Math.max(Math.abs(left), Math.abs(right)));
                    blockEnergy += (left * left + right * right) / 2;
                    mid += (left + right) * (left + right);
                    side += (left - right) * (left - right);
                    spectrum.analyzer.sample(left,right);
                    spectrum.add(left, right);
                }
                energy += blockEnergy;
                envelope.add(Math.sqrt(blockEnergy / count));
                remaining -= count;
            }
            double max = envelope.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
            double threshold = Math.max(0.00001, max * 0.025);
            double step = (double) blockFrames / wave.rate;
            int first = 0;
            while (first < envelope.size() && envelope.get(first) < threshold) first++;
            if (first == envelope.size()) {
                throw new IOException("The WAV has no measurable signal");
            }
            int attackEnd = Math.min(envelope.size(), first + Math.max(1, (int) (0.55 / step)));
            double earlyPeak = envelope.subList(first, attackEnd).stream().mapToDouble(Double::doubleValue)
                .max().orElseThrow();
            int attack = first;
            while (envelope.get(attack) < earlyPeak * 0.8) attack++;
            int last = envelope.size() - 1;
            while (last > first && envelope.get(last) < threshold) last--;
            double end = Math.min(duration, (last + 1) * step);
            return new PresetWavMeasurements(wave.rate, wave.sampleBytes * 8, wave.frames, duration,
                db(peak), db(Math.sqrt(energy / wave.frames)), db(Math.sqrt(side / Math.max(mid, 1e-24))),
                first * step, (attack - first) * step, Math.max(0, end - noteOffSeconds),
                last >= envelope.size() - 2, spectrum.ratios(),
                spectrum.analyzer.finish(envelope,first,step,noteOffSeconds,db(peak)-db(Math.sqrt(energy/wave.frames))));
        }
    }

    record VelocityComparison(VelocityNote weak, VelocityNote strong, Double attackPartialDeltaDb) {}
    record VelocityNote(int velocity, double attackRmsDbfs, double tailRmsDbfs, double tailDropDb,
                        Double attackPartialsToFundamentalDb, Double tailPartialsToFundamentalDb) {}
    private record Window(double rmsDbfs, Double partialsToFundamentalDb) {}

    static VelocityComparison compare(Path path, BitwigPresetAudition.VelocityRecipe recipe) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            Wave wave = Wave.read(file);
            double hz = 440 * Math.pow(2, (recipe.midiNote() - 69) / 12.0);
            VelocityNote weak = measureNote(file, wave, recipe.weakVelocity(), recipe.weakStartSeconds(),
                recipe.noteDurationSeconds(), hz);
            VelocityNote strong = measureNote(file, wave, recipe.strongVelocity(), recipe.strongStartSeconds(),
                recipe.noteDurationSeconds(), hz);
            Double weakRatio = weak.attackPartialsToFundamentalDb();
            Double strongRatio = strong.attackPartialsToFundamentalDb();
            Double delta = weakRatio == null || strongRatio == null ? null : strongRatio - weakRatio;
            return new VelocityComparison(weak, strong, delta);
        }
    }

    private static VelocityNote measureNote(RandomAccessFile file, Wave wave, int velocity, double onset,
            double duration, double hz) throws IOException {
        Window attack = window(file, wave, onset + .015, onset + Math.min(.19, duration - .01), hz);
        if (attack.rmsDbfs() < -70) throw new IOException("Velocity comparison attack is silent");
        Window tail = window(file, wave, onset + duration + .05, onset + duration + .29, hz);
        return new VelocityNote(velocity, attack.rmsDbfs(), tail.rmsDbfs(), attack.rmsDbfs() - tail.rmsDbfs(),
            attack.partialsToFundamentalDb(), tail.partialsToFundamentalDb());
    }

    private static Window window(RandomAccessFile file, Wave wave, double start, double end, double hz)
            throws IOException {
        long from = Math.round(start * wave.rate);
        long to = Math.round(end * wave.rate);
        if (to > wave.frames || to <= from) throw new IOException("Velocity comparison window is outside the WAV");
        int count = (int) (to - from);
        int stride = 2 * wave.sampleBytes;
        byte[] data = new byte[count * stride];
        file.seek(wave.offset + from * stride);
        file.readFully(data);
        double sum = 0;
        double weightSum = 0;
        double weightedEnergy = 0;
        double best = 0;
        for (int cents = -18; cents <= 18; cents += 6) {
            double step = 2 * Math.PI * hz * Math.pow(2, cents / 1200.0) / wave.rate;
            double leftRe = 0, leftIm = 0, rightRe = 0, rightIm = 0;
            for (int i = 0; i < count; i++) {
                double weight = .5 - .5 * Math.cos(2 * Math.PI * i / (count - 1));
                double left = pcm(data, i * stride, wave.sampleBytes);
                double right = pcm(data, i * stride + wave.sampleBytes, wave.sampleBytes);
                if (cents == -18) {
                    double energy = (left * left + right * right) / 2;
                    sum += energy;
                    weightedEnergy += energy * weight;
                    weightSum += weight;
                }
                double re = weight * Math.cos(step * i);
                double im = weight * Math.sin(step * i);
                leftRe += left * re;
                leftIm += left * im;
                rightRe += right * re;
                rightIm += right * im;
            }
            best = Math.max(best, leftRe * leftRe + leftIm * leftIm + rightRe * rightRe + rightIm * rightIm);
        }
        double total = weightedEnergy / weightSum;
        double fundamental = Math.min(total, best / (weightSum * weightSum));
        Double ratio = total < 1e-12 || fundamental < total * 1e-5 ? null
            : 10 * Math.log10(Math.max(1e-12, (total - fundamental) / fundamental));
        return new Window(db(Math.sqrt(sum / count)), ratio);
    }

    static double pcm(byte[] data, int start, int bytes) {
        int value = data[start + bytes - 1];
        for (int index = bytes - 2; index >= 0; index--) {
            value = (value << 8) | Byte.toUnsignedInt(data[start + index]);
        }
        return Math.scalb((double) value, 1 - bytes * 8);
    }

    private static double db(double amplitude) {
        return 20 * Math.log10(Math.max(amplitude, 1e-12));
    }

    record Wave(int rate, int sampleBytes, long frames, long offset) {
        static Wave read(RandomAccessFile file) throws IOException {
            if (file.readInt() != 0x52494646) throw new IOException("Expected a RIFF WAV");
            long riffEnd = unsignedInt(file) + 8;
            if (riffEnd > file.length() || file.readInt() != 0x57415645) {
                throw new IOException("Incomplete or invalid WAV");
            }
            int rate = 0;
            int bytes = 0;
            while (file.getFilePointer() + 8 <= riffEnd) {
                int chunk = file.readInt();
                long length = unsignedInt(file);
                long offset = file.getFilePointer();
                if (offset + length > riffEnd) throw new IOException("Truncated WAV chunk");
                if (chunk == 0x666d7420 && length >= 16) {
                    int format = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    int channels = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    long sampleRate = unsignedInt(file);
                    unsignedInt(file); // byte rate
                    int alignment = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    int bits = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    if (format != 1 || channels != 2 || (bits != 16 && bits != 24 && bits != 32)
                            || alignment != 2 * (bits / 8) || sampleRate < 8000 || sampleRate > 384000) {
                        throw new IOException("Expected stereo integer PCM (16, 24 or 32 bit)");
                    }
                    bytes = bits / 8;
                    rate = (int) sampleRate;
                } else if (chunk == 0x64617461 && rate > 0) {
                    if (length == 0 || length % (2 * bytes) != 0 || length / (2 * bytes * rate) > 120) {
                        throw new IOException("Expected complete WAV audio of at most 120 seconds");
                    }
                    return new Wave(rate, bytes, length / (2 * bytes), offset);
                }
                file.seek(offset + length + (length & 1));
            }
            throw new IOException("WAV is missing a format or data chunk");
        }

        private static long unsignedInt(RandomAccessFile file) throws IOException {
            return Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()));
        }
    }

    public static void fft(double[] real,double[] imaginary) {
        if (real.length != imaginary.length || Integer.bitCount(real.length) != 1 || real.length > (1 << 24))
            throw new IllegalArgumentException("Expected equal power-of-two FFT buffers");
        Arrays.fill(imaginary, 0);
        int bits = Integer.numberOfTrailingZeros(real.length);
        for (int i = 0; i < real.length; i++) {
            int j = Integer.reverse(i) >>> (32 - bits);
            if (j > i) {
                double swap = real[i];
                real[i] = real[j];
                real[j] = swap;
            }
        }
        for (int size = 2; size <= real.length; size *= 2) {
            double phase = -2 * Math.PI / size;
            for (int k = 0; k < size / 2; k++) {
                double cos = Math.cos(phase * k);
                double sin = Math.sin(phase * k);
                for (int i = k; i < real.length; i += size) {
                    int j = i + size / 2;
                    double re = cos * real[j] - sin * imaginary[j];
                    double im = sin * real[j] + cos * imaginary[j];
                    real[j] = real[i] - re;
                    imaginary[j] = imaginary[i] - im;
                    real[i] += re;
                    imaginary[i] += im;
                }
            }
        }
    }

    static final class Spectrum {
        final PresetAcoustics.Analyzer analyzer;
        private final double[] accumulated = new double[FFT_SIZE/2+1];
        private final double[] stereoPower = new double[FFT_SIZE/2+1];
        private final double[] left = new double[FFT_SIZE];
        private final double[] right = new double[FFT_SIZE];
        private final double[] imaginary = new double[FFT_SIZE];
        private final double[] window = new double[FFT_SIZE];
        private final double[] power = new double[4];
        private final int rate;
        private int position;

        Spectrum(int rate) {
            this.rate = rate;
            analyzer=new PresetAcoustics.Analyzer(rate,FFT_SIZE);
            for (int i = 0; i < FFT_SIZE; i++) {
                window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (FFT_SIZE - 1));
            }
        }

        void add(double l, double r) {
            left[position] = l * window[position];
            right[position] = r * window[position];
            if (++position == FFT_SIZE) flush();
        }

        List<Double> ratios() {
            if (position > 0) {
                Arrays.fill(left, position, FFT_SIZE, 0);
                Arrays.fill(right, position, FFT_SIZE, 0);
                flush();
            }
            double sum = Arrays.stream(power).sum();
            return Arrays.stream(power).map(value -> sum == 0 ? 0 : value / sum).boxed().toList();
        }

        // Estimate a dominant pitch only for spectra with a distinct peak.
        // Prefer a lower partial when multiple harmonics support it.
        Double fundamental() {
            int peak=1;
            double total=0;
            for(int i=1;i<accumulated.length;i++) {
                total+=accumulated[i];
                if(accumulated[i]>accumulated[peak]) peak=i;
            }
            if(total==0 || accumulated[peak]<total*.08 || peak>=accumulated.length-1) return null;
            int bin=peak;
            for(int divisor=4;divisor>=2;divisor--) {
                int candidate=Math.round((float)peak/divisor);
                if(candidate<2 || accumulated[candidate]<accumulated[peak]*.15) continue;
                if(accumulated[candidate]>accumulated[candidate-1] && accumulated[candidate]>accumulated[candidate+1]) {
                    bin=candidate;
                    break;
                }
            }
            double l=Math.log(accumulated[bin-1]+1e-30),m=Math.log(accumulated[bin]+1e-30),
                r=Math.log(accumulated[bin+1]+1e-30);
            double hz=(bin+(l+r<2*m ? Math.clamp(.5*(l-r)/(l-2*m+r),-.5,.5):0))*rate/FFT_SIZE;
            return hz>=30 && hz<=4000 ? hz : null;
        }

        private void flush() {
            Arrays.fill(stereoPower,0);
            accumulate(left);
            accumulate(right);
            analyzer.frame(stereoPower);
            position = 0;
        }

        private void accumulate(double[] real) {
            fft(real,imaginary);
            for (int i = 1; i <= FFT_SIZE / 2; i++) {
                double hz = (double) i * rate / FFT_SIZE;
                if (hz >= 20) {
                    int band = hz < 180 ? 0 : hz < 800 ? 1 : hz < 3500 ? 2 : 3;
                    double value=real[i]*real[i]+imaginary[i]*imaginary[i];
                    power[band]+=value;
                    stereoPower[i]+=value;
                    accumulated[i]+=value;
                }
            }
        }
    }
}
