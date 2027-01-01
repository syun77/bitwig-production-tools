package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MidiBatch.integer;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

final class DrumPattern {
    static Map<String,Object> generate(Map<String,Object> args) {
        int bars=integer(args.get("bars"),1,128);
        int fill=integer(args.getOrDefault("fill_every",0),0,128);
        double swing=MasterAudio.option(args,"swing",0,0,.49);
        double variation=MasterAudio.option(args,"variation",0,0,1);
        var random=new Random(integer(args.getOrDefault("seed",0),0,Integer.MAX_VALUE));
        var lanes=Composition.rows(args,"lanes",32);
        var keys=new HashSet<Integer>();
        var notes=new ArrayList<Map<String,Object>>();
        for(var lane:lanes) {
            int key=integer(lane.get("key"),0,127);
            require(keys.add(key),"Duplicate drum key");
            int velocity=integer(lane.getOrDefault("velocity",100),1,127);
            String steps=text(lane,"steps");
            String ending=lane.containsKey("fill_steps")?text(lane,"fill_steps"):steps;
            for(String s:List.of(steps,ending)) require(s.matches("[.xX?]{16}"),"Use 16 steps: . rest, x hit, X accent, ? ghost");
            for(int bar=0;bar<bars;bar++) {
                String pattern=fill>0 && (bar+1)%fill==0?ending:steps;
                for(int i=0;i<16;i++) {
                    char hit=pattern.charAt(i);
                    if(hit=='.' || hit=='?' && random.nextDouble()>=variation) continue;
                    int v=(int)Math.round(velocity*(hit=='X'?1.2:hit=='?'?.55:1)+variation*(random.nextDouble()-.5)*16);
                    double start=bar*4+(i+(i%2)*swing)/4;
                    notes.add(Map.of("key",key,"velocity",Math.clamp(v,1,127),"start_beat",start,"duration_beats",.125));
                    require(notes.size()<=16384,"Split drum pattern");
                }
            }
        }
        notes.sort(Comparator.comparingDouble(n->number(n.get("start_beat"))));
        MidiBatch.notes(Map.of("notes",notes),4*bars);
        return Map.of("notes",notes,"length_beats",4*bars,"note_count",notes.size());
    }
}
