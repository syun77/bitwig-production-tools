package io.github.march7.bitwigmcp.features.samples;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.mcp.tool.SampleIndexTool;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SampleIndexTest {
    @TempDir Path temp;

    @Test
    void ranksPurposeAndRetainsBitwigPitchUntilSourceChanges() throws Exception {
        Path root = Files.createDirectory(temp.resolve("samples"));
        Path kick = root.resolve("909 Kick.wav");
        writeTone(kick, 12000, 80);
        writeTone(root.resolve("909 Kick Long.wav"), 72000, 90);
        writeTone(root.resolve("909 Snare.wav"), 12000, 1000);
        var index = new SampleIndex(temp.resolve("index.sqlite3"));

        assertEquals(3, index.register(root, null).get("added"));
        assertEquals(3, index.register(root, null).get("unchanged"));
        var kickMatches = matches(index.search("短い909キック", root, List.of(), 10));
        assertEquals(2, kickMatches.size());
        var first = kickMatches.getFirst();
        assertEquals(1, first.get("rank"));
        assertEquals(kick.toRealPath().toString(), first.get("absolute_path"));
        assertTrue(((List<?>) first.get("reasons")).contains("auto_tag: short"));

        assertEquals(true, index.register(root, new SampleIndex.BitwigPitch(kick, 440.0, 69)).get("bitwig_pitch_applied"));
        assertEquals(69, matches(index.search("midi69", root, List.of(), 10)).getFirst().get("bitwig_midi_note"));
        writeTone(kick, 18000, 120);
        assertEquals(1, index.register(root, null).get("updated"));
        assertTrue(matches(index.search("midi69", root, List.of(), 10)).isEmpty());
    }

    @Test
    void overlappingRootsReuseTheSameAssetAndRemovedFilesLeaveNoSearchResults() throws Exception {
        Path root = Files.createDirectory(temp.resolve("samples"));
        Path child = Files.createDirectory(root.resolve("kit"));
        Path file = child.resolve("Snare.wav");
        writeTone(file, 6000, 400);
        var index = new SampleIndex(temp.resolve("index.sqlite3"));

        assertEquals(1, index.register(root, null).get("added"));
        assertEquals(1, index.register(child, null).get("unchanged"));
        assertEquals(1, matches(index.search("snare", null, List.of(), 10)).size());

        Files.delete(file);
        assertEquals(1, index.register(root, null).get("removed_from_folder"));
        assertEquals(1, index.register(child, null).get("removed_from_folder"));
        assertTrue(matches(index.search("snare", null, List.of(), 10)).isEmpty());
    }

    @Test
    void requiresExactModelTokensInFilenameOrFolder() throws Exception {
        Path root = Files.createDirectory(temp.resolve("samples"));
        Path pack = Files.createDirectory(root.resolve("HW-909"));
        writeTone(root.resolve("909 Kick.wav"), 4000, 70);
        writeTone(pack.resolve("Kick Accent.wav"), 5000, 80);
        writeTone(root.resolve("909349 Kick.wav"), 5000, 80);
        writeTone(root.resolve("909ey Kick.wav"), 6000, 85);
        writeTone(root.resolve("909 Snare.wav"), 5500, 900);
        var index = new SampleIndex(temp.resolve("index.sqlite3"));
        index.register(root, null);

        var results = matches(index.search("短い 909 キック", root, List.of("909"), 10));
        assertEquals(2, results.size());
        assertTrue(results.stream().anyMatch(row -> ((List<?>) row.get("reasons")).contains("required_filename: 909")));
        assertTrue(results.stream().anyMatch(row -> ((List<?>) row.get("reasons")).contains("required_folder: 909")));
        assertEquals("Kick Accent.wav", matches(index.search("kick", root, List.of("HW-909"), 10)).getFirst().get("name"));
        assertTrue(matches(index.search("kick", root, List.of("909", "808"), 10)).isEmpty());
    }

    @Test
    void structuredSearchFiltersBeforeRankingAndLimit() throws Exception {
        Path root = Files.createDirectory(temp.resolve("Sounds"));
        Files.writeString(temp.resolve("sounds-root.txt"), root.toString());
        var index = new SampleIndex(temp.resolve("index.sqlite3"));
        var query = Map.<String, Object>of("library", "sounds", "instrument", "ハイハット",
            "kind", "loop", "bpm", 145, "key", "Abm");
        assertThrows(IllegalArgumentException.class, () -> index.search("", null, List.of(), 1, query));
        for (String name : List.of("145BPM_Hi_Hats_Loop_G#m", "PsyTrance_Bpm145_Hat_Loop_Abm",
                "140 BPM_Hat_Loop_G#m", "145_Hat_Loop_G#m", "145BPM_Hat_Loop_G#maj",
                "145BPM_Hat_Loop_G#", "145BPM_Hat_One_Shot_G#m", "145BPM_Kick_Loop_G#m")) {
            writeTone(root.resolve(name + ".wav"), 12000, 100);
        }
        Path wave = Files.createDirectory(root.resolve("WaveTable")).resolve("145BPM_Hat_Loop_G#m.wav");
        writeTone(wave, 12000, 100);
        index.register(root, null);
        Path other = Files.createDirectory(temp.resolve("other"));
        writeTone(other.resolve("145BPM_Hat_Loop_G#m.wav"), 12000, 100);
        index.register(other, null);

        var result = index.search("サイケトランス", null, List.of(), 1, query);
        assertEquals(2, result.get("total_count"));
        assertEquals(1, result.get("match_count"));
        var first = matches(result).getFirst();
        assertEquals("PsyTrance_Bpm145_Hat_Loop_Abm.wav", first.get("name"));
        assertEquals("G#m", first.get("key"));
        assertEquals(145.0, first.get("bpm"));
        assertEquals(first.get("name"), ((Map<?, ?>) first.get("sources")).get("bpm"));
        var widened = new java.util.HashMap<>(query);
        widened.put("bpm_tolerance", 5);
        assertEquals(3, index.search("", null, List.of(), 1, widened).get("total_count"));
        widened.put("key", "Ab");
        assertEquals(5, index.search("", null, List.of(), 1, widened).get("total_count"));
        assertEquals(8, index.search("", null, List.of(), 1, Map.of("library", "sounds")).get("total_count"));
        var tables = index.search("", null, List.of(), 1, Map.of("library", "sounds", "kind", "wavetable"));
        assertEquals(wave.toRealPath().toString(), matches(tables).getFirst().get("absolute_path"));
        assertEquals(1, index.search("unmatched", null, List.of("psytrance"), 1, query).get("total_count"));
        assertTrue(index.search("", null, List.of("909"), 1, query).containsKey("suggestion"));
    }

    @Test
    void upgradesExistingIndexAndKeepsUnknownValuesOutOfPositiveFilters() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("Sounds/One Shots/138bpm"));
        var db = temp.resolve("index.sqlite3");
        var index = new SampleIndex(db);
        Path file = folder.resolve("Kick.wav");
        writeTone(file, 12000, 100);
        Files.createFile(folder.resolve("Kick.mp3"));
        index.register(folder, new SampleIndex.BitwigPitch(file, 440.0, 69));
        try (var conn = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db);
             var stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE sample_metadata");
        }
        var options = Map.<String,Object>of("exclude_kinds", List.of("loop"), "bpm", 138, "max_seconds", 0.25);
        var result = index.search("", folder, List.of(), 2, options);
        assertEquals(1, result.get("total_count"));
        var row = matches(result).getFirst();
        assertEquals("one_shot", row.get("kind"));
        assertNull(row.get("key"));
        assertEquals(69, row.get("bitwig_midi_note"));
        writeTone(file, 24000, 100);
        assertEquals(1, index.register(folder, null).get("updated"));
        assertEquals(0, index.search("", folder, List.of(), 2, options).get("total_count"));
        Files.delete(file);
        assertEquals(1, index.register(folder, null).get("removed_from_folder"));
        assertEquals(1, index.search("", folder, List.of(), 2, Map.of("kind", "one_shot")).get("total_count"));
    }

    @Test
    void mcpAcceptsFilterOnlyAndRejectsConflictingOrInvalidOptions() throws Exception {
        var index = new SampleIndex(temp.resolve("index.sqlite3"));
        var root = Files.createDirectory(temp.resolve("SFX"));
        writeTone(root.resolve("coin.wav"), 100, 100);
        index.register(root, null);
        var tool = SampleIndexTool.search(index, new StructuredLogger(
            new Logger(org.mockito.Mockito.mock(ControllerHost.class)), "sample-test"));
        var result = tool.callHandler().apply(null,
            new McpSchema.CallToolRequest("sample_index_search", Map.of("kind", "sfx"), null));
        assertFalse(result.isError());
        assertTrue(((McpSchema.TextContent) result.content().getFirst()).text().contains("coin.wav"));
        for (Map<String, Object> invalid : List.<Map<String, Object>>of(
                Map.of("bpm_tolerance", 5), Map.of("key", "H"), Map.of("bpm", 0),
                Map.of("library", "sounds", "folder", root.toString()), Map.of("instrument", "invalid"),
                Map.of("kind", "loop", "exclude_kinds", List.of("loop")), Map.of("bogus", true), Map.of())) {
            assertTrue(tool.callHandler().apply(null,
                new McpSchema.CallToolRequest("sample_index_search", invalid, null)).isError());
        }
    }

    @Test
    void distinguishesPackTempoFromSerialNumbersAndSynthNames() {
        var loop = SampleMetadata.parse(Path.of("Sounds/Drum_Loops/SPSH_145_C#_Drum_Fill_01.wav"));
        assertEquals(145.0, loop.bpm());
        assertEquals("C#", loop.key());
        assertEquals("loop", loop.kind());
        var synth = SampleMetadata.parse(Path.of("Sounds/Producer Loops Rumble/E_FM Bass 145.wav"));
        assertNull(synth.bpm());
        assertNull(synth.key());
        assertEquals("unknown", synth.kind());
        assertEquals("bass", synth.instrument());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> matches(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("matches");
    }

    private static void writeTone(Path path, int frames, int frequency) throws IOException {
        var buffer = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0x46464952).putInt(36 + frames * 2).putInt(0x45564157);
        buffer.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        buffer.putInt(48000).putInt(96000).putShort((short) 2).putShort((short) 16);
        buffer.putInt(0x61746164).putInt(frames * 2);
        for (int i = 0; i < frames; i++) {
            buffer.putShort((short) (8000 * Math.sin(2 * Math.PI * frequency * i / 48000)));
        }
        Files.write(path, buffer.array());
    }

    @Test void genreAndJapaneseMoodRankBeforeLimitAndSurviveMigration() throws Exception {
        Path root = Files.createDirectory(temp.resolve("Winter"));
        Path pack = Files.createDirectory(root.resolve("KFB"));
        writeTone(root.resolve("A Kick 909.wav"), 12000, 90);
        writeTone(pack.resolve("B Kick 909.wav"), 12000, 90);
        writeTone(pack.resolve("Cute Kick 909.wav"), 12000, 90);
        writeTone(pack.resolve("Cute Hat.wav"), 12000, 90);
        var db = temp.resolve("samples.sqlite3");
        var index = new SampleIndex(db);
        index.register(root,null);
        var options = Map.<String,Object>of("instrument","kick");
        String query = "Kawaii Future Bass かわいい";
        var first = matches(index.search(query,root,List.of("909"),1,options)).getFirst();
        assertEquals("Cute Kick 909.wav", first.get("name"));
        assertEquals(68, first.get("tag_score"));
        assertFalse(first.get("search_tags").toString().contains("Winter"));
        assertEquals(3, matches(index.search("かわいいキック",root,List.of(),10)).size());
        assertEquals(2, matches(index.search("かわいい",root,List.of(),10)).size());
        assertTrue(matches(index.search(query,root,List.of("808"),1,options)).isEmpty());
        try (var c = new org.sqlite.JDBC().connect("jdbc:sqlite:"+db,new java.util.Properties());
             var s = c.createStatement()) { s.execute("DROP TABLE search_tags"); }
        assertEquals(first, matches(index.search(query,root,List.of("909"),1,options)).getFirst());
        Files.delete(pack.resolve("Cute Kick 909.wav"));
        index.register(root,null);
        assertEquals("B Kick 909.wav", matches(index.search(query,root,List.of(),1,options)).getFirst().get("name"));
    }
}
