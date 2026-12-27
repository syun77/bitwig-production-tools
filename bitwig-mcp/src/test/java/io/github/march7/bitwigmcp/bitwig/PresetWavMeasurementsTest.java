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
        var a=result.acoustics();
        assertEquals(440,a.centroidHz(),5);
        assertEquals(-1,a.stereoCorrelation(),.0001);
        assertTrue(a.harmonicRatio()>.9);
        assertTrue(a.flatness()<.001);
        assertTrue(Double.isFinite(a.integratedLufs()));
        assertTrue(PresetTone.from(result).tags().containsAll(List.of("tonal","phase_risk")));
        assertTrue(PresetTone.from(result).scores().values().stream().allMatch(n->n>=0 && n<=100));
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
        try (var db = new org.sqlite.JDBC().connect("jdbc:sqlite:" + directory.resolve("db"), new java.util.Properties())) {
            var stored = io.github.march7.bitwigmcp.features.SearchTagStore.read(db);
            assertTrue(stored.get("Spire/A.bwpreset").tags().stream()
                .anyMatch(tag -> tag.tag().equals("Fast Attack") && tag.sources().containsKey("acoustic")));
        }
        var measured = new PresetSearch("立ち上がりが速い", "", List.of(), "", "all", "all",
            List.of(), false, 10, 0, true, "rev", List.of("short_release", "side_dominant"));
        assertEquals(1, index.search(measured).get("total"));
        var tone=new PresetSearch("音程感のある音色", "", List.of(), "", "all", "all",
            List.of(),false,5,0,true,"",List.of("tonal","phase_risk"));
        assertEquals(1,index.search(tone).get("total"));
        assertTrue(previews.get(id).containsKey("tone"));
        assertEquals(1, index.refresh().get("preview_count"));
        Files.writeString(wav, "broken");
        var stale = (Map<?,?>)((List<?>)index.search(all).get("presets")).getFirst();
        assertFalse(stale.get("search_tags").toString().contains("acoustic"));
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

    @Test void batchMatchesLevelsAndRetainsOrderAndPhase() throws Exception {
        var index = new PresetIndex(directory, directory.resolve("db"));
        Path folder = Files.createDirectories(directory.resolve("Spire"));
        for (String name : List.of("A","B")) Files.writeString(folder.resolve(name+".bwpreset"),name);
        index.refresh();
        var previews = new PresetPreviews(index,null);
        var query = new PresetSearch("", "", List.of(), "", "all", "all", List.of(), false, 10, 0, null, "", List.of());
        var rows = (List<?>)index.search(query).get("presets");
        String a = (String)((Map<?,?>)rows.get(0)).get("id"), b = (String)((Map<?,?>)rows.get(1)).get("id");
        Path loud = writeWave(true), soft = writeWave(1<<17,"soft.wav");
        var original = Files.readAllBytes(loud);
        previews.analyze(a,loud,"rev",.5);
        previews.analyze(b,soft,"rev",.5);
        var result = PresetAuditionBatch.create(index,null,List.of(a,b,a),null,100,-20);
        var items = (List<?>)result.get("segments");
        assertEquals(List.of(a,b,a),items.stream().map(x->((Map<?,?>)x).get("id")).toList());
        assertEquals(1.1,((Map<?,?>)items.get(1)).get("start_s"));
        assertTrue(Files.isRegularFile(Path.of((String)result.get("manifest_path"))));
        var data = Files.readAllBytes(Path.of((String)result.get("wav_path")));
        int stride = RATE*6, gap = stride/10;
        assertEquals(44+3*stride+2*gap,data.length);
        for (int i=0; i<gap; i++) assertEquals(0,data[44+stride+i]);
        for (int i=44; i<44+stride; i+=6) {
            double left = PresetWavMeasurements.pcm(data,i,3);
            assertEquals(-left,PresetWavMeasurements.pcm(data,i+3,3),1e-6);
            assertEquals(left,PresetWavMeasurements.pcm(data,i+stride+gap,3),1e-5);
            assertEquals(left,PresetWavMeasurements.pcm(data,i+2*(stride+gap),3));
        }
        var take = PresetPreview.analyze(loud,"rev",.5);
        var plan = PresetBatchAudio.plan(List.of(take),0,0);
        assertTrue(plan.target()<0);
        Path limited = directory.resolve("limited.wav");
        PresetBatchAudio.write(limited,List.of(take),plan);
        assertEquals(-1,PresetWavMeasurements.read(limited,.5).peakDbfs(),.001);
        org.junit.jupiter.api.Assertions.assertArrayEquals(original,Files.readAllBytes(loud));
        Files.writeString(soft,"changed");
        assertThrows(BitwigApiException.class,()->PresetAuditionBatch.create(index,null,List.of(a,b),null,0,-20));
    }

    private Path writeWave(boolean audible) throws IOException {
        return writeWave(audible ? 1<<22 : 0,"test.wav");
    }

    private Path writeWave(int amplitude, String filename) throws IOException {
        int dataLength = RATE * 6;
        var buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + dataLength);
        buffer.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
        buffer.putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(RATE * 6)
            .putShort((short) 6).putShort((short) 24);
        buffer.put(new byte[]{'d', 'a', 't', 'a'}).putInt(dataLength);
        for (int frame = 0; frame < RATE; frame++) {
            int value = frame >= RATE / 10 && frame < RATE * 7 / 10
                ? (int) (amplitude * Math.sin(2 * Math.PI * 440 * frame / RATE)) : 0;
            sample(buffer, value);
            sample(buffer, -value);
        }
        return Files.write(directory.resolve(filename), buffer.array());
    }

    private static void sample(ByteBuffer buffer, int value) {
        buffer.put((byte) value).put((byte) (value >> 8)).put((byte) (value >> 16));
    }
}
