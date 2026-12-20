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
            .description("Rename, delete, move, duplicate, alias, make unique, shorten, split or set the loop of an arranger audio or note clip.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "clip_start_beat":{"type":"number","minimum":0,"description":"Exact clip start at a zero-based quarter-note beat"},
                  "action":{"type":"string","enum":["rename","delete","move","duplicate","alias","make_unique","trim","split","loop"]},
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

    public static McpServerFeatures.SyncToolSpecification launcherAlias(ArrangementController arranger, StructuredLogger logger) {
        String operation = "launcher_clip_alias";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Create a pattern-sharing alias in an empty Launcher slot on the same track, or make a clip unique.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "scene_index":{"type":"integer","minimum":0},
                  "action":{"type":"string","enum":["alias","make_unique"]},
                  "target_scene_index":{"type":"integer","minimum":0}
                },"required":["track_index","scene_index","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, (args, name) -> {
                    Object action = args.get("action");
                    if (!("alias".equals(action) || "make_unique".equals(action))
                            || "alias".equals(action) != args.containsKey("target_scene_index")) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, name,
                            "Specify target_scene_index for alias only");
                    }
                    int track = launcherIndex(args, "track_index", name);
                    int scene = launcherIndex(args, "scene_index", name);
                    Integer target = args.containsKey("target_scene_index")
                        ? launcherIndex(args, "target_scene_index", name) : null;
                    return new LauncherAlias(track, scene, target);
                }, arranger::launcherAlias)).build();
    }

    public static McpServerFeatures.SyncToolSpecification attributes(ArrangementController arranger, StructuredLogger logger) {
        String operation = ArrangerClipChange.ATTRIBUTES;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Read or set clip properties in the Arranger or Clip Launcher. Omit changes to read only.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "clip_start_beat":{"type":"number","minimum":0},
                  "scene_index":{"type":"integer","minimum":0},
                  "name":{"type":"string","minLength":1},
                  "color":{"type":"string","pattern":"^#[0-9a-fA-F]{6}$"},
                  "muted":{"type":"boolean"},
                  "play_start_offset_beats":{"type":"number","minimum":0},
                  "loop_enabled":{"type":"boolean"},
                  "loop_start_beat":{"type":"number","minimum":0},
                  "loop_duration_beats":{"type":"number","exclusiveMinimum":0},
                  "use_loop_start_for_quantization":{"type":"boolean"}
                },"required":["track_index"],"oneOf":[{"required":["clip_start_beat"]},{"required":["scene_index"]}]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, ArrangerClipTool::attributeRequest, arranger::clipAttributes)).build();
    }

    private static Attributes attributeRequest(Map<String, Object> args, String operation) {
        var allowed = Set.of("track_index", "clip_start_beat", "scene_index", "name", "color", "muted",
            "play_start_offset_beats", "loop_enabled", "loop_start_beat", "loop_duration_beats",
            "use_loop_start_for_quantization");
        if (!allowed.containsAll(args.keySet()) || args.containsKey("clip_start_beat") == args.containsKey("scene_index")) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Specify exactly one clip locator and valid attribute names");
        }
        String name = attributeString(args, "name", operation);
        String color = attributeString(args, "color", operation);
        if (color != null && !color.matches("#[0-9a-fA-F]{6}")) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "color must be #RRGGBB");
        }
        Double duration = attributeBeat(args, "loop_duration_beats", operation);
        if (duration != null && duration == 0) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "loop_duration_beats must be positive");
        }
        return new Attributes(launcherIndex(args, "track_index", operation), attributeBeat(args, "clip_start_beat", operation),
            args.containsKey("scene_index") ? launcherIndex(args, "scene_index", operation) : null,
            name, color, attributeFlag(args, "muted", operation), attributeBeat(args, "play_start_offset_beats", operation),
            attributeFlag(args, "loop_enabled", operation), attributeBeat(args, "loop_start_beat", operation), duration,
            attributeFlag(args, "use_loop_start_for_quantization", operation));
    }

    private static String attributeString(Map<String, Object> args, String key, String operation) {
        if (!args.containsKey(key)) return null;
        if (args.get(key) instanceof String value && !value.isBlank()) return value;
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, key + " must be a non-blank string");
    }

    private static Double attributeBeat(Map<String, Object> args, String key, String operation) {
        if (!args.containsKey(key)) return null;
        if (args.get(key) instanceof Number value && Double.isFinite(value.doubleValue()) && value.doubleValue() >= 0) {
            return value.doubleValue();
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, key + " must be a finite non-negative beat");
    }

    private static Boolean attributeFlag(Map<String, Object> args, String key, String operation) {
        if (!args.containsKey(key)) return null;
        if (args.get(key) instanceof Boolean value) return value;
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, key + " must be a boolean");
    }

    private static int launcherIndex(Map<String, Object> args, String field, String operation) {
        if (args.get(field) instanceof Number value && value.doubleValue() >= 0
                && value.doubleValue() == value.intValue()) {
            return value.intValue();
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, field + " must be a non-negative integer");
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
            case "make_unique" -> {
                fields(args);
                yield new MakeUnique();
            }
            case "move", "duplicate", "alias" -> {
                fields(args, "target_track_index", "start_beat");
                int target = args.containsKey("target_track_index") ? index(args, "target_track_index") : track;
                yield new Place(target, number(args, "start_beat"), Placement.valueOf(((String) args.get("action")).toUpperCase(java.util.Locale.ROOT)));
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
