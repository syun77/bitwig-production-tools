package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import java.util.Map;
import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.ExternalDeviceTool;
import io.modelcontextprotocol.spec.McpSchema;
import static org.mockito.Mockito.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class PluginGuardTest {
    final Object project = new Object(), track = new Object(), device = new Object();
    final SynthParameters.Raw raw = new SynthParameters.Raw("Cutoff", .25);
    final PluginGuard.Ticket ticket = new PluginGuard.Ticket(new SynthEdits.Address("Test",0,0),
        new SynthEdits.Identity(project,track,device),"path",raw,0);
    SynthParameters scan(Object p,Object t,Object d,SynthParameters.Raw value) {
        return new SynthParameters(p,t,d,Map.of("path",value),Map.of(),Map.of(), "clap:test");
    }

    @Test void onlyTheOriginalObjectsAndValueMatch() {
        var same = scan(project,track,device,raw);
        ticket.check(same,.25,1);
        assertThrows(BitwigApiException.class, () -> ticket.check(same,.2,1));
        assertThrows(BitwigApiException.class, () -> ticket.check(same,.25,TimeUnit.MINUTES.toNanos(5)));
        for (var stale : java.util.List.of(scan(new Object(),track,device,raw),
                scan(project,new Object(),device,raw), scan(project,track,new Object(),raw),
                scan(project,track,device,new SynthParameters.Raw("Other",.25)),
                scan(project,track,device,new SynthParameters.Raw("Cutoff",.26))))
            assertThrows(BitwigApiException.class, () -> ticket.check(stale,.25,1));
    }

    @Test void missingTicketOrInvalidValueNeverTouchesHost() {
        var guard = new PluginGuard(null,null);
        for (double x : new double[]{.25,.4,-1,2,Double.NaN})
            assertThrows(BitwigApiException.class, () -> guard.set("unknown",.25,x));
    }

    @Test void handlersUseTheBoundPathAndRejectWrongTypes() {
        var guard = mock(PluginGuard.class);
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "guard");
        var status = ExternalDeviceTool.status(guard, logger);
        var set = ExternalDeviceTool.checkedSet(guard, logger);
        when(guard.status("Test",0,1,"path")).thenReturn(Map.of("target_id","test","value",.25));
        when(guard.set("test",.25,.75)).thenReturn(Map.of("status","verified"));
        var read = new McpSchema.CallToolRequest("plugin_status",
            Map.of("project_name","Test","track_index",0,"device_index",1,"parameter","path"),null);
        assertFalse(Boolean.TRUE.equals(status.callHandler().apply(null,read).isError()));
        var write = new McpSchema.CallToolRequest("plugin_set_checked",
            Map.of("target_id","test","from",.25,"to",.75),null);
        assertFalse(Boolean.TRUE.equals(set.callHandler().apply(null,write).isError()));
        for (Map<String,Object> fields : java.util.List.<Map<String,Object>>of(
                Map.of("target_id","test","from","0.25","to",.75),
                Map.of("target_id","test","from",.25,"to",.75,"parameter","other"))) {
            var bad = new McpSchema.CallToolRequest("plugin_set_checked",fields,null);
            assertTrue(set.callHandler().apply(null,bad).isError());
        }
        verify(guard).status("Test",0,1,"path");
        verify(guard).set("test",.25,.75);
        verifyNoMoreInteractions(guard);
    }
}
