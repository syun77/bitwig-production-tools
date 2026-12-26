package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.features.presets.PresetPreferenceProfile.Cohort;
import java.util.*;

/** Use the most specific scope with sufficient distinct positive and negative examples. */
final class PresetProfileRanking {
    // Difference in physical units that gives a full-scale contrast on each axis.
    private static final Map<String,Double> SCALES=Map.of(
        "centroid_hz",1500., "rolloff85_hz",3500., "attack_ms",180., "release_ms",1500.,
        "side_mid_db",24., "low_energy_pct",50., "crest_db",12., "harmonic_ratio",.8, "flux",.24);
    private static final int MIN=PresetPreferenceProfile.MIN_SUPPORT;
    private enum Scope {
        EXACT(1), ROLE(.75), GENRE(.5), OVERALL(.25);
        final double weight;
        Scope(double weight) { this.weight=weight; }
        String label() { return name().toLowerCase(Locale.ROOT); }
    }
    private final List<Map<String,Object>> attempts=new ArrayList<>();
    private final boolean fallback;
    private final Scope selected;
    private final Cohort positive,negative;
    private final double strength,cap;
    private final List<Axis> axes=new ArrayList<>();
    private final Map<String,Double> tags=new TreeMap<>();
    private final double tagWeight;

    private record Axis(String key,boolean tone,double high,double low,double scale) {}
    record Adjustment(double points,Map<String,Object> details) {}

    PresetProfileRanking(PresetIndex.Snapshot snapshot,List<PresetRatings.Observation> rows,
                         String genre,String role,double strength,boolean fallback) {
        this.strength=strength;
        this.fallback=fallback;
        var previews=new HashMap<String,PresetPreview>();
        if (strength>0 && !rows.isEmpty()) {
            for (var e:snapshot.previews().entrySet()) {
                var entry=snapshot.entries().get(e.getKey());
                var m=e.getValue().measurements();
                if (entry!=null && m.acoustics()!=null && m.bandEnergyRatios().size()==4)
                    previews.put(entry.id(),e.getValue());
            }
        }
        Scope chosen=null;
        var high=new Cohort();
        var low=new Cohort();
        if (strength>0) for (Scope scope:Scope.values()) {
            // Observations are newest first. Exact feedback takes precedence even when neutral.
            var votes=new TreeMap<String,Integer>();
            for (var row:rows) {
                if (!previews.containsKey(row.id())) continue;
                boolean sameGenre=genre.equals(row.genre()),sameRole=role.equals(row.role());
                if (sameGenre && sameRole) votes.put(row.id(),row.feedback().points());
                else if (scope==Scope.OVERALL || (scope==Scope.ROLE && sameRole) || (scope==Scope.GENRE && sameGenre))
                    votes.putIfAbsent(row.id(),row.feedback().points());
            }
            int pos=0,neg=0;
            for (int points:votes.values()) {
                if (points>0) pos++;
                if (points<0) neg++;
            }
            boolean enough=Math.min(pos,neg)>=MIN;
            attempts.add(Map.of("scope",scope.label(),"positive",pos,"negative",neg,
                "status",enough?"sufficient":"insufficient_data"));
            if (enough) {
                chosen=scope;
                for (var vote:votes.entrySet()) {
                    if (vote.getValue()>0) high.measure(previews.get(vote.getKey()));
                    if (vote.getValue()<0) low.measure(previews.get(vote.getKey()));
                }
                break;
            }
            if (!fallback) break;
        }
        selected=chosen;
        positive=high;
        negative=low;
        int support=Math.min(positive.count,negative.count);
        if (support>=MIN) {
            addAxes(positive.features,negative.features,false);
            addAxes(positive.tone,negative.tone,true);
            var keys=new TreeSet<>(positive.tags.keySet());
            keys.addAll(negative.tags.keySet());
            for (String key:keys) {
                double gap=positive.tags.getOrDefault(key,0)/(double)positive.count
                    -negative.tags.getOrDefault(key,0)/(double)negative.count;
                if (gap!=0) tags.put(key,gap);
            }
        }
        tagWeight=Math.max(1,tags.values().stream().mapToDouble(Math::abs).sum()/2);
        cap=selected==null || (axes.isEmpty() && tags.isEmpty())?0:3*strength*selected.weight*Math.min(1,support/6.);
    }

    private void addAxes(Map<String,DoubleSummaryStatistics> high,Map<String,DoubleSummaryStatistics> low,boolean tone) {
        high.forEach((key,h)->{
            var l=low.get(key);
            if (l==null || h.getCount()<MIN || l.getCount()<MIN || h.getAverage()==l.getAverage()) return;
            axes.add(new Axis(key,tone,h.getAverage(),l.getAverage(),tone?50:SCALES.get(key)));
        });
    }

    Map<String,Object> status() {
        String state=strength==0?"disabled":Math.min(positive.count,negative.count)<MIN?"insufficient_data":
            cap==0?"no_contrast":"active";
        var counts=attempts.isEmpty()?Map.<String,Object>of():attempts.getLast();
        var result=new LinkedHashMap<String,Object>();
        result.put("status",state);
        result.put("scope",selected==null?"none":selected.label());
        result.put("fallback_enabled",fallback);
        result.put("scope_weight",selected==null?0:selected.weight);
        result.put("strength",strength);
        result.put("positive",counts.getOrDefault("positive",0));
        result.put("negative",counts.getOrDefault("negative",0));
        result.put("min_per_side",MIN);
        result.put("max_points",round(cap));
        result.put("attempts",attempts);
        return result;
    }

    Optional<Adjustment> score(PresetPreview preview) {
        if (cap==0) return Optional.empty();
        var candidate=new Cohort();
        candidate.measure(preview);
        var signals=new TreeMap<String,Double>();
        double acoustic=0,tone=0,acousticWeight=0,toneWeight=0,tag=0;
        for (var axis:axes) {
            var value=(axis.tone()?candidate.tone:candidate.features).get(axis.key());
            if (value==null) continue;
            double x=value.getAverage();
            double weight=Math.min(1,Math.abs(axis.high()-axis.low())/axis.scale());
            double contrast=Math.clamp((Math.abs(x-axis.low())-Math.abs(x-axis.high()))/axis.scale(),-1,1);
            if (axis.tone()) {
                tone+=weight*contrast;
                toneWeight+=weight;
            } else {
                acoustic+=weight*contrast;
                acousticWeight+=weight;
            }
            signals.put(axis.key(),contrast);
        }
        for (String key:candidate.tags.keySet()) {
            if (!tags.containsKey(key)) continue;
            double gap=tags.get(key);
            tag+=gap;
            signals.put("tag:"+key,gap);
        }
        double a=cap*.4*acoustic/Math.max(1,acousticWeight);
        double t=cap*.3*tone/Math.max(1,toneWeight);
        double g=cap*.3*Math.clamp(tag/tagWeight,-1,1);
        double points=round(a+t+g);
        var strongest=signals.entrySet().stream().filter(e->round(e.getValue())!=0)
            .sorted(Comparator.comparingDouble((Map.Entry<String,Double> e)->Math.abs(e.getValue())).reversed())
            .limit(3).map(e->Map.of("key",e.getKey(),"contrast",round(e.getValue()))).toList();
        return Optional.of(new Adjustment(points,Map.of("scope",selected.label(),"points",points,"acoustic_points",round(a),
            "tone_points",round(t),"tag_points",round(g),"signals",strongest)));
    }

    private static double round(double n) { return Math.round(n*1000)/1000.; }
}
