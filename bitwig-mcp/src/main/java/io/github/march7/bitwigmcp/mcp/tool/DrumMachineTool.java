package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.github.march7.bitwigmcp.common.data.DrumMachineRequest.OPERATION;
import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class DrumMachineTool {
    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade facade, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Insert Bitwig Drum Machine or list, populate and configure its drum pads by MIDI note.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["insert","list","load_sample","insert_device","set_pad"]},
                  "project_name":{"type":"string","minLength":1,"description":"Required for edits"},
                  "track_index":{"type":"integer","minimum":0,"description":"Index from list_tracks"},
                  "device_index":{"type":"integer","minimum":0,"description":"Main-chain Drum Machine index; omit for insert"},
                  "note":{"type":"integer","minimum":0,"maximum":127,"description":"MIDI note. Omit for list to see all occupied pads."},
                  "sample_path":{"type":"string","minLength":1,"description":"Absolute path to an audio file"},
                  "device_uuid":{"type":"string","format":"uuid","description":"UUID of a native Bitwig device to insert on an empty pad"},
                  "control":{"type":"string","pattern":"^(name|mute|solo|active|volume|pan|send/[0-7])$"},
                  "value":{"type":["string","boolean","number"],"description":"Name, boolean switch or normalized volume/pan (0–1)"}
                },"required":["action","track_index"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, DrumMachineTool::validate, facade::drumMachine)).build();
    }

    private static DrumMachineRequest validate(Map<String, Object> args, String operation) {
        String action = validateRequiredString(args, "action", operation);
        int track = index(args, "track_index", Integer.MAX_VALUE);
        Integer device = action.equals("insert") ? null : index(args, "device_index", Integer.MAX_VALUE);
        String project = action.equals("list") ? null : validateRequiredString(args, "project_name", operation);
        Set<String> fields = new HashSet<>(Set.of("action", "track_index"));
        if (device != null) fields.add("device_index");
        if (project != null) fields.add("project_name");
        Integer note = args.containsKey("note") ? index(args, "note", 127) : null;
        if (note != null && !action.equals("insert")) fields.add("note");

        Action request = switch (action) {
            case "insert" -> new Insert();
            case "list" -> new ListPads(note);
            case "load_sample" -> {
                fields.add("sample_path");
                yield new LoadSample(requireNote(note), sample(validateRequiredString(args, "sample_path", operation)));
            }
            case "insert_device" -> {
                fields.add("device_uuid");
                yield new InsertDevice(requireNote(note), uuid(validateRequiredString(args, "device_uuid", operation)));
            }
            case "set_pad" -> {
                fields.addAll(Set.of("control", "value"));
                String control = validateRequiredString(args, "control", operation);
                yield new SetPad(requireNote(note), control, value(args.get("value"), control));
            }
            default -> throw invalid("Unknown Drum Machine action");
        };
        if (!fields.equals(args.keySet())) throw invalid("Supply only the fields for the chosen action");
        return new DrumMachineRequest(project, track, device, request);
    }

    private static Object value(Object input, String control) {
        return switch (control.matches("send/[0-7]") ? "volume" : control) {
            case "name" -> {
                if (!(input instanceof String name) || name.isBlank()) throw invalid("Provide a non-empty pad name");
                yield name;
            }
            case "mute", "solo", "active" -> {
                if (!(input instanceof Boolean enabled)) throw invalid("Provide a boolean value for the pad switch");
                yield enabled;
            }
            case "volume", "pan" -> {
                if (!(input instanceof Number number) || !Double.isFinite(number.doubleValue())
                        || number.doubleValue() < 0 || number.doubleValue() > 1) {
                    throw invalid("Provide a normalized value from 0 to 1");
                }
                yield number.doubleValue();
            }
            default -> throw invalid("Unknown pad control");
        };
    }

    private static String sample(String input) {
        try {
            Path path = Path.of(input);
            if (path.isAbsolute() && Files.isRegularFile(path) && Files.isReadable(path)) {
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                int dot = name.lastIndexOf('.');
                if (dot >= 0 && Set.of("wav", "wave", "aif", "aiff", "aifc", "flac", "ogg", "mp3", "m4a", "caf", "w64")
                        .contains(name.substring(dot + 1))) {
                    return path.normalize().toString();
                }
            }
        } catch (InvalidPathException ignored) {
            throw invalid("Invalid sample_path");
        }
        throw invalid("Provide the absolute path to a readable audio file");
    }

    private static UUID uuid(String input) {
        try {
            UUID id = UUID.fromString(input);
            if (id.toString().equalsIgnoreCase(input)) return id;
        } catch (IllegalArgumentException ignored) {
            throw invalid("Provide a valid Bitwig device UUID");
        }
        throw invalid("Provide a complete Bitwig device UUID");
    }

    private static int requireNote(Integer note) {
        if (note == null) throw invalid("This action requires a MIDI note");
        return note;
    }

    private static int index(Map<String, Object> args, String field, int max) {
        if (args.get(field) instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= 0 && value <= max) return (int) value;
        }
        throw invalid(field + " must be an integer between 0 and " + max);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
