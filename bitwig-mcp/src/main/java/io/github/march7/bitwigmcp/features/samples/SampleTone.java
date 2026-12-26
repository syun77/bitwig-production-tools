package io.github.march7.bitwigmcp.features.samples;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SampleTone {
    private static final Map<String, String> ALIASES = Map.ofEntries(
        Map.entry("明るい", "bright"), Map.entry("暗い", "dark"), Map.entry("低音が強い", "bass_heavy"),
        Map.entry("重低音", "bass_heavy"), Map.entry("高域が強い", "airy"), Map.entry("広い", "wide"),
        Map.entry("広がりのある", "wide"), Map.entry("狭い", "narrow"), Map.entry("立ち上がりが速い", "fast_attack"),
        Map.entry("立ち上がりが遅い", "slow_attack"), Map.entry("パンチのある", "punchy"), Map.entry("持続的", "sustained"));

    static List<String> tags(Object input) {
        if (!(input instanceof List<?> list) || list.isEmpty() || list.size() > 10)
            throw new IllegalArgumentException("audio_tags must contain 1..10 tags");
        var tags = new ArrayList<String>();
        for (Object item : list) {
            if (!(item instanceof String text)) throw new IllegalArgumentException("Expected a string audio tag");
            String name = text.strip().toLowerCase(Locale.ROOT);
            String tag = ALIASES.getOrDefault(name, name);
            if (!ALIASES.containsValue(tag)) throw new IllegalArgumentException("Unknown audio tag: " + tag);
            if (!tags.contains(tag)) tags.add(tag);
        }
        return tags;
    }

    static List<String> preferences(String purpose) {
        var tags = new ArrayList<String>();
        String text = purpose.toLowerCase(Locale.ROOT);
        ALIASES.forEach((word, tag) -> {
            if ((text.contains(word) || text.contains(tag)) && !tags.contains(tag)) tags.add(tag);
        });
        return tags;
    }

    static final String JOIN = " LEFT JOIN sample_analysis f ON f.path=a.path AND f.version=" +
        SampleAnalysis.VERSION + " AND f.size=a.size AND f.modified=a.modified ";
    static final String COLUMNS = """
        , f.status AS analysis_status, f.centroid_hz, f.low_ratio, f.high_ratio, f.width,
        f.attack_ms, f.crest_db, f.rms_dbfs, f.activity, f.analyzed_seconds, f.estimated_bpm, f.estimated_key, f.audio_tags
        """;
    // Symmetric relative differences keep bass frequencies and short attacks discriminative.
    static final String DISTANCE = """
        (3*abs(f.centroid_hz-r.centroid_hz)/(100+f.centroid_hz+r.centroid_hz)
        +2*abs(f.low_ratio-r.low_ratio)+2*abs(f.high_ratio-r.high_ratio)
        +abs(f.width-r.width)+abs(f.attack_ms-r.attack_ms)/(20+f.attack_ms+r.attack_ms)
        +abs(f.crest_db-r.crest_db)/24+abs(f.activity-r.activity))
        """;

    static void checkReference(Connection db, String reference) throws SQLException {
        try (var q = db.prepareStatement("SELECT 1 FROM assets a" + JOIN + "WHERE a.path=? AND f.status='ok'")) {
            q.setString(1, reference);
            try (var rs = q.executeQuery()) {
                if (!rs.next() || !Files.isRegularFile(Path.of(reference)))
                    throw new IllegalArgumentException("similar_to must be an existing analyzed sample. Run sample_index_analyze first.");
            }
        }
    }

    static void describe(ResultSet row, Map<String, Object> match, Map<String, String> sources,
            List<String> reasons, SampleFilters filters, List<String> preferences) throws SQLException {
        String status = row.getString("analysis_status");
        match.put("analysis_status", status == null ? "pending" : status);
        if (!"ok".equals(status)) return;
        var features = new LinkedHashMap<String, Object>();
        for (String field : List.of("centroid_hz", "low_ratio", "high_ratio", "width", "attack_ms", "crest_db",
                "rms_dbfs", "activity", "analyzed_seconds", "estimated_bpm", "estimated_key"))
            features.put(field, row.getObject(field));
        match.put("acoustics", features);
        String text = row.getString("audio_tags").strip();
        List<String> tags = text.isEmpty() ? List.of() : List.of(text.split(" "));
        match.put("audio_tags", tags);
        for (String tag : tags) {
            if (preferences.contains(tag) || filters.values().get("audio_tags") instanceof List<?> required && required.contains(tag))
                reasons.add("audio_tag: " + tag);
        }
        if (filters.estimates()) {
            for (String field : List.of("key", "bpm")) {
                Object estimate = features.get("estimated_" + field);
                if (match.get(field) == null && estimate != null) {
                    match.put(field, estimate);
                    sources.put(field, "audio_estimate");
                    reasons.add("estimated_" + field + ": " + estimate);
                }
            }
        }
        if (filters.values().containsKey("similar_to")) {
            match.put("similarity", 1 / (1 + row.getDouble("distance")));
            reasons.add("similar_to: spectral balance, attack, dynamics, stereo width");
        }
    }
}
