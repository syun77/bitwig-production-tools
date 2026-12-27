package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import io.github.march7.bitwigmcp.features.SearchTags;
import java.util.regex.Pattern;

/** Offline vocabulary shared with tools/audition/language.js. Positive axes mean
 * brighter, more bass, wider, slower attack and longer release respectively. */
final class PresetLanguage {
    private static final List<String> EXTRA=List.of("movement","noise","tonality","punch","sustain","definition","coherence","warmth");
    private record Rule(Pattern phrase, String label, Pattern category, int[] weights) {}
    private static final List<Rule> RULES = new ArrayList<>();
    private static final Pattern FILLER;
    private static final Map<String,Pattern> PLUGINS = new LinkedHashMap<>();

    private static Pattern phrase(String regex) {
        return Pattern.compile("(^|[^a-z0-9])(?:" + regex + ")(?![a-z0-9])");
    }
    static {
        try (var stream = PresetLanguage.class.getResourceAsStream("/preset-language.json")) {
            var json = JsonMapper.shared().readTree(Objects.requireNonNull(stream));
            FILLER = Pattern.compile(json.get("filler").asString());
            for (var field : json.get("plugins").properties())
                PLUGINS.put(field.getKey(),phrase(field.getValue().asString()));
            for (var row : json.get("rules")) {
                var phrase = phrase(row.get(0).asString());
                var category = row.get(2).asString();
                var weights = new int[5+EXTRA.size()];
                for (int i=0; i<row.get(3).size(); i++) weights[i]=row.get(3).get(i).asInt();
                RULES.add(new Rule(phrase,row.get(1).asString(),category.isEmpty()?null:Pattern.compile(category),weights));
            }
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    final List<String> plugins = new ArrayList<>();
    final List<String> labels = new ArrayList<>();
    final List<Pattern> categories = new ArrayList<>();
    final int[] weights = new int[5+EXTRA.size()];
    final List<String> terms;
    final boolean measured;
    final SearchTags.Query tags;

    PresetLanguage(String query, String mode) {
        String rest = PresetSearch.fold(query).replaceAll("([ぁ-ヿ一-龯])(?=[a-z0-9])|([a-z0-9])(?=[ぁ-ヿ一-龯])","$1$2 ");
        boolean japanese = Pattern.compile("[ぁ-ヿ一-龯]").matcher(rest).find();
        var requested = SearchTags.query(mode.equals("keyword") ? "" : query);
        if (!mode.equals("keyword")) {
            // Avoid treating e.g. Psytrance in Japanese as a generic Trance preference.
            rest = SearchTags.withoutOtherGenres(rest);
            boolean parsedTags = false;
            for (var rule : RULES) {
                // Consume genre phrases before category words such as Bass and Drums.
                if (!parsedTags && rule.category() != null && requested.active()) {
                    parsedTags = true;
                    rest = SearchTags.query(rest).rest();
                }
                var matcher = rule.phrase().matcher(rest);
                if (!matcher.find()) continue;
                labels.add(rule.label());
                if (rule.category()!=null) categories.add(rule.category());
                for (int i=0;i<weights.length;i++) weights[i]+=rule.weights()[i];
                rest = matcher.replaceAll("$1 ");
            }
        }
        if (requested.active()) labels.addAll(requested.labels());
        if (!labels.isEmpty()) {
            for (var plugin:PLUGINS.entrySet()) {
                var matcher=plugin.getValue().matcher(rest);
                if (!matcher.find()) continue;
                plugins.add(plugin.getKey());
                rest=matcher.replaceAll("$1 ");
            }
        }
        // Keep ordinary multi-word English names searchable in auto mode.
        String remaining=FILLER.matcher(rest.replace("感じる", "感じ")).replaceAll(" ").strip();
        boolean tagRequest = requested.active() && (remaining.isEmpty() || (japanese && !categories.isEmpty()));
        boolean literal = (!japanese && (!rest.isBlank() || labels.size()<2 || labels.size()==categories.size()))
                || (categories.isEmpty() && !remaining.isEmpty());
        if (mode.equals("auto") && !tagRequest && literal) {
            plugins.clear();
            labels.clear();
            categories.clear();
            Arrays.fill(weights,0);
        }
        tags = labels.isEmpty() ? SearchTags.query("") : requested;
        measured=Arrays.stream(weights).anyMatch(w->w!=0);
        rest=labels.isEmpty()?PresetSearch.fold(query):remaining;
        terms=Arrays.stream(rest.split("(?U)\\s+")).filter(s->!s.isBlank()).distinct().toList();
    }

    boolean accepts(String category) {
        if (categories.isEmpty()) return true;
        for (String part:PresetSearch.fold(category).split("[,:+&]"))
            for (Pattern pattern:categories) if (pattern.matcher(part.strip()).matches()) return true;
        return false;
    }

    private static double clamp(double x) { return Math.max(0,Math.min(1,x)); }

    Map<String,Object> evidence(PresetWavMeasurements m) {
        var values=new LinkedHashMap<String,Object>();
        var b=m.bandEnergyRatios();
        var tone=PresetTone.from(m).scores();
        if (weights[0]!=0) {
            if (m.acoustics()==null) values.put("brightness_proxy_pct",Math.round(100*brightness(b)));
            else {
                values.put("brightness",tone.get("brightness"));
                values.put("centroid_hz",Math.round(m.acoustics().centroidHz()));
            }
        }
        for (int i=0;i<EXTRA.size();i++) if (weights[i+5]!=0) values.put(EXTRA.get(i),tone.get(EXTRA.get(i)));
        if (weights[1]!=0) values.put("low_band_pct",Math.round(100*b.get(0)));
        if (weights[2]!=0) values.put("side_mid_db",Math.round(m.sideMidDb()*10)/10.);
        if (weights[3]!=0) values.put("attack_ms",Math.round(1000*m.attackSeconds()));
        if (weights[4]!=0) values.put(m.releaseReachesEnd()?"release_min_ms":"release_ms",Math.round(1000*m.releaseSeconds()));
        return values;
    }

    private static double brightness(List<Double> b) {
        return clamp(.2*b.get(1)+.7*b.get(2)+b.get(3));
    }

    int score(PresetWavMeasurements m) {
        if (!measured) return 0;
        if (m==null || m.bandEnergyRatios().size()!=4) return -1;
        var b=m.bandEnergyRatios();
        var tone=PresetTone.from(m).scores();
        double[] axes={tone.isEmpty()?brightness(b):tone.get("brightness")/100.,clamp(b.get(0)),
                clamp((m.sideMidDb()+30)/33),m.attackSeconds()/(m.attackSeconds()+.05),
                m.releaseReachesEnd()?1:m.releaseSeconds()/(m.releaseSeconds()+.45)};
        double sum=0,total=0;
        for (int i=0;i<weights.length;i++) {
            if (weights[i]==0) continue;
            if (i>=5 && !tone.containsKey(EXTRA.get(i-5))) return -1;
            double value=i<5?axes[i]:tone.get(EXTRA.get(i-5))/100.;
            sum+=Math.abs(weights[i])*(weights[i]<0?1-value:value);
            total+=Math.abs(weights[i]);
        }
        return (int)Math.round(10000*sum/total);
    }
}
