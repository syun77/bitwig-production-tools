package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

final class NativeIndex {
    record Source(String key, String plugin, String format, String library, Path path) {
        boolean catalog() { return format.equals("zenology") || format.equals("avenger") || format.equals("m1"); }
    }
    private final List<Source> sources;

    NativeIndex(Path serum, Path hive, Path userHive, Path spireSettings, Path sylenth, Path zenology, Path avenger, Path m1) {
        sources = List.of(new Source("serum2", "Serum 2", "serumpreset", "", serum),
            new Source("hive", "Hive", "h2p", "system", hive),
            new Source("hive_user", "Hive", "h2p", "user", userHive),
            new Source("spire", "Spire", "spire", "", spireSettings),
            new Source("sylenth1", "Sylenth1", "fxb", "", sylenth),
            new Source("zenology", "ZENOLOGY", "zenology", "factory", zenology),
            new Source("avenger", "VPS Avenger", "avenger", "", avenger),
            new Source("m1_program", "KORG M1", "m1", "factory", m1.resolve(M1Catalog.PROGRAM.file)),
            new Source("m1_combination", "KORG M1", "m1", "factory", m1.resolve(M1Catalog.COMBINATION.file)));
    }

    private record Row(String stamp, NativePresets.Info info) {}
    private static final JsonMapper JSON = JsonMapper.shared();

    private Map<String, Row> rows(Connection db, Source source) throws SQLException {
        Map<String, Row> rows = new HashMap<>();
        try (var query = db.prepareStatement("SELECT locator, stamp, info FROM native_presets WHERE source=?")) {
            query.setString(1, source.key());
            try (var cursor = query.executeQuery()) {
                while (cursor.next()) rows.put(cursor.getString(1),
                    new Row(cursor.getString(2), JSON.readValue(cursor.getString(3), NativePresets.Info.class)));
            }
        }
        return rows;
    }

    Set<String> offline(Connection db) throws SQLException {
        Set<String> online = new HashSet<>();
        try (var statement = db.createStatement();
             var tables = statement.executeQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='native_roots'")) {
            if (tables.next()) {
                try (var query = db.createStatement(); var cursor = query.executeQuery("SELECT source, location FROM native_roots WHERE online=1")) {
                    while (cursor.next()) {
                        if (Files.exists(Path.of(cursor.getString(2)))) online.add(cursor.getString(1));
                    }
                }
            }
        }
        Set<String> offline = new TreeSet<>();
        for (var source : sources) {
            if (!online.contains(source.key()) || !Files.exists(source.path())) {
                offline.add(source.key());
            }
        }
        return offline;
    }

    void read(Connection db, Map<String, PresetIndex.Entry> entries, Set<String> offline) throws SQLException {
        for (var source : sources) {
            if (offline.contains(source.key())) continue;
            rows(db, source).forEach((locator, row) -> {
                String key = "native/" + source.key() + "/" + locator;
                entries.put(key, new PresetIndex.Entry(source.plugin(), key, row.stamp(), row.info().meta(),
                    source, locator, row.info()));
            });
        }
    }

    record Counts(int changed, int reused, int deleted) {}

    Counts refresh(Connection db, Map<String, String> errors) throws SQLException {
        try (var statement = db.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS native_roots(source TEXT PRIMARY KEY, online INTEGER, location TEXT)");
            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS native_presets(source TEXT, locator TEXT, stamp TEXT, info TEXT,
                    PRIMARY KEY(source, locator))
                """);
        }
        int changed = 0, reused = 0, deleted = 0;
        try (var root = db.prepareStatement("INSERT OR REPLACE INTO native_roots VALUES(?,?,?)");
             var put = db.prepareStatement("INSERT OR REPLACE INTO native_presets VALUES(?,?,?,?)");
             var remove = db.prepareStatement("DELETE FROM native_presets WHERE source=? AND locator=?")) {
            for (var source : sources) {
                if (source.catalog() && Files.notExists(source.path())) continue;
                var previous = rows(db, source);
                Map<String, Row> current = new HashMap<>();
                Path location = source.path();
                try {
                    if (source.format().equals("spire")) {
                        location = SpireWorkspace.database(source.path(), "preset_index");
                        scanSpire(location, current);
                    }
                    else if (source.catalog()) {
                        String stamp = PresetPreview.stamp(location);
                        var tones = switch (source.key()) {
                            case "avenger" -> AvengerCatalog.read(location);
                            case "zenology" -> ZenologyCatalog.read(location);
                            case "m1_program" -> M1Catalog.PROGRAM.read(location);
                            case "m1_combination" -> M1Catalog.COMBINATION.read(location);
                            default -> throw new IOException("Unknown catalog " + source.key());
                        };
                        tones.forEach((key, info) -> current.put(key, new Row(stamp, info)));
                    }
                    else scanFiles(source, previous, current, errors);
                } catch (IOException | SecurityException | SQLException | BitwigApiException e) {
                    errors.put(source.key(), e.toString());
                }
                root.setString(1, source.key());
                root.setBoolean(2, !errors.containsKey(source.key()));
                root.setString(3, location.toString());
                root.executeUpdate();
                if (errors.containsKey(source.key())) continue;
                for (var item : current.entrySet()) {
                    Row row = item.getValue();
                    if (row.equals(previous.remove(item.getKey()))) {
                        reused++;
                        continue;
                    }
                    put.setString(1, source.key());
                    put.setString(2, item.getKey());
                    put.setString(3, row.stamp());
                    put.setString(4, JSON.writeValueAsString(row.info()));
                    put.executeUpdate();
                    changed++;
                }
                for (var missing : previous.keySet()) {
                    remove.setString(1, source.key());
                    remove.setString(2, missing);
                    deleted += remove.executeUpdate();
                }
            }
        }
        return new Counts(changed, reused, deleted);
    }

    private static void scanFiles(Source source, Map<String, Row> previous, Map<String, Row> current, Map<String, String> errors)
            throws IOException {
        Path root = source.path().toRealPath();
        if (!Files.isDirectory(root)) throw new IOException("Missing native preset directory");
        Map<String, Map<String, Row>> banks = new HashMap<>();
        if (source.format().equals("fxb")) {
            previous.forEach((key, row) -> banks.computeIfAbsent(row.info().filename(), ignored -> new HashMap<>())
                .put(key, row));
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && file.toString().toLowerCase(Locale.ROOT).endsWith("." + source.format())) {
                    Path relative = root.relativize(file);
                    String locator = relative.toString();
                    String stamp = attrs.size() + "/" + attrs.lastModifiedTime();
                    if (source.format().equals("fxb")) {
                        var cached = banks.get(locator);
                        if (cached != null && cached.values().stream().allMatch(row -> stamp.equals(row.stamp()))) {
                            current.putAll(cached);
                            return FileVisitResult.CONTINUE;
                        }
                        try {
                            for (var slot : SylenthBank.read(file).entrySet()) {
                                current.put(locator + "#" + slot.getKey(), new Row(stamp,
                                    NativePresets.sylenth(relative, slot.getValue())));
                            }
                        } catch (IOException e) {
                            errors.put(source.key() + "/" + locator, e.getMessage());
                        }
                        return FileVisitResult.CONTINUE;
                    }
                    Row old = previous.get(locator);
                    if (old != null && old.stamp().equals(stamp) && old.info().meta().warning().isEmpty()) {
                        current.put(locator, old);
                    } else {
                        current.put(locator, new Row(stamp,
                            NativePresets.file(file, relative, source.format(), source.library())));
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void scanSpire(Path database, Map<String, Row> current) throws SQLException {
        try (var connection = SpireWorkspace.openDatabase(database, "preset_index");
             var statement = connection.createStatement();
             var cursor = statement.executeQuery("""
                 SELECT p.id, p.name, d.path, p.filename, d.is_factory, p.is_favorite
                 FROM vst_preset p JOIN vst_dir_tree d ON d.id = p.dir_id
                 """)) {
            while (cursor.next()) {
                var info = NativePresets.spire(cursor.getString(2), cursor.getString(3), cursor.getString(4),
                    cursor.getBoolean(5), cursor.getBoolean(6));
                current.put(cursor.getString(1), new Row("", info));
            }
        }
    }
}
