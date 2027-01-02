package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;
import io.github.march7.bitwigmcp.features.SearchTagStore;
import io.github.march7.bitwigmcp.features.SearchTags;

public record PresetSearch(String query, String category, List<String> plugins, String bank, String format, String collection,
                           List<String> prefer, boolean diverse, int limit, int offset, Boolean hasPreview, String revision, List<String> audioTags,
                           PresetSimilarity similarity, String searchMode, String view, String presetId, String voiceMode, int minVoices, Boolean glide, PresetMidi midi) {
    public PresetSearch(String query, String category, List<String> plugins, String bank, String format, String collection,
                        List<String> prefer, boolean diverse, int limit, int offset, Boolean hasPreview, String revision,
                        List<String> audioTags, PresetSimilarity similarity, String searchMode, String view, String presetId) {
        this(query,category,plugins,bank,format,collection,prefer,diverse,limit,offset,hasPreview,revision,audioTags,
             similarity,searchMode,view,presetId,"",0,null,PresetMidi.NONE);
    }
    private boolean matchesVoice(PresetVoicing voice) {
        return voice != null && (voiceMode.isEmpty() || voiceMode.equals(voice.mode()))
            && (minVoices == 0 || ("poly".equals(voice.mode()) && voice.voices() != null && voice.voices() >= minVoices))
            && (glide == null || glide.equals(voice.glide()));
    }

    public static boolean natural(String query, String mode) {
        return !new PresetLanguage(query,mode).labels.isEmpty();
    }

    public PresetSearch(String query, String category, List<String> plugins, String bank, String format, String collection,
                           List<String> prefer, boolean diverse, int limit, int offset, Boolean hasPreview, String revision,
                           List<String> audioTags, PresetSimilarity similarity) {
        this(query,category,plugins,bank,format,collection,prefer,diverse,limit,offset,hasPreview,revision,audioTags,similarity,"auto","full","");
    }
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
            case "serum", "serum1" -> "Serum";
            case "serum2" -> "Serum 2";
            case "avenger", "vpsavenger", "アベンジャー" -> "VPS Avenger";
            case "xpand", "xpand!", "xpand2", "xpand!2" -> "Xpand!2";
            case "polymer", "ポリマー" -> "Polymer";
            case "spire" -> "Spire";
            case "m1", "korgm1", "コルグm1" -> "KORG M1";
            case "hive" -> "Hive";
            case "zenology", "ゼノロジー" -> "ZENOLOGY";
            default -> "";
        };
    }

    private static String canonical(String value) {
        return switch (fold(value)) {
            case "ld", "リード", "leads" -> "lead";
            case "pd", "パッド", "pads" -> "pad";
            case "pl", "プラック", "plucks" -> "pluck";
            case "bs", "basses", "ベース" -> "bass";
            case "ピアノ", "ぴあの" -> "piano";
            case "エレピ", "エレクトリックピアノ", "ep" -> "electric piano";
            case "ストリングス" -> "strings";
            case "ドラム" -> "drums";
            case "オルガン" -> "organ";
            case "ボーカル" -> "vocal";
            case "ブラス" -> "brass";
            case "ギター" -> "guitar";
            case "ベル" -> "bell";
            case "シンセベース" -> "synth bass";
            case "シンセ", "synths" -> "synth";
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

    private record Hit(PresetIndex.Entry entry, boolean preferred, double similarity, int score, Map<String, Object> output) {}

    Map<String, Object> search(Path library, Collection<PresetIndex.Entry> entries, Map<String, PresetPreview> previews) {
        return search(library, entries, entry -> previews.get(entry.relative()), Map.of());
    }

    Map<String, Object> search(Path library, Collection<PresetIndex.Entry> entries, java.util.function.Function<PresetIndex.Entry, PresetPreview> previews,
                               Map<String,PresetVoicing> voicings) {
        return search(library, entries, previews, voicings, Map.of());
    }

    Map<String, Object> search(Path library, Collection<PresetIndex.Entry> entries,
                               java.util.function.Function<PresetIndex.Entry, PresetPreview> previews,
                               Map<String,PresetVoicing> voicings, Map<String,SearchTagStore.Cached> cached) {
        boolean filterVoice = !voiceMode.isEmpty() || minVoices > 0 || glide != null;
        var reference = similarity == null ? null : similarity.resolve(entries, previews);
        var intent = new PresetLanguage(query,searchMode);
        var terms = intent.terms;
        var genres = PresetRecommender.requestedGenres(intent.tags);
        var hits = new ArrayList<Hit>();
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, Integer> formats = new TreeMap<>();
        for (var entry : entries) {
            if (!presetId.isEmpty() && !entry.id().equals(presetId)) continue;
            if (!intent.plugins.isEmpty() && !intent.plugins.contains(entry.plugin())) continue;
            var info = entry.info();
            if (!format.equals("all") && !format.equals(entry.format())
                    && !(format.equals("native") && info != null)) continue;
            if (!plugins.isEmpty() && !plugins.contains(entry.plugin())) continue;
            if (!collection.equals("all") && (info == null || !info.library().equals(collection))) continue;
            var meta = entry.meta();
            boolean zenology = entry.format().equals("zenology");
            String family = switch (entry.format()) {
                case "zenology" -> ZenologyCatalog.family(meta.category());
                case "avenger" -> AvengerCatalog.family(meta.category());
                default -> null;
            };
            if (!category.isBlank() && !categoryMatches(meta.category(), category)
                    && !(family != null && categoryMatches(family, category))) continue;
            if (!intent.accepts(meta.category()) && !(family != null && intent.accepts(family))) continue;
            var preview = PresetTags.measured(previews.apply(entry));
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
            int relevance=intent.score(preview==null?null:preview.measurements());
            List<SearchTags.Tag> tags = intent.tags.active() ? PresetTags.get(entry, preview,
                audio == null ? List.of() : audio.tags(), cached.get(entry.relative())) : List.of();
            int tagScore = intent.tags.score(tags);
            var genreFits = PresetRecommender.genreFits(genres, preview);
            if (relevance < 0 && tagScore == 0 && genreFits.isEmpty()) continue;
            if (intent.tags.active() && tagScore == 0 && !intent.measured && genreFits.isEmpty()
                    && terms.isEmpty()) continue;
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
                if (zenology && (!terms.isEmpty() || !prefer.isEmpty()))
                    fields.put("bank_slot", String.format(Locale.ROOT, "%04d", bankSlot(entry)));
                fields.put("author", fold(info.author()));
                fields.put("plugin", fold(entry.plugin()));
                fields.put("library", fold(info.library()));
            }

            if (entry.plugin().equals("Polymer")) fields.put("plugin","polymer ポリマー");
            else if (!intent.labels.isEmpty()) fields.put("plugin",fold(entry.plugin()));
            var matches = new LinkedHashMap<String, String>();
            int score = relevance;
            for (String term : terms) score += match(term, fields, matches);
            if (matches.size() != terms.size()) continue;
            if (!intent.labels.isEmpty()) score=relevance;
            if ((intent.labels.isEmpty() || intent.tags.active()) && !query.isBlank() && (fold(name).equals(fold(query))
                    || (info != null && fold(info.embeddedName()).equals(fold(query))))) score += 10000;
            if (intent.tags.active()) {
                score = Math.max(0, score) + tagScore * 100;
                if (!genreFits.isEmpty()) score += 60 * Collections.max(genreFits.values());
            }
            var unknown = new ArrayList<String>();
            for (String term : prefer) {
                int weight = match(term, fields, matches);
                if (weight == 0) unknown.add(term);
                else score += weight;
            }
            var item = new LinkedHashMap<String, Object>();
            String id = entry.id();
            var voice = voicings.get(id);
            if (filterVoice && !matchesVoice(voice)) continue;
            boolean preferred = midi.preferred(voice);
            if ((filterVoice || preferred) && !voice.current(library,entry)) {
                if (filterVoice) continue;
                preferred = false;
            }
            item.put("id", id);
            item.put("plugin", entry.plugin());
            item.put("name", name);
            if (view.equals("full") || (entry.source() != null && entry.source().catalog())) item.put("bank", bankPath);
            if (zenology) item.put("bank_slot", bankSlot(entry));
            if (view.equals("full")) {
                item.put("folder", folder);
                item.put("format", entry.format());
                if (info == null) {
                    item.put("preset_path", entry.file(library).toString());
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
                    } else if (!entry.source().catalog()) {
                        item.put("native_path", entry.nativePath().toString());
                        if (entry.format().equals("fxb"))
                            item.put("bank_slot", bankSlot(entry));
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
                item.put("load_verified", false);
            } else {
                item.put("format",entry.format());
                item.put("category",meta.category());
                item.put("has_preview",preview!=null);
                if (!matches.isEmpty()) item.put("matches",matches);
                if (!unknown.isEmpty()) item.put("unconfirmed",unknown);
            }
            if (preview!=null && preview.measurements().acoustics()!=null) {
                var tone=PresetTone.from(preview.measurements());
                item.put("tone_tags",tone.tags());
                if (view.equals("full")) {
                    item.put("tone",tone.scores());
                    item.put("acoustics",preview.measurements().acoustics());
                }
            }
            if (intent.tags.active()) {
                item.put("tag_score", tagScore);
                if (!genreFits.isEmpty()) item.put("genre_fit", genreFits);
                item.put("search_tags", tags);
            }
            if (intent.measured && relevance >= 0) {
                item.put("semantic_score",relevance/10000.0);
                item.put("evidence",intent.evidence(preview.measurements()));
            }
            if (match != null) {
                item.put("similarity", match.score());
                if (view.equals("full")) item.put("feature_distances", match.distances());
                item.put("same_recipe", match.sameRecipe());
            }
            if (!meta.warning().isEmpty()) item.put("warning", meta.warning());
            hits.add(new Hit(entry, preferred, match == null ? 0 : match.score(), score, item));
            formats.merge(entry.format(), 1, Integer::sum);
            counts.merge(entry.plugin(), 1, Integer::sum);
        }
        hits.sort(Comparator.comparing(Hit::preferred).reversed()
            .thenComparing(Comparator.comparingDouble(Hit::similarity).reversed())
            .thenComparing(Comparator.comparingInt(Hit::score).reversed())
            .thenComparing(h -> h.output().get("id").toString()));
        if (diverse) interleave(hits);
        var result = new LinkedHashMap<String, Object>();
        if (reference != null) {
            result.put("reference", Map.of("id", similarity.id(), "plugin", reference.plugin(),
                "render_revision", reference.preview().revision(), "preview_wav", reference.preview().wav()));
        }
        if (!intent.labels.isEmpty()) result.put("interpretation",Map.of("conditions",intent.labels,
            "keywords",terms,"plugins",intent.plugins,"requires_measurements",intent.measured && !intent.tags.active()));
        midi.describe(result);
        result.put("total", hits.size());
        result.put("by_plugin", counts);
        result.put("by_format", formats);
        result.put("limit", limit);
        result.put("offset", offset);
        result.put("next_offset", (long) offset + limit < hits.size() ? offset + limit : null);
        var loads = new M1Loads(library);
        var page = hits.stream().skip(offset).limit(limit).map(hit -> {
            var entry = hit.entry();
            var item = hit.output();
            if (!intent.tags.active()) {
                var preview = PresetTags.measured(previews.apply(entry));
                item.put("search_tags", PresetTags.get(entry, preview,
                    preview == null ? List.of() : preview.describe().tags(), cached.get(entry.relative())));
            }
            if (midi.chords()) item.put("midi_preferred",hit.preferred());
            var voice = voicings.get(entry.id());
            if (voice != null && (filterVoice || voice.current(library,entry))) voice.describe(item);
            if (entry.format().equals("m1")) {
                Path preset = null;
                try {
                    preset = loads.resolve(entry, previews.apply(entry));
                } catch (java.io.IOException | SecurityException ignored) {
                    // Missing or changed exports must not hide the native search result.
                }
                item.put("loadable", preset != null);
                if (preset != null && view.equals("full")) item.put("preset_path", preset.toString());
            }
            return item;
        }).toList();
        if (view.equals("agent")) {
            result.put("view","agent");
            for (int i=0;i<page.size();i++) page.get(i).put("rank",offset+i+1);
        }
        result.put("presets", page);
        return result;
    }

    private static int bankSlot(PresetIndex.Entry entry) {
        return Integer.parseInt(entry.locator().substring(entry.locator().lastIndexOf('#') + 1));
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
            while (end < hits.size() && hits.get(end).preferred() == hits.get(start).preferred()
                    && hits.get(end).similarity() == hits.get(start).similarity()
                    && hits.get(end).score() == hits.get(start).score()) {
                Hit hit = hits.get(end++);
                order.put(hit, ranks.merge(hit.entry().plugin(), 1, Integer::sum));
            }
            hits.subList(start, end).sort(Comparator.comparingInt(order::get));
            start = end;
        }
    }
}
