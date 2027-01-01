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

class PolysynthPatchToolTest {
    private final BitwigApiFacade api = mock(BitwigApiFacade.class);
    private final ArrangementController arranger = mock(ArrangementController.class);
    private final StructuredLogger logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "test");

    private boolean fails(String action, Map<String,Object> params) {
        var args = new java.util.HashMap<String,Object>(Map.of("action",action,"track_index",0,"device_index",1));
        args.putAll(params);
        var tool = UtilityDeviceTool.phasePatch(api,arranger,logger,"polysynth_patch");
        assertEquals("polysynth_patch",tool.tool().name());
        return Boolean.TRUE.equals(tool.callHandler().apply(null,
            new McpSchema.CallToolRequest("polysynth_patch",args,null)).isError());
    }

    @Test void readsAndWrites() {
        assertFalse(fails("list",Map.of()));
        verify(arranger).phasePatch("polysynth_patch",null,0,1,"list",Map.of(),null,null,0);
        assertFalse(fails("stack",Map.of("project_name","Test","voices",4)));
        assertFalse(fails("polyphony",Map.of("project_name","Test","voices",32)));
        assertFalse(fails("mode",Map.of("project_name","Test","source","MOD/2/ADSR","polyphonic",false)));
        assertFalse(fails("route",Map.of("project_name","Test","source","CONTENTS/AEG","target","FX/0/id/CONTENTS/CUTOFF","amount",-.25)));
        verify(arranger).phasePatch("polysynth_patch","Test",0,1,"route",Map.of(),"CONTENTS/AEG","FX/0/id/CONTENTS/CUTOFF",-.25);
        assertFalse(fails("set",Map.of("project_name","Test","values",Map.of("CONTENTS/PITCH",0))));
    }

    @Test void checksBoundsAndTransport() {
        for (double n : new double[]{0,1.5,17,Double.NaN})
            assertTrue(fails("stack",Map.of("project_name","Test","voices",n)));
        assertTrue(fails("mode",Map.of("project_name","Test","source","MOD/2/ADSR","polyphonic",1)));
        assertTrue(fails("polyphony",Map.of("project_name","Test","voices",65)));
        assertTrue(fails("route",Map.of("project_name","Test","source","a","target","b","amount",-1.1)));
        assertTrue(fails("route",Map.of("project_name","Test","source","a","target","CONTENTS/F1FREQ","amount",97)));
        assertTrue(fails("set",Map.of("values",Map.of("CONTENTS/PITCH",1))));
        assertTrue(fails("list",Map.of("voices",2)));
        when(api.synthWriteBlocked()).thenReturn(true);
        assertTrue(fails("stack",Map.of("project_name","Test","voices",4)));
        verifyNoInteractions(arranger);
    }
}
