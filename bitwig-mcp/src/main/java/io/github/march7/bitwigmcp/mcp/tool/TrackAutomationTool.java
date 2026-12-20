package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.TrackAutomation;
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

import static io.github.march7.bitwigmcp.common.data.TrackAutomation.OPERATION;

public final class TrackAutomationTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("List, add, update, or delete arranger automation points for track volume, pan, mute, or a main-chain device parameter. "
                + "Positions are absolute quarter-note beats and values are normalized to 0–1.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "parameter":{"type":"string","description":"volume, pan or mute for the mixer, or a path returned by list_parameters for a device"},
                  "device_index":{"type":"integer","minimum":0},
                  "action":{"type":"string","enum":["list","add","update","delete","list_parameters"]},
                  "beat":{"type":"number","minimum":0},
                  "new_beat":{"type":"number","minimum":0},
                  "value":{"type":"number","minimum":0,"maximum":1},
                  "shape":{"type":"string","enum":["linear","hold"]},
                  "curvature":{"type":"number","minimum":-1,"maximum":1}
                },"required":["track_index","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, TrackAutomationTool::validate, arranger::automation)).build();
    }

    private static TrackAutomation validate(Map<String, Object> args, String operation) {
        Double track = number(args, "track_index", 0, Integer.MAX_VALUE);
        if (track == null || track != Math.rint(track)) {
            throw invalid("track_index must be a non-negative integer");
        }
        Double device = number(args, "device_index", 0, Integer.MAX_VALUE);
        if (device != null && device != Math.rint(device)) {
            throw invalid("device_index must be a non-negative integer");
        }
        Integer deviceIndex = device == null ? null : device.intValue();
        String action = String.valueOf(args.get("action"));
        if (action.equals("list_parameters")) {
            if (deviceIndex == null || !args.keySet().equals(Set.of("track_index", "device_index", "action"))) {
                throw invalid("list_parameters accepts only track_index and device_index");
            }
            return new TrackAutomation(track.intValue(), null, deviceIndex, action, null, null, null, null, null);
        }
        if (!Set.of("list", "add", "update", "delete").contains(action)
                || !(args.get("parameter") instanceof String parameter) || parameter.isBlank()
                || (deviceIndex == null && !Set.of("volume", "pan", "mute").contains(parameter))) {
            throw invalid("Choose a supported parameter and action");
        }
        Double beat = number(args, "beat", 0, 1e7);
        Double move = number(args, "new_beat", 0, 1e7);
        Double value = number(args, "value", 0, 1);
        Double curve = number(args, "curvature", -1, 1);
        String shape = args.containsKey("shape") ? String.valueOf(args.get("shape")) : null;
        if (shape != null && !Set.of("linear", "hold").contains(shape)) {
            throw invalid("shape must be linear or hold");
        }
        boolean update = move != null || value != null || curve != null || shape != null;
        if ((!action.equals("list") && beat == null)
                || (action.equals("add") && (value == null || move != null))
                || (action.equals("update") && !update)
                || ((action.equals("delete") || action.equals("list")) && update)) {
            throw invalid("Supply beat for edits, value for add, and at least one changed field for update");
        }
        return new TrackAutomation(track.intValue(), parameter, deviceIndex, action, beat, move, value, shape, curve);
    }

    private static Double number(Map<String, Object> args, String name, double min, double max) {
        if (!args.containsKey(name)) {
            return null;
        }
        if (args.get(name) instanceof Number n && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= min && n.doubleValue() <= max) {
            return n.doubleValue();
        }
        throw invalid(name + " is outside the supported range");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
