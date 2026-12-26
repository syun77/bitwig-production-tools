package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigDrumPadSample;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.features.samples.SampleIndex;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SampleLoadToolTest {
    @TempDir Path temp;
    SampleIndex index;
    BitwigApiFacade api;
    ArrangementController arranger;
    Path a, b, manifest;

    @BeforeEach void setup() throws Exception {
        temp = temp.toRealPath();
        api = mock(BitwigApiFacade.class);
        arranger = mock(ArrangementController.class);
        index = new SampleIndex(temp.resolve("index.sqlite3"));
        var folder = Files.createDirectory(temp.resolve("Sounds"));
        a = Files.write(folder.resolve("A.mp3"), new byte[]{1});
        b = Files.write(folder.resolve("B.mp3"), new byte[]{2});
        index.register(folder, null);
        manifest = Files.createDirectories(temp.resolve("sample-audition-batches/batch")).resolve("manifest.json");
        Files.writeString(manifest, JsonMapper.shared().writeValueAsString(Map.of(
            "manifest_path", manifest.toString(), "segments", List.of(
                Map.of("position", 1, "absolute_path", a.toString()),
                Map.of("position", 2, "absolute_path", b.toString()),
                Map.of("position", 3, "absolute_path", a.toString())))));
    }

    private Map<String,Object> args(String target) {
        return new HashMap<>(Map.of("project_name", "Test", "target", target, "track_name", "Drums",
            "track_index", 2, "device_index", 1, "absolute_path", a.toString()));
    }

    @Test void numberedAuditionRoutesOriginalToMainSampler() throws Exception {
        var params = args("sampler");
        params.remove("absolute_path");
        params.put("manifest_path", manifest.toString());
        params.put("position", 2);
        var request = new BitwigDrumPadSample.Request(2, 1, null, 0, "Test", b, "Drums", false, false);
        when(arranger.drumPadSample(request)).thenReturn(Map.of("sample_path", b.toString(), "changed", true));
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "sample-test");
        var result = SampleLoadTool.specification(index, api, arranger, logger).callHandler().apply(null,
            new McpSchema.CallToolRequest("sample_load", params, null));
        assertFalse(result.isError());
        var data = JsonMapper.shared().readTree(((McpSchema.TextContent)result.content().getFirst()).text()).get("data");
        assertEquals("loaded", data.get("status").asString());
        assertEquals(b.toString(), data.get("absolute_path").asString());
        assertEquals(2, data.get("position").asInt());
        verify(arranger).drumPadSample(request);
        verifyNoInteractions(api);
        assertEquals(a, index.source(null, manifest, 3));
    }

    @Test void guardedPadRejectsSelectionChangeBeforeWriting() throws Exception {
        var params = args("drum_pad");
        params.put("note", 36);
        params.put("source_stamp", SampleIndex.sourceStamp(a));
        params.put("source_path", a.toString());
        params.put("chain_id", "selected");
        when(api.selectedInstrumentIndex()).thenReturn(2, 3);
        when(api.getSelectedTrackInfo()).thenReturn(Map.of("name", "Drums"));
        when(api.getProjectName()).thenReturn("Test");
        when(api.getTrackBankSize()).thenReturn(3);
        when(api.getTrackNameByIndex(2)).thenReturn("Drums");
        when(arranger.sampleTargets(api)).thenReturn(Map.of("targets", List.of(params)));
        when(api.drumMachine(any())).thenAnswer(invocation -> {
            DrumMachineRequest request = invocation.getArgument(0);
            ((DrumMachineRequest.LoadSample)request.action()).guard().run();
            fail("Selection changed");
            return null;
        });
        assertThrows(BitwigApiException.class, () -> SampleLoadTool.run(index, api, arranger, params));
        verify(api).drumMachine(any());
    }

    @Test void guardedLoadRejectsChangedManifest() {
        var params = args("sampler");
        params.put("chain_id", "selected");
        params.put("source_path", b.toString());
        params.put("source_stamp", "changed");
        assertThrows(BitwigApiException.class, () -> SampleLoadTool.run(index, api, arranger, params));
        verifyNoInteractions(api, arranger);
    }

    @Test void emptyPadAndExistingPadUseDifferentRoutes() {
        var params = args("drum_pad");
        params.put("note", 36);
        var pad = new DrumMachineRequest("Test", 2, 1, new DrumMachineRequest.LoadSample(36, a.toString(), "Drums", false));
        when(api.drumMachine(pad)).thenReturn(Map.of("requested", true));
        assertEquals("requested", SampleLoadTool.run(index, api, arranger, params).get("status"));
        verify(api).drumMachine(pad);
        verifyNoInteractions(arranger);
        params.put("target", "pad_sampler");
        params.put("sampler_index", 3);
        params.put("replace", true);
        params.put("dry_run", true);
        assertEquals("validated", SampleLoadTool.run(index, api, arranger, params).get("status"));
        verify(arranger).drumPadSample(new BitwigDrumPadSample.Request(2, 1, 36, 3, "Test", a, "Drums", true, true));
        verifyNoMoreInteractions(api);
    }

    @Test void rejectsAmbiguousStaleAndUnindexedSourcesBeforeCallingBitwig() throws Exception {
        for (var extra : List.<Map<String,Object>>of(Map.of("note", 36), Map.of("project_name", ""),
                Map.of("track_name", " "), Map.of("device_index", -1), Map.of("replace", "true"),
                Map.of("track_index", 0.5), Map.of("position", 1), Map.of("sampler_index", 1),
                Map.of("target", "drum_pad"), Map.of("target", "pad_sampler", "note", 128),
                Map.of("target", "drum_pad", "note", 0, "replace", true),
                Map.of("manifest_path", manifest.toString(), "position", 2),
                Map.of("absolute_path", manifest.toString()), Map.of("target", "other"))) {
            var params = args("sampler");
            params.putAll(extra);
            assertThrows(BitwigApiException.class, () -> SampleLoadTool.run(index, api, arranger, params));
        }
        assertThrows(IllegalArgumentException.class, () -> index.source(null, manifest, 4));
        assertThrows(IllegalArgumentException.class, () -> index.source(null, temp.resolve("manifest.json"), 1));
        Files.write(a, new byte[]{3,4});
        assertThrows(BitwigApiException.class, () -> SampleLoadTool.run(index, api, arranger, args("sampler")));
        verifyNoInteractions(api, arranger);
    }
}
