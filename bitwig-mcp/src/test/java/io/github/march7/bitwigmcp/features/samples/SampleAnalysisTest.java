package io.github.march7.bitwigmcp.features.samples;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.SampleIndexTool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest.*;
import io.github.march7.bitwigmcp.features.ArrangementController;

class SampleAnalysisTest {
    @TempDir Path temp;
    Path root;
    SampleIndex index;

    @BeforeEach void setup() throws Exception {
        root = Files.createDirectory(temp.resolve("Sounds")).toRealPath();
        Files.writeString(temp.resolve("sounds-root.txt"), root.toString());
        index = new SampleIndex(temp.resolve("test.sqlite3"));
    }

    private static double tone(double hz, double t) { return Math.sin(2 * Math.PI * hz * t); }

    private Path wav(String name, int seconds, DoubleUnaryOperator signal) throws Exception {
        int frames = seconds * 44100;
        var data = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952).putInt(36 + frames * 2).putInt(0x45564157);
        data.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        data.putInt(44100).putInt(88200).putShort((short) 2).putShort((short) 16);
        data.putInt(0x61746164).putInt(frames * 2);
        for (int i = 0; i < frames; i++)
            data.putShort((short) (8000 * signal.applyAsDouble(i / 44100.0)));
        return Files.write(root.resolve(name + ".wav"), data.array());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> search(Map<String, Object> opts) throws Exception {
        return (List<Map<String, Object>>) index.search("", root, List.of(), 10, opts).get("matches");
    }

    @Test void batchesSimilarityTagsAndInvalidation() throws Exception {
        Path ref = wav("Kick Reference", 1, t -> tone(110, t));
        Path near = wav("Kick Close", 1, t -> tone(112, t) * 0.5);
        wav("Kick Far", 1, t -> tone(6500, t));
        wav("Silence", 1, t -> 0);
        index.register(root, null);
        assertEquals(4, index.analyze(null, 0).get("remaining"));
        assertEquals(2, index.analyze(null, 2).get("remaining"));
        assertEquals(0, index.analyze(root, 10).get("remaining"));
        assertEquals(0, index.analyze(root, 10).get("processed"));
        var similar = Map.<String,Object>of("similar_to", ref.toString(), "instrument", "kick");
        var rows = search(similar);
        assertEquals(2, rows.size());
        assertEquals(near.toString(), rows.getFirst().get("absolute_path"));
        assertTrue((double) rows.getFirst().get("similarity") > (double) rows.getLast().get("similarity"));
        assertEquals(2, search(Map.of("audio_tags", List.of("低音が強い", "dark"))).size());
        assertEquals(1, search(Map.of("audio_tags", List.of("明るい", "airy"))).size());
        var ranked = index.search("明るい",root,List.of(),1,Map.of("instrument","kick"));
        assertEquals(1, ranked.get("tag_match_count"));
        var top = (Map<?,?>)((List<?>)ranked.get("matches")).getFirst();
        assertEquals("Kick Far.wav", top.get("name"));
        assertEquals(95, top.get("tag_score"));
        assertTrue(top.get("search_tags").toString().contains("acoustic"));
        assertEquals(0, search(Map.of("audio_tags", List.of("dark", "bright"))).size());
        assertThrows(IllegalArgumentException.class, () -> search(Map.of("audio_tags", List.of("invalid"))));
        assertThrows(IllegalArgumentException.class, () -> search(Map.of("similar_to", root.resolve("Silence.wav").toString())));
        wav("Kick Close", 2, t -> tone(8000, t));
        index.register(root, null);
        assertEquals(1, search(similar).size());
        assertEquals(1, index.analyze(root, 10).get("processed"));
        Files.delete(ref);
        index.register(root, null);
        assertThrows(IllegalArgumentException.class, () -> search(similar));
    }

    @Test void estimatesAreOptInAndNeverOverrideNames() throws Exception {
        DoubleUnaryOperator pulses = t -> t % 0.5 < 0.04 ? tone(500, t) : 0;
        wav("Pulse", 4, pulses);
        wav("Loop 140bpm", 4, pulses);
        wav("Triad", 1, t -> tone(261.6256, t) + tone(329.6276, t) + tone(392, t));
        wav("Single", 1, t -> tone(440, t));
        index.register(root, null);
        index.analyze(root, 10);
        assertTrue(search(Map.of("bpm", 120)).isEmpty());
        var hits = search(Map.of("bpm", 120, "include_estimates", true));
        assertEquals(1, hits.size());
        assertEquals("Pulse.wav", hits.getFirst().get("name"));
        assertEquals("audio_estimate", ((Map<?,?>) hits.getFirst().get("sources")).get("bpm"));
        assertEquals("Triad.wav", search(Map.of("key", "Cmaj", "include_estimates", true)).getFirst().get("name"));
        assertTrue(search(Map.of("key", "A", "include_estimates", true)).isEmpty());
    }

    @Test void missingAssetIsReportedAndCanBeRetried() throws Exception {
        Path path = wav("Missing", 1, t -> tone(120, t));
        index.register(root, null);
        Path moved = Files.move(path, temp.resolve("Moved.wav"));
        assertEquals(Map.of("unavailable", 1), index.analyze(root, 10).get("counts"));
        Files.move(moved, path);
        assertEquals(0, index.analyze(root, 10).get("processed"));
        assertEquals(Map.of("ok", 1), index.analyze(root, 10, true).get("counts"));
    }

    @Test void delayedAudioAndMcpRoundTrip() throws Exception {
        wav("Late", 13, t -> t < 12 ? 0 : tone(100, t));
        index.register(root, null);
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "analysis-test");
        var result = SampleIndexTool.analyze(index, logger).callHandler().apply(null,
            new McpSchema.CallToolRequest("sample_index_analyze", Map.of(), null));
        assertFalse(result.isError());
        var response = SampleIndexTool.search(index, logger).callHandler().apply(null,
            new McpSchema.CallToolRequest("sample_index_search",
                Map.of("library", "sounds", "audio_tags", List.of("重低音")), null));
        assertFalse(response.isError());
        assertTrue(((McpSchema.TextContent) response.content().getFirst()).text().contains("Late.wav"));
    }

    @Test void kitPreviewAndTrackMeasurement() throws Exception {
        for (String role:List.of("Kick","Snare","Clap","OH","CH 1","Crash","Ride"))
            wav("909 "+role,1,t->tone(440,t));
        index.register(root,null);
        var preview=DrumKit.build(index,null,null,Map.of("style","909","genre","Trance","key","Em","bpm",140));
        assertEquals(true,preview.get("dry_run"));
        var rows = (java.util.Collection<?>)preview.get("pads");
        assertEquals(List.of(36,38,39,42,46,49,51),rows.stream().map(x->((Map<?,?>)x).get("note")).toList());
        assertThrows(RuntimeException.class,()->DrumKit.build(index,null,null,Map.of("style","808")));
        var audio=SampleAudio.measure(root.resolve("909 Kick.wav"));
        assertEquals(-12.25,(Double)audio.get("peak_dbfs"),.02);
        assertEquals(-15.26,(Double)audio.get("rms_dbfs"),.02);
        assertTrue((Double)((List<?>)audio.get("band_energy_ratios")).get(1)>.99);
    }

    @Test void occupiedKitDoesNotWriteAndVerifiedKitReadsSampleAndLevel() throws Exception {
        var kick=wav("Kick",1,t->tone(80,t));
        var api=mock(BitwigApiFacade.class);
        var controller=mock(ArrangementController.class);
        when(controller.deviceChains(0)).thenReturn(Map.of("track_name","Drums","devices",List.of("Drum Machine")));
        when(api.getTransportStatus()).thenReturn(Map.of("playing",false,"recording",false));
        var args=Map.<String,Object>of("project_name","Test","track_index",0,"dry_run",false,
            "roles",List.of("kick"),"sample_paths",Map.of("kick",kick.toString()));
        var occupied=Map.<String,Object>of("pads",List.of(Map.of("note",36,"device_count",1,"volume",.57)));
        when(api.drumMachine(any())).thenReturn(occupied);
        assertThrows(io.github.march7.bitwigmcp.common.error.BitwigApiException.class,
            ()->DrumKit.build(index,api,controller,args));
        verify(api).getTransportStatus();
        verify(api).drumMachine(new DrumMachineRequest("Test",0,0,new ListPads(null)));
        verifyNoMoreInteractions(api);
        when(api.drumMachine(new DrumMachineRequest("Test",0,0,new ListPads(null)))).thenReturn(Map.of("pads",List.of()));
        when(controller.drumPadSample(any())).thenReturn(Map.of("sample_path",kick.toString()));
        assertEquals(true,DrumKit.build(index,api,controller,args).get("verified"));
        verify(api).drumMachine(new DrumMachineRequest("Test",0,0,new LoadSample(36,kick.toString(),"Drums",false)));
        verify(api).drumMachine(new DrumMachineRequest("Test",0,0,new SetPad(36,"volume",.57)));
    }

    @Test void delayedDrumBankAndAutomaticTrackName() throws Exception {
        var kick=wav("Kick",1,t->tone(80,t));
        var api=mock(BitwigApiFacade.class);
        var controller=mock(ArrangementController.class);
        var empty=Map.<String,Object>of("track_name","Inst 1","devices",List.of());
        when(controller.deviceChains(0)).thenReturn(empty).thenReturn(empty)
            .thenReturn(Map.of("track_name","Drum Machine","devices",List.of("Drum Machine")));
        when(api.getTransportStatus()).thenReturn(Map.of("playing",false,"recording",false));
        when(api.drumMachine(new DrumMachineRequest("Test",0,0,new ListPads(null))))
            .thenThrow(new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                io.github.march7.bitwigmcp.common.error.ErrorCode.DEVICE_NOT_FOUND,"test"))
            .thenReturn(Map.of("pads",List.of()));
        when(api.drumMachine(new DrumMachineRequest("Test",0,0,new ListPads(36))))
            .thenReturn(Map.of("pads",List.of(Map.of("note",36,"device_count",1,"volume",.57))));
        when(controller.drumPadSample(any())).thenReturn(Map.of("sample_path",kick.toString()));
        var result=DrumKit.build(index,api,controller,Map.of("project_name","Test","track_index",0,"dry_run",false,
            "roles",List.of("kick"),"sample_paths",Map.of("kick",kick.toString())));
        assertEquals(true,result.get("verified"));
        verify(api).drumMachine(new DrumMachineRequest("Test",0,null,new Insert()));
        verify(api).drumMachine(new DrumMachineRequest("Test",0,0,new LoadSample(36,kick.toString(),"Drum Machine",false)));
    }
}
