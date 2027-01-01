package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.SynthTool;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BitwigDens8Test {
    private static Map<String, Object> describe(Map<String, Raw> raw) {
        var scan = new SynthParameters(null, null, null, raw, Map.of(), SynthParameters.index(raw), BitwigDens8.PLUGIN_ID);
        return BitwigDens8.snapshot(new SynthEdits.Address("Test", 1, 2), scan).response();
    }

    @Test void onlyDens8ClassMatches() {
        String id = BitwigDens8.PLUGIN_ID;
        assertNotNull(SynthPlugin.DENS8.identify(id.toLowerCase(Locale.ROOT) + ":1.1.2"));
        for (String other : List.of("DENS8", Phaz6Model.PLUGIN_ID, id + "1",
                "vst3:ABCDEF019182FAEB535354784F425846", "vst3:ABCDEF011234ABCD5068417A446E7338"))
            assertNull(SynthPlugin.DENS8.identify(other));
    }

    @Test void unitsAndBounds() {
        var raw = new LinkedHashMap<String, Raw>();
        for (var s : BitwigDens8.SPECS) {
            raw.put("path/" + s.id(), new Raw(s.label(), .5));
            double[] expected = switch (s.unit()) {
                case "cents" -> new double[]{.1, 30.042516, 60};
                case "Hz" -> new double[]{32.703196, 1046.50226, 33488.07236};
                case "%" -> new double[]{0, 50, 100};
                case "ms" -> {
                    double min = s.id().startsWith("Filter") ? 1 : s.id().equals("AmpEnvRelease") ? 8 : 4;
                    yield new double[]{min, min + (60000-min)/(Math.sqrt(901)+1), 60000};
                }
                default -> throw new AssertionError();
            };
            for (int i=0; i<3; i++) assertEquals(expected[i], s.convert().applyAsDouble(i*.5), 1e-4, s.id());
        }
        var result = describe(Map.copyOf(raw));
        assertEquals(12, ((Map<?, ?>)result.get("values")).size());
        assertEquals(List.of(), result.get("unsupported"));
        assertEquals(true, result.get("editable"));
    }

    @Test void missingDuplicateAndInvalidValuesAreNotGuessed() {
        var result = describe(Map.of("a", new Raw("Filter Cutoff", .5), "b", new Raw(" filter cutoff ", .5),
            "c", new Raw("Amp Env Release", Double.NaN), "d", new Raw("Amp Env Attack", 1.01),
            "e", new Raw("Osc 2 Detune", -.1), "f", new Raw(" Filter Env Amount ", .75)));
        assertEquals(11, ((List<?>) result.get("unsupported")).size());
        assertEquals(Map.of("FilterEnvAmount", Map.of("path", "f", "name", "Filter Env Amount",
            "normalized", .75, "unit", "%", "display_value", 75.0)), result.get("values"));
    }

    @Test void invalidRequestsNeverReadOrWrite() {
        var synth = mock(BitwigDens8.class);
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "dens8");
        var tool = SynthTool.dens8(synth, logger);
        assertEquals("dens8_inspect", tool.tool().name());
        for (var args : List.<Map<String,Object>>of(Map.of(),
                Map.of("project_name", " ", "track_index", 0, "device_index", 0),
                Map.of("project_name", "T", "track_index", -1, "device_index", 0),
                Map.of("project_name", "T", "track_index", 0, "device_index", 0, "include_macros", "true"),
                Map.of("project_name", "T", "track_index", 0, "device_index", 0, "value", 1))) {
            var request = new McpSchema.CallToolRequest("dens8_inspect", args, null);
            assertTrue(tool.callHandler().apply(null, request).isError());
        }
        verifyNoInteractions(synth);
    }
}
