package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.common.error.*;
import java.nio.file.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Append-only local feedback, independent of the disposable preset index. */
public final class PresetRatings {
    public static final String OP = "preset_rate";
    public record Change(String id, Integer rating, String decision, String reason) {}
    public record Context(String genre, String role) {
        public Context {
            if (genre.isEmpty()!=role.isEmpty()) throw invalid("Supply genre and role together");
            if (!genre.isEmpty()) {
                genre=PresetRecommender.genre(genre);
                role=PresetRecommender.role(role);
            }
        }
    }
    record Feedback(long event, Integer rating, String decision, boolean global) {
        int points() {
            int stars=rating==null ? 0 : 2*(rating-3);
            return stars + switch (decision) {
                case "adopted" -> 6;
                case "rejected" -> -6;
                default -> 0;
            };
        }
        Map<String,Object> summary() {
            var data=new LinkedHashMap<String,Object>();
            data.put("event_id",event);
            data.put("scope",global?"global":"context");
            if (rating!=null) data.put("rating",rating);
            data.put("decision",decision);
            data.put("points",points());
            return data;
        }
    }

    private final Path path;
    public PresetRatings(PresetIndex index) {
        path=index.cache().resolveSibling("preset-ratings.sqlite3");
    }

    private Connection open() throws SQLException {
        return new org.sqlite.JDBC().connect("jdbc:sqlite:"+path,new Properties());
    }

    private static Feedback feedback(ResultSet row) throws SQLException {
        return new Feedback(row.getLong("event_id"),(Integer)row.getObject("rating"),
            row.getString("decision"),row.getString("genre").isEmpty());
    }

    private static Map<String,Object> event(ResultSet row) throws SQLException {
        var item=feedback(row).summary();
        for (String key:List.of("preset_id","plugin","name","genre","role","reason","created_at")) {
            String value=row.getString(key);
            if (!value.isEmpty()) item.put(key,value);
        }
        return item;
    }

    public Map<String,Object> save(PresetIndex index, Context context, List<Change> changes) throws Exception {
        var snapshot=index.snapshot();
        var byId=new HashMap<String,PresetIndex.Entry>();
        for (var key:snapshot.previews().keySet()) {
            var entry=snapshot.entries().get(key);
            byId.put(entry.id(),entry);
        }
        var seen=new HashSet<String>();
        for (var change:changes) {
            if (!seen.add(change.id())) throw invalid("Duplicate preset_id in ratings");
            var entry=byId.get(change.id());
            if (entry==null || !snapshot.previews().get(entry.relative()).available(true))
                throw invalid("No current indexed preview for "+change.id());
        }
        var saved=new ArrayList<Map<String,Object>>();
        try (var db=open(); var schema=db.createStatement()) {
            schema.executeUpdate("""
                CREATE TABLE IF NOT EXISTS feedback(
                  event_id INTEGER PRIMARY KEY, preset_id TEXT NOT NULL, version TEXT NOT NULL,
                  plugin TEXT NOT NULL, name TEXT NOT NULL, genre TEXT NOT NULL, role TEXT NOT NULL,
                  rating INTEGER, decision TEXT NOT NULL, reason TEXT NOT NULL, created_at TEXT NOT NULL)
                """);
            schema.executeUpdate("CREATE INDEX IF NOT EXISTS feedback_scope ON feedback(genre,role,preset_id,event_id)");
            db.setAutoCommit(false);
            try (var insert=db.prepareStatement("""
                INSERT INTO feedback(preset_id,version,plugin,name,genre,role,rating,decision,reason,created_at)
                SELECT ?,?,?,?,?,?,CASE WHEN ? THEN NULL ELSE coalesce(?,last.rating) END,
                    coalesce(?,nullif(last.decision,'clear'),'undecided'),?,?
                FROM (SELECT 1) LEFT JOIN feedback last ON last.event_id=(
                  SELECT max(event_id) FROM feedback WHERE preset_id=? AND version=? AND genre=? AND role=?)
                RETURNING *
                """)) {
                for (var change:changes) {
                    var entry=byId.get(change.id());
                    String file=Path.of(entry.relative()).getFileName().toString();
                    String name=entry.info()==null ? file.substring(0,file.lastIndexOf('.')) : entry.info().name();
                    insert.setString(1,change.id());
                    insert.setString(2,entry.version());
                    insert.setString(3,entry.plugin());
                    insert.setString(4,name);
                    insert.setString(5,context.genre());
                    insert.setString(6,context.role());
                    insert.setBoolean(7,"clear".equals(change.decision()));
                    insert.setObject(8,change.rating());
                    insert.setString(9,change.decision());
                    insert.setString(10,change.reason());
                    insert.setString(11,Instant.now().toString());
                    insert.setString(12,change.id());
                    insert.setString(13,entry.version());
                    insert.setString(14,context.genre());
                    insert.setString(15,context.role());
                    try (var row=insert.executeQuery()) {
                        if (!row.next()) throw new SQLException("No feedback saved");
                        saved.add(event(row));
                    }
                }
                db.commit();
            } catch (Exception e) {
                db.rollback();
                throw e;
            }
        }
        return Map.of("saved",saved.size(),"events",saved);
    }

    public Map<String,Object> history(String id, Context context, int limit, long before) throws SQLException {
        var events=new ArrayList<Map<String,Object>>();
        var result=new LinkedHashMap<String,Object>();
        result.put("events",events);
        if (Files.notExists(path)) return result;
        try (var db=open(); var query=db.prepareStatement("""
                SELECT * FROM feedback WHERE event_id < ? AND (?='' OR preset_id=?)
                  AND (? OR (genre=? AND role=?)) ORDER BY event_id DESC LIMIT ?
                """)) {
            query.setLong(1,before);
            query.setString(2,id);
            query.setString(3,id);
            query.setBoolean(4,context.genre().isEmpty());
            query.setString(5,context.genre());
            query.setString(6,context.role());
            query.setInt(7,limit+1);
            try (var rows=query.executeQuery()) {
                while (rows.next()) {
                    if (events.size()==limit) {
                        result.put("next_before_id",events.getLast().get("event_id"));
                        break;
                    }
                    events.add(event(rows));
                }
            }
        }
        return result;
    }

    record Observation(String id,String version,String genre,String role,Feedback feedback) {}

    // No global fallback for analysis. Each actual rating belongs to its recorded scope only.
    List<Observation> observations(String genre,String role) throws SQLException {
        if (Files.notExists(path)) return List.of();
        var result=new ArrayList<Observation>();
        try (var db=open(); var query=db.prepareStatement("""
                SELECT preset_id,version,genre,role,event_id,rating,decision FROM feedback
                WHERE event_id IN (
                  SELECT max(event_id) FROM feedback WHERE (?='' OR genre=?) AND (?='' OR role=?)
                  GROUP BY preset_id,version,genre,role)
                AND decision!='clear' ORDER BY event_id DESC
                """)) {
            query.setString(1,genre);
            query.setString(2,genre);
            query.setString(3,role);
            query.setString(4,role);
            try (var rows=query.executeQuery()) {
                while (rows.next()) result.add(new Observation(rows.getString("preset_id"),rows.getString("version"),
                    rows.getString("genre"),rows.getString("role"),feedback(rows)));
            }
        }
        return result;
    }

    // Use a single read for direct feedback, neighbors and all profile scopes.
    List<Observation> current(PresetIndex.Snapshot snapshot) throws SQLException {
        var rows=observations("","");
        if (rows.isEmpty()) return List.of();
        var versions=new HashMap<String,String>();
        for (var key:snapshot.previews().keySet()) {
            var entry=snapshot.entries().get(key);
            if (entry!=null) versions.put(entry.id(),entry.version());
        }
        return rows.stream().filter(r->r.version().equals(versions.get(r.id()))).toList();
    }

    static Map<String,Feedback> direct(List<Observation> rows,String genre,String role) {
        var result=new HashMap<String,Feedback>();
        for (var row:rows) {
            if (row.genre().equals(genre) && row.role().equals(role)) result.put(row.id(),row.feedback());
            else if (row.feedback().global()) result.putIfAbsent(row.id(),row.feedback());
        }
        return result;
    }

    public static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }
}
