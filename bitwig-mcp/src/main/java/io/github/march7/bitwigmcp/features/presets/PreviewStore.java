package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

/** A single active take per source. Replacing the association never deletes audio. */
final class PreviewStore {
    private static final JsonMapper JSON = JsonMapper.shared();

    static Map<String, PresetPreview> read(Connection db, Map<String, PresetIndex.Entry> entries, Path library)
            throws SQLException {
        Map<String, PresetPreview> result = new HashMap<>();
        try (var query = db.createStatement();
             var tables = query.executeQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='preset_previews'")) {
            if (!tables.next()) return result;
        }
        try (var query = db.createStatement(); var rows = query.executeQuery("SELECT * FROM preset_previews")) {
            while (rows.next()) {
                var entry = entries.get(rows.getString("source"));
                if (entry == null || !entry.version().equals(rows.getString("version"))) continue;
                try {
                    entry.checkFile(library);
                    var preview = JSON.readValue(rows.getString("preview"), PresetPreview.class);
                    if (preview.available(false)) result.put(entry.relative(), preview);
                } catch (IOException | tools.jackson.core.JacksonException ignored) {
                    // A moved source or invalidated cache must not affect other search hits.
                }
            }
        }
        return result;
    }

    static void put(Connection db, Map<PresetIndex.Entry, PresetPreview> previews) throws SQLException {
        try (var create = db.createStatement()) {
            create.executeUpdate("""
                CREATE TABLE IF NOT EXISTS preset_previews(
                    source TEXT PRIMARY KEY, version TEXT NOT NULL, preview TEXT NOT NULL)
                """);
        }
        try (var put = db.prepareStatement("INSERT OR REPLACE INTO preset_previews VALUES(?,?,?)")) {
            for (var item : previews.entrySet()) {
                put.setString(1, item.getKey().relative());
                put.setString(2, item.getKey().version());
                put.setString(3, JSON.writeValueAsString(item.getValue()));
                put.addBatch();
            }
            put.executeBatch();
        }
    }
}
