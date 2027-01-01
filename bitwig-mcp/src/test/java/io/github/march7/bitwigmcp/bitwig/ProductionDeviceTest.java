package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.*;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.tool.UtilityDeviceTool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductionDeviceTest {
    private final ControllerHost host = mock(ControllerHost.class);
    private final StructuredLogger logger = new StructuredLogger(new Logger(host), "test");
    private final BitwigApiFacade api = mock(BitwigApiFacade.class, CALLS_REAL_METHODS);
    private final Track track = mock(Track.class, RETURNS_DEEP_STUBS);
    private final CursorTrack cursor = mock(CursorTrack.class, RETURNS_DEEP_STUBS);

    private void bind(String field, Object value) throws Exception {
        var target = BitwigApiFacade.class.getDeclaredField(field);
        target.setAccessible(true);
        target.set(api, value);
    }

    private void prepare() throws Exception {
        Application app = mock(Application.class, RETURNS_DEEP_STUBS);
        when(app.projectName().get()).thenReturn("Test");
        TrackBank bank = mock(TrackBank.class);
        when(bank.getSizeOfBank()).thenReturn(2);
        when(bank.getItemAt(0)).thenReturn(track);
        when(track.name().get()).thenReturn("Inst 1");
        when(track.channelId().get()).thenReturn("channel-one");
        when(track.exists().get()).thenReturn(true);
        when(cursor.channelId().get()).thenReturn("other");
        doAnswer(inv -> { inv.getArgument(0, Runnable.class).run(); return null; })
            .when(host).scheduleTask(any(Runnable.class), anyLong());
        bind("application", app);
        bind("host", host);
        bind("trackBank", bank);
        bind("trackDeviceBanks", List.of());
        bind("cursorTrack", cursor);
    }

    @Test void mixerReadsOneBankTaskWithoutLauncherOrDeviceScans() throws Exception {
        prepare();
        when(track.trackType().get()).thenReturn("Instrument");
        when(track.volume().displayedValue().get()).thenReturn("-3 dB");
        var result = api.mixerInspect("Test", List.of(0), false, false);
        assertEquals(1,result.get("track_count"));
        var row = (Map<?,?>)((List<?>)result.get("tracks")).getFirst();
        assertEquals("-3 dB",row.get("volume_str"));
        assertFalse(row.containsKey("clips") || row.containsKey("sends") || row.containsKey("devices"));
        verify(track,never()).clipLauncherSlotBank();
        verify(track,never()).sendBank();
        verify(host,times(1)).scheduleTask(any(Runnable.class),anyLong());
    }

    @Test void mixerRejectsDuplicateIndicesAndUsesAllByDefault() {
        var facade = mock(BitwigApiFacade.class);
        var tool = UtilityDeviceTool.mixerInspect(facade,logger);
        var bad = new McpSchema.CallToolRequest("mixer_inspect",Map.of("project_name","Test","tracks",List.of(1,1)),null);
        assertTrue(tool.callHandler().apply(null,bad).isError());
        verifyNoInteractions(facade);
        var good = new McpSchema.CallToolRequest("mixer_inspect",Map.of("project_name","Test"),null);
        assertFalse(Boolean.TRUE.equals(tool.callHandler().apply(null,good).isError()));
        verify(facade).mixerInspect("Test",List.of(),true,false);
    }

    @Test void timeoutDoesNotRepeatInsertion() {
        var facade = mock(BitwigApiFacade.class);
        var controller = mock(ArrangementController.class);
        var tool = UtilityDeviceTool.deviceInsert(facade,controller,logger);
        when(facade.insertAtCursor(eq("Test"),eq(0),eq("clap"),eq("test.id"),eq("Test"),eq(false),
            eq(false),any(),eq("device_insert"))).thenReturn(Map.of("verified",true,"device_index",2));
        when(controller.awaitPlugin(eq("Test"),eq(0),eq(2),eq("clap:test.id"),anyLong()))
            .thenReturn(Map.of("ready",false,"parameter_count",0));
        var args = new java.util.HashMap<String,Object>(Map.of("project_name","Test","track_index",0,
            "format","clap","id","test.id","expected_name","Test","wait_ready",true,"timeout_ms",0));
        assertTrue(tool.callHandler().apply(null,new McpSchema.CallToolRequest("device_insert",args,null)).isError());
        verifyNoInteractions(facade);
        args.put("timeout_ms",100);
        var result = tool.callHandler().apply(null,new McpSchema.CallToolRequest("device_insert",args,null));
        assertFalse(Boolean.TRUE.equals(result.isError()));
        assertTrue(((McpSchema.TextContent)result.content().getFirst()).text().contains("\"ready\":false"));
        verify(facade,times(1)).insertAtCursor(anyString(),anyInt(),anyString(),anyString(),anyString(),
            anyBoolean(),anyBoolean(),any(),anyString());
    }

    @Test void readbackWaitsForTheBankAndReturnsVerifiedVolume() throws Exception {
        prepare();
        when(track.volume().value().get()).thenReturn(.79, .56);
        when(track.volume().displayedValue().get()).thenReturn("-9.1 dB");
        var result = api.changeTrack(new ProjectObjectChange("Test", 0, new ProjectObjectChange.TrackLevel("volume", .56)));
        verify(track.volume()).setImmediately(.56);
        assertEquals(.56, result.get("value"));
        assertEquals(true, result.get("verified"));
    }

    @Test void verificationDoesNotFollowAnotherChannel() throws Exception {
        prepare();
        when(track.channelId().get()).thenReturn("one", "two");
        assertThrows(BitwigApiException.class, () -> api.changeTrack(new ProjectObjectChange("Test", 0,
            new ProjectObjectChange.TrackLevel("pan", .42))));
    }

    @Test void nonSelectedTrackCanBeRenamedByFirstInstrument() throws Exception {
        prepare();
        when(track.name().get()).thenReturn("Inst 1", "Inst 1", "Inst 1", "DENS8");
        var reads = new AtomicInteger();
        var result = api.insertAtCursor("Test", 0, "vst3", "1234", "DENS8", false, false,
            i -> reads.getAndIncrement() == 0 ? Map.of("track_name","Inst 1","devices",List.of())
                : Map.of("track_name","DENS8","devices",List.of(Map.of("name","DENS8"))), "device_insert");
        assertEquals(true, result.get("verified"));
        verify(track.endOfDeviceChainInsertionPoint()).insertVST3Device("1234");
        verify(track, never()).selectInEditor();
    }

    @Test void rejectsWrongTrackBeforeInsertion() throws Exception {
        prepare();
        assertThrows(BitwigApiException.class, () -> api.insertAtCursor("Test", 0, "clap", "id", "Name", false,
            false, i -> Map.of("track_name","Moved","devices",List.of()), "device_insert"));
        verify(track, never()).endOfDeviceChainInsertionPoint();
    }

    @Test void invalidSecondDeviceDoesNotInsertFirst() {
        var facade = mock(BitwigApiFacade.class);
        var tool = UtilityDeviceTool.deviceInsert(facade, mock(ArrangementController.class), logger);
        var request = new McpSchema.CallToolRequest("device_insert", Map.of("project_name","Test","track_index",0,
            "devices",List.of(Map.of("format","clap","id","test.id","expected_name","Test"),
                Map.of("format","bitwig","id","bad","expected_name","Wrong"))),null);
        assertTrue(tool.callHandler().apply(null,request).isError());
        verifyNoInteractions(facade);
    }

    @Test void nativeWriteGuardsAndDisplayUnits() {
        var facade = mock(BitwigApiFacade.class);
        var controller = mock(ArrangementController.class);
        var tool = UtilityDeviceTool.nativeParameters(facade, controller, logger);
        Map<String,Double> values = Map.of("CONTENTS/MIX",15.5);
        var request = new McpSchema.CallToolRequest("native_device_parameters", Map.of("action","set",
            "project_name","Test","track_index",0,"device_index",2,"values",values,"unit","display"),null);
        when(facade.synthWriteBlocked()).thenReturn(true,false);
        assertTrue(tool.callHandler().apply(null,request).isError());
        verifyNoInteractions(controller);
        assertFalse(Boolean.TRUE.equals(tool.callHandler().apply(null,request).isError()));
        verify(controller).nativeParameters("Test",0,2,values,true);
    }

    @Test void indexValuesAreDeclaredIdsNotArrayOffsets() {
        var p = new BitwigNativeParameter(null,false,1,16,Map.of(1,"one",16,"sixteen"));
        assertTrue(p.accepts(16));
        assertFalse(p.accepts(0));
        assertFalse(p.accepts(2));
        assertFalse(p.accepts(1.5));
        assertFalse(p.accepts(Double.NaN));
    }
}
