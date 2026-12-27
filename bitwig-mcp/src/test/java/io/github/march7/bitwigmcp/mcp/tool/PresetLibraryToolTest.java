package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PresetLibraryToolTest {
    @TempDir Path home;

    private PresetIndex index() {
        return new PresetIndex(home, home.resolve("db/index.sqlite3"));
    }

    private Path save(String relative, String category, String comment) throws IOException {
        Path file = home.resolve(relative);
        Files.createDirectories(file.getParent());
        var bytes = new ByteArrayOutputStream();
        var data = new DataOutputStream(bytes);
        data.writeInt(4);
        data.writeInt(4);
        data.writeBytes("meta");
        for (var field : Map.of("preset_category", category, "comment", comment, "tags", "bright, wide",
                "device_category", "Synth").entrySet()) {
            data.writeInt(1);
            data.writeInt(field.getKey().length());
            data.writeBytes(field.getKey());
            data.writeByte(8);
            data.writeInt(Integer.MIN_VALUE | field.getValue().length());
            data.write(field.getValue().getBytes(StandardCharsets.UTF_16BE));
        }
        data.writeInt(0);
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            out.writeBytes("BtWg0003000200c0%08x000000000000000000".formatted(42 + bytes.size()));
            bytes.writeTo(out);
            out.writeInt(0);
        }
        return file;
    }

    private Map<String, Object> search(Map<String, Object> args) throws Exception {
        return index().search(PresetLibraryTool.parse(args, "preset_search"));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(Map<String, Object> args) throws Exception {
        return (List<Map<String, Object>>) search(args).get("presets");
    }

    @Test void avengerFormatExcludesSavedPresets() throws Exception {
        save("VPS Avenger/Demo.bwpreset", "Synth", "");
        index().refresh();
        assertEquals(1, items(Map.of("plugins", List.of("Avenger"))).size());
        assertTrue(items(Map.of("format", "avenger")).isEmpty());
    }

    @Test void zenologyCatalogAndSavedPresetsAreSeparate() throws Exception {
        save("ZENOLOGY/Demo.bwpreset", "Brass", "");
        index().refresh();
        assertEquals(1, items(Map.of("plugins", List.of("ZENOLOGY"))).size());
        assertTrue(items(Map.of("format", "zenology")).isEmpty());
    }

    @Test void serumGenerationsStaySeparate() throws Exception {
        var original = save("Serum/Bank/Sun.bwpreset", "Pad", "");
        save("Serum 2/Bank/Sun.bwpreset", "Pad", "");
        Files.writeString(home.resolve("Serum/Bank/Other.fxp"), "ignored");
        index().refresh();
        var hits = items(Map.of("plugins", List.of("Serum"), "view", "full"));
        assertEquals(1, hits.size());
        assertEquals(original.toString(), hits.getFirst().get("preset_path"));
        assertEquals(2, items(Map.of("plugins", List.of("Serum1", "Serum2"))).size());
        for (String query : List.of("Serumのパッド", "初代セラムのパッド", "Serum 2のパッド", "セラム2のパッド")) {
            var results = items(Map.of("query", query));
            assertEquals(1, results.size(), query);
            assertEquals(query.contains("2") ? "Serum 2" : "Serum", results.getFirst().get("plugin"), query);
        }
    }

    @Test void crossFieldSearchAndAliases() throws Exception {
        save("Spire/CLAP/Trance/Sun.bwpreset", "Plucks", "明るい音");
        save("Spire/VST3/Other/Sun.bwpreset", "Pluck", "");
        save("Hive/Sun.bwpreset", "", "");
        index().refresh();
        var both = items(Map.of("category", "プラック"));
        assertEquals(2, both.size());
        assertNotEquals(both.getFirst().get("id"), both.getLast().get("id"));
        var matches = items(Map.of("query", "ＴＲＡＮＣＥ\tSun 明るい wide", "bank", "clap",
            "plugins", List.of("spire"), "prefer", List.of("bright", "slow")));
        assertEquals(1, matches.size());
        assertEquals(List.of("slow"), matches.getFirst().get("unconfirmed"));
        assertEquals("CLAP/Trance", matches.getFirst().get("bank"));
        assertTrue(items(Map.of("query", "Trance missing")).isEmpty());
        assertEquals(3, items(Map.of("query", "sun")).size());
    }

    @Test void compactSearchAndDetailLookup() throws Exception {
        save("Spire/Bank/A.bwpreset","Plucks","");
        save("Hive/Bank/B.bwpreset","Pad","");
        index().refresh();
        var compact=items(Map.of("query","プラック")).getFirst();
        assertEquals(1,compact.get("rank"));
        assertFalse(compact.containsKey("preset_path"));
        var full=items(Map.of("preset_id",compact.get("id")));
        assertEquals(1,full.size());
        assertEquals(compact.get("id"),full.getFirst().get("id"));
        assertTrue(full.getFirst().containsKey("preset_path"));
        assertEquals(5,search(Map.of("view","agent")).get("limit"));
        assertThrows(BitwigApiException.class,()->PresetLibraryTool.parse(Map.of("view","invalid"),"preset_search"));
        assertThrows(BitwigApiException.class,()->PresetLibraryTool.parse(Map.of("search_mode","invalid"),"preset_search"));
    }

    @Test void refreshAndDisconnection() throws Exception {
        var idx = index();
        assertEquals(false, idx.status().get("indexed"));
        Path original = save("Hive/A.bwpreset", "Lead", "");
        assertEquals(1, idx.refresh().get("changed"));
        assertEquals(1, idx.refresh().get("reused"));
        save("Hive/A.bwpreset", "Pad", "changed");
        assertEquals(1, idx.refresh().get("changed"));
        assertEquals(1, items(Map.of("category", "パッド")).size());
        Files.move(home.resolve("Hive"), home.resolve("unmounted"));
        assertEquals(0, idx.refresh().get("deleted"));
        assertTrue(items(Map.of()).isEmpty());
        Files.move(home.resolve("unmounted"), home.resolve("Hive"));
        assertEquals(1, idx.refresh().get("reused"));
        Path moved = Files.move(original, home.resolve("Hive/B.bwpreset"));
        assertEquals(1, idx.refresh().get("deleted"));
        assertEquals("B", items(Map.of()).getFirst().get("name"));
        Files.delete(moved);
        assertEquals(0, idx.refresh().get("total"));
    }

    @Test void fallbackAndStablePages() throws Exception {
        Files.createDirectories(home.resolve("Hive"));
        Files.writeString(home.resolve("Hive/Old.bwpreset"), "unknown");
        save("Hive/A.bwpreset", "Lead", "");
        save("Hive/B.bwpreset", "Lead", "");
        save("Serum 2/C.bwpreset", "Lead", "");
        index().refresh();
        assertTrue(items(Map.of("query", "old")).getFirst().containsKey("warning"));
        var all = items(Map.of("diverse", true, "category", "LD"));
        assertNotEquals(all.get(0).get("plugin"), all.get(1).get("plugin"));
        assertEquals(all.get(1), items(Map.of("diverse", true, "category", "Lead", "limit", 1, "offset", 1)).getFirst());
        assertNull(search(Map.of("offset", Integer.MAX_VALUE)).get("next_offset"));
        assertEquals(1, search(Map.of("plugins", List.of("serum2"))).get("total"));
    }

    @Test void validatesAndServesBothTools() throws Exception {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "preset-test");
        var tools = PresetLibraryTool.specifications(logger, index());
        save("Hive/Example.bwpreset", "Pad", "あ");
        for (var tool : tools) {
            String name = tool.tool().name();
            Map<String, Object> args = name.equals("preset_index") ? Map.of("action", "refresh") : Map.of("query", "あ");
            var response = tool.callHandler().apply(null, new McpSchema.CallToolRequest(name, args, null));
            String json = ((McpSchema.TextContent) response.content().getFirst()).text();
            assertTrue(json.contains("\"total\":1"), json);
        }
        for (var bad : List.of(Map.<String,Object>of("limit", 1.5), Map.<String,Object>of("plugins", List.of("invalid")),
                Map.<String,Object>of("format", "wav"), Map.<String,Object>of("library", "none"),
                Map.<String,Object>of("similar_to", " "), Map.<String,Object>of("same_recipe", false),
                Map.<String,Object>of("similar_to", "id", "other_plugins_only", 1),
                Map.<String,Object>of("similar_to", "id", "has_preview", false),
                Map.<String,Object>of("offset", -1), Map.<String,Object>of("typo", true)))
            assertThrows(BitwigApiException.class, () -> PresetLibraryTool.parse(bad, "preset_search"));
    }

    @Test void ranksMetadataBeforePaginationWithoutPreviewAndKeepsKeywordMode() throws Exception {
        save("Spire/A.bwpreset", "Pluck", "");
        save("Hive/KFB/Crystal.bwpreset", "Pluck", "Late Summer");
        save("Hive/KFB/Dreamy.bwpreset", "Bass", "");
        index().refresh();
        var result = items(Map.of("query","Kawaii Future Bass向けの夏の終わりのプラック","limit",1));
        assertEquals("Crystal", result.getFirst().get("name"));
        assertEquals(55, result.getFirst().get("tag_score"));
        assertEquals(false, result.getFirst().get("has_preview"));
        assertFalse(result.getFirst().containsKey("semantic_score"));
        assertTrue(items(Map.of("query","夏の終わり","search_mode","keyword")).isEmpty());
        assertTrue(items(Map.of("query","夏の終わり","has_preview",true)).isEmpty());
        assertEquals(1, items(Map.of("query","夏の終わり")).size());
        Files.delete(home.resolve("Hive/KFB/Crystal.bwpreset"));
        index().refresh();
        assertTrue(items(Map.of("query","夏の終わり")).isEmpty());
    }
}
