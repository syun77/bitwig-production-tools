package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import java.nio.file.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.data.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductionSuiteTest {
    @TempDir Path dir;

    Masking.Stem tone(String name,double hz,boolean late) {
        var bands=new Masking.Bands();
        bands.start(48000,2);
        for(int i=0;i<96000;i++) {
            double v=late && i<48000?0:.5*Math.sin(2*Math.PI*hz*i/48000);
            bands.accept(v,-v);
        }
        return new Masking.Stem(name,bands,2);
    }
    @Test void cooccurrence() {
        var bass=tone("A",90,false);
        var rows=Masking.overlaps(List.of(bass,tone("B",90,true),tone("C",4200,false)),-40,6);
        assertEquals(1,rows.size());
        assertEquals(List.of(60,120),rows.getFirst().get("band_hz"));
        assertEquals(.5,(double)rows.getFirst().get("overlap_fraction"),.05);
        assertTrue((double)rows.getFirst().get("strongest_seconds")>1);
        assertEquals(-9.03,(double)((List<?>)rows.getFirst().get("levels_dbfs")).getFirst(),.1);
    }
    @Test void drums() {
        var args=Map.<String,Object>of("bars",2,"lanes",List.of(Map.of("key",36,"steps","X...x...x...x...",
            "fill_steps","X...x...x...x?xx")),"fill_every",2,"variation",1,"seed",7,"swing",.3);
        var result=DrumPattern.generate(args);
        assertEquals(result,DrumPattern.generate(args));
        assertEquals(11,result.get("note_count"));
        assertEquals(7.825,Composition.rows(result,"notes",20).getLast().get("start_beat"));
        assertThrows(BitwigApiException.class,()->DrumPattern.generate(Map.of("bars",1,"lanes",List.of(Map.of("key",36,"steps","x")))));
    }
    @Test void recipes() throws Exception {
        var file=Files.createFile(dir.resolve("base.bwpreset"));
        for(var id:List.of("phaz6","dens8","prism xt","morph")) {
            var endpoints=List.of(0.,1.).stream().map(v->Map.of("name","Base","synth",id,
                "preset_path",file.toString(),"values",Map.of("Cutoff",v))).toList();
            var result=SynthBank.recipes("synth_bank_generate",Map.of("patches",endpoints,"name","Test","count",3));
            var patch=SynthBank.patch(Composition.rows(result,"patches",3).get(1));
            assertEquals(.5,patch.values().get("Cutoff"));
            var raw=Map.of("PID1",new SynthParameters.Raw("Cutoff",.5));
            var scan=new SynthParameters(null,null,null,raw,Map.of(),SynthParameters.index(raw),"");
            assertEquals(Map.of("PID1",.5),SynthBank.resolve(scan,patch,true));
            assertThrows(BitwigApiException.class,()->SynthBank.resolve(scan,SynthBank.patch(Composition.rows(result,"patches",3).get(0)),true));
        }
        assertThrows(BitwigApiException.class,()->SynthBank.safe("../patch"));
        assertThrows(BitwigApiException.class,()->SynthBank.values(Map.of("Gain",1.01)));
    }
    @Test void map() throws Exception {
        var reader=mock(BitwigArrangementReader.class);
        when(reader.listCueMarkers()).thenReturn(Map.of("markers",List.of(Map.of("beat",4,"name","B"))));
        when(reader.readNoteClips(any())).thenReturn(new ArrangementSnapshot(ArrangementNoteQuery.Detail.SUMMARY,List.of(),0,0,0,false));
        when(reader.listArrangerAudio(null)).thenReturn(Map.of("tracks",List.of(Map.of("track_index",0,"track_name","</script><img>",
            "clips",List.of(Map.of("name","Kick","events",List.of(),"start_beat",0,"end_beat",4))))));
        var file=dir.resolve("report.html");
        var args=Map.<String,Object>of("start_beat",0,"end_beat",8,"output_path",file.toString());
        var result=ArrangementMap.build(new ProjectAssets(reader,"Demo"),args);
        var sections=Composition.rows(result,"sections",2);
        assertEquals(1,sections.getFirst().get("track_count"));
        assertEquals(0,sections.getLast().get("track_count"));
        assertFalse(Files.readString(file).contains("</script><img>"));
        assertThrows(BitwigApiException.class,()->ArrangementMap.build(new ProjectAssets(reader,"Demo"),args));
    }
}
