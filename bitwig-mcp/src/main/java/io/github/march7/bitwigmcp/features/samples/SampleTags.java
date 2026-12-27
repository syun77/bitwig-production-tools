package io.github.march7.bitwigmcp.features.samples;

import io.github.march7.bitwigmcp.features.SearchTags;
import io.github.march7.bitwigmcp.features.SearchTagStore;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

final class SampleTags {
    // Same best-per-concept aggregation as SearchTags.Query, before SQL pagination.
    static final String SCORES = """
        WITH requested AS MATERIALIZED (
          SELECT c.key AS concept, w.key AS label, w.value AS points
          FROM json_each(?) c, json_each(c.value) w
        ), best AS (
          SELECT t.source, q.concept, max(q.points * json_extract(j.value,'$.score')) AS points
          FROM search_tags t, json_each(t.tags) j
          JOIN requested q ON q.label = json_extract(j.value,'$.group') || '/' || json_extract(j.value,'$.tag')
          GROUP BY t.source, q.concept
        ), scores AS (
          SELECT source, round(sum(points) / (100.0 * ?)) AS score FROM best GROUP BY source
        )
        """;

    private static final Set<String> PERCUSSION = Set.of("kick","snare","hihat","clap","cymbal","rimshot","percussion","fx");

    // Migrate existing sample indexes lazily. Registration and analysis maintain the cache thereafter.
    static void ensure(Connection db) throws SQLException {
        try (var s = db.createStatement();
             var r = s.executeQuery("SELECT 1 FROM sqlite_master WHERE name='search_tags'")) {
            if (r.next()) {
                try (var q = db.prepareStatement("""
                        SELECT 1 FROM assets a LEFT JOIN search_tags t ON t.source=a.path
                        WHERE t.revision IS NULL OR t.revision<>? LIMIT 1
                        """)) {
                    q.setString(1, SearchTags.VERSION);
                    try (var stale = q.executeQuery()) { if (!stale.next()) return; }
                }
            }
        }
        db.setAutoCommit(false);
        SampleMetadata.refresh(db);
        refresh(db);
        db.commit();
    }

    static void refresh(Connection db) throws SQLException {
        String sql = """
            SELECT a.path,a.name,a.tags,a.bitwig_tags,a.modified,a.size,s.instrument,s.kind,f.audio_tags,
                (SELECT m.root FROM memberships m WHERE m.path=a.path ORDER BY length(m.root) DESC LIMIT 1) AS root
            FROM assets a JOIN sample_metadata s ON s.path=a.path
            """ + SampleTone.JOIN;
        try (var store = new SearchTagStore(db); var q = db.prepareStatement(sql); var rows = q.executeQuery()) {
            while (rows.next()) {
                String path = rows.getString("path"), name = rows.getString("name");
                String root = rows.getString("root"), instrument = rows.getString("instrument");
                String basic = rows.getString("tags"), analyzed = rows.getString("audio_tags");
                String kind = rows.getString("kind"), metadata = rows.getString("bitwig_tags");
                String stamp = String.join("\0", root, rows.getString("modified"), rows.getString("size"),
                    basic, analyzed, kind, instrument, metadata);
                store.update(path, stamp, () -> {
                    var builder = new SearchTags.Builder().text("name", name.substring(0, name.lastIndexOf('.')), 90)
                        .text("metadata", metadata, 95);
                    if (root != null) {
                        Path relative = Path.of(root).relativize(Path.of(path));
                        for (int i = 0; i < relative.getNameCount()-1; i++)
                            builder.text("folder", relative.getName(i).toString(), 45);
                    }
                    var features = new HashSet<>(Arrays.asList(basic.strip().split(" ")));
                    if (analyzed != null) {
                        features.removeAll(List.of("bright", "dark"));
                        features.addAll(Arrays.asList(analyzed.strip().split(" ")));
                    }
                    boolean melodic = !"wavetable".equals(kind) && !"sfx".equals(kind)
                        && (instrument == null || !PERCUSSION.contains(instrument));
                    return builder.audio(features, melodic).build();
                });
            }
            store.finish();
        }
    }
}
