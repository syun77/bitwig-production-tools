package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangerClipChange;
import io.github.march7.bitwigmcp.common.data.ArrangerClipChange.*;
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

import static io.github.march7.bitwigmcp.common.data.ArrangerClipChange.OPERATION;

public final class ArrangerClipTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Rename, delete, move, duplicate, shorten, split or set the loop of an arranger audio or note clip.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "clip_start_beat":{"type":"number","minimum":0,"description":"Exact clip start at a zero-based quarter-note beat"},
                  "action":{"type":"string","enum":["rename","delete","move","duplicate","trim","split","loop"]},
                  "name":{"type":"string"},
                  "target_track_index":{"type":"integer","minimum":0},
                  "start_beat":{"type":"number","minimum":0},
                  "end_beat":{"type":"number","exclusiveMinimum":0},
                  "split_beat":{"type":"number","minimum":0},
                  "loop_start_beat":{"type":"number","minimum":0,"description":"Loop start relative to clip content"},
                  "loop_duration_beats":{"type":"number","exclusiveMinimum":0},
                  "loop_enabled":{"type":"boolean"}
                },"required":["track_index","clip_start_beat","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, ArrangerClipTool::validate, arranger::manageClip)).build();
    }

    private static ArrangerClipChange validate(Map<String, Object> args, String operation) {
        int track = index(args, "track_index");
        double start = number(args, "clip_start_beat");
        Action action = switch (args.get("action") instanceof String name ? name : "") {
            case "rename" -> {
                fields(args, "name");
                if (!(args.get("name") instanceof String name) || name.isBlank()) {
                    throw invalid("name must be a non-blank string");
                }
                yield new Rename(name);
            }
            case "delete" -> {
                fields(args);
                yield new Delete();
            }
            case "move", "duplicate" -> {
                fields(args, "target_track_index", "start_beat");
                int target = args.containsKey("target_track_index") ? index(args, "target_track_index") : track;
                yield new Place(target, number(args, "start_beat"), args.get("action").equals("duplicate"));
            }
            case "trim" -> {
                fields(args, "start_beat", "end_beat");
                yield new Trim(number(args, "start_beat"), number(args, "end_beat"));
            }
            case "split" -> {
                fields(args, "split_beat");
                yield new Split(number(args, "split_beat"));
            }
            case "loop" -> {
                fields(args, "loop_start_beat", "loop_duration_beats", "loop_enabled");
                Double loopStart = args.containsKey("loop_start_beat") ? number(args, "loop_start_beat") : null;
                Double duration = args.containsKey("loop_duration_beats") ? number(args, "loop_duration_beats") : null;
                Object enabled = args.get("loop_enabled");
                if ((loopStart == null) != (duration == null) || (duration != null && duration <= 0)
                        || (args.containsKey("loop_enabled") && !(enabled instanceof Boolean))
                        || (loopStart == null && enabled == null)) {
                    throw invalid("Specify both loop_start_beat and positive loop_duration_beats, loop_enabled, or both");
                }
                yield new Loop(loopStart, duration, (Boolean) enabled);
            }
            case null, default -> throw invalid("Unknown arranger clip action");
        };
        return new ArrangerClipChange(track, start, action);
    }

    private static void fields(Map<String, Object> args, String... fields) {
        Set<String> allowed = Set.of(fields);
        Set<String> common = Set.of("track_index", "clip_start_beat", "action");
        if (args.keySet().stream().anyMatch(k -> !common.contains(k) && !allowed.contains(k))) {
            throw invalid("Unsupported argument for this clip action");
        }
    }

    private static int index(Map<String, Object> args, String name) {
        double value = number(args, name);
        if (value > Integer.MAX_VALUE || value != Math.rint(value)) {
            throw invalid(name + " must be a non-negative integer");
        }
        return (int) value;
    }

    private static double number(Map<String, Object> args, String name) {
        if (args.get(name) instanceof Number value && Double.isFinite(value.doubleValue()) && value.doubleValue() >= 0) {
            return value.doubleValue();
        }
        throw invalid(name + " must be a finite non-negative number");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
