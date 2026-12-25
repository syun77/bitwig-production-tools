package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;

public record PresetSearch(String query, String category, List<String> plugins, String bank, String format, String collection,
                           List<String> prefer, boolean diverse, int limit, int offset, Boolean hasPreview, String revision, List<String> audioTags,
                           PresetSimilarity similarity) {
    public PresetSearch(String query, String category, List<String> plugins, String bank, String format, String collection,
                           List<String> prefer, boolean diverse, int limit, int offset, Boolean hasPreview, String revision, List<String> audioTags) {
        this(query, category, plugins, bank, format, collection, prefer, diverse, limit, offset, hasPreview, revision, audioTags, null);
    }

    public static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
    }

    public static String plugin(String value) {
        return switch (fold(value).replace(" ", "")) {
            case "sylenth", "sylenth1" -> "Sylenth1";
            case "serum2" -> "Serum 2";
            case "avenger", "vpsavenger" -> "VPS Avenger";
            case "xpand", "xpand!", "xpand2", "xpand!2" -> "Xpand!2";
            case "spire" -> "Spire";
            case "hive" -> "Hive";
            case "zenology" -> "ZENOLOGY";
            default -> "";
        };
    }

    private static String canonical(String value) {
        return switch (fold(value)) {
            case "ld", "リード", "leads" -> "lead";
            case "pd", "パッド", "pads" -> "pad";
            case "pl", "プラック", "plucks" -> "pluck";
            case "bs", "basses", "ベース" -> "bass";
            case "synths" -> "synth";
            case "arp", "アルペジオ" -> "arpeggio";
            default -> fold(value);
        };
    }

    private static boolean categoryMatches(String actual, String requested) {
        String target = canonical(requested);
        if (canonical(actual).equals(target)) return true;
        // Hive can assign multiple categories, e.g. "Pads:Airy, Keys:Plucks".
        for (String part : actual.split("[,:+&]")) {
            if (canonical(part).equals(target)) return true;
        }
        return false;
    }

    private record Hit(String plugin, double similarity, int score, Map<String, Object> output) {}

    Map<String, Object> search(Path library, Collection<PresetIndex.Entry> entries, Map<String, PresetPreview> previews) {
        var reference = similarity == null ? null : similarity.resolve(entries, previews);
        var terms = Arrays.stream(fold(query).split("(?U)\\s+")).filter(s -> !s.isBlank()).distinct().toList();
        var hits = new ArrayList<Hit>();
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, Integer> formats = new TreeMap<>();
        for (var entry : entries) {
            var info = entry.info();
            if (!format.equals("all") && !format.equals(entry.format())
                    && !(format.equals("native") && info != null)) continue;
            if (!plugins.isEmpty() && !plugins.contains(entry.plugin())) continue;
            if (!collection.equals("all") && (info == null || !info.library().equals(collection))) continue;
            var preview = previews.get(entry.relative());
            if (hasPreview != null && hasPreview != (preview != null)) continue;
            if (!revision.isBlank() && (preview == null || !revision.equals(preview.revision()))) continue;
            PresetSimilarity.Match match = null;
            if (reference != null) {
                if (!PresetSimilarity.usable(preview) || entry.id().equals(similarity.id())) continue;
                if (similarity.otherPluginsOnly() && entry.plugin().equals(reference.plugin())) continue;
                boolean compatible = reference.compatible(preview);
                if (similarity.sameRecipe() && !compatible) continue;
                match = PresetSimilarity.compare(reference, preview, compatible);
            }
            var audio = preview == null ? null : preview.describe();
            if (!audioTags.isEmpty() && (audio == null || !audio.tags().containsAll(audioTags))) continue;
            var meta = entry.meta();
            if (!category.isBlank() && !categoryMatches(meta.category(), category)) continue;
            String folder, bankPath, name;
            if (info == null) {
                Path path = Path.of(entry.relative());
                folder = path.getParent().toString();
                bankPath = path.getNameCount() > 2 ? path.subpath(1, path.getNameCount() - 1).toString() : "";
                String file = path.getFileName().toString();
                name = file.substring(0, file.lastIndexOf('.'));
            } else {
                folder = info.folder();
                bankPath = info.bank();
                name = info.name();
            }
            if (!fold(bankPath).contains(fold(bank)) && (info == null || !fold(folder).contains(fold(bank)))) continue;
            var fields = new LinkedHashMap<String, String>();
            fields.put("category", fold(meta.category()));
            fields.put("tags", fold(meta.tags()));
            if (audio != null) {
                fields.put("audio_tags", String.join(" ", audio.tags()));
                fields.put("description_ja", fold(audio.text()));
            }
            fields.put("description", fold(meta.comment()));
            fields.put("name", fold(name));
            fields.put("folder", fold(folder));
            if (info != null) {
                fields.put("embedded_name", fold(info.embeddedName()));
                fields.put("bank", fold(info.bank()));
                fields.put("author", fold(info.author()));
                fields.put("plugin", fold(entry.plugin()));
                fields.put("library", fold(info.library()));
            }

            var matches = new LinkedHashMap<String, String>();
            int score = 0;
            for (String term : terms) score += match(term, fields, matches);
            if (matches.size() != terms.size()) continue;
            if (!query.isBlank() && (fold(name).equals(fold(query))
                    || (info != null && fold(info.embeddedName()).equals(fold(query))))) score += 10000;
            var unknown = new ArrayList<String>();
            for (String term : prefer) {
                int weight = match(term, fields, matches);
                if (weight == 0) unknown.add(term);
                else score += weight;
            }
            var item = new LinkedHashMap<String, Object>();
            item.put("id", entry.id());
            item.put("plugin", entry.plugin());
            item.put("name", name);
            item.put("bank", bankPath);
            item.put("folder", folder);
            item.put("format", entry.format());
            if (info == null) {
                item.put("preset_path", library.resolve(entry.relative()).toString());
                item.put("device_id", meta.deviceId());
                item.put("category_source", meta.category().isBlank() ? "" : "metadata");
            } else {
                item.put("category_source", info.categorySource());
                if (!info.embeddedName().isBlank() && !info.embeddedName().equals(name))
                    item.put("embedded_name", info.embeddedName());
                item.put("author", info.author());
                item.put("library", info.library());
                if (entry.format().equals("spire")) {
                    item.put("spire_id", entry.locator());
                    item.put("favorite", info.favorite());
                    if (info.library().equals("user")) item.put("filename", info.filename());
                } else {
                    item.put("native_path", entry.nativePath().toString());
                    if (entry.format().equals("fxb"))
                        item.put("bank_slot", Integer.parseInt(entry.locator().substring(entry.locator().lastIndexOf('#') + 1)));
                }
            }
            item.put("category", meta.category());
            item.put("tags", meta.tags());
            item.put("description", meta.comment());
            item.put("matches", matches);
            item.put("unconfirmed", unknown);
            item.put("has_preview", preview != null);
            if (preview != null) {
                item.put("preview_wav", preview.wav());
                item.put("description_ja", audio.text());
                item.put("audio_tags", audio.tags());
                item.put("render_revision", preview.revision());
            }
            if (match != null) {
                item.put("similarity", match.score());
                item.put("feature_distances", match.distances());
                item.put("same_recipe", match.sameRecipe());
            }
            item.put("load_verified", false);
            if (!meta.warning().isEmpty()) item.put("warning", meta.warning());
            hits.add(new Hit(entry.plugin(), match == null ? 0 : match.score(), score, item));
            formats.merge(entry.format(), 1, Integer::sum);
            counts.merge(entry.plugin(), 1, Integer::sum);
        }
        hits.sort(Comparator.comparingDouble(Hit::similarity).reversed()
            .thenComparing(Comparator.comparingInt(Hit::score).reversed())
            .thenComparing(h -> h.output().get("id").toString()));
        if (diverse) interleave(hits);
        var result = new LinkedHashMap<String, Object>();
        if (reference != null) {
            result.put("reference", Map.of("id", similarity.id(), "plugin", reference.plugin(),
                "render_revision", reference.preview().revision(), "preview_wav", reference.preview().wav()));
        }
        result.put("total", hits.size());
        result.put("by_plugin", counts);
        result.put("by_format", formats);
        result.put("limit", limit);
        result.put("offset", offset);
        result.put("next_offset", (long) offset + limit < hits.size() ? offset + limit : null);
        result.put("presets", hits.stream().skip(offset).limit(limit).map(Hit::output).toList());
        return result;
    }

    private static int match(String term, Map<String, String> fields, Map<String, String> matches) {
        String normalized = fold(term);
        int weight = 5;
        for (var field : fields.entrySet()) {
            if (field.getValue().contains(normalized) ||
                    (field.getKey().equals("category") && categoryMatches(field.getValue(), term))) {
                matches.put(term, field.getKey());
                return Math.max(1, weight);
            }
            weight--;
        }
        return 0;
    }

    // Preserve relevance tiers, then take one hit from each plugin in turn.
    private static void interleave(List<Hit> hits) {
        for (int start = 0; start < hits.size();) {
            int end = start;
            Map<String, Integer> ranks = new HashMap<>();
            Map<Hit, Integer> order = new IdentityHashMap<>();
            while (end < hits.size() && hits.get(end).similarity() == hits.get(start).similarity()
                    && hits.get(end).score() == hits.get(start).score()) {
                Hit hit = hits.get(end++);
                order.put(hit, ranks.merge(hit.plugin(), 1, Integer::sum));
            }
            hits.subList(start, end).sort(Comparator.comparingInt(order::get));
            start = end;
        }
    }
}
