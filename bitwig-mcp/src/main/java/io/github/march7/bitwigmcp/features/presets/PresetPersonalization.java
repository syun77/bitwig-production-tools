package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import java.util.*;

/** One-hop preference transfer. Predictions are never stored or reused as ratings. */
final class PresetPersonalization {
    private static final List<String> AXES=List.of("brightness","movement","noise","tonality","punch","definition");
    private static final double THRESHOLD=.80;
    private static final int MAX_NEIGHBORS=3;
    private record Source(String id, PresetSimilarity.Reference ref, PresetRatings.Feedback feedback,
                          Map<String,Integer> tone) {}
    private record Neighbor(Source source, double similarity) {
        double weight() { return (similarity-THRESHOLD)/(1-THRESHOLD); }
    }
    record Prediction(double points,List<Map<String,Object>> sources) {
        Map<String,Object> summary() { return Map.of("points",points,"sources",sources); }
    }

    private final List<Source> sources=new ArrayList<>();
    private final double strength;

    PresetPersonalization(PresetIndex.Snapshot snapshot,Map<String,PresetRatings.Feedback> feedback,double strength) {
        this.strength=strength;
        if (strength==0 || feedback.isEmpty()) return;
        // Source eligibility is independent of the requested plugin and candidate filters.
        for (var e:snapshot.previews().entrySet()) {
            var entry=snapshot.entries().get(e.getKey());
            if (entry==null) continue;
            String id=entry.id();
            var rating=feedback.get(id);
            var preview=e.getValue();
            if (rating==null || rating.points()==0 || !usable(preview)) continue;
            sources.add(new Source(id,new PresetSimilarity.Reference(entry.plugin(),preview),rating,
                PresetTone.from(preview.measurements()).scores()));
        }
    }

    private static boolean usable(PresetPreview p) {
        return PresetSimilarity.usable(p) && p.measurements().acoustics()!=null;
    }

    Map<String,Object> status(int matched) {
        return Map.of("strength",strength,"source_count",sources.size(),"matched_candidates",matched,
            "status",strength==0?"disabled":sources.isEmpty()?"no_signals":matched==0?"no_neighbors":"active");
    }

    Optional<Prediction> predict(PresetPreview candidate) {
        if (sources.isEmpty() || !usable(candidate)) return Optional.empty();
        var tone=PresetTone.from(candidate.measurements()).scores();
        var nearest=new ArrayList<Neighbor>();
        for (var source:sources) {
            if (!source.ref().compatible(candidate)) continue;
            double base=PresetSimilarity.compare(source.ref(),candidate,true).score();
            double difference=0;
            for (var axis:AXES) difference+=Math.abs(tone.get(axis)-source.tone().get(axis));
            double similarity=.75*base+.25*(1-difference/(100*AXES.size()));
            if (similarity>THRESHOLD) nearest.add(new Neighbor(source,similarity));
        }
        if (nearest.isEmpty()) return Optional.empty();
        nearest.sort(Comparator.comparingDouble(Neighbor::similarity).reversed().thenComparing(n->n.source().id()));
        var selected=nearest.subList(0,Math.min(MAX_NEIGHBORS,nearest.size()));
        // Shrink sparse evidence. One identical source can contribute at most 2.5 points.
        double denominator=Math.max(2,selected.stream().mapToDouble(Neighbor::weight).sum());
        double points=0;
        var evidence=new ArrayList<Map<String,Object>>();
        for (var neighbor:selected) {
            var source=neighbor.source();
            var rating=source.feedback();
            double delta=.5*strength*neighbor.weight()*rating.points()/denominator;
            points+=delta;
            evidence.add(Map.of("preset_id",source.id(),"plugin",source.ref().plugin(),
                "event_id",rating.event(),"scope",rating.global()?"global":"context",
                "similarity",round(neighbor.similarity()),"rating_points",rating.points(),"contribution",round(delta)));
        }
        return Optional.of(new Prediction(round(points),evidence));
    }

    private static double round(double n) { return Math.round(n*1000)/1000.; }
}
