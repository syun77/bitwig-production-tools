package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;

public final class ArrangementImportMidiTool {
    private static final String NAME = "arrangement_import_midi_notes";



    public static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController controller, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "midi_path": {"type":"string", "description":"Absolute path to a local Standard MIDI File"},
                "track_index": {"type":"integer", "minimum":0, "description":"Exact zero-based arranger track index"},
                "start_beat": {"type":"number", "minimum":0, "description":"Zero-based arranger position in quarter-note beats"},
                "clip_length_beats": {"type":"number", "exclusiveMinimum":0, "description":"Clip length in quarter-note beats including trailing rests. Must cover all note ends. Default uses the last note end."},
                "replace_clip_name": {"type":"string", "minLength":1, "description":"Replace one existing note clip with this name and exact start. Retains its span if the new MIDI is shorter."}
              },
              "required": ["midi_path", "track_index", "start_beat"],
              "additionalProperties": false
            }
            """;
        var tool = McpSchema.Tool.builder()
            .name(NAME)
            .description("Insert a fresh note clip on an exact arranger track at a specified beat. Imports MIDI notes only; ignores tempo, meter, and other non-note events. Refuses overlapping clips unless replace_clip_name explicitly matches one existing note clip.")
            .inputSchema(McpJson.MAPPER, schema)
            .build();
        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                NAME, request.arguments(), logger, ArrangementImportMidiTool::validate, controller::importMidiNotes))
            .build();
    }

    private static ArrangementMidiImport validate(Map<String, Object> arguments, String operation) {
        if (!(arguments.get("midi_path") instanceof String pathString) || pathString.isBlank()) {
            throw invalid("midi_path must be an absolute local file path");
        }
        Path file;
        try {
            file = Path.of(pathString);
        } catch (InvalidPathException exception) {
            throw invalid("midi_path is not a valid local file path");
        }
        if (!file.isAbsolute()) {
            throw invalid("midi_path must be an absolute local file path");
        }
        if (!(arguments.get("track_index") instanceof Number trackIndex)) {
            throw invalid("track_index must be a non-negative integer");
        }
        double index = trackIndex.doubleValue();
        if (index < 0 || index > Integer.MAX_VALUE || index != Math.rint(index)) {
            throw invalid("track_index must be a non-negative integer");
        }
        if (!(arguments.get("start_beat") instanceof Number startBeat)
                || !Double.isFinite(startBeat.doubleValue()) || startBeat.doubleValue() < 0) {
            throw invalid("start_beat must be a finite non-negative number");
        }
        Object replacement = arguments.get("replace_clip_name");
        if (arguments.containsKey("replace_clip_name")
                && (!(replacement instanceof String name) || name.isBlank())) {
            throw invalid("replace_clip_name must be a non-empty string");
        }
        Double clipLength = null;
        if (arguments.containsKey("clip_length_beats")) {
            if (!(arguments.get("clip_length_beats") instanceof Number length)
                    || !Double.isFinite(length.doubleValue()) || length.doubleValue() <= 0) {
                throw invalid("clip_length_beats must be a finite positive number");
            }
            clipLength = length.doubleValue();
        }
        return new ArrangementMidiImport(file, (int) index, startBeat.doubleValue(), (String) replacement,
            clipLength);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, NAME, message);
    }
}
