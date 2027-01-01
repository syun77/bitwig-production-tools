package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import io.github.march7.bitwigmcp.features.ArrangementController;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

public final class ProjectObjectTool {
    public static List<McpServerFeatures.SyncToolSpecification> specifications(BitwigApiFacade api, ArrangementController arranger, StructuredLogger logger) {
        return List.of(
            tool(ProjectObjectChange.TRACK, "Rename, duplicate, delete or move a track, or set mute, solo, arm, normalized volume or normalized pan.", """
                "action":{"type":"string","enum":["rename","duplicate","delete","move","mute","solo","arm","volume","pan"]},
                "name":{"type":"string"},
                "enabled":{"type":"boolean"},
                "value":{"oneOf":[{"type":"number","minimum":0,"maximum":1},{"type":"string"}],"description":"Normalized 0..1 or -6 dB, 12% R, 8% L."},
                "anchor_track_index":{"type":"integer","minimum":0},
                "placement":{"type":"string","enum":["before","after","inside"]}
                """, request -> request.action() instanceof MoveTrack move
                    ? arranger.moveTrack(request, move)
                    : request.action() instanceof MixerLevel level
                        ? arranger.mixerLevel(api,request.projectName(),request.trackIndex(),level.control(),level.value())
                        : api.changeTrack(request), logger),
            tool(ProjectObjectChange.DEVICE, "Bypass or enable a device, delete or reorder it, or select its MCP remote-control page, or inspect or load its resource.", """
                "action":{"type":"string","enum":["enable","delete","move","select_page","resource_status","load_resource","replace_preset"]},
                "device_index":{"type":"integer","minimum":0},
                "enabled":{"type":"boolean"},
                "anchor_device_index":{"type":"integer","minimum":0},
                "placement":{"type":"string","enum":["before","after"]},
                "page_index":{"type":"integer","minimum":0},
                "preset_path":{"type":"string","minLength":1,"description":"Absolute .bwpreset file to load into the existing device position"},
                "resource_path":{"type":"string","minLength":1,"description":"Absolute path to a sample, multisample, wavetable, or impulse response supported by the target device"}
                """, api::manageDevice, logger),
            tool(ProjectObjectChange.LAUNCHER, "Edit or record at a Launcher slot. Move and duplicate require an empty destination. Stop targets the track only if the specified slot is active.", """
                "action":{"type":"string","enum":["record","stop","delete","move","duplicate","rename","loop","duplicate_content","clear_steps","quantize"]},
                "scene_index":{"type":"integer","minimum":0},
                "target_track_index":{"type":"integer","minimum":0},
                "target_scene_index":{"type":"integer","minimum":0},
                "name":{"type":"string"},
                "start_beat":{"type":"number","minimum":0},
                "end_beat":{"type":"number","exclusiveMinimum":0},
                "grid_beats":{"type":"number","exclusiveMinimum":0,"maximum":64},
                "amount":{"type":"number","exclusiveMinimum":0,"maximum":1},
                "enabled":{"type":"boolean"}
                """, api::manageLauncherClip, logger)
        );
    }

    private static McpServerFeatures.SyncToolSpecification tool(String operation, String description, String fields,
            Function<ProjectObjectChange, Map<String, Object>> handler, StructuredLogger logger) {
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{
              "project_name":{"type":"string"},
              "track_index":{"type":"integer","minimum":0,"description":"Index from list_tracks"},
              %s
            },"required":["project_name","track_index","action"]}
            """.formatted(fields);
        var tool = McpSchema.Tool.builder().name(operation).description(description)
            .inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, ProjectObjectTool::validate, handler::apply)).build();
    }

    private static ProjectObjectChange validate(Map<String, Object> input, String operation) {
        Arguments args = new Arguments(input, operation);
        String name = args.string("project_name");
        int track = args.index("track_index");
        String action = args.string("action");
        Action change = switch (operation) {
            case ProjectObjectChange.TRACK -> track(args, track, action);
            case ProjectObjectChange.DEVICE -> device(args, action);
            case ProjectObjectChange.LAUNCHER -> launcher(args, action);
            default -> throw args.invalid("Unknown operation");
        };
        return new ProjectObjectChange(name, track, change);
    }

    private static Action track(Arguments args, int track, String action) {
        return switch (action) {
            case "rename" -> {
                args.fields("name");
                yield new TrackName(args.string("name"));
            }
            case "mute", "solo", "arm" -> {
                args.fields("enabled");
                yield new TrackSwitch(action, args.flag("enabled"));
            }
            case "volume", "pan" -> {
                args.fields("value");
                if (args.values.get("value") instanceof String raw) {
                    var m=java.util.regex.Pattern.compile("([+-]?(?:[0-9]+[.]?[0-9]*|[.][0-9]+))\\s*(db|%)\\s*([lr]?)",
                        java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw.trim());
                    if (!m.matches()) throw args.invalid("Expected -6 dB or 12% R");
                    double amount=Double.parseDouble(m.group(1));
                    String side=m.group(3);
                    if (action.equals("volume")) {
                        if (!m.group(2).equalsIgnoreCase("db") || !side.isEmpty() || amount< -100 || amount>6)
                            throw args.invalid("Expected -100..6 dB");
                    } else {
                        if (!m.group(2).equals("%") || Math.abs(amount)>100 || !side.isEmpty() && amount<0)
                            throw args.invalid("Expected signed % or 0..100% L/R");
                        amount/=side.equalsIgnoreCase("L")?-100:100;
                    }
                    yield new MixerLevel(action,amount);
                }
                double value = args.number("value");
                if (value > 1) {
                    throw args.invalid("value must be between 0 and 1");
                }
                yield new TrackLevel(action, value);
            }
            case "duplicate", "delete" -> {
                args.fields();
                yield new TrackStructural(action.equals("duplicate"));
            }
            case "move" -> {
                args.fields("anchor_track_index", "placement");
                int anchor = args.index("anchor_track_index");
                if (anchor == track) {
                    throw args.invalid("The track and its move anchor must be different");
                }
                boolean inside = "inside".equals(args.values().get("placement"));
                yield new MoveTrack(anchor, !inside && args.before(), inside);
            }
            default -> throw args.invalid("Unknown track action");
        };
    }

    private static Action device(Arguments args, String action) {
        int device = args.index("device_index");
        return switch (action) {
            case "enable" -> {
                args.fields("device_index", "enabled");
                yield new DeviceEnable(device, args.flag("enabled"));
            }
            case "delete" -> {
                args.fields("device_index");
                yield new DeviceDelete(device);
            }
            case "move" -> {
                args.fields("device_index", "anchor_device_index", "placement");
                int anchor = args.index("anchor_device_index");
                if (anchor == device) {
                    throw args.invalid("The device and its move anchor must be different");
                }
                yield new DeviceMove(device, anchor, args.before());
            }
            case "replace_preset" -> {
                args.fields("device_index", "preset_path");
                try {
                    Path path = Path.of(args.string("preset_path"));
                    if (!path.isAbsolute() || !Files.isRegularFile(path) || !Files.isReadable(path)
                            || !path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".bwpreset")) {
                        throw args.invalid("preset_path must be an absolute path to a readable .bwpreset file");
                    }
                    yield new DevicePreset(device, path.toString());
                } catch (InvalidPathException error) {
                    throw args.invalid("Invalid preset_path");
                }
            }
            case "resource_status" -> {
                args.fields("device_index");
                yield new DeviceResource(device, null);
            }
            case "load_resource" -> {
                args.fields("device_index", "resource_path");
                try {
                    Path path = Path.of(args.string("resource_path"));
                    if (!path.isAbsolute() || !Files.isRegularFile(path) || !Files.isReadable(path)) {
                        throw args.invalid("resource_path must be an absolute path to a readable file");
                    }
                    yield new DeviceResource(device, path.toString());
                } catch (InvalidPathException error) {
                    throw args.invalid("Invalid resource_path");
                }
            }
            case "select_page" -> {
                args.fields("device_index", "page_index");
                yield new DevicePage(device, args.index("page_index"));
            }
            default -> throw args.invalid("Unknown device action");
        };
    }

    private static Action launcher(Arguments args, String action) {
        int scene = args.index("scene_index");
        return switch (action) {
            case "move", "duplicate" -> {
                args.fields("scene_index", "target_track_index", "target_scene_index");
                yield new LauncherCopy(scene, args.index("target_track_index"), args.index("target_scene_index"), action.equals("move"));
            }
            case "rename" -> {
                args.fields("scene_index", "name");
                yield new LauncherRename(scene, args.string("name"));
            }
            case "record", "stop", "delete", "duplicate_content", "clear_steps" -> {
                args.fields("scene_index");
                yield new LauncherAction(scene, action);
            }
            case "quantize" -> {
                args.fields("scene_index", "grid_beats", "amount");
                double grid = args.number("grid_beats");
                double amount = args.values().containsKey("amount") ? args.number("amount") : 1;
                if (grid < 1.0 / 960 || grid > 64 || amount <= 0 || amount > 1) {
                    throw args.invalid("grid_beats must be between 1/960 and 64 and amount must be in (0, 1]");
                }
                yield new LauncherQuantize(scene, amount, grid);
            }
            case "loop" -> {
                args.fields("scene_index", "start_beat", "end_beat", "enabled");
                Map<String, Object> input = args.values();
                Double start = input.containsKey("start_beat") ? args.number("start_beat") : null;
                Double end = input.containsKey("end_beat") ? args.number("end_beat") : null;
                Boolean enabled = input.containsKey("enabled") ? args.flag("enabled") : null;
                if ((start == null) != (end == null) || (start != null && end <= start)
                        || (start == null && enabled == null)) {
                    throw args.invalid("Specify both loop bounds in ascending order, enabled, or both");
                }
                yield new LauncherLoop(scene, start, start == null ? null : end - start, enabled);
            }
            default -> throw args.invalid("Unknown Launcher clip action");
        };
    }

    private record Arguments(Map<String, Object> values, String operation) {
        String string(String name) {
            if (values.get(name) instanceof String s && !s.isBlank()) {
                return s;
            }
            throw invalid(name + " must be a non-blank string");
        }

        boolean flag(String name) {
            if (values.get(name) instanceof Boolean flag) {
                return flag;
            }
            throw invalid(name + " must be a boolean");
        }

        double number(String name) {
            if (values.get(name) instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() >= 0) {
                return n.doubleValue();
            }
            throw invalid(name + " must be a finite non-negative number");
        }

        int index(String name) {
            double n = number(name);
            if (n > Integer.MAX_VALUE || n != Math.rint(n)) {
                throw invalid(name + " must be a non-negative integer");
            }
            return (int) n;
        }

        boolean before() {
            return switch (string("placement")) {
                case "before" -> true;
                case "after" -> false;
                default -> throw invalid("placement must be before or after");
            };
        }

        void fields(String... specific) {
            Set<String> allowed = Set.of(specific);
            Set<String> common = Set.of("project_name", "track_index", "action");
            for (String key : values.keySet()) {
                if (!common.contains(key) && !allowed.contains(key)) {
                    throw invalid("Unsupported argument for this action: " + key);
                }
            }
        }

        BitwigApiException invalid(String message) {
            return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
        }
    }
}
