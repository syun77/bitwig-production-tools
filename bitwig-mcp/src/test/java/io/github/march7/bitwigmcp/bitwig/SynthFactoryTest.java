package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.features.presets.PresetRecommender.Request;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SynthFactoryTest {
    @Test void allPublishedControlsAndNormalizedPatches() {
        var raw = new LinkedHashMap<String,SynthParameters.Raw>();
        SynthFactory.DENS.labels().forEach((key,name)->raw.put(key,new SynthParameters.Raw(name,.5)));
        for (var macro:BitwigDens8.MACROS) raw.put(macro.id(),new SynthParameters.Raw(macro.label(),.5));
        raw.put("edge",new SynthParameters.Raw("DENS8 Edge",.5));
        var scan = new SynthParameters(null,null,null,raw,Map.of(),SynthParameters.index(raw));
        var state = BitwigDens8.snapshot(new SynthEdits.Address("Test",0,0,true,true),scan);
        assertTrue(state.complete());
        assertEquals(109,state.values().size());
        assertEquals(621,SynthFactory.DENS.patches().size());
        for (var values:SynthFactory.DENS.patches().values()) {
            assertTrue(state.values().keySet().containsAll(values.keySet()));
            assertTrue(values.values().stream().allMatch(x->x>=0 && x<=1));
        }
        assertEquals(7./31,SynthFactory.patch("template:supersaw").get("UnisonVoices"));
    }

    @Test void factoryRankAndSelectionIds() {
        var result=SynthFactory.recommend(new Request("90s Trance","Lead","Wide detuned supersaw",null,
            List.of("DENS8","PHAZ6"),List.of(),List.of(),false,true,10,false,0,false,0,true));
        assertEquals(false,result.get("measured"));
        var rows=(List<?>)result.get("presets");
        assertEquals(10,rows.size());
        assertTrue(rows.stream().anyMatch(x->Phaz6Catalog.VOICES.containsKey(((Map<?,?>)x).get("id"))));
        assertTrue(rows.stream().anyMatch(x->"dens8:Leads/Super-Saw".equals(((Map<?,?>)x).get("id"))));
    }

    @Test void phaseInversionAndSilence() {
        var meter=new TrackMeter();
        meter.start(48000,2);
        for(int i=0;i<48000;i++) {
            double value=.5*Math.sin(i*Math.PI/24);
            meter.accept(value,-value);
        }
        var result=meter.result();
        assertEquals(-1.,result.get("phase_correlation"));
        assertEquals(1.,result.get("side_energy_ratio"));
        assertEquals(-6.02,(Double)result.get("peak_dbfs"),.01);
        assertEquals(-6.02,(Double)result.get("integrated_lufs"),.1);
        var silent = new TrackMeter();
        silent.start(48000,2);
        silent.accept(0,0);
        assertNull(silent.result().get("integrated_lufs"));
        assertNull(silent.result().get("rms_dbfs"));
    }
}
