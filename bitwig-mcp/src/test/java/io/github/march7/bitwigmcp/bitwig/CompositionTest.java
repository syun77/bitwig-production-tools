package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.mcp.tool.CompositionTool;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompositionTest {
    @Test void normalizeHostFaderEndpointReadbackOnly() {
        assertEquals(6.0,MixModel.faderDb(6.000000000000001));
        assertEquals(-100.0,MixModel.faderDb(Math.nextDown(-100.0)));
        assertEquals(6.001,MixModel.faderDb(6.001));
        assertEquals(-3.45,MixModel.faderDb(-3.45));
    }

    private Map<String,Object> note(int key,double start,double duration) {
        return Map.of("key",key,"start_beat",start,"duration_beats",duration);
    }

    @Test void chordOverlapsAndRange() {
        var a=note(60,0,1);
        for(var b:List.of(a,note(60,.5,1),note(65,3,2),note(128,1,1),note(62,2,0)))
            assertThrows(BitwigApiException.class,()->MidiBatch.notes(Map.of("notes",List.of(a,b)),4));
        assertEquals(3,MidiBatch.notes(Map.of("notes",List.of(a,note(64,0,1),note(60,1,1))),4).size());
    }

    @Test void reproducibleHumanizePreservesBounds() {
        var args=Map.<String,Object>of("notes",List.of(note(60,0,.5),note(60,.5,.5),note(60,1.25,.5)),
            "timing_beats",.5,"velocity_range",126,"seed",24);
        var source=MidiBatch.notes(args,2);
        var changed=MidiBatch.humanize(args,2,source);
        assertEquals(changed,MidiBatch.humanize(args,2,source));
        assertEquals(3,MidiBatch.notes(Map.of("notes",changed),2).size());
    }

    @Test void clipRangesPerTrack() {
        var first=new MidiBatch.Clip(0,"Test",0,4,List.of());
        MidiBatch.checkRanges(List.of(first,new MidiBatch.Clip(1,"A",1,4,List.of()),new MidiBatch.Clip(0,"B",4,1,List.of())));
        assertThrows(BitwigApiException.class,()->MidiBatch.checkRanges(List.of(first,first)));
    }

    @Test void curveEndpointsAndLfoTiming() {
        var args=new HashMap<String,Object>(Map.of("start_beat",1,"end_beat",5,"steps",8,"from",.2,"to",.9));
        for(String name:List.of("linear","exponential","logarithmic","s_curve")) {
            args.put("curve",name);
            var points=AutomationBatch.generate("automation_generate_curve",args);
            assertEquals(9,points.size());
            assertEquals(.2,points.getFirst().value());
            assertEquals(.9,points.getLast().value(),1e-8);
            for(int i=1;i<9;i++) assertTrue(points.get(i).value()>points.get(i-1).value());
        }
        args.put("period_beats",1);
        args.put("curve","sine");
        var points=AutomationBatch.generate("automation_generate_lfo",args);
        assertEquals(33,points.size());
        assertEquals(.9,points.get(4).value(),1e-8);
        assertEquals(5,points.getLast().beat());
        args.put("period_beats",.00001);
        assertThrows(BitwigApiException.class,()->AutomationBatch.generate("automation_generate_lfo",args));
    }

    @Test void prismFactoryAndSeededVariations() {
        assertEquals(123,PrismSession.CONTROLS.size());
        var pluck = PrismSession.CONTROLS.get("PX FX Pluck");
        assertEquals(35, pluck.display(pluck.snap(.352)), 1e-6);
        assertArrayEquals(new double[5], pluck.factory());
        var raw=new LinkedHashMap<String,SynthParameters.Raw>();
        PrismSession.CONTROLS.forEach((name,spec)->{
            assertEquals(5,spec.factory().length);
            for(double x:spec.factory()) assertTrue(x>=0 && x<=1);
            raw.put(name,new SynthParameters.Raw(name,spec.factory()[0]));
        });
        var state=PrismSession.state(new SynthEdits.Address("Test",0,0),new SynthParameters(null,null,null,
            raw,Map.of(),SynthParameters.index(raw),"clap:local.bitwigproductiontools.prismxt"));
        assertEquals(true,state.response().get("editable"));
        var spec=PrismSession.CONTROLS.get("PX Saw Voices");
        assertEquals(7,spec.display(spec.snap(spec.factory()[3])),1e-6);
        var changes=PrismSession.variations(state,12,3);
        assertEquals(changes,PrismSession.variations(state,12,3));
        assertFalse(changes.stream().flatMap(Collection::stream).anyMatch(x->x.get("key").equals("PX Easy Output")));
    }

    @Test void roleLevelsAndOverrides() {
        var tracks=List.of(Map.of("track_index",1,"role","kick"),Map.of("track_index",2,"role","pad","target_lufs",-25));
        var roles=Composition.roles(Map.of("tracks",tracks));
        assertEquals(-18,roles.get(1).target());
        assertEquals(-25,roles.get(2).target());
        assertEquals(-21,Composition.roles(Map.of("tracks",tracks,"genre","pop")).get(1).target());
        assertThrows(BitwigApiException.class,()->Composition.roles(Map.of("tracks",List.of(tracks.get(0),tracks.get(0)))));
    }

    @Test void schemasParse() {
        for(String op:List.of("midi_validate","midi_humanize","arrangement_create_midi_clip","arrangement_batch_create",
            "automation_batch_set","automation_generate_curve","automation_generate_lfo","automation_copy","automation_scale",
            "prism_inspect","prism_plan","prism_apply","prism_revert","prism_preset_select","prism_generate_variations",
            "prism_analyze","prism_audition","mix_auto_balance"))
            assertEquals(op,CompositionTool.spec(op,null,null,null).tool().name());
    }
}
