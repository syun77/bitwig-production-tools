package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.PluginGuard;
import io.github.march7.bitwigmcp.bitwig.BitwigPluginParameters;
import io.github.march7.bitwigmcp.bitwig.BitwigDrumPadSample;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.nio.file.InvalidPathException;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.*;

public final class ExternalDeviceTool {
    public static McpServerFeatures.SyncToolSpecification status(PluginGuard guard, StructuredLogger logger) {
        String op = "plugin_status";
        var tool = McpSchema.Tool.builder().name(op)
            .description("Read external plug-in identity, engine and parameter count. Reports editor state if supported. GUI accessibility is independent. Supply a parameter path for a one-use, five-minute plugin_set_checked target.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string","minLength":1},
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0},
                  "parameter":{"type":"string","minLength":1}
                },"required":["project_name","track_index","device_index"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(op, logger, () -> {
                var a = request.arguments();
                if (a == null || !Set.of("project_name","track_index","device_index","parameter").containsAll(a.keySet()))
                    throw invalid(op, "Invalid status arguments");
                return guard.status(validateRequiredString(a,"project_name",op),
                    integer(a,"track_index",0,Integer.MAX_VALUE,op), integer(a,"device_index",0,Integer.MAX_VALUE,op),
                    a.containsKey("parameter") ? validateRequiredString(a,"parameter",op) : null);
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification checkedSet(PluginGuard guard, StructuredLogger logger) {
        String op = "plugin_set_checked";
        var tool = McpSchema.Tool.builder().name(op)
            .description("Set one normalized parameter while stopped. Use the target_id and exact value from plugin_status. Consumes the target. Reinspect on mismatch or lost response.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "target_id":{"type":"string","minLength":1},
                  "from":{"type":"number","minimum":0,"maximum":1},
                  "to":{"type":"number","minimum":0,"maximum":1}
                },"required":["target_id","from","to"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(op, logger, () -> {
                var a = request.arguments();
                if (a == null || !a.keySet().equals(Set.of("target_id","from","to"))
                        || !(a.get("from") instanceof Number from) || !(a.get("to") instanceof Number to))
                    throw invalid(op, "Expected target_id, from and to");
                return guard.set(validateRequiredString(a,"target_id",op), from.doubleValue(), to.doubleValue());
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification parameters(ArrangementController arranger, StructuredLogger logger) {
        String operation = BitwigPluginParameters.OPERATION;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("List, read or set parameters exposed by an external plug-in on an arranger track's main device chain. Prefer plugin_status and plugin_set_checked for guarded writes. Values are normalized. Target one parameter to retrieve the plug-in display format and advertised choices when available.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0},
                  "parameter":{"type":"string","minLength":1,"description":"Omit to list, or supply a path returned by list"},
                  "value":{"type":"number","minimum":0,"maximum":1,"description":"Supply with parameter to set its value"},
                  "display_values":{"type":"array","maxItems":16,"items":{"type":"number","minimum":0,"maximum":1},
                    "description":"Ask the plug-in to format these normalized values without setting them"}
                },"required":["track_index","device_index"],"dependentRequired":{"value":["parameter"],"display_values":["parameter"]}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, ExternalDeviceTool::pluginRequest, req ->
                    arranger.pluginParameters(req.track(), req.device(), req.parameter(), req.value(), req.displayValues()))).build();
    }

    public static McpServerFeatures.SyncToolSpecification drumPadSample(ArrangementController arranger,
            StructuredLogger logger) {
        String operation = BitwigDrumPadSample.OPERATION;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Read or replace a Single Sampler's existing sample on a Drum Machine pad. Track and main-chain indexes are arranger indexes. The pad chain and Sampler remain in place.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0},
                  "note":{"type":"integer","minimum":0,"maximum":127},
                  "sampler_index":{"type":"integer","minimum":0,"description":"Device index within the pad chain. Defaults to 0."},
                  "project_name":{"type":"string","minLength":1},
                  "sample_path":{"type":"string","minLength":1,"description":"Absolute path to a replacement sample. Omit to read."}
                },"required":["track_index","device_index","note"],"dependentRequired":{"sample_path":["project_name"]}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation,
                request.arguments(), logger, ExternalDeviceTool::padSampleRequest, arranger::drumPadSample)).build();
    }

    private static BitwigDrumPadSample.Request padSampleRequest(Map<String, Object> args, String operation) {
        if (!Set.of("track_index", "device_index", "note", "sampler_index", "project_name", "sample_path")
                .containsAll(args.keySet())) {
            throw invalid(operation, "Unexpected parameter");
        }
        Path path = null;
        String project = null;
        if (args.containsKey("sample_path")) {
            project = validateRequiredString(args, "project_name", operation);
            try {
                path = Path.of(validateRequiredString(args, "sample_path", operation));
            } catch (InvalidPathException e) {
                throw invalid(operation, "sample_path is not a valid path");
            }
        }
        return new BitwigDrumPadSample.Request(
            integer(args, "track_index", 0, Integer.MAX_VALUE, operation),
            integer(args, "device_index", 0, Integer.MAX_VALUE, operation),
            integer(args, "note", 0, 127, operation),
            args.containsKey("sampler_index") ? integer(args, "sampler_index", 0, Integer.MAX_VALUE, operation) : 0,
            project, path);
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
        if (!Set.of("track_index", "device_index", "parameter", "value", "display_values").containsAll(args.keySet())
                || (value != null && (parameter == null || !Double.isFinite(value) || value < 0 || value > 1))) {
            throw invalid(operation, "Setting a parameter requires its path and a value from 0 to 1");
        }
        List<Double> displayValues = new ArrayList<>();
        if (args.containsKey("display_values")) {
            if (parameter == null || !(args.get("display_values") instanceof List<?> values) || values.size() > 16) {
                throw invalid(operation, "display_values requires a parameter path and up to 16 normalized values");
            }
            for (Object raw : values) {
                if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())
                        || number.doubleValue() < 0 || number.doubleValue() > 1) {
                    throw invalid(operation, "Each display_values item must be between 0 and 1");
                }
                displayValues.add(number.doubleValue());
            }
        }
        return new PluginRequest(track, device, parameter, value, List.copyOf(displayValues));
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

    private record PluginRequest(int track, int device, String parameter, Double value, List<Double> displayValues) {}
    private record MidiRequest(String project, int track, int status, int data1, int data2) {}
}
