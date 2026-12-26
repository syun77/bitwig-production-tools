package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.ByteArrayOutputStream;
import java.util.zip.DeflaterOutputStream;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class NativeIndexTest {
    @TempDir Path home;
    private Path serum, hive, user, workspace, database;
    private PresetIndex index;

    @BeforeEach void setup() throws Exception {
        serum = Files.createDirectories(home.resolve("serum"));
        hive = Files.createDirectories(home.resolve("hive-system"));
        user = Files.createDirectories(home.resolve("hive-user"));
        workspace = home.resolve("workspace.db");
        database = home.resolve("index.db");
        var settings = Files.writeString(home.resolve("config.json"), "{\"workspace_dir\":\"" + home + "\"}");
        try (var db = new org.sqlite.JDBC().connect("jdbc:sqlite:" + workspace, new Properties());
             var statement = db.createStatement()) {
            statement.executeUpdate("CREATE TABLE vst_preset(id, name, filename, dir_id, is_favorite)");
            statement.executeUpdate("CREATE TABLE vst_dir_tree(id, path, is_factory)");
            statement.executeUpdate("INSERT INTO vst_dir_tree VALUES(1,'Leads',1),(2,'Custom',0)");
            statement.executeUpdate("INSERT INTO vst_preset VALUES(7,'LD Sun','sun.spf2',1,0),(9,'LD Sun','sun.spf2',2,1)");
        }
        index = new PresetIndex(home, database, new NativeIndex(serum, hive, user, settings, Files.createDirectories(home.resolve("banks")),
            home.resolve(ZenologyCatalog.FILE), home.resolve(AvengerCatalog.FILE), home));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> find(String format, String library, String category, String query) throws Exception {
        return (List<Map<String,Object>>) index.search(new PresetSearch(query, category, List.of(), "", format,
            library, List.of(), false, 50, 0, null, "", List.of())).get("presets");
    }

    @Test void serumHeaderAndFallback() throws Exception {
        byte[] json = """
            {"presetName":"Hidden Title","presetAuthor":"Composer","tags":["Airy","Soft"],"presetDescription":"明るい"}
            """.getBytes(StandardCharsets.UTF_8);
        var data = ByteBuffer.allocate(17 + json.length).order(ByteOrder.LITTLE_ENDIAN);
        data.put("XferJson\0".getBytes(StandardCharsets.US_ASCII)).putLong(json.length).put(json);
        var folder = Files.createDirectories(serum.resolve("Factory/Bass/Sub"));
        Files.write(folder.resolve("Sun.SerumPreset"), data.array());
        Files.write(serum.resolve("PD Sky.serumpreset"), data.putLong(9, Long.MAX_VALUE).array());
        index.refresh();
        var item = find("serumpreset", "factory", "ベース", "Composer Airy 明るい Hidden").getFirst();
        assertEquals("Hidden Title", item.get("embedded_name"));
        assertEquals("folder", item.get("category_source"));
        assertTrue(item.containsKey("native_path"));
        assertFalse(item.containsKey("preset_path"));
        assertTrue(find("native", "user", "Pad", "Sky").getFirst().containsKey("warning"));
    }

    @Test void hiveCategoriesAndDistinctSources() throws Exception {
        for (Path root : List.of(hive, user)) Files.writeString(root.resolve("Moon.h2p"), """
            /*@Meta
            Bank:
            'Night'
            Categories:
            'Pads:Airy, Keys:Plucks'
            Character:
            'Soft'
            Usage:
            'Wheel'
            */
            #ignore=Hidden
            """);
        index.refresh();
        var items = find("h2p", "all", "パッド", "Night Soft Wheel");
        assertEquals(2, items.size());
        assertNotEquals(items.getFirst().get("id"), items.getLast().get("id"));
        assertEquals(1, find("native", "system", "プラック", "Moon").size());
        assertTrue(find("native", "all", "", "Hidden").isEmpty());
        Files.delete(user.resolve("Moon.h2p"));
        assertEquals(1, index.refresh().get("deleted"));
        assertEquals(1, find("h2p", "all", "", "").size());
    }

    @Test void spireReadOnlyAndOfflineRecovery() throws Exception {
        byte[] before = Files.readAllBytes(workspace);
        index.refresh();
        var factory = find("spire", "factory", "Lead", "Sun").getFirst();
        var custom = find("spire", "user", "リード", "Custom").getFirst();
        assertEquals("9", custom.get("spire_id"));
        assertEquals(true, custom.get("favorite"));
        assertEquals("prefix", custom.get("category_source"));
        assertNotEquals(factory.get("id"), custom.get("id"));
        assertFalse(factory.containsKey("native_path"));
        assertArrayEquals(before, Files.readAllBytes(workspace));
        Path moved = Files.move(workspace, home.resolve("offline"));
        assertTrue(find("spire", "all", "", "").isEmpty());
        assertEquals(0, index.refresh().get("deleted"));
        assertFalse(Files.exists(workspace));
        Files.move(moved, workspace);
        assertEquals(2, index.refresh().get("reused"));
    }

    @Test void cachedRowsFollowExternalUpdatesAndLiveFiles() throws Exception {
        Path root = Files.createDirectories(home.resolve("Spire"));
        Path source = Files.writeString(root.resolve("Sun.bwpreset"), "source");
        index.refresh();
        index.warmUp();
        var rows = index.indexed();
        assertSame(rows, index.indexed());
        var entry = rows.entries().get("Spire/Sun.bwpreset");
        var wav = Files.writeString(home.resolve("test.wav"), "placeholder");
        var preview = new PresetPreview(wav.toString(), PresetPreview.stamp(wav), "hash", "rev", 1, "manual", null);
        new PresetIndex(home, database).store(Map.of(entry, preview));
        assertEquals(preview, index.snapshot().previews().get(entry.relative()));
        var moved = Files.move(wav, home.resolve("away.wav"));
        assertTrue(index.snapshot().previews().isEmpty());
        Files.move(moved, wav);
        assertEquals(preview, index.snapshot().previews().get(entry.relative()));
        Files.writeString(source, "changed source");
        assertTrue(index.snapshot().previews().isEmpty());
        Files.move(root, home.resolve("offline"));
        assertFalse(index.indexed().entries().containsKey(entry.relative()));
    }

    @Test void upgradePreservesSavedIdAndIsolatesMissingRoot() throws Exception {
        Path saved = Files.createDirectories(home.resolve("Spire"));
        Files.writeString(saved.resolve("LD Sun.bwpreset"), "old");
        new PresetIndex(home, database).refresh();
        var previous = find("all", "all", "", "").getFirst();
        index.refresh();
        assertEquals(3, find("all", "all", "", "Sun").size());
        assertEquals(previous, find("bwpreset", "all", "", "").getFirst());
        Files.move(saved, home.resolve("offline"));
        index.refresh();
        assertEquals(2, find("native", "all", "", "").size());
        assertTrue(find("bwpreset", "all", "", "").isEmpty());
    }

    @Test void sylenthCompressedAndPlainWithDuplicateNamesAndEmptySlots() throws Exception {
        for (int version : List.of(3031, 3045)) {
            int count = version == 3031 ? 243 : 244;
            int stride = count * 4 + 36;
            var programs = ByteBuffer.allocate(20 + 512 * stride).order(ByteOrder.LITTLE_ENDIAN);
            programs.putInt(0x73796c31).putInt(version).putInt(512).putInt(count).putInt(0);
            for (int slot : List.of(1, 512)) {
                int start = 20 + (slot - 1) * stride;
                programs.putFloat(start, .25f);
                programs.position(start + count * 4).put("PD Sky".getBytes(StandardCharsets.UTF_8));
            }
            programs.position(20 + stride + count * 4).put("Init".getBytes(StandardCharsets.UTF_8));
            programs.position(20 + 2 * stride + count * 4).put("Credits".getBytes(StandardCharsets.UTF_8));
            var bytes = new ByteArrayOutputStream();
            if (version == 3045) {
                bytes.write(programs.array(), 0, 8);
                try (var deflate = new DeflaterOutputStream(bytes)) { deflate.write(programs.array()); }
            } else bytes.write(programs.array());
            var file = ByteBuffer.allocate(160 + bytes.size());
            file.putInt(0x43636e4b).putInt(file.capacity() - 8).putInt(0x46424368).putInt(1)
                .putInt(0x73796c31).putInt(1).putInt(512);
            file.position(156).putInt(bytes.size()).put(bytes.toByteArray());
            Files.write(home.resolve("banks/FactoryBank" + version + ".fxb"), file.array());
        }
        Files.writeString(home.resolve("banks/bad.fxb"), "bad");
        for (String plugin : PresetIndex.PLUGINS) Files.createDirectories(home.resolve(plugin));
        var result = index.refresh();
        assertEquals(Set.of("sylenth1/bad.fxb"), ((Map<?,?>) result.get("errors")).keySet());
        var hits = find("fxb", "factory", "パッド", "Sky");
        assertEquals(4, hits.size());
        assertEquals(4, hits.stream().map(h -> h.get("id")).distinct().count());
        assertEquals(List.of(1, 512), hits.stream().map(h -> (Integer) h.get("bank_slot")).distinct().sorted().toList());
        assertTrue(hits.stream().allMatch(h -> Files.exists(Path.of((String) h.get("native_path")))));
        assertEquals(6, index.refresh().get("reused"));
    }

    @Test void avengerCatalogSeparatesBanksAndHasNoLoadPath() throws Exception {
        var csv = home.resolve(AvengerCatalog.FILE);
        String header = "\uFEFFbank,category,name\r\n";
        String first = "Factory,Plucked,\"Soft, \"\"Sky\"\"\"\r\n";
        String second = "Demo,Plucked,\"Soft, \"\"Sky\"\"\"\r\n";
        Files.writeString(csv, header + first + second + "Demo,Voice,Air\nDemo,Bells,Ring\n");
        index.refresh();
        var tone = find("avenger", "packs", "プラック", "").getFirst();
        assertEquals("Soft, \"Sky\"", tone.get("name"));
        assertEquals("Plucked", tone.get("category"));
        assertEquals("Demo", tone.get("bank"));
        assertEquals(false, tone.get("has_preview"));
        for (String key : List.of("native_path", "preset_path", "bank_slot", "preview_wav"))
            assertFalse(tone.containsKey(key));
        var factory = find("avenger", "factory", "Plucked", "").getFirst();
        assertNotEquals(factory.get("id"), tone.get("id"));
        assertEquals(1, find("native", "packs", "ベル", "Ring").size());
        assertEquals(1, find("avenger", "all", "", "アベンジャーのボーカル").size());
        var query = new PresetSearch("Avengerのプラック", "", List.of(), "Demo", "all", "all",
            List.of(), false, 5, 0, null, "", List.of(), null, "auto", "agent", "");
        var hit = (Map<?,?>) ((List<?>) index.search(query).get("presets")).getFirst();
        assertEquals("Demo", hit.get("bank"));
        Files.writeString(csv, header + second + first);
        index.refresh();
        assertEquals(tone.get("id"), find("avenger", "packs", "", "").getFirst().get("id"));
        assertEquals(2, find("avenger", "all", "", "").size());
        Files.writeString(csv, header + first + first);
        assertTrue(((Map<?,?>)index.refresh().get("errors")).containsKey("avenger"));
        assertTrue(find("avenger", "all", "", "").isEmpty());
        Files.delete(csv);
        assertTrue(find("avenger", "all", "", "").isEmpty());
    }

    @Test void zenologyFactoryCatalog() throws Exception {
        var csv = home.resolve(ZenologyCatalog.FILE);
        String header = "\uFEFFBank,Number,Name,Category\r\n";
        String rows = "PRST_A Demo,1,\"Soft, \"\"Sky\"\"\",Synth Pad/Str\r\n"
            + "PRST_B Other,1,Horn,Solo Brass\r\n";
        Files.writeString(csv, header + rows);
        index.refresh();
        var pad = find("zenology", "factory", "パッド", "0001").getFirst();
        assertEquals("Soft, \"Sky\"", pad.get("name"));
        assertEquals("Synth Pad/Str", pad.get("category"));
        assertEquals("PRST_A Demo", pad.get("bank"));
        assertEquals(1, pad.get("bank_slot"));
        assertFalse(pad.containsKey("native_path"));
        assertFalse(pad.containsKey("preset_path"));
        assertEquals(false, pad.get("has_preview"));
        assertEquals(1, find("native", "factory", "Solo Brass", "Horn").size());
        assertTrue(find("zenology", "user", "", "").isEmpty());
        var query = new PresetSearch("ゼノロジーのブラス", "", List.of(), "PRST_B", "all", "all",
            List.of(), false, 5, 0, null, "", List.of(), null, "auto", "agent", "");
        var hit = (Map<?,?>) ((List<?>) index.search(query).get("presets")).getFirst();
        assertEquals("PRST_B Other", hit.get("bank"));
        assertEquals(1, hit.get("bank_slot"));
        assertNotEquals(pad.get("id"), hit.get("id"));
        assertEquals(4, index.refresh().get("reused"));
        Files.writeString(csv, header + rows + rows);
        assertTrue(((Map<?,?>)index.refresh().get("errors")).containsKey("zenology"));
        assertTrue(find("zenology", "all", "", "").isEmpty());
        Files.writeString(csv, header + "PRST_A Demo,1,New Name,Synth Lead\n");
        assertEquals(1, index.refresh().get("deleted"));
        assertEquals(pad.get("id"), find("zenology", "all", "リード", "").getFirst().get("id"));
        Files.delete(csv);
        assertTrue(find("zenology", "all", "", "").isEmpty());
    }

    @Test void m1CatalogBoundariesAndDuplicateNames() throws Exception {
        var program = home.resolve("preset_prog.bin");
        byte[] data = new byte[818800];
        for (int start : new int[]{0, 240300, 427200}) {
            int end = start == 0 ? 240300 : start == 240300 ? 427200 : data.length;
            for (int i = start; i < end; i += start == 240300 ? 1869 : 178) data[i] = 'X';
        }
        data[240300] = data[427200] = 'Q';
        Files.write(program, data);
        byte[] combi = new byte[1262600];
        for (int i = 0; i < combi.length; i += i >= 278100 && i < 1036000 ? 15158 : 206) combi[i] = 'Z';
        combi[278100] = 'Q';
        Files.write(home.resolve("preset_combi.bin"), combi);
        var counts = (Map<?,?>)index.refresh().get("by_format");
        assertEquals(6150, counts.get("m1"));
        assertEquals("KORG M1", PresetSearch.plugin("M1"));
        var hits = find("m1", "factory", "", "Q");
        assertEquals(3, hits.size());
        assertEquals(3, hits.stream().map(row -> row.get("id")).distinct().count());
        assertTrue(hits.stream().noneMatch(row -> row.containsKey("native_path") || row.containsKey("preset_path")));
        var query = new PresetSearch("Q", "", List.of("KORG M1"), "Program", "native",
            "all", List.of(), false, 5, 0, null, "", List.of());
        assertEquals(2, index.search(query).get("total"));
        index.refresh();
        assertEquals(hits, find("m1", "factory", "", "Q"));
        Files.write(program, new byte[10]);
        assertTrue(((Map<?,?>)index.refresh().get("errors")).containsKey("m1_program"));
        assertEquals("Combination", find("m1", "factory", "", "Q").getFirst().get("bank"));
        assertEquals(0, index.search(query).get("total"));
    }
}
