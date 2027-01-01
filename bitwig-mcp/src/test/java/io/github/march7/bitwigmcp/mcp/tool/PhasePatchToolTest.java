package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PhasePatchToolTest {
    private final BitwigApiFacade api = mock(BitwigApiFacade.class);
    private final ArrangementController arranger = mock(ArrangementController.class);
    private final StructuredLogger logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "test");

    private boolean failed(String name, String action, Map<String,Object> fields) {
        var args = new java.util.HashMap<String,Object>(Map.of("action",action,"track_index",0,"device_index",1));
        args.putAll(fields);
        var tool = UtilityDeviceTool.phasePatch(api,arranger,logger,name);
        assertEquals(name,tool.tool().name());
        return Boolean.TRUE.equals(tool.callHandler().apply(null,
            new McpSchema.CallToolRequest(name,args,null)).isError());
    }

    @Test void depthUsesDegreesOnlyForPhase() {
        var fields = new java.util.HashMap<String,Object>(Map.of("project_name","Test","amount",160,
            "source","MOD/2/Audio Rate/MODSOURCE","target","CONTENTS/PHASE_1"));
        assertFalse(failed("phase4_patch","route",fields));
        fields.put("target","CONTENTS/OUTPUT");
        assertTrue(failed("phase4_patch","route",fields));
    }

    @Test void actionsAndTransport() {
        Map<String,Object> fields = Map.of("project_name","Test","source","XP","target","6,4");
        assertFalse(failed("grid_patch","add",fields));
        assertTrue(failed("phase4_patch","add",fields));
        assertTrue(failed("grid_patch","audio_rate",fields));
        when(api.synthWriteBlocked()).thenReturn(true);
        assertTrue(failed("grid_patch","add",fields));
        assertFalse(failed("phase4_patch","list",Map.of()));
    }
}
