package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementSnapshot.NoteInfo;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.BankChannel;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProductionActionsTest {
    @Test void layoutMustPreserveNeighbors() {
        var fx=new BankChannel("1","effect","FX");
        var synth=new BankChannel("2","instrument","Bass");
        var before=List.of(fx);
        assertEquals(0,TrackSetup.position(before));
        assertTrue(TrackSetup.inserted(before,List.of(synth,fx),0));
        assertFalse(TrackSetup.inserted(before,List.of(fx,synth),0));
        assertFalse(TrackSetup.inserted(before,List.of(synth,new BankChannel("3","effect","FX")),0));
    }
    @Test void tranceTemplateMatchesSong() {
        var t=TrackSetup.template("Uplifting Trance");
        assertEquals(224,((List<?>)t.get("section_bars")).stream().mapToInt(x->(int)x).sum());
        assertEquals(8,Composition.rows(t,"channels",8).size());
        assertThrows(BitwigApiException.class,()->TrackSetup.template("other"));
    }
    @Test void chordAndRest() {
        var notes=List.of(new NoteInfo(2,2,60,false,0,0,.5,.2),new NoteInfo(2,2,64,false,1,0,.5,.2));
        var result=SectionComposer.vary(notes,Map.of("rest_beats",1,"semitones",12),4,42,true);
        assertEquals(72,result.getFirst().get("key"));
        assertEquals(1.,result.getLast().get("duration_beats"));
        for(int i=0;i<20;i++)
            assertNotEquals(1,SectionComposer.vary(notes,Map.of("density",.5),4,i,true).size());
    }
    @Test void unitsAndPads() {
        assertEquals(36,MixerActions.pad(Map.of("role","kick")));
        var band=Map.of("type","highpass","frequency_hz",90,"slope",24,"band",3);
        var eq=MixerActions.eq(Map.of("bands",List.of(band)));
        assertEquals(11,eq.get("CONTENTS/TYPE3"));
        assertEquals("90.0 Hz",eq.get("CONTENTS/FREQ3"));
        assertThrows(BitwigApiException.class,()->MixerActions.eq(Map.of("bands",List.of(band,band))));
    }
    @Test void barPositionAndPump() {
        assertEquals(6.,AutomationBatch.timedPoint(Map.of("bar",3,"value",.4),false,3).beat());
        assertThrows(BitwigApiException.class,()->AutomationBatch.timedPoint(Map.of("beat",1,"bar",2,"value",.4),false,4));
        var p=AutomationBatch.generate("automation_generate_lfo",Map.of("start_beat",0,"end_beat",2,
            "period_beats",1,"from",.1,"to",1,"curve","pumping","steps",8));
        assertEquals(.1,p.get(8).value());
        assertEquals("hold",p.get(7).shape());
        assertTrue(p.get(7).value()>.9);
    }
}
