package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class M1LoadsTest {
    @Test void requiresMatchingExportInsideLibrary(@TempDir Path library) throws Exception {
        var folder = Files.createDirectory(library.resolve("KORG M1"));
        var source = new NativeIndex.Source("m1_program", "KORG M1", "m1", "factory",
            Files.writeString(library.resolve("program.bin"), "tone"));
        var entry = new PresetIndex.Entry("KORG M1", "native/m1_program/0",
            PresetPreview.stamp(source.path()), null, source, "0", null);
        var file = Files.writeString(folder.resolve("Tone.bwpreset"), "tone");
        var preview = new PresetPreview("tone.wav", "stamp", "hash", "rev", 1, "manual", null);
        var catalog = folder.resolve(".loads.json");
        var json = "{\""+entry.id()+"\":[\"Tone.bwpreset\",\""+BitwigPresetAudition.digest(file)+"\",\"hash\"]}";
        assertNull(new M1Loads(library).resolve(entry, preview));
        Files.writeString(catalog, json);
        assertEquals(file, new M1Loads(library).resolve(entry, preview));
        assertNull(new M1Loads(library).resolve(entry, null));
        Files.writeString(catalog, json.replace("hash", "stale"));
        assertNull(new M1Loads(library).resolve(entry, preview));
        Files.copy(file, library.resolve("Tone.bwpreset"));
        Files.writeString(catalog, json.replace("Tone.bwpreset", "../Tone.bwpreset"));
        assertNull(new M1Loads(library).resolve(entry, preview));
        Files.writeString(catalog, json);
        Files.writeString(file, "wrong");
        assertNull(new M1Loads(library).resolve(entry, preview));
    }
}
