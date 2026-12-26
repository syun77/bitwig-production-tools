package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import java.sql.SQLException;
import java.util.*;

/** Descriptive comparisons of explicit observations only. No predictions or changes to ranking. */
public final class PresetPreferenceProfile {
    public static final String OP="preset_preference_profile";
    static final int MIN_SUPPORT=3;
    private record Key(String genre,String role) {}
    private record Sample(PresetRatings.Observation row,PresetPreview preview) {}

    public static Map<String,Object> analyze(PresetIndex index,String genre,String role,String groupBy,
                                             int topK,int limit,int offset) throws SQLException {
        if (!genre.isEmpty()) genre=PresetRecommender.genre(genre);
        if (!role.isEmpty()) role=PresetRecommender.role(role);
        var rows=new PresetRatings(index).observations(genre,role);
        var groups=new HashMap<Key,List<Sample>>();
        int skipped=0;
        if (!rows.isEmpty()) {
            var snapshot=index.snapshot();
            var byId=new HashMap<String,PresetIndex.Entry>();
            for (String key:snapshot.previews().keySet()) {
                var entry=snapshot.entries().get(key);
                byId.put(entry.id(),entry);
            }
            for (var row:rows) {
                var entry=byId.get(row.id());
                if (entry==null || !entry.version().equals(row.version())) { skipped++; continue; }
                var preview=snapshot.previews().get(entry.relative());
                if (preview.measurements().acoustics()==null || preview.measurements().bandEnergyRatios().size()!=4) {
                    skipped++;
                    continue;
                }
                var key=new Key(groupBy.contains("genre")?row.genre():genre,groupBy.contains("role")?row.role():role);
                groups.computeIfAbsent(key,k->new ArrayList<>()).add(new Sample(row,preview));
            }
        }
        var keys=new ArrayList<>(groups.keySet());
        keys.sort(Comparator.<Key>comparingInt(k->groups.get(k).size()).reversed()
            .thenComparing(Key::genre).thenComparing(Key::role));
        var result=new LinkedHashMap<String,Object>();
        result.put("status",rows.isEmpty()?"no_ratings":groups.isEmpty()?"no_current_measurements":"ok");
        result.put("group_by",groupBy);
        if (!genre.isEmpty()) result.put("genre",genre);
        if (!role.isEmpty()) result.put("role",role);
        result.put("observations",rows.size()-skipped);
        result.put("skipped",skipped);
        result.put("total_groups",keys.size());
        if ((long)offset+limit<keys.size()) result.put("next_offset",offset+limit);
        result.put("profiles",keys.stream().skip(offset).limit(limit)
            .map(k->profile(k,groups.get(k),topK,groupBy)).toList());
        return result;
    }

    private static Map<String,Object> profile(Key key,List<Sample> samples,int topK,String groupBy) {
        var out=new LinkedHashMap<String,Object>();
        if (!key.genre().isEmpty()) out.put("genre",key.genre());
        if (!key.role().isEmpty()) out.put("role",key.role());
        if (key.genre().isEmpty() && key.role().isEmpty() && !groupBy.equals("overall")) out.put("scope","global");
        var positive=new Cohort();
        var negative=new Cohort();
        var unique=new HashSet<String>();
        int adopted=0,rejected=0;
        for (var sample:samples) {
            var row=sample.row();
            unique.add(row.id());
            if (row.feedback().decision().equals("adopted")) adopted++;
            if (row.feedback().decision().equals("rejected")) rejected++;
            int points=row.feedback().points();
            if (points>0) positive.add(sample);
            if (points<0) negative.add(sample);
        }
        int support=Math.min(positive.ids.size(),negative.ids.size());
        out.put("comparison",positive.count+negative.count==0?"neutral_only":
            support==0?"one_sided":support<MIN_SUPPORT?"limited":"available");
        out.put("observations",samples.size());
        out.put("unique_presets",unique.size());
        out.put("adopted",adopted);
        out.put("rejected",rejected);
        out.put("neutral",samples.size()-positive.count-negative.count);
        out.put("positive",positive.summary());
        out.put("negative",negative.summary());

        var tags=new TreeSet<>(positive.tags.keySet());
        tags.addAll(negative.tags.keySet());
        var tagRows=new ArrayList<Map<String,Object>>();
        for (String tag:tags) {
            int p=positive.tags.getOrDefault(tag,0), n=negative.tags.getOrDefault(tag,0);
            var item=new LinkedHashMap<String,Object>();
            item.put("tag",tag);
            item.put("positive_count",p);
            item.put("negative_count",n);
            if (support>0) item.put("delta_pp",round(100.*p/positive.count-100.*n/negative.count));
            tagRows.add(item);
        }
        tagRows.sort(Comparator.<Map<String,Object>>comparingDouble(m->support>0?
            Math.abs((double)m.get("delta_pp")):(int)m.get("positive_count")+(int)m.get("negative_count")).reversed());
        out.put("tags",tagRows.stream().limit(topK).toList());
        if (support>0) {
            var deltas=new TreeMap<String,Double>();
            for (var e:positive.tone.entrySet()) {
                var other=negative.tone.get(e.getKey());
                if (other!=null) deltas.put(e.getKey(),round(e.getValue().getAverage()-other.getAverage()));
            }
            out.put("tone_deltas",deltas.entrySet().stream()
                .sorted(Comparator.comparingDouble((Map.Entry<String,Double> e)->Math.abs(e.getValue())).reversed())
                .limit(topK).map(e->Map.of("axis",e.getKey(),"delta",e.getValue())).toList());
        }
        return out;
    }

    static final class Cohort {
        int count;
        final Set<String> ids=new HashSet<>();
        final Map<String,Integer> tags=new HashMap<>();
        final Map<String,DoubleSummaryStatistics> tone=new TreeMap<>(), features=new TreeMap<>();
        final List<Map<String,Object>> examples=new ArrayList<>();

        void add(Sample sample) {
            var row=sample.row();
            if (ids.add(row.id()) && examples.size()<2)
                examples.add(Map.of("preset_id",row.id(),"event_id",row.feedback().event(),"points",row.feedback().points()));
            measure(sample.preview());
        }

        void measure(PresetPreview preview) {
            count++;
            var m=preview.measurements();
            var a=m.acoustics();
            for (String tag:preview.describe().tags()) tags.merge(tag,1,Integer::sum);
            PresetTone.from(m).scores().forEach((k,v)->tone.computeIfAbsent(k,x->new DoubleSummaryStatistics()).accept(v));
            feature("centroid_hz",a.centroidHz());
            feature("rolloff85_hz",a.rolloff85Hz());
            feature("attack_ms",1000*m.attackSeconds());
            if (!m.releaseReachesEnd()) feature("release_ms",1000*m.releaseSeconds());
            feature("side_mid_db",m.sideMidDb());
            feature("low_energy_pct",100*m.bandEnergyRatios().getFirst());
            feature("crest_db",a.crestDb());
            feature("harmonic_ratio",a.harmonicRatio());
            feature("flux",a.flux());
        }

        void feature(String key,double value) {
            if (Double.isFinite(value)) features.computeIfAbsent(key,x->new DoubleSummaryStatistics()).accept(value);
        }

        Map<String,Object> summary() {
            var out=new LinkedHashMap<String,Object>();
            out.put("count",count);
            out.put("unique_presets",ids.size());
            if (count==0) return out;
            var partial=new TreeMap<String,Long>();
            out.put("feature_means",means(features,partial));
            out.put("tone_means",means(tone,partial));
            if (!partial.isEmpty()) out.put("partial_counts",partial);
            out.put("examples",examples);
            return out;
        }

        Map<String,Double> means(Map<String,DoubleSummaryStatistics> stats,Map<String,Long> partial) {
            var result=new TreeMap<String,Double>();
            stats.forEach((k,v)->{
                result.put(k,round(v.getAverage()));
                if (v.getCount()!=count) partial.put(k,v.getCount());
            });
            return result;
        }
    }

    private static double round(double value) { return Math.round(1000*value)/1000.; }
}
