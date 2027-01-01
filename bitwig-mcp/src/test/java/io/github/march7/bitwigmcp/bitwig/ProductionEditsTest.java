package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductionEditsTest {
    @TempDir Path dir;
    static Map<String,Object> note(int k,double t) {
        return Map.of("start_beat",t,"duration_beats",.2,"key",k);
    }
    @Test void gridContinuesAcrossClipsAndBreaks() {
        var args=Map.<String,Object>of("notes",List.of(note(61,0),note(65,.5)),
            "length_beats",4,"origin_beat",4,"interval_beats",.75,
            "breaks",List.of(Map.of("start_beat",1,"end_beat",2)));
        var result=Composition.rows(Rhythm.run("midi_generate_polyrhythm",args),"notes",10);
        assertEquals(List.of(.5,2.,2.75,3.5),result.stream().map(x->x.get("start_beat")).toList());
        assertEquals(List.of(61,61,65,61),result.stream().map(x->x.get("key")).toList());
        assertThrows(BitwigApiException.class,()->Rhythm.run("midi_generate_polyrhythm",
            Map.of("length_beats",100,"interval_beats",.001,"notes",List.of(note(60,0)))));
    }
    @Test void transformAndAnalyze() {
        var notes=List.of(note(60,0),note(64,0),note(62,.6),note(60,2.5));
        var regular=Rhythm.run("midi_regularize_rhythm",Map.of("notes",notes,"length_beats",4,
            "interval_beats",.5,"break_beats",1));
        assertEquals(List.of(0.,.5,2.5),Rhythm.run("midi_analyze_rhythm",regular).get("onsets"));
        var motif=Rhythm.run("midi_repeat_motif",Map.of("notes",List.of(note(60,0),note(64,.75)),
            "motif_beats",1,"length_beats",4));
        assertEquals(1.,Rhythm.run("midi_analyze_rhythm",motif).get("period_beats"));
        var args=Map.<String,Object>of("notes",motif.get("notes"),"length_beats",4,
            "scale",List.of(0,2,4,7),"seed",5,"keep_beats",1);
        var result=Rhythm.run("midi_generate_variation",args);
        assertEquals(result,Rhythm.run("midi_generate_variation",args));
        var rows=Composition.rows(result,"notes",8);
        assertEquals(60,rows.getFirst().get("key"));
        assertNotEquals(60,rows.get(2).get("key"));
    }

    @Test void rollbackIncludesPartiallyAppliedClipInReverseOrder() throws Exception {
        var first=mock(BitwigArrangementMidi.ClipRewrite.class);
        var second=mock(BitwigArrangementMidi.ClipRewrite.class);
        var last=mock(BitwigArrangementMidi.ClipRewrite.class);
        doThrow(new IllegalStateException("host failure")).when(second).apply();
        assertThrows(IllegalStateException.class,()->BitwigArrangementMidi.applyRewrites(List.of(first,second,last)));
        var order=inOrder(first,second);
        order.verify(first).apply();
        order.verify(second).apply();
        order.verify(second).rollback();
        order.verify(first).rollback();
        verifyNoInteractions(last);
        doThrow(new IllegalStateException()).when(second).rollback();
        assertThrows(BitwigApiException.class,()->BitwigArrangementMidi.applyRewrites(List.of(first,second)));
        verify(first,times(2)).rollback();
    }

    @Test void savedVersionsNeverOverwrite() throws Exception {
        Path f=Files.writeString(dir.resolve("Demo.bwproject"),"before");
        var project=new ProjectAssets(mock(BitwigArrangementReader.class),"Demo");
        var api=mock(BitwigApiFacade.class);
        var args=new HashMap<String,Object>(Map.of("action","save","project_path",f.toString(),"name","A"));
        Path saved=MixVersions.version(f,"A");
        assertTrue((boolean)MixVersions.run(project,api,args).get("dry_run"));
        assertFalse(Files.exists(saved));
        args.put("dry_run",false);
        MixVersions.run(project,api,args);
        Files.writeString(f,"changed");
        assertThrows(BitwigApiException.class,()->MixVersions.run(project,api,args));
        assertThrows(BitwigApiException.class,()->MixVersions.version(f,"../bad"));
        args.put("action","list");
        assertEquals(List.of("A"),MixVersions.run(project,api,args).get("snapshots"));
        args.put("action","restore");
        var copy=dir.resolve("New.bwproject");
        args.put("output_path",copy.toString());
        MixVersions.run(project,api,args);
        assertEquals("before",Files.readString(copy));
        assertEquals("changed",Files.readString(f));
        verify(project.reader()).manageProjectFile("Demo","open",copy);
    }

    @Test void comparisonMatchesAndConcatenates() throws Exception {
        var fixture=new StudioWorkflowTest();
        fixture.dir=dir;
        var wav=fixture.signal();
        var quiet=dir.resolve("quiet.wav");
        MasterAudio.process(wav,"volume=-6dB",quiet,"pcm_s16le");
        var output=dir.resolve("compare");
        var args=Map.<String,Object>of("wav_path",wav.toString(),"after_path",quiet.toString(),
            "output_dir",output.toString(),"monitor","mono","excerpts",List.of(
                Map.of("name","A","start_seconds",0,"duration_seconds",1),
                Map.of("name","B","start_seconds",2,"duration_seconds",1.5)));
        var result=SectionComparison.run(args,new Production.Job());
        assertTrue(Files.exists(output.resolve("1-A.wav")));
        assertFalse(Files.readString(output.resolve("compare.html")).contains("DATA_JSON"));
        var comparison=SectionComparison.compare(Map.of("wav_path",wav.toString(),"reference_path",quiet.toString()),new Production.Job());
        assertEquals(-6.,(double)((Map<?,?>)comparison.get("reference_minus_current")).get("integrated_lufs"),.15);
        var rows=Composition.rows(result,"sections",2);
        assertEquals(6.,(double)rows.getFirst().get("before_lufs")-(double)rows.getFirst().get("after_lufs"),.15);
        assertEquals(5.,(double)MasterAudio.analyze(output.resolve("AB.wav")).get("duration_seconds"),.001);
        assertThrows(BitwigApiException.class,()->SectionComparison.run(args,new Production.Job()));
        assertThrows(BitwigApiException.class,()->SectionComparison.monitor("unknown"));
    }
}
