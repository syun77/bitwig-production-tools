package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import io.github.march7.bitwigmcp.common.data.AutomationClipRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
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

    public static McpServerFeatures.SyncToolSpecification clips(ArrangementController arranger, StructuredLogger logger) {
        String operation = AutomationClipRequest.OPERATION;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("List, create, alias, make unique, replace pattern points, or delete arranger volume or pan automation clips.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "parameter":{"type":"string","enum":["volume","pan"]},
                  "action":{"type":"string","enum":["list","create","replace_points","delete","alias","make_unique"]},
                  "start_beat":{"type":"number","minimum":0},
                  "duration_beats":{"type":"number","exclusiveMinimum":0},
                  "target_start_beat":{"type":"number","minimum":0,"description":"Destination beat for alias"},
                  "name":{"type":"string","minLength":1},
                  "points":{"type":"array","maxItems":4096,"items":{"type":"object","additionalProperties":false,
                    "properties":{"beat":{"type":"number","minimum":0},"value":{"type":"number","minimum":0,"maximum":1},
                      "shape":{"type":"string","enum":["linear","hold"]},"curvature":{"type":"number","minimum":-1,"maximum":1}},
                    "required":["beat","value"]}}
                },"required":["track_index","parameter","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, TrackAutomationTool::clipRequest, arranger::automationClip)).build();
    }

    private static AutomationClipRequest clipRequest(Map<String, Object> args, String operation) {
        String action = String.valueOf(args.get("action"));
        String parameter = String.valueOf(args.get("parameter"));
        double track = clipNumber(args.get("track_index"), "track_index", 0, Integer.MAX_VALUE);
        Double start = args.containsKey("start_beat") ? clipNumber(args.get("start_beat"), "start_beat", 0, 1e7) : null;
        Double duration = args.containsKey("duration_beats") ? clipNumber(args.get("duration_beats"), "duration_beats", 0, 1e7) : null;
        Double target = args.containsKey("target_start_beat") ? clipNumber(args.get("target_start_beat"), "target_start_beat", 0, 1e7) : null;
        boolean list = action.equals("list");
        boolean create = action.equals("create");
        boolean replace = action.equals("replace_points");
        String name = args.get("name") instanceof String text && !text.isBlank() ? text : null;
        if (!Set.of("volume", "pan").contains(parameter)
                || !Set.of("list", "create", "replace_points", "delete", "alias", "make_unique").contains(action)
                || !Set.of("track_index", "parameter", "action", "start_beat", "duration_beats", "target_start_beat", "name", "points").containsAll(args.keySet())
                || track != Math.rint(track) || list == (start != null)
                || action.equals("alias") != (target != null)
                || create != (duration != null) || (duration != null && duration <= 0)
                || (start != null && duration != null && start + duration > 1e7)
                || (args.containsKey("name") && (!create || name == null))
                || (create || replace) != args.containsKey("points")) {
            throw clipInvalid("Supply start_beat for edits, target_start_beat for alias, duration_beats for create, and points for create or replace_points");
        }
        List<AutomationClipRequest.Point> points = new ArrayList<>();
        if (args.containsKey("points")) {
            if (!(args.get("points") instanceof List<?> entries) || entries.size() > 4096) {
                throw clipInvalid("points must contain at most 4096 entries");
            }
            for (Object entry : entries) {
                if (!(entry instanceof Map<?, ?> fields) || !Set.of("beat", "value", "shape", "curvature").containsAll(fields.keySet())) {
                    throw clipInvalid("Each point requires a beat and a normalized value");
                }
                double beat = clipNumber(fields.get("beat"), "beat", 0, 1e7);
                double value = clipNumber(fields.get("value"), "value", 0, 1);
                String shape = fields.containsKey("shape") ? String.valueOf(fields.get("shape")) : "linear";
                if (!Set.of("linear", "hold").contains(shape)) throw clipInvalid("shape must be linear or hold");
                double curvature = fields.containsKey("curvature") ? clipNumber(fields.get("curvature"), "curvature", -1, 1) : 0;
                points.add(new AutomationClipRequest.Point(beat, value, shape, curvature));
            }
        }
        return new AutomationClipRequest((int) track, parameter, action, start, duration, target, name, List.copyOf(points));
    }

    private static double clipNumber(Object value, String name, double min, double max) {
        if (value instanceof Number n && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= min && n.doubleValue() <= max) {
            return n.doubleValue();
        }
        throw clipInvalid(name + " is outside the supported range");
    }

    private static BitwigApiException clipInvalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, AutomationClipRequest.OPERATION, message);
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
