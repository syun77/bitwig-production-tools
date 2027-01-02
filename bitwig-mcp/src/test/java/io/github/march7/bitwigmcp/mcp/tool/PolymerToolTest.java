package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.Polymer;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PolymerToolTest {
    private final BitwigApiFacade api = mock(BitwigApiFacade.class);
    private final ArrangementController arranger = mock(ArrangementController.class);
    private final StructuredLogger logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "test");

    @Test
    void insertRequiresSelectedEmptyInstrument() {
        var tool = UtilityDeviceTool.polymerInsert(api, arranger, logger);
        assertEquals("polymer_insert", tool.tool().name());
        tool.callHandler().apply(null, new McpSchema.CallToolRequest("polymer_insert",
            Map.of("project_name", "Test", "track_index", 2), null));
        verify(api).insertAtCursor(eq("Test"), eq(2), eq("bitwig"), eq(Polymer.ID), eq("Polymer"),
            eq(true), eq(true), any(), eq("polymer_insert"));
    }

    private boolean failed(Map<String, Object> args) {
        var tool = UtilityDeviceTool.polymerParameters(api, arranger, logger);
        assertEquals("polymer_parameters", tool.tool().name());
        return Boolean.TRUE.equals(tool.callHandler().apply(null,
            new McpSchema.CallToolRequest("polymer_parameters", args, null)).isError());
    }

    @Test
    void routesListAndUnitEditsToPolymer() {
        assertFalse(failed(Map.of("action","list","track_index",2,"device_index",1)));
        verify(arranger).polymerParameters(null, 2, 1, Map.of(), false);
        var values = Map.of("REMOTE/3/0/Cutoff", "1.2 kHz");
        assertFalse(failed(Map.of("action","set","track_index",2,"device_index",1,
            "project_name","Test","values",values,"unit","display")));
        verify(arranger).polymerParameters("Test", 2, 1, values, true);
    }

    @Test
    void rejectsUnsafeEditsBeforeDispatch() {
        assertTrue(failed(Map.of("action","set","track_index",0,"device_index",0,
            "values",Map.of("CONTENTS/OUTPUT",0))));
        assertTrue(failed(Map.of("action","set","track_index",0,"device_index",0,
            "project_name","Test","values",Map.of("CONTENTS/OUTPUT",Double.NaN))));
        when(api.synthWriteBlocked()).thenReturn(true);
        assertTrue(failed(Map.of("action","set","track_index",0,"device_index",0,
            "project_name","Test","values",Map.of("CONTENTS/OUTPUT",0))));
        verifyNoInteractions(arranger);
    }

    private boolean patchFailed(Map<String,Object> fields) {
        var args = new java.util.HashMap<>(fields);
        args.put("project_name","Test");
        args.put("track_index",0);
        args.put("device_index",1);
        var tool = UtilityDeviceTool.polymerPatch(api,arranger,logger);
        assertEquals("polymer_patch",tool.tool().name());
        return Boolean.TRUE.equals(tool.callHandler().apply(null,
            new McpSchema.CallToolRequest("polymer_patch",args,null)).isError());
    }

    @Test
    void patchRequiresExplicitActionsAndFiniteDepth() {
        assertTrue(patchFailed(Map.of("action","convert_to_grid")));
        assertTrue(patchFailed(Map.of("action","route","source","s","target","t")));
        assertTrue(patchFailed(Map.of("action","route","source","s","target","t","amount",1.1)));
        assertTrue(patchFailed(Map.of("action","swap","source","s","target","t","amount",0)));
        when(api.synthWriteBlocked()).thenReturn(true);
        assertTrue(patchFailed(Map.of("action","convert_to_grid","confirm",true)));
        verifyNoInteractions(arranger);
    }

    @Test
    void allowsRemovalAndConfirmedConversion() {
        assertFalse(patchFailed(Map.of("action","route","source","s","target","t","amount",0)));
        verify(arranger).polymerPatch("Test",0,1,"route","s","t",0);
        assertFalse(patchFailed(Map.of("action","convert_to_grid","confirm",true)));
        verify(arranger).polymerPatch("Test",0,1,"convert_to_grid",null,null,0);
    }

    @Test
    void dispatchesWaveAndGridEditsWithExplicitPaths() {
        for (var e : Map.of("phase_mode","aligned","unison_model","flat","grid_add_oscillator","Sawtooth").entrySet()) {
            String source=e.getKey().startsWith("grid") ? "GRID/4/Low-pass LD" : "GRID/14/Wavetable";
            assertTrue(patchFailed(Map.of("action",e.getKey(),"source",source)));
            assertFalse(patchFailed(Map.of("action",e.getKey(),"source",source,"target",e.getValue())));
            verify(arranger).polymerPatch("Test",0,1,e.getKey(),source,e.getValue(),0);
        }
    }

    private boolean layerFailed(Map<String,Object> fields) {
        var args=new java.util.HashMap<>(fields);
        args.put("track_index",2);
        args.put("device_index",0);
        var tool=UtilityDeviceTool.polymerLayer(api,arranger,logger);
        return Boolean.TRUE.equals(tool.callHandler().apply(null,
            new McpSchema.CallToolRequest("polymer_layer",args,null)).isError());
    }

    @Test
    void addressesPolymerLayersIndividually() {
        assertFalse(layerFailed(Map.of("action","list","layer_index",1)));
        verify(arranger).polymerLayer(null,2,0,1,"list",Map.of(),null,null,0);
        assertFalse(layerFailed(Map.of("action","modulator","layer_index",0,"project_name","Test","source","lfo")));
        verify(arranger).polymerLayer("Test",2,0,0,"modulator",Map.of(),"lfo",null,0);
        assertFalse(layerFailed(Map.of("action","route","layer_index",0,"project_name","Test","source","s","target","p","amount",1)));
        verify(arranger).polymerLayer("Test",2,0,0,"route",Map.of(),"s","p",1);
    }

    @Test
    void refusesUnscopedAndUnsafeLayerEdits() {
        assertTrue(layerFailed(Map.of("action","list")));
        assertTrue(layerFailed(Map.of("action","list","layer_index",-1)));
        assertTrue(layerFailed(Map.of("action","set","layer_index",0,"values",Map.of("X",1))));
        assertTrue(layerFailed(Map.of("action","set","project_name","Test","layer_index",0,"values",Map.of("X",Double.NaN))));
        assertTrue(layerFailed(Map.of("action","convert_to_grid","project_name","Test","layer_index",0,"confirm",true)));
        when(api.synthWriteBlocked()).thenReturn(true);
        assertTrue(layerFailed(Map.of("action","modulator","project_name","Test","layer_index",0,"source","adsr")));
        verifyNoInteractions(arranger);
    }

    @Test
    void arbitraryPresetNamesAndScopedSearch() {
        var search=UtilityDeviceTool.nativePresetSearch(arranger,logger);
        for (Map<String,Object> args : java.util.List.<Map<String,Object>>of(Map.of(),Map.of("device_uuid","invalid"),
                Map.of("query","Pad","limit",101))) {
            assertTrue(search.callHandler().apply(null,new McpSchema.CallToolRequest("native_preset_search",args,null)).isError());
        }
        verifyNoInteractions(arranger);
        search.callHandler().apply(null,new McpSchema.CallToolRequest("native_preset_search",Map.of("query","Pad"),null));
        verify(arranger).nativePresetSearch("Pad",null,0,20);
        var insert=UtilityDeviceTool.nestedInsert(arranger,logger);
        insert.callHandler().apply(null,new McpSchema.CallToolRequest("device_nested_insert",Map.of(
            "project_name","Lab","track_index",2,"parent_device_index",0,"device_uuid",Polymer.ID,
            "component","LAYER/0","position","end","preset","Additive Pad"),null));
        verify(arranger).insertNestedDevice("Lab",2,0,"LAYER/0",java.util.UUID.fromString(Polymer.ID),false,"Additive Pad");
    }
}
