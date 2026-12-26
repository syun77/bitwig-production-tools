package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.PresetSlot;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.PresetTarget;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PresetLoadToolTest {
    @Test void validatesSelectionAndExplicitReplacementBeforeLoading() throws Exception {
        var api = mock(BitwigApiFacade.class);
        var index = mock(PresetIndex.class);
        var file = new PresetIndex.AuditionFile("KORG M1", Path.of("/tmp/Example.bwpreset"), "stamp");
        var id = "7ea67ac6-f90a-4815-86ed-5846a1b8661b";
        when(index.loadFile(id)).thenReturn(file);
        var occupied = new PresetTarget("Test", "abc", 1, "Keys", "Instrument",
            List.of(new PresetSlot("Old", "instrument", "A")), 0, true);
        when(api.selectedPresetTarget(null, null)).thenReturn(occupied);
        var args = new HashMap<String,Object>(Map.of("preset_id", id, "project_name", "Test", "track_index", 1));
        assertThrows(BitwigApiException.class, () -> PresetLoadTool.run(index, api, args));
        args.put("dry_run", true);
        assertEquals(false, PresetLoadTool.run(index, api, args).get("requested"));
        args.put("dry_run", false);
        args.put("replace", true);
        args.put("track_index", 0);
        assertThrows(BitwigApiException.class, () -> PresetLoadTool.run(index, api, args));
        args.put("track_index", 1);
        args.put("project_name", "Wrong");
        assertThrows(BitwigApiException.class, () -> PresetLoadTool.run(index, api, args));
        args.put("project_name", "Test");
        verify(api, never()).selectedPresetTarget(any(), anyString());
        assertEquals(true, PresetLoadTool.run(index, api, args).get("requested"));
        verify(api).selectedPresetTarget(occupied, file.path().toString());
        var empty = new PresetTarget("Test", "abc", 1, "Keys", "Instrument", List.of(), 0, false);
        when(api.selectedPresetTarget(null, null)).thenReturn(empty);
        args.remove("replace");
        PresetLoadTool.run(index, api, args);
        verify(api).selectedPresetTarget(empty, file.path().toString());
    }
}
