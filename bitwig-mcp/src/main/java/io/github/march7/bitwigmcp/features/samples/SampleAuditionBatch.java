package io.github.march7.bitwigmcp.features.samples;

import io.github.march7.bitwigmcp.bitwig.SampleBatchAudio;
import io.github.march7.bitwigmcp.bitwig.SampleBatchAudio.Clip;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static io.github.march7.bitwigmcp.bitwig.SampleBatchAudio.RATE;

final class SampleAuditionBatch {
    private record Excerpt(Clip clip, long offset, boolean truncated, String stamp) {}

    static String stamp(Path path) throws IOException {
        return Files.size(path) + "/" + Files.getLastModifiedTime(path);
    }

    static Map<String, Object> create(Path root, List<Path> paths, int gapMs, double seconds, double requested,
            Map<Path, Map<String, Object>> metadata)
            throws IOException {
        Files.createDirectories(root);
        Path temp = Files.createTempDirectory(root, ".render-");
        Path dest = root.resolve(UUID.randomUUID().toString());
        try {
            var cache = excerpts(temp, paths, (int)Math.round(seconds * RATE));
            var clips = new ArrayList<Clip>();
            double target = requested;
            for (Path path : paths) {
                Clip clip = cache.get(path).clip();
                clips.add(clip);
                target = Math.min(target, clip.maxTarget());
            }
            int gap = gapMs * (RATE / 1000);
            var segments = new ArrayList<Map<String, Object>>();
            long frame = 0;
            for (int i = 0; i < paths.size(); i++) {
                Path path = paths.get(i);
                var excerpt = cache.get(path);
                var clip = excerpt.clip();
                double gain = target - clip.lufs();
                if (i > 0) frame += gap;
                var item = new LinkedHashMap<String, Object>();
                item.putAll(metadata.getOrDefault(path, Map.of()));
                item.put("position", i + 1);
                item.put("name", path.getFileName().toString());
                item.put("absolute_path", path.toString());
                item.put("source_stamp", excerpt.stamp());
                item.put("source_start_s", (double)excerpt.offset() / RATE);
                item.put("truncated", excerpt.truncated());
                item.put("start_frame", frame);
                item.put("start_s", (double)frame / RATE);
                frame += clip.frames();
                item.put("end_frame", frame);
                item.put("end_s", (double)frame / RATE);
                item.put("source_lufs", clip.lufs());
                item.put("gain_db", gain);
                item.put("peak_dbfs", clip.peak() + gain);
                segments.add(item);
            }
            var result = new LinkedHashMap<String, Object>();
            result.put("wav_path", dest.resolve("audition.wav").toString());
            result.put("manifest_path", dest.resolve("manifest.json").toString());
            result.put("sample_rate", RATE);
            result.put("duration_s", (double)frame / RATE);
            result.put("gap_ms", gapMs);
            result.put("clip_seconds", seconds);
            result.put("requested_lufs", requested);
            result.put("target_lufs", target);
            result.put("peak_ceiling_dbfs", SampleBatchAudio.CEILING);
            result.put("segments", segments);
            SampleBatchAudio.write(temp.resolve("audition.wav"), clips, gap, target);
            Files.writeString(temp.resolve("manifest.json"), JsonMapper.shared().writeValueAsString(result));
            Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE);
            return result;
        } catch (IOException | RuntimeException error) {
            Files.deleteIfExists(temp.resolve("audition.wav"));
            Files.deleteIfExists(temp.resolve("manifest.json"));
            Files.deleteIfExists(temp);
            throw error;
        }
    }

    private static Map<Path, Excerpt> excerpts(Path temp, List<Path> paths, int maxFrames) throws IOException {
        var jobs = new LinkedHashMap<Path, Future<Excerpt>>();
        var result = new LinkedHashMap<Path, Excerpt>();
        // Bound simultaneous FFmpeg processes and wait for cleanup before publishing the batch.
        try (var pool = Executors.newFixedThreadPool(Math.min(4, paths.size()))) {
            for (Path path : paths) {
                jobs.computeIfAbsent(path, source -> pool.submit(() -> {
                    Path raw = Files.createTempFile(temp, "decode-", ".f32");
                    try {
                        return decode(source, raw, maxFrames);
                    } finally {
                        Files.deleteIfExists(raw);
                    }
                }));
            }
            for (var job : jobs.entrySet()) {
                try {
                    result.put(job.getKey(), job.getValue().get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted during sample audition", e);
                } catch (ExecutionException e) {
                    pool.shutdownNow();
                    throw new IOException("Cannot audition " + job.getKey() + ": " + e.getCause().getMessage(), e.getCause());
                }
            }
        }
        return result;
    }

    private static Excerpt decode(Path path, Path raw, int maxFrames) throws IOException {
        String before = stamp(path);
        // Bound the common case. Retry a longer window for stems with leading silence.
        for (int seconds : new int[]{maxFrames / RATE + 2, 240}) {
            SampleAnalysis.convert(path, raw, seconds, RATE, "f32le");
            try (var file = new RandomAccessFile(raw.toFile(), "r")) {
                long frames = file.length() / 8;
                long onset = firstSound(file, frames);
                long start = Math.max(0, onset - RATE / 100);
                if (seconds < 240 && frames >= (long)seconds * RATE && start + maxFrames >= frames) continue;
                if (onset == frames) throw new IOException("No audible signal in preview window");
                int count = (int)Math.min(maxFrames, frames - start);
                var buffer = ByteBuffer.allocate(count * 8).order(ByteOrder.LITTLE_ENDIAN);
                file.seek(start * 8);
                file.readFully(buffer.array());
                var stereo = new float[count * 2];
                buffer.asFloatBuffer().get(stereo);
                if (!before.equals(stamp(path))) throw new IOException("Sample changed during decoding");
                return new Excerpt(SampleBatchAudio.measure(stereo), start, frames > start + count, before);
            }
        }
        throw new IOException("No usable excerpt");
    }

    private static long firstSound(RandomAccessFile file, long frames) throws IOException {
        var block = ByteBuffer.allocate(4096 * 8).order(ByteOrder.LITTLE_ENDIAN);
        for (long pos = 0; pos < frames; pos += 4096) {
            int length = (int)Math.min(4096, frames - pos);
            file.readFully(block.array(), 0, length * 8);
            block.rewind();
            for (int i = 0; i < length * 2; i++)
                if (Math.abs(block.getFloat()) > 0.0001) return pos + i / 2;
        }
        return frames;
    }
}
