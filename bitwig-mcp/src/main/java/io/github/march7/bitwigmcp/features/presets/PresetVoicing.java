package io.github.march7.bitwigmcp.features.presets;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Read-only view of the Companion saved-preset analysis. */
record PresetVoicing(String plugin, String path, String stamp, String mode, Integer voices, Boolean glide) {
    static final int VERSION = 1;

    static Map<String,PresetVoicing> read(Connection db) throws SQLException {
        Map<String,PresetVoicing> result = new HashMap<>();
        try (var query = db.createStatement()) {
            try (var rows = query.executeQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='preset_voicings'")) {
                if (!rows.next()) return result;
            }
            try (var rows = query.executeQuery("""
                    SELECT preset_id,plugin,path,stamp,mode,voices,glide
                    FROM preset_voicings WHERE analyzer_version=
                    """ + VERSION)) {
                while (rows.next()) {
                    result.put(rows.getString(1),new PresetVoicing(rows.getString(2), rows.getString(3),
                        rows.getString(4), rows.getString(5), rows.getObject(6) == null ? null : rows.getInt(6),
                        rows.getObject(7) == null ? null : rows.getBoolean(7)));
                }
            }
        }
        return result;
    }

    boolean current(Path library, PresetIndex.Entry entry) {
        if (!plugin.equals(entry.plugin())) return false;
        try {
            Path file = Path.of(path).normalize();
            boolean matchingPath = switch (entry.format()) {
                case "m1" -> file.startsWith(library.resolve("KORG M1"));
                case "h2p" -> file.equals(entry.nativePath());
                case "bwpreset" -> file.equals(library.resolve(entry.relative()));
                default -> false;
            };
            if (!matchingPath) return false;
            var a = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() && stamp.equals(a.size()+"/"+a.lastModifiedTime().to(TimeUnit.NANOSECONDS));
        } catch (IOException | InvalidPathException | SecurityException e) {
            return false;
        }
    }

    void describe(Map<String,Object> item) {
        item.put("voice_mode",mode);
        if (voices != null) item.put("voices",voices);
        if (glide != null) item.put("glide",glide);
    }
}
