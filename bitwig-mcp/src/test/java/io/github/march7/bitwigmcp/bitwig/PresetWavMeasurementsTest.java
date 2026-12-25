package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.features.presets.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetWavMeasurementsTest {
    @TempDir Path directory;
    private static final int RATE = 44100;

    @Test
    void measuresTwentyFourBitStereoWithoutCancellingOppositePhase() throws IOException {
        Path file = writeWave(true);
        var result = PresetWavMeasurements.read(file, 0.5);
        assertEquals(RATE, result.sampleRate());
        assertEquals(24, result.bitDepth());
        assertEquals(-6.02, result.peakDbfs(), 0.01);
        assertEquals(0.1, result.onsetSeconds(), 0.01);
        assertEquals(0.2, result.releaseSeconds(), 0.01);
        assertFalse(result.releaseReachesEnd());
        assertTrue(result.sideMidDb() > 30);
        assertTrue(result.bandEnergyRatios().get(1) > 0.99); // 440 Hz belongs to 180–800 Hz
    }

    @Test
    void rejectsSilentAndTruncatedFiles() throws IOException {
        assertThrows(IOException.class, () -> PresetWavMeasurements.read(writeWave(false), 0.5));
        Path file = writeWave(true);
        byte[] data = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(data, data.length - 6));
        assertThrows(IOException.class, () -> PresetWavMeasurements.read(file, 0.5));
    }

    @Test void describesTruncatedReleaseWithoutClaimingExactLength() {
        var m = new PresetWavMeasurements(44100, 24, 44100, 1, -6, -15, -4, 0, .3, .6, true,
            List.of(.05, .1, .15, .7));
        var result = new PresetPreview("", "", "", "test", .4, "manual", m).describe();
        assertEquals(List.of("slow_attack", "high", "wide", "release_truncated"), result.tags());
        assertTrue(result.text().contains("0.60秒以上"));
        assertTrue(result.text().contains("高域"));
    }

    @Test void linksAudioAndInvalidatesChangedFiles() throws Exception {
        var index = new PresetIndex(directory, directory.resolve("db"));
        var source = Files.writeString(Files.createDirectories(directory.resolve("Spire")).resolve("A.bwpreset"), "one");
        var previews = new PresetPreviews(index, null);
        index.refresh();
        var all = new PresetSearch("", "", List.of(), "", "all", "all", List.of(), false, 10, 0, null, "", List.of());
        String id = (String) ((Map<?,?>) ((List<?>) index.search(all).get("presets")).getFirst()).get("id");
        Path wav = writeWave(true);
        previews.analyze(id, wav, "rev", .5);
        assertEquals("manual", previews.get(id).get("origin"));
        var measured = new PresetSearch("立ち上がりが速い", "", List.of(), "", "all", "all",
            List.of(), false, 10, 0, true, "rev", List.of("short_release", "side_dominant"));
        assertEquals(1, index.search(measured).get("total"));
        assertEquals(1, index.refresh().get("preview_count"));
        Files.writeString(wav, "broken");
        assertThrows(BitwigApiException.class, () -> previews.get(id));
        assertEquals(0, index.search(measured).get("total"));
        previews.analyze(id, writeWave(true), "rev", .5);
        Files.writeString(source, "different");
        assertEquals(0, index.search(measured).get("total"));
        assertEquals(0, index.refresh().get("preview_count"));
    }

    @Test void importsVerifiedAuditionAndRejectsChangedAudio() throws Exception {
        var index = new PresetIndex(directory, directory.resolve("db"));
        var source = Files.writeString(Files.createDirectories(directory.resolve("Hive")).resolve("One.bwpreset"), "one");
        index.refresh();
        var audition = new BitwigPresetAudition(null, null, null);
        var previews = new PresetPreviews(index, audition);
        var item = new BitwigPresetAudition.Item(source, 0, 2, .5, writeWave(true), null, null);
        Path cache = directory.resolve("cache");
        var request = new BitwigPresetAudition.Request("scratch", "rev", cache, 1, RATE, -1, List.of(item));
        var report = audition.start(request);
        for (int i = 0; i < 200 && "running".equals(report.get("state")); i++) {
            Thread.sleep(10);
            report = audition.status((String) report.get("job_id"), 0, false);
        }
        assertEquals("completed", report.get("state"), report.toString());
        assertEquals(1, previews.importCache(cache).get("imported"));
        assertEquals(1, previews.importCache(cache).get("reused"));
        try (var paths = Files.list(cache)) {
            Files.writeString(paths.filter(p -> p.toString().endsWith(".wav")).findFirst().orElseThrow(), "broken");
        }
        assertEquals(1, previews.importCache(cache).get("failed"));
        assertEquals(0, index.status().get("preview_count"));
    }

    private Path writeWave(boolean audible) throws IOException {
        int dataLength = RATE * 6;
        var buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + dataLength);
        buffer.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
        buffer.putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(RATE * 6)
            .putShort((short) 6).putShort((short) 24);
        buffer.put(new byte[]{'d', 'a', 't', 'a'}).putInt(dataLength);
        for (int frame = 0; frame < RATE; frame++) {
            int value = audible && frame >= RATE / 10 && frame < RATE * 7 / 10
                ? (int) ((1 << 22) * Math.sin(2 * Math.PI * 440 * frame / RATE)) : 0;
            sample(buffer, value);
            sample(buffer, -value);
        }
        return Files.write(directory.resolve("test.wav"), buffer.array());
    }

    private static void sample(ByteBuffer buffer, int value) {
        buffer.put((byte) value).put((byte) (value >> 8)).put((byte) (value >> 16));
    }
}
