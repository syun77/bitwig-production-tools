package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.tool.*;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudioWorkflowTest {
    @TempDir Path dir;
    final StructuredLogger log=new StructuredLogger(new Logger(mock(ControllerHost.class)),"test");

    @Test void planFullSongAndRejectPartialCopies() {
        var args=new HashMap<String,Object>();
        args.put("source",Map.of("start_bar",1,"bars",8));
        args.put("sections",List.of(Map.of("name","Body","bars",168,"tracks",List.of(0,1)),
            Map.of("name","Exit","bars",16,"tracks",List.of(0))));
        var p=ArrangementExpand.plan(args);
        assertEquals(768,p.end());
        assertEquals(704,p.sections().getLast().start());
        var full=ArrangementExpand.plan(Map.of("source",args.get("source"),"use_source",true,
            "sections",List.of(Map.of("name","Intro","bars",16,"tracks",List.of(0)),
                Map.of("name","Full","bars",176,"tracks",List.of(0,1)))));
        assertEquals(0,full.sections().getFirst().start());
        assertEquals(768,full.end());
        var clip=new ArrangementExpand.Clip(0,null,null,0,31.99999);
        assertEquals(List.of(clip),ArrangementExpand.pattern(p,List.of(clip),0));
        assertThrows(BitwigApiException.class,()->ArrangementExpand.pattern(p,
            List.of(new ArrangementExpand.Clip(0,null,null,30,3)),0));
        var busy=new TreeMap<Double,Double>();
        ArrangementExpand.reserve(busy,0,0,32);
        ArrangementExpand.reserve(busy,0,32,32);
        assertThrows(BitwigApiException.class,()->ArrangementExpand.reserve(busy,0,31,4));
        args.put("sections",List.of(Map.of("name","Bad","bars",7,"tracks",List.of(0))));
        assertThrows(BitwigApiException.class,()->ArrangementExpand.plan(args));
    }

    @Test void unitsAndMixer() {
        assertEquals("0.094 s",ParameterUnits.input("94 ms","191 ms"));
        assertEquals("0.094 s",ParameterUnits.input("0.094 s","1.25 s"));
        assertEquals("1200 Hz",ParameterUnits.input("1.2 kHz","200 Hz"));
        assertEquals("-3 dB",ParameterUnits.input("-3dB","0.0 dB"));
        assertEquals("4:1",ParameterUnits.input("4 : 1","2.00:1"));
        assertThrows(BitwigApiException.class,()->ParameterUnits.input("94 ms","200 Hz"));
        assertThrows(BitwigApiException.class,()->ParameterUnits.input("10","2 ms"));
        var arranger=mock(ArrangementController.class);
        var api=mock(BitwigApiFacade.class);
        var tool=ProjectObjectTool.specifications(api,arranger,log).getFirst();
        for(var v:List.of("12% L","-6 dB","101% R")) {
            var req=new McpSchema.CallToolRequest("track_control",Map.of("track_index",0,
                "project_name","Test","action",v.endsWith("B")?"volume":"pan","value",v));
            assertEquals(v.startsWith("101"),Boolean.TRUE.equals(tool.callHandler().apply(null,req).isError()));
        }
        verify(arranger).mixerLevel(api,"Test",0,"pan",-.12);
        verify(arranger).mixerLevel(api,"Test",0,"volume",-6);
    }

    @Test void markersSortedAndDeduplicated() {
        var parts=StudioWorkflow.split(new double[]{0,32},List.of(Map.of("name","Two","beat",16),
            Map.of("name","One","beat",8),Map.of("name","Also","beat",8),Map.of("name","End","beat",32)));
        assertEquals(3,parts.size());
        assertEquals("One / Also",parts.get(1).name());
        assertEquals(32,parts.getLast().end());
        assertThrows(BitwigApiException.class,()->new StudioWorkflow(null,null,null).ranges(Map.of("ranges",
            List.of(Map.of("name","A","start_beat",0,"end_beat",4),Map.of("name","B","start_beat",3,"end_beat",6)))));
    }

    Path signal() throws Exception {
        String exe=List.of("/opt/homebrew/bin/ffmpeg","/usr/bin/ffmpeg","/usr/local/bin/ffmpeg").stream()
            .filter(x->Files.isExecutable(Path.of(x))).findFirst().orElse(null);
        Assumptions.assumeTrue(exe!=null);
        var wav=dir.resolve("test.wav");
        assertEquals(0,new ProcessBuilder(exe,"-v","error","-f","lavfi","-i","sine=frequency=400:duration=4",
            "-ac","2",wav.toString()).start().waitFor());
        return wav;
    }

    @Test void finalizeAndNoOverwrite() throws Exception {
        var source=signal();
        var dest=dir.resolve("output.wav");
        var task=new MasterFinalize(null,null,new Production.Job());
        Map<String,Object> args=Map.of("wav_path",source.toString(),"output_path",dest.toString(),"comparison_dir",dir.resolve("compare").toString(),"target_lufs",-16);
        var result=task.run(args);
        assertEquals(true,result.get("within_tolerance"));
        assertTrue(Files.size(dest)>1000);
        assertTrue(Files.size(dir.resolve("compare/AB.wav"))>1000);
        assertThrows(BitwigApiException.class,()->task.run(args));
        var failed=dir.resolve("failed.wav");
        var bad=new HashMap<>(args);
        bad.remove("comparison_dir");
        bad.put("output_path",failed.toString());
        bad.put("target_lufs",-5);
        bad.put("true_peak",-9);
        bad.put("max_iterations",2);
        assertEquals(false,task.run(bad).get("within_tolerance"));
        assertFalse(Files.exists(failed));
        assertEquals(new MasterFinalize.Settings(9,-1.65),new MasterFinalize.Settings(0,-1).adjust(12,.5));
    }

    @Test void syntheticPreviewAndSections() throws Exception {
        var source=signal();
        var host=mock(Production.class);
        doAnswer(call->{ Files.copy(source,call.getArgument(2,Path.class));return null; })
            .when(host).bounce(eq("Test"),any(),any(),any(),any());
        var task=new StudioWorkflow(host,new ProjectAssets(null,"Test"),new Production.Job());
        var preview=task.run("music_preview",Map.of("start_beat",0,"end_beat",8,"output_dir",dir.resolve("out").toString(),
            "after_path",source.toString(),"tracks",List.of(1)));
        assertEquals(4,((List<?>)preview.get("files")).size());
        when(host.run(eq("music_preview"),anyMap())).thenReturn(preview);
        var tool=FinishingTool.all(host,log).stream().filter(x->x.tool().name().equals("music_preview")).findFirst().orElseThrow();
        var res=tool.callHandler().apply(null,new McpSchema.CallToolRequest("music_preview",Map.of("inline_audio",true)));
        var audio=assertInstanceOf(McpSchema.AudioContent.class,res.content().getLast());
        assertEquals("audio/wav",audio.mimeType());
        assertArrayEquals(Files.readAllBytes(source),Base64.getDecoder().decode(audio.data()));
        var mix=task.run("mix_analyze_sections",Map.of("ranges",List.of(Map.of("name","A","start_beat",0,"end_beat",8),
            Map.of("name","B","start_beat",8,"end_beat",16))));
        var rows=Composition.rows(mix,"sections",2);
        assertEquals(0.,((Map<?,?>)rows.getLast().get("master")).get("delta_lu"));
    }
}
