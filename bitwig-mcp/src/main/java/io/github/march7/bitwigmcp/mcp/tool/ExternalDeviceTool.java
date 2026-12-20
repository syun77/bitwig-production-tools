package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigPluginParameters;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.Set;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.*;

public final class ExternalDeviceTool {
    public static McpServerFeatures.SyncToolSpecification parameters(ArrangementController arranger, StructuredLogger logger) {
        String operation = BitwigPluginParameters.OPERATION;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("List, read or set parameters exposed by an external plug-in on an arranger track's main device chain. Values are normalized.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0},
                  "parameter":{"type":"string","minLength":1,"description":"Omit to list, or supply a path returned by list"},
                  "value":{"type":"number","minimum":0,"maximum":1,"description":"Supply with parameter to set its value"}
                },"required":["track_index","device_index"],"dependentRequired":{"value":["parameter"]}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, ExternalDeviceTool::pluginRequest, req ->
                    arranger.pluginParameters(req.track(), req.device(), req.parameter(), req.value()))).build();
    }

    public static McpServerFeatures.SyncToolSpecification midi(BitwigApiFacade api, StructuredLogger logger) {
        String operation = "track_send_midi";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Send one live MIDI 1.0 channel message through the addressed track's configured signal path. Does not edit clips.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string","minLength":1},
                  "track_index":{"type":"integer","minimum":0,"description":"Track index from list_tracks"},
                  "status":{"type":"integer","minimum":128,"maximum":239,"description":"MIDI channel status byte including the channel"},
                  "data1":{"type":"integer","minimum":0,"maximum":127},
                  "data2":{"type":"integer","minimum":0,"maximum":127,"description":"Omit for program change and channel pressure"}
                },"required":["project_name","track_index","status","data1"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, ExternalDeviceTool::midiRequest, req ->
                    api.sendTrackMidi(req.project(), req.track(), req.status(), req.data1(), req.data2(), operation))).build();
    }

    private static PluginRequest pluginRequest(Map<String, Object> args, String operation) {
        int track = integer(args, "track_index", 0, Integer.MAX_VALUE, operation);
        int device = integer(args, "device_index", 0, Integer.MAX_VALUE, operation);
        String parameter = args.containsKey("parameter") ? validateRequiredString(args, "parameter", operation) : null;
        Double value = args.containsKey("value") ? validateRequiredDouble(args, "value", operation) : null;
        if (!Set.of("track_index", "device_index", "parameter", "value").containsAll(args.keySet())
                || (value != null && (parameter == null || !Double.isFinite(value) || value < 0 || value > 1))) {
            throw invalid(operation, "Setting a parameter requires its path and a value from 0 to 1");
        }
        return new PluginRequest(track, device, parameter, value);
    }

    private static MidiRequest midiRequest(Map<String, Object> args, String operation) {
        String project = validateRequiredString(args, "project_name", operation);
        int track = integer(args, "track_index", 0, Integer.MAX_VALUE, operation);
        int status = integer(args, "status", 0x80, 0xef, operation);
        int data1 = integer(args, "data1", 0, 127, operation);
        boolean shortMessage = (status & 0xe0) == 0xc0;
        if (!Set.of("project_name", "track_index", "status", "data1", "data2").containsAll(args.keySet())
                || shortMessage == args.containsKey("data2")) {
            throw invalid(operation, "Omit data2 for program change and channel pressure. Other channel messages require data2.");
        }
        int data2 = shortMessage ? 0 : integer(args, "data2", 0, 127, operation);
        return new MidiRequest(project, track, status, data1, data2);
    }

    private static int integer(Map<String, Object> args, String field, int min, int max, String operation) {
        Object value = args.get(field);
        if (value instanceof Number number) {
            double n = number.doubleValue();
            if (n == Math.rint(n) && n >= min && n <= max) return (int) n;
        }
        throw invalid(operation, field + " must be an integer between " + min + " and " + max);
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private record PluginRequest(int track, int device, String parameter, Double value) {}
    private record MidiRequest(String project, int track, int status, int data1, int data2) {}
}
