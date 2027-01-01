package io.github.march7.bitwigmcp.features.samples;

import io.github.march7.bitwigmcp.bitwig.TrackMeter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Bounded PCM WAV analysis without java.desktop. */
public record SampleAudio(double duration, int channels, List<String> tags) {
    static SampleAudio readWav(Path path) throws IOException {
        return readWav(path, null);
    }

    static SampleAudio readWav(Path path, SampleSpectrum spectrum) throws IOException {
        return readWav(path,spectrum,null);
    }

    public static java.util.Map<String,Object> measure(Path path) throws IOException {
        var meter = new TrackMeter();
        readWav(path,null,meter);
        return meter.result();
    }

    public interface Frames {
        void start(int rate,int channels);
        void accept(double left,double right);
    }

    public static SampleAudio scan(Path path,Frames frames) throws IOException {
        return readWav(path,null,frames);
    }

    private static SampleAudio readWav(Path path,SampleSpectrum spectrum,Frames meter) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.readInt() != 0x52494646) throw new IOException("Expected RIFF WAV");
            file.skipBytes(4);
            if (file.readInt() != 0x57415645) throw new IOException("Expected WAVE format");
            int encoding = 0, channels = 0, rate = 0, bits = 0, align = 0;
            long dataOffset = 0, dataLength = 0;
            while (file.length() - file.getFilePointer() >= 8) {
                int kind = file.readInt();
                long length = Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()));
                long start = file.getFilePointer();
                if (length > file.length() - start) throw new IOException("Truncated WAV chunk");
                if (kind == 0x666d7420 && length >= 16) {
                    encoding = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    channels = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    rate = Integer.reverseBytes(file.readInt());
                    file.skipBytes(4);
                    align = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    bits = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    if (encoding == 0xfffe && length >= 40) {
                        file.seek(start + 24);
                        encoding = Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
                    }
                } else if (kind == 0x64617461) {
                    dataOffset = start;
                    dataLength = length;
                }
                if (dataOffset > 0 && encoding != 0) break;
                file.seek(start + length + (length & 1));
            }
            boolean supported = encoding == 1 && (bits == 8 || bits == 16 || bits == 24 || bits == 32)
                || encoding == 3 && (bits == 32 || bits == 64);
            if (!supported || rate < 1 || rate > 384000 || channels < 1 || channels > 32
                    || align != bits / 8 * channels || dataLength < align) {
                throw new IOException("Unsupported or empty PCM/float WAV");
            }

            long frames = dataLength / align;
            double duration = (double) frames / rate;
            if (meter != null) {
                if (rate<8000 || channels>2 || dataLength%align!=0) throw new IOException("Expected mono/stereo WAV >= 8 kHz");
                file.seek(dataOffset);
                meter.start(rate,channels);
                var block = ByteBuffer.allocate(4096*align).order(ByteOrder.LITTLE_ENDIAN);
                for (long i=0;i<frames;i++) {
                    if (i%4096==0) {
                        file.readFully(block.array(),0,(int)Math.min(frames-i,4096)*align);
                        block.rewind();
                    }
                    double l=readSample(block,encoding,bits), r=channels==1?l:readSample(block,encoding,bits);
                    if (!(Math.abs(l)<1e9 && Math.abs(r)<1e9)) throw new IOException("Invalid sample");
                    meter.accept(l,r);
                }
                return new SampleAudio(duration,channels,List.of());
            }
            if (spectrum != null) {
                if (rate < 8000) throw new IOException("Sample rate below 8 kHz");
                int count = (int) Math.min(frames, Math.min(rate * 12L, 48_000_000L / align));
                file.seek(dataOffset);
                var block = ByteBuffer.allocate(4096 * align).order(ByteOrder.LITTLE_ENDIAN);
                // Some stems start with entire silent bars. Skip silent windows only.
                long end = Math.min(frames, Math.min(rate * 240L, 128_000_000L / align));
                for (long start = 0; start < end; start += count) {
                    int size = (int) Math.min(count, end - start);
                    spectrum.start(rate, size, duration);
                    for (int i = 0; i < size; i++) {
                        if (i % 4096 == 0) {
                            file.readFully(block.array(), 0, Math.min(size - i, 4096) * align);
                            block.rewind();
                        }
                        double left = readSample(block, encoding, bits);
                        double right = channels > 1 ? readSample(block, encoding, bits) : left;
                        if (channels > 2) block.position(block.position() + (channels - 2) * (bits / 8));
                        spectrum.accept(i, left, right);
                    }
                    if (spectrum.audible()) break;
                }
                return new SampleAudio(duration, channels, List.of());
            }
            var tags = new ArrayList<String>();
            if (duration <= 0.75) tags.add("short");
            if (duration >= 2.0) tags.add("long");
            tags.add(channels == 1 ? "mono" : channels == 2 ? "stereo" : "multichannel");

            // Use contiguous windows so the frame-to-frame difference remains meaningful.
            int window = (int) Math.min(Math.min(frames, rate / 4L + 1), 262144 / align);
            int windows = frames <= window * 3L ? (int) Math.ceil((double) frames / window) : 3;
            byte[] data = new byte[window * align];
            var buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            double energy = 0, difference = 0;
            long samples = 0;
            for (int i = 0; i < windows; i++) {
                long offset = windows == 1 ? 0 : (frames - window) * i / (windows - 1);
                file.seek(dataOffset + offset * align);
                file.readFully(data);
                buffer.rewind();
                double[] previous = new double[channels];
                for (int frame = 0; frame < window; frame++) {
                    for (int ch = 0; ch < channels; ch++) {
                        double value = readSample(buffer, encoding, bits);
                        value = Double.isFinite(value) ? Math.clamp(value, -1, 1) : 0;
                        energy += value * value;
                        if (frame > 0) {
                            double step = value - previous[ch];
                            difference += step * step;
                        }
                        previous[ch] = value;
                        samples++;
                    }
                }
            }
            double rms = Math.sqrt(energy / samples);
            if (rms < 0.00001) {
                tags.add("silent");
            } else {
                if (rms < 0.032) tags.add("quiet");
                if (rms > 0.25) tags.add("loud");
                double brightness = Math.sqrt(difference / energy) * rate / 48000;
                if (brightness >= 0.28) tags.add("bright");
                if (brightness <= 0.075) tags.add("dark");
            }
            return new SampleAudio(duration, channels, List.copyOf(tags));
        }
    }

    private static double readSample(ByteBuffer buffer, int encoding, int bits) {
        if (encoding == 3) return bits == 32 ? buffer.getFloat() : buffer.getDouble();
        return switch (bits) {
            case 8 -> (Byte.toUnsignedInt(buffer.get()) - 128) / 128.0;
            case 16 -> buffer.getShort() / 32768.0;
            case 24 -> (Byte.toUnsignedInt(buffer.get()) | Byte.toUnsignedInt(buffer.get()) << 8
                | buffer.get() << 16) / 8388608.0;
            case 32 -> buffer.getInt() / 2147483648.0;
            default -> throw new AssertionError("Unsupported sample width");
        };
    }
}
