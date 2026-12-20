package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.CueMarkerChange;
import io.github.march7.bitwigmcp.common.data.TransportChange;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TransportControlTool {
    public static McpServerFeatures.SyncToolSpecification launcherPlayback(BitwigApiFacade facade, StructuredLogger logger) {
        String operation = "launcher_playback";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Read the Launcher playback state, clip progress and loop count of a track or return its playback to the Arranger.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["status","return_to_arrangement"]},
                  "track_index":{"type":"integer","minimum":0,"description":"Index from list_tracks"},
                  "project_name":{"type":"string","minLength":1,"description":"Required for return_to_arrangement"}
                },"required":["action","track_index"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                Object index = args.get("track_index");
                if (!(index instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                        || number.doubleValue() < 0 || number.doubleValue() > Integer.MAX_VALUE) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "track_index must be a non-negative integer");
                }
                if ("status".equals(args.get("action")) && args.keySet().equals(Set.of("action", "track_index"))) {
                    return facade.launcherPlayback(number.intValue(), null, operation);
                }
                if ("return_to_arrangement".equals(args.get("action"))
                        && args.keySet().equals(Set.of("action", "track_index", "project_name"))
                        && args.get("project_name") instanceof String project && !project.isBlank()) {
                    return facade.launcherPlayback(number.intValue(), project, operation);
                }
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Use status or supply project_name to return to the Arranger");
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification transport(
            BitwigApiFacade facade, ArrangementController arranger, StructuredLogger logger) {
        String name = TransportChange.OPERATION;
        var tool = McpSchema.Tool.builder().name(name)
            .description("Seek to an arranger beat or exact cue marker name, set the loop, metronome or punch flags, "
                + "or enable or disable arranger recording. Requires the active project name.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string"},
                  "action":{"type":"string","enum":["seek","loop","metronome","punch","record"]},
                  "beat":{"type":"number","minimum":0,"description":"Absolute zero-based quarter-note beat for seek"},
                  "bar":{"type":"integer","minimum":1,"maximum":1000000,"description":"One-based arranger bar for seek"},
                  "marker_name":{"type":"string","description":"Exact cue marker name for seek"},
                  "start_beat":{"type":"number","minimum":0,"description":"Loop start"},
                  "end_beat":{"type":"number","exclusiveMinimum":0,"description":"Exclusive loop end"},
                  "enabled":{"type":"boolean"},
                  "punch_in":{"type":"boolean"},
                  "punch_out":{"type":"boolean"}
                },"required":["project_name","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(name, request.arguments(),
                logger, (args, operation) -> transportRequest(args, arranger), facade::changeTransport))
            .build();
    }

    private record ScaleRequest(String projectName, String rootNote, String scaleType) {}

    public static McpServerFeatures.SyncToolSpecification globalScale(BitwigApiFacade facade, StructuredLogger logger) {
        String name = "transport_set_global_scale";
        var tool = McpSchema.Tool.builder().name(name)
            .description("Set the active project's global root note and/or scale type using Bitwig's choice labels.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string"},
                  "root_note":{"type":"string","description":"Bitwig root note label, e.g. C or G"},
                  "scale_type":{"type":"string","description":"Bitwig scale label, e.g. Major or Minor"}
                },"required":["project_name"],"anyOf":[{"required":["root_note"]},{"required":["scale_type"]}]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(name, request.arguments(),
                logger, (args, operation) -> {
                    fields(args, operation, "project_name", "root_note", "scale_type");
                    String project = string(args, "project_name", operation);
                    String root = args.containsKey("root_note") ? string(args, "root_note", operation).strip() : null;
                    String scale = args.containsKey("scale_type") ? string(args, "scale_type", operation).strip() : null;
                    if (root == null && scale == null) {
                        throw invalid(operation, "Specify root_note or scale_type");
                    }
                    return new ScaleRequest(project, root, scale);
                }, change -> facade.setGlobalScale(change.projectName(), change.rootNote(), change.scaleType())))
            .build();
    }

    public static McpServerFeatures.SyncToolSpecification markers(ArrangementController arranger, StructuredLogger logger) {
        String name = CueMarkerChange.OPERATION;
        var tool = McpSchema.Tool.builder().name(name)
            .description("Add, rename, move or delete an arranger cue marker. Update and delete select by exact name and beat.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["add","update","delete"]},
                  "beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"},
                  "name":{"type":"string"},
                  "new_beat":{"type":"number","minimum":0},
                  "new_name":{"type":"string"}
                },"required":["action","beat","name"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(name, request.arguments(),
                logger, TransportControlTool::markerRequest, arranger::editCueMarker))
            .build();
    }

    private static TransportChange transportRequest(Map<String, Object> args, ArrangementController arranger) {
        String op = TransportChange.OPERATION;
        String project = string(args, "project_name", op);
        TransportChange.Action action = switch (string(args, "action", op)) {
            case "seek" -> {
                fields(args, op, "project_name", "action", "beat", "bar", "marker_name");
                int selectors = (args.containsKey("beat") ? 1 : 0) + (args.containsKey("bar") ? 1 : 0)
                    + (args.containsKey("marker_name") ? 1 : 0);
                if (selectors != 1) {
                    throw invalid(op, "Specify exactly one of beat, bar, and marker_name");
                }
                double target;
                if (args.containsKey("bar")) {
                    double bar = beat(args, "bar", op);
                    if (bar < 1 || bar > 1_000_000 || bar != Math.rint(bar)) {
                        throw invalid(op, "bar must be an integer between 1 and 1000000");
                    }
                    target = arranger.beatForBar((int) bar);
                } else {
                    target = args.containsKey("beat") ? beat(args, "beat", op)
                        : markerPosition(arranger, string(args, "marker_name", op));
                }
                yield new TransportChange.Seek(target);
            }
            case "loop" -> {
                fields(args, op, "project_name", "action", "start_beat", "end_beat", "enabled");
                Double start = optionalBeat(args, "start_beat", op);
                Double end = optionalBeat(args, "end_beat", op);
                Boolean enabled = flag(args, "enabled", op, false);
                if ((start == null) != (end == null) || (start != null && end <= start)
                        || (start == null && enabled == null)) {
                    throw invalid(op, "Specify both loop bounds in ascending order, enabled, or both");
                }
                yield new TransportChange.Loop(start, start == null ? null : end - start, enabled);
            }
            case "metronome" -> {
                fields(args, op, "project_name", "action", "enabled");
                yield new TransportChange.Metronome(flag(args, "enabled", op, true));
            }
            case "punch" -> {
                fields(args, op, "project_name", "action", "punch_in", "punch_out");
                Boolean in = flag(args, "punch_in", op, false);
                Boolean out = flag(args, "punch_out", op, false);
                if (in == null && out == null) {
                    throw invalid(op, "Specify punch_in or punch_out");
                }
                yield new TransportChange.Punch(in, out);
            }
            case "record" -> {
                fields(args, op, "project_name", "action", "enabled");
                yield new TransportChange.Record(flag(args, "enabled", op, true));
            }
            default -> throw invalid(op, "Unknown transport action");
        };
        return new TransportChange(project, action);
    }

    private static double markerPosition(ArrangementController arranger, String name) {
        List<?> markers = (List<?>) arranger.listCueMarkers().get("markers");
        List<?> matches = markers.stream().map(Map.class::cast).filter(marker -> name.equals(marker.get("name"))).toList();
        if (matches.size() != 1) {
            throw invalid(TransportChange.OPERATION, "marker_name must match exactly one cue marker");
        }
        return ((Number) ((Map<?, ?>) matches.getFirst()).get("beat")).doubleValue();
    }

    private static CueMarkerChange markerRequest(Map<String, Object> args, String operation) {
        String action = string(args, "action", operation);
        double beat = beat(args, "beat", operation);
        String name = string(args, "name", operation);
        if (action.equals("update")) {
            fields(args, operation, "action", "beat", "name", "new_beat", "new_name");
            Double newBeat = optionalBeat(args, "new_beat", operation);
            String newName = args.containsKey("new_name") ? string(args, "new_name", operation) : null;
            if (newBeat == null && newName == null) {
                throw invalid(operation, "Specify new_beat or new_name");
            }
            return new CueMarkerChange(action, beat, name, newBeat, newName);
        }
        if (!action.equals("add") && !action.equals("delete")) {
            throw invalid(operation, "Unknown cue marker action");
        }
        fields(args, operation, "action", "beat", "name");
        return new CueMarkerChange(action, beat, name, null, null);
    }

    private static void fields(Map<String, Object> args, String op, String... allowed) {
        if (!Set.of(allowed).containsAll(args.keySet())) {
            throw invalid(op, "This action received an unsupported argument");
        }
    }

    private static String string(Map<String, Object> args, String name, String op) {
        if (args.get(name) instanceof String value && !value.isBlank()) {
            return value;
        }
        throw invalid(op, name + " must be a non-blank string");
    }

    private static Double optionalBeat(Map<String, Object> args, String name, String op) {
        return args.containsKey(name) ? beat(args, name, op) : null;
    }

    private static double beat(Map<String, Object> args, String name, String op) {
        if (args.get(name) instanceof Number value && Double.isFinite(value.doubleValue()) && value.doubleValue() >= 0) {
            return value.doubleValue();
        }
        throw invalid(op, name + " must be a finite non-negative number");
    }

    private static Boolean flag(Map<String, Object> args, String name, String op, boolean required) {
        if (!required && !args.containsKey(name)) {
            return null;
        }
        if (args.get(name) instanceof Boolean value) {
            return value;
        }
        throw invalid(op, name + " must be a boolean");
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
