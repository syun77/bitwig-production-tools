package io.github.march7.bitwigmcp.features.samples;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.bitwig.SampleBatchAudio;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.SampleIndexTool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class SampleAuditionBatchTest {
    @TempDir Path temp;

    private Path tone(Path root, String name, int amplitude, int rate, int delay) throws Exception {
        int frames = delay + rate / 5;
        var data = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952).putInt(36 + frames * 2).putInt(0x45564157);
        data.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        data.putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        data.putInt(0x61746164).putInt(frames * 2);
        data.position(44 + delay * 2);
        for (int i = delay; i < frames; i++) data.putShort((short)(amplitude * Math.sin(2 * Math.PI * 440 * i / rate)));
        return Files.write(root.resolve(name + ".wav"), data.array());
    }

    @Test void ceilingAndShortMeasurement() throws Exception {
        float[] impulse = new float[4800];
        impulse[200] = 1;
        var clip = SampleBatchAudio.measure(impulse);
        assertEquals(2400, clip.frames());
        assertTrue(clip.maxTarget() < -20);
        assertThrows(IOException.class, () -> SampleBatchAudio.measure(new float[400]));
        assertThrows(IOException.class, () -> SampleBatchAudio.measure(new float[10]));
        Path file = temp.resolve("test.wav");
        SampleBatchAudio.write(file, List.of(clip), 0, clip.maxTarget());
        byte[] bytes = Files.readAllBytes(file);
        assertEquals(44 + 2400 * 6, bytes.length);
        int peak = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(44 + 600) & 0xffffff;
        assertEquals(-1, 20 * Math.log10(peak / 8388608.), 0.001);
    }

    @Test void orderedShortTakesAndSearch() throws Exception {
        var root = Files.createDirectory(temp.resolve("Sounds")).toRealPath();
        var index = new SampleIndex(temp.resolve("test.sqlite3"));
        Files.writeString(temp.resolve("sounds-root.txt"), root.toString());
        var a = tone(root, "Kick A", 20000, 48000, 0);
        var b = tone(root, "Kick B", 2000, 48000, 0);
        var delayed = tone(root, "Hat", 8000, 44100, 3 * 44100);
        var silent = tone(root, "Silent", 0, 44100, 0);
        byte[] original = Files.readAllBytes(a);
        index.register(root, null);
        var result = index.audition(List.of(a,b,a), 250, 4, -20);
        var rows = (List<?>)result.get("segments");
        var first = (Map<?,?>)rows.getFirst();
        var second = (Map<?,?>)rows.get(1);
        assertEquals(0.2, ((Number) first.get("duration_seconds")).doubleValue(), 0.001);
        assertTrue(first.keySet().containsAll(List.of("kind", "key", "bpm")));
        assertEquals(SampleIndex.sourceStamp(a), first.get("source_stamp"));
        assertEquals(9600L, first.get("end_frame"));
        assertEquals(21600L, second.get("start_frame"));
        assertEquals(20, (double)second.get("gain_db") - (double)first.get("gain_db"), 0.01);
        var bytes = Files.readAllBytes(Path.of((String)result.get("wav_path")));
        assertEquals(44 + 52800 * 6, bytes.length);
        assertArrayEquals(Arrays.copyOfRange(bytes, 44, 44 + 9600 * 6),
                Arrays.copyOfRange(bytes, bytes.length - 9600 * 6, bytes.length));
        assertArrayEquals(new byte[12000 * 6], Arrays.copyOfRange(bytes, 44 + 9600 * 6, 44 + 21600 * 6));
        assertArrayEquals(original, Files.readAllBytes(a));
        assertTrue(Files.readString(Path.of((String)result.get("manifest_path"))).contains("Kick B.wav"));
        var cut = index.audition(List.of(delayed), 0, 0.1, -24);
        var segment = (Map<?,?>)((List<?>)cut.get("segments")).getFirst();
        assertEquals(2.99, (double)segment.get("source_start_s"), 0.001);
        assertEquals(4800L, segment.get("end_frame"));
        assertEquals(true, segment.get("truncated"));
        assertThrows(IOException.class, () -> index.audition(List.of(a,silent), 0, 1, -20));
        try (var files = Files.list(temp.resolve("sample-audition-batches"))) {
            assertEquals(2, files.count());
        }
        var tool = SampleIndexTool.audition(index, new StructuredLogger(new Logger(mock(ControllerHost.class)), "batch"));
        var response = tool.callHandler().apply(null, new McpSchema.CallToolRequest("sample_audition_batch",
            Map.of("search", Map.of("library", "sounds", "instrument", "キック", "limit", 2)), null));
        assertFalse(response.isError());
        var json = JsonMapper.shared().readTree(((McpSchema.TextContent)response.content().getFirst()).text());
        assertEquals(2, json.get("data").get("segments").size());
        assertEquals("Kick A.wav", json.get("data").get("segments").get(0).get("name").asString());
        Path manifest = Path.of((String)result.get("manifest_path"));
        assertEquals(b, index.source(null, manifest, 2));
        tone(root, "Kick B", 8000, 44100, 0);
        index.register(root, null);
        assertThrows(IllegalArgumentException.class, () -> index.source(null, manifest, 2));
    }

    @Test void rejectsUnregisteredChangedAndAmbiguousInputs() throws Exception {
        var root = Files.createDirectory(temp.resolve("Sounds")).toRealPath();
        var index = new SampleIndex(temp.resolve("test.sqlite3"));
        Path a = tone(root, "Kick", 1000, 48000, 0);
        assertThrows(IllegalArgumentException.class, () -> index.audition(List.of(a), 0, 1, -20));
        index.register(root, null);
        Files.writeString(a, "changed");
        assertThrows(IllegalArgumentException.class, () -> index.audition(List.of(a), 0, 1, -20));
        var tool = SampleIndexTool.audition(index, new StructuredLogger(new Logger(mock(ControllerHost.class)), "batch"));
        for (var invalid : List.<Map<String,Object>>of(Map.of(), Map.of("search", Map.of(), "sample_paths", List.of(a.toString())),
                Map.of("search", Map.of("instrument", "snare")), Map.of("sample_paths", List.of("relative.wav")),
                Map.of("search", Map.of("limit", 21)), Map.of("sample_paths", List.of(a.toString()), "target_lufs", 1))) {
            assertTrue(tool.callHandler().apply(null, new McpSchema.CallToolRequest("sample_audition_batch", invalid, null)).isError());
        }
    }
}
