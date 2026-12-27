package io.github.march7.bitwigmcp.features;

import java.sql.*;
import java.util.*;
import java.util.function.Supplier;
import tools.jackson.databind.json.JsonMapper;

/** Per-index derived data. Only index updates write preset tags. */
public final class SearchTagStore implements AutoCloseable {
    private static final JsonMapper JSON = JsonMapper.shared();
    private final PreparedStatement put;
    private final Map<String,String> existing = new HashMap<>();

    public record Cached(String stamp, List<SearchTags.Tag> tags) {}

    public SearchTagStore(Connection db) throws SQLException {
        this(db, true);
    }

    /** For a partial batch the missing keys must not be pruned. */
    public SearchTagStore(Connection db, boolean fullSnapshot) throws SQLException {
        try (var s = db.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS search_tags(
                    source TEXT PRIMARY KEY, revision TEXT NOT NULL, stamp TEXT NOT NULL, tags TEXT NOT NULL)
                """);
        }
        if (fullSnapshot) try (var q = db.prepareStatement("SELECT source, CASE WHEN revision=? THEN stamp END FROM search_tags")) {
            q.setString(1, SearchTags.VERSION);
            try (var r = q.executeQuery()) {
                while (r.next()) existing.put(r.getString(1), r.getString(2));
            }
        }
        put = db.prepareStatement("INSERT OR REPLACE INTO search_tags VALUES(?,?,?,?)");
    }

    public static Map<String,Cached> read(Connection db) throws SQLException {
        var data = new HashMap<String,Cached>();
        try (var s = db.createStatement();
             var r = s.executeQuery("SELECT 1 FROM sqlite_master WHERE name='search_tags'")) {
            if (!r.next()) return data;
        }
        try (var q = db.prepareStatement("SELECT source, stamp, tags FROM search_tags WHERE revision=?")) {
            q.setString(1, SearchTags.VERSION);
            try (var r = q.executeQuery()) {
                while (r.next()) {
                    var tags = JSON.readValue(r.getString(3), SearchTags.Tag[].class);
                    data.put(r.getString(1), new Cached(r.getString(2), List.of(tags)));
                }
            }
        }
        return data;
    }

    public void update(String source, String stamp, Supplier<List<SearchTags.Tag>> compute) throws SQLException {
        if (stamp.equals(existing.remove(source))) return;
        put.setString(1, source);
        put.setString(2, SearchTags.VERSION);
        put.setString(3, stamp);
        put.setString(4, JSON.writeValueAsString(compute.get()));
        put.addBatch();
    }

    public void finish() throws SQLException {
        put.executeBatch();
        try (var remove = put.getConnection().prepareStatement("DELETE FROM search_tags WHERE source=?")) {
            for (var source : existing.keySet()) {
                remove.setString(1, source);
                remove.addBatch();
            }
            remove.executeBatch();
        }
    }

    @Override public void close() throws SQLException { put.close(); }
}
