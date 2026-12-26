package io.github.march7.bitwigmcp.bitwig;

import java.util.*;

/** Fixed scales calibrated on the category audition library. Tags are heuristics, not instrument metadata. */
public record PresetTone(Map<String,Integer> scores, List<String> tags) {
    private static double scale(double x,double lo,double hi) {
        return Math.max(0,Math.min(1,(x-lo)/(hi-lo)));
    }
    private static double logScale(double x,double lo,double hi) {
        return scale(Math.log(Math.max(lo,x)),Math.log(lo),Math.log(hi));
    }
    private static void axis(Map<String,Integer> scores,List<String> tags,String name,double value,String low,String high) {
        int points=(int)Math.round(100*value);
        scores.put(name,points);
        if (points>=70) tags.add(high);
        else if (points<=30 && low!=null) tags.add(low);
    }

    public static PresetTone from(PresetWavMeasurements m) {
        var a=m.acoustics();
        if (a==null) return new PresetTone(Map.of(),List.of());
        var scores=new LinkedHashMap<String,Integer>();
        var tags=new ArrayList<String>();
        var b=m.bandEnergyRatios();
        double bright=.6*logScale(a.centroidHz(),150,3000)+.4*logScale(a.rolloff85Hz(),200,5000);
        axis(scores,tags,"brightness",bright,"dark","bright");
        axis(scores,tags,"warmth",.55*(1-bright)+.45*Math.sqrt(b.get(1)),null,"warm");
        axis(scores,tags,"movement",scale(a.flux(),.08,.32),"steady","evolving");
        axis(scores,tags,"noise",logScale(a.flatness(),1e-6,.1),"clean","noisy");
        axis(scores,tags,"tonality",scale(a.harmonicRatio(),.15,.96),"inharmonic","tonal");
        axis(scores,tags,"punch",.65*scale(a.crestDb(),14,26)+.35*(1-scale(m.attackSeconds(),0,.18)),"smooth","punchy");
        axis(scores,tags,"definition",scale(a.contrastDb(),12,32),"diffuse","defined");
        if (a.sustainDb()!=null) axis(scores,tags,"sustain",scale(a.sustainDb(),-14,-1),"fading","sustained");
        if (a.stereoCorrelation()!=null) {
            axis(scores,tags,"coherence",scale(a.stereoCorrelation(),0,1),"decorrelated","correlated");
            if (a.stereoCorrelation()<-.1) tags.add("phase_risk");
        }
        if (a.decay6DbSeconds()!=null && a.decay6DbSeconds()<=.1 && m.attackSeconds()<=.04) tags.add("percussive");
        if (tags.isEmpty()) tags.add("balanced");
        return new PresetTone(Collections.unmodifiableMap(scores),List.copyOf(tags));
    }
}
