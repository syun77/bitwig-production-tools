package io.github.march7.bitwigmcp.features.samples;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

record SampleFilters(Map<String, Object> values) {
    private static final Set<String> KINDS = Set.of("loop", "one_shot", "wavetable", "sfx", "unknown");

    static SampleFilters parse(Map<String, Object> input) {
        var values = new LinkedHashMap<String, Object>();
        for (var entry : input.entrySet()) {
            String name = entry.getKey();
            Object value = entry.getValue();
            switch (name) {
                case "library" -> {
                    if (!"sounds".equals(value)) throw new IllegalArgumentException("library must be sounds");
                }
                case "audio_tags" -> value = SampleTone.tags(value);
                case "similar_to" -> {
                    if (!(value instanceof String path) || !java.nio.file.Path.of(path).isAbsolute())
                        throw new IllegalArgumentException("similar_to requires absolute_path from a search result");
                }
                case "include_estimates" -> {
                    if (!(value instanceof Boolean)) throw new IllegalArgumentException("include_estimates must be boolean");
                }
                case "kind" -> checkKind(value);
                case "exclude_kinds" -> {
                    if (!(value instanceof List<?> items) || items.isEmpty() || items.size() > KINDS.size())
                        throw new IllegalArgumentException("exclude_kinds must be a nonempty array of kinds");
                    items.forEach(SampleFilters::checkKind);
                    if (items.contains(input.getOrDefault("kind", "")))
                        throw new IllegalArgumentException("kind conflicts with exclude_kinds");
                }
                case "instrument", "key" -> {
                    if (!(value instanceof String text) || text.isBlank() || text.length() > 64)
                        throw new IllegalArgumentException("Invalid " + name);
                    value = name.equals("key") ? SampleMetadata.normalizeKey(text) : SampleIndex.instrumentName(text);
                }
                case "bpm", "bpm_tolerance", "max_seconds" -> {
                    boolean tolerance = name.equals("bpm_tolerance");
                    if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue()) ||
                            (tolerance ? n.doubleValue() < 0 : n.doubleValue() <= 0))
                        throw new IllegalArgumentException("Invalid " + name);
                    if (tolerance && !input.containsKey("bpm"))
                        throw new IllegalArgumentException("bpm_tolerance requires bpm");
                    value = n.doubleValue();
                }
                default -> throw new IllegalArgumentException("Unsupported filter " + name);
            }
            values.put(name, value);
        }
        return new SampleFilters(values);
    }

    private static void checkKind(Object value) {
        if (!(value instanceof String text) || !KINDS.contains(text))
            throw new IllegalArgumentException("Invalid sample kind");
    }

    boolean sounds() { return values.containsKey("library"); }

    boolean estimates() { return Boolean.TRUE.equals(values.get("include_estimates")); }

    String conditions(List<Object> params) {
        var clauses = new ArrayList<String>();
        if (sounds() && !"wavetable".equals(values.get("kind"))) clauses.add("s.kind <> 'wavetable'");
        for (var field : List.of("kind", "instrument")) {
            if (values.containsKey(field)) {
                clauses.add("s." + field + " = ?");
                params.add(values.get(field));
            }
        }
        if (values.get("exclude_kinds") instanceof List<?> kinds) {
            for (Object kind : kinds) {
                clauses.add("s.kind <> ?");
                params.add(kind);
            }
        }
        if (values.get("audio_tags") instanceof List<?> tags) {
            for (var tag : tags) {
                clauses.add("instr(f.audio_tags, ?) > 0");
                params.add(" " + tag + " ");
            }
        }
        String keyField = estimates() ? "coalesce(s.musical_key,f.estimated_key)" : "s.musical_key";
        if (values.get("key") instanceof String key) {
            if (key.endsWith("m") || key.endsWith("maj")) {
                clauses.add(keyField + " = ?");
                params.add(key);
            } else {
                clauses.add(keyField + " IN (?,?,?)");
                params.addAll(List.of(key, key + "m", key + "maj"));
            }
        }
        if (values.get("bpm") instanceof Double bpm) {
            double tolerance = (double) values.getOrDefault("bpm_tolerance", 0.0);
            clauses.add((estimates() ? "coalesce(s.bpm,f.estimated_bpm)" : "s.bpm") + " BETWEEN ? AND ?");
            params.add(bpm - tolerance);
            params.add(bpm + tolerance);
        }
        if (values.containsKey("max_seconds")) {
            clauses.add("a.duration <= ?");
            params.add(values.get("max_seconds"));
        }
        return clauses.isEmpty() ? "" : " AND " + String.join(" AND ", clauses);
    }
}
