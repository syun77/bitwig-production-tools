package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.NotePatch;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.Range;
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

import static io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.OPERATION;

public final class ArrangementMidiEditTool {
    public static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController controller, StructuredLogger logger) {
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0},
              "clip_index":{"type":"integer","minimum":0},
              "action":{"type":"string","enum":["add","delete","update","quantize","transpose"]},
              "note_index":{"type":"integer","minimum":0,"description":"Current note_index from arrangement_get_note_clips. Used by update and delete."},
              "note":{"type":"object","additionalProperties":false,"properties":{
                "content_beat":{"type":"number","description":"Beat relative to clip content, before any loop or trim projection"},
                "duration_beats":{"type":"number","exclusiveMinimum":0},
                "midi_note":{"type":"integer","minimum":0,"maximum":127},
                "channel":{"type":"integer","minimum":0,"maximum":15},
                "velocity":{"type":"number","minimum":0,"maximum":1},
                "release_velocity":{"type":"number","minimum":0,"maximum":1},
                "muted":{"type":"boolean"}
              },"description":"For add, provide content_beat, duration_beats and midi_note. Other fields are optional. For update, provide only fields to change."},
              "range_start_beat":{"type":"number","description":"Inclusive content beat for quantize and transpose"},
              "range_end_beat":{"type":"number","description":"Exclusive content beat for quantize and transpose"},
              "grid_beats":{"type":"number","exclusiveMinimum":0,"description":"Quantize note starts to the nearest multiple of this many quarter-note beats from content beat 0"},
              "semitones":{"type":"integer","minimum":-127,"maximum":127}
            },"required":["track_index","clip_index","action"]}
            """;
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Add, delete or update one note in an arranger MIDI clip, or quantize or transpose note "
                + "starts in a content-beat range. Use the track, clip and note indices from arrangement_get_note_clips. "
                + "Read notes again after edits because note indices may change. Loop iterations share the original notes.")
            .inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, ArrangementMidiEditTool::validate, controller::editMidiNotes))
            .build();
    }

    private static ArrangementMidiEdit validate(Map<String, Object> arguments, String operation) {
        int track = integer(arguments.get("track_index"), "track_index", 0, Integer.MAX_VALUE);
        int clip = integer(arguments.get("clip_index"), "clip_index", 0, Integer.MAX_VALUE);
        if (!(arguments.get("action") instanceof String action)) {
            throw invalid("action is required");
        }
        ArrangementMidiEdit.Action edit = switch (action) {
            case "add" -> {
                fields(arguments, "note");
                yield new ArrangementMidiEdit.Add(patch(arguments.get("note"), true));
            }
            case "delete" -> {
                fields(arguments, "note_index");
                yield new ArrangementMidiEdit.Delete(noteIndex(arguments));
            }
            case "update" -> {
                fields(arguments, "note_index", "note");
                yield new ArrangementMidiEdit.Update(noteIndex(arguments), patch(arguments.get("note"), false));
            }
            case "quantize" -> {
                fields(arguments, "range_start_beat", "range_end_beat", "grid_beats");
                double grid = number(arguments.get("grid_beats"), "grid_beats");
                if (grid < 1.0 / (1 << 20)) {
                    throw invalid("grid_beats is smaller than Bitwig's beat resolution");
                }
                yield new ArrangementMidiEdit.Quantize(range(arguments), grid);
            }
            case "transpose" -> {
                fields(arguments, "range_start_beat", "range_end_beat", "semitones");
                yield new ArrangementMidiEdit.Transpose(range(arguments),
                    integer(arguments.get("semitones"), "semitones", -127, 127));
            }
            default -> throw invalid("Unknown MIDI edit action");
        };
        return new ArrangementMidiEdit(track, clip, edit);
    }

    private static void fields(Map<String, Object> args, String... extras) {
        Set<String> common = Set.of("track_index", "clip_index", "action");
        Set<String> specific = Set.of(extras);
        for (String name : args.keySet()) {
            if (!common.contains(name) && !specific.contains(name)) {
                throw invalid(name + " is not valid for this action");
            }
        }
    }

    private static int noteIndex(Map<String, Object> arguments) {
        return integer(arguments.get("note_index"), "note_index", 0, Integer.MAX_VALUE);
    }

    private static Range range(Map<String, Object> arguments) {
        double start = number(arguments.get("range_start_beat"), "range_start_beat");
        double end = number(arguments.get("range_end_beat"), "range_end_beat");
        if (end <= start) {
            throw invalid("range_end_beat must be greater than range_start_beat");
        }
        return new Range(start, end);
    }

    private static NotePatch patch(Object value, boolean adding) {
        if (!(value instanceof Map<?, ?> note) || note.isEmpty()) {
            throw invalid("note must specify at least one note property");
        }
        if (!Set.of("content_beat", "duration_beats", "midi_note", "channel", "velocity", "release_velocity", "muted")
                .containsAll(note.keySet())) {
            throw invalid("note contains an unknown property");
        }
        Double beat = optionalNumber(note, "content_beat");
        Double length = optionalNumber(note, "duration_beats");
        Integer key = note.containsKey("midi_note") ? integer(note.get("midi_note"), "midi_note", 0, 127) : null;
        Integer channel = note.containsKey("channel") ? integer(note.get("channel"), "channel", 0, 15) : null;
        if (adding && (beat == null || length == null || key == null)) {
            throw invalid("Adding a note requires content_beat, duration_beats and midi_note");
        }
        if (length != null && length <= 0) {
            throw invalid("duration_beats must be greater than zero");
        }
        Object muted = note.get("muted");
        if (note.containsKey("muted") && !(muted instanceof Boolean)) {
            throw invalid("muted must be a boolean");
        }
        return new NotePatch(beat, length, key, channel, velocity(note, "velocity"),
            velocity(note, "release_velocity"), (Boolean) muted);
    }

    private static Double velocity(Map<?, ?> note, String name) {
        Double value = optionalNumber(note, name);
        if (value != null && (value < 0 || value > 1)) {
            throw invalid(name + " must be between 0 and 1");
        }
        return value;
    }

    private static Double optionalNumber(Map<?, ?> note, String name) {
        return note.containsKey(name) ? number(note.get(name), name) : null;
    }

    private static double number(Object value, String name) {
        if (value instanceof Number n && Double.isFinite(n.doubleValue())) {
            return n.doubleValue();
        }
        throw invalid(name + " must be a finite number");
    }

    private static int integer(Object value, String name, int min, int max) {
        double number = number(value, name);
        if (number != Math.rint(number) || number < min || number > max) {
            throw invalid(name + " must be an integer between " + min + " and " + max);
        }
        return (int) number;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
