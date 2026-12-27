package io.github.march7.bitwigmcp.features;

import tools.jackson.databind.json.JsonMapper;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Bilingual dictionary. One longest phrase per position, one vote per requested concept. */
public final class SearchTags {
    private SearchTags() {}
    public record Tag(String group, String tag, int score, Map<String,Integer> sources) {}
    private record Key(String group, String tag) {}
    private static final class Node {
        final Map<String,Node> next = new HashMap<>();
        final Set<Key> keys = new LinkedHashSet<>();
        final Set<Key> related = new LinkedHashSet<>();
    }
    private static final Node ROOT = new Node();
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+|&|[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]");
    private static final Map<String,List<Key>> NAMES = new HashMap<>();
    private static final Map<String,List<Key>> HINTS = new HashMap<>();
    public static final String VERSION;

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    private static Node phrase(String value) {
        var m = TOKEN.matcher(fold(value));
        var node = ROOT;
        while (m.find()) node = node.next.computeIfAbsent(m.group(), k -> new Node());
        if (node == ROOT) throw new IllegalArgumentException(value);
        return node;
    }

    static {
        try (var stream = SearchTags.class.getResourceAsStream("/search-tags.json")) {
            byte[] bytes = Objects.requireNonNull(stream).readAllBytes();
            VERSION = "1/" + UUID.nameUUIDFromBytes(bytes);
            var data = JsonMapper.shared().readTree(bytes);
            for (var row : data.get("tags")) {
                var key = new Key(row.get(0).asString(), row.get(1).asString());
                NAMES.computeIfAbsent(key.tag, k -> new ArrayList<>()).add(key);
                phrase(key.tag).keys.add(key);
                for (var word : row.get(2).asString().split("・")) phrase(word).keys.add(key);
                for (var word : row.get(3)) phrase(word.asString()).keys.add(key);
            }
            for (var entry : data.get("hints").properties()) {
                var hints = new ArrayList<Key>();
                for (var word : entry.getValue()) hints.addAll(NAMES.get(word.asString()));
                HINTS.put(entry.getKey(), hints);
            }
            for (var entry : data.get("related").properties()) {
                var node = phrase(entry.getKey());
                for (var word : entry.getValue()) node.related.addAll(NAMES.get(word.asString()));
            }
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    private record Word(String word, int start, int end) {}
    private interface Match { boolean accept(Node node, String label); }

    private static String scan(String input, boolean query, Match match) {
        if (input == null || input.isBlank()) return "";
        String text = fold(input);
        var words = new ArrayList<Word>();
        var m = TOKEN.matcher(text);
        while (m.find()) words.add(new Word(m.group(), m.start(), m.end()));
        var rest = new StringBuilder();
        int from = 0;
        for (int i = 0; i < words.size(); i++) {
            Node node = ROOT, best = null;
            int end = i;
            for (int j = i; j < words.size(); j++) {
                node = node.next.get(words.get(j).word);
                if (node == null) break;
                if (!node.keys.isEmpty() || (query && !node.related.isEmpty())) {
                    best = node;
                    end = j;
                }
            }
            if (best == null) continue;
            int start = words.get(i).start, stop = words.get(end).end;
            if (match.accept(best, text.substring(start, stop))) {
                rest.append(text, from, start).append(' ');
                from = stop;
            }
            i = end;
        }
        return rest.append(text, from, text.length()).toString();
    }

    public record Query(String rest, List<String> labels, List<Map<String,Integer>> concepts) {
        public boolean active() { return !concepts.isEmpty(); }

        public int score(List<Tag> tags) {
            if (!active()) return 0;
            int sum = 0;
            for (var concept : concepts) {
                int best = 0;
                for (var t : tags) {
                    int weight = concept.getOrDefault(t.group + "/" + t.tag, 0);
                    best = Math.max(best, weight * t.score);
                }
                sum += best;
            }
            return Math.round(sum / (100f * concepts.size()));
        }
    }

    public static String withoutOtherGenres(String input) {
        // These four genres already have acoustic preference rules in preset-language.json.
        return scan(input, false, (node, label) -> node.keys.stream().anyMatch(k ->
            k.group.equals("genre") && !Set.of("Kawaii Future Bass", "Future Bass", "Trance", "Uplifting Trance",
                "Acoustic").contains(k.tag)));
    }

    public static Query query(String input) {
        var concepts = new ArrayList<Map<String,Integer>>();
        var labels = new ArrayList<String>();
        String rest = scan(input, true, (node, label) -> {
            var weights = new LinkedHashMap<String,Integer>();
            for (var key : node.keys)
                for (var hint : HINTS.getOrDefault(key.tag, List.of()))
                    weights.put(hint.group + "/" + hint.tag, 30);
            for (var k : node.related) weights.put(k.group + "/" + k.tag, node.keys.isEmpty() ? 80 : 55);
            for (var k : node.keys) weights.put(k.group + "/" + k.tag, 100);
            if (!concepts.contains(weights)) {
                labels.add(label);
                concepts.add(weights);
            }
            return true;
        });
        return new Query(rest, labels, concepts);
    }

    public static final class Builder {
        private final Map<Key,Map<String,Integer>> tags = new LinkedHashMap<>();

        private void add(Key key, String source, int score) {
            tags.computeIfAbsent(key, k -> new LinkedHashMap<>()).merge(source, score, Math::max);
        }

        public Builder text(String source, String value, int score) {
            scan(value, false, (node, label) -> {
                for (var key : node.keys) add(key, source, score);
                return true;
            });
            return this;
        }

        private void rule(String group, String tag, boolean matches) {
            if (matches) add(new Key(group, tag), "rule", 60);
        }

        public Builder audio(Collection<String> features, boolean melodic) {
            var f = new HashSet<>(features);
            for (var feature : f) {
                var node = ROOT;
                for (var word : feature.split("_")) {
                    node = node.next.get(word);
                    if (node == null) break;
                }
                if (node != null) for (var key : node.keys)
                    if (Set.of("timbre","space","motion","texture").contains(key.group))
                        add(key, "acoustic", 95);
            }
            boolean bright = f.contains("bright"), wide = f.contains("wide");
            boolean soft = f.contains("smooth") || f.contains("slow_attack");
            boolean lasting = f.contains("long_release") || f.contains("sustained");
            boolean punch = f.contains("punchy"), bass = f.contains("bass_heavy") || f.contains("low");
            boolean shortSound = f.contains("short_release") || f.contains("short") || f.contains("percussive");
            rule("timbre", "Heavy", bass && punch);
            rule("timbre", "Massive", bass && lasting && wide);
            rule("energy", "Energetic", punch && f.contains("fast_attack"));
            rule("emotion", "Aggressive", punch && f.contains("noisy") && bright);
            rule("texture", "Gritty", f.contains("noisy") && f.contains("inharmonic"));
            rule("energy", "Bouncy", punch && shortSound);
            if (melodic) {
                rule("mood", "Cute", bright && shortSound && f.contains("tonal") && !bass && !f.contains("noisy"));
                rule("timbre", "Sparkling", bright && (f.contains("tonal") && f.contains("clean") || f.contains("airy")));
                rule("texture", "Glassy", bright && f.contains("tonal") && f.contains("fast_attack"));
                rule("timbre", "Transparent", f.contains("defined") && f.contains("clean") && !f.contains("dark"));
                rule("mood", "Dreamy", wide && lasting && soft);
                rule("mood", "Ethereal", wide && f.contains("slow_attack") && (bright || f.contains("airy")));
                rule("texture", "Fluffy", wide && soft && !punch);
                rule("mood", "Mellow", soft && f.contains("warm"));
                rule("mood", "Cozy", f.contains("warm") && soft && f.contains("clean"));
                rule("mood", "Floating", wide && lasting && (f.contains("evolving") || f.contains("slow_attack")));
            }
            return this;
        }

        public List<Tag> build() {
            return tags.entrySet().stream().map(e -> new Tag(e.getKey().group, e.getKey().tag,
                Collections.max(e.getValue().values()), e.getValue()))
                .sorted(Comparator.comparingInt(Tag::score).reversed().thenComparing(Tag::group).thenComparing(Tag::tag))
                .toList();
        }
    }
}
