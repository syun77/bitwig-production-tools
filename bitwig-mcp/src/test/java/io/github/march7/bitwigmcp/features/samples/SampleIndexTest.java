package io.github.march7.bitwigmcp.features.samples;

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
}
