package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for staged, compact reads of Bitwig's arranger timeline.
 */
public class ArrangementTool {
    private static final String TOOL_NAME = "arrangement_get_note_clips";
    private static final int DEFAULT_MAX_NOTES = 256;
    private static final int MAX_NOTES = 2_000;

    public static McpServerFeatures.SyncToolSpecification selected(
            ArrangementController controller, StructuredLogger logger) {
        String name = "arrangement_selected_note_clips";
        var tool = McpSchema.Tool.builder().name(name)
            .description("Read selected Arranger MIDI clips with original notes and loop bounds. "
                + "Set selected_tracks to read all MIDI clips on each selected arranger track. identity_only returns just the current document token.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, """
                {"type":"object","properties":{"editor":{"type":"boolean","description":"Check single clip eligibility and return edit_revision for guarded edits"},"identity_only":{"type":"boolean"},"selected_tracks":{"type":"boolean"}},"additionalProperties":false}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(name, logger,
                () -> request.arguments() != null && Boolean.TRUE.equals(request.arguments().get("editor"))
                    ? controller.editorSelection() : controller.selectedNoteClips(request.arguments() != null
                    && Boolean.TRUE.equals(request.arguments().get("identity_only")),
                    request.arguments() != null && Boolean.TRUE.equals(request.arguments().get("selected_tracks"))))).build();
    }

    public static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController arrangementController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "detail": {
                  "type": "string",
                  "enum": ["summary", "notes"],
                  "default": "summary",
                  "description": "summary lists arranger clips compactly; notes reads one exact clip"
                },
                "track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Exact arranger track index; required when detail is notes"
                },
                "track_name": {
                  "type": "string",
                  "description": "Optional exact, case-insensitive summary filter; duplicate names may match multiple tracks"
                },
                "clip_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Note-clip index on track_index; required when detail is notes"
                },
                "max_notes": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 2000,
                  "default": 256,
                  "description": "Maximum content notes returned in notes detail"
                }
              },
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("List Bitwig arranger MIDI clips as a compact summary, or read the original note content referenced by one exact track and clip. Does not infer playback or expand loops.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> McpErrorHandler.executeWithValidation(
                TOOL_NAME,
                request.arguments(),
                logger,
                ArrangementTool::validateParameters,
                arrangementController::getNoteClips
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static ArrangementNoteQuery validateParameters(Map<String, Object> arguments, String operation) {
        ArrangementNoteQuery.Detail detail = parseDetail(arguments.get("detail"));
        Integer trackIndex = optionalInteger(arguments, "track_index");
        Integer clipIndex = optionalInteger(arguments, "clip_index");
        String trackName = optionalString(arguments, "track_name");
        int maxNotes = optionalInteger(arguments, "max_notes", DEFAULT_MAX_NOTES);

        if (trackIndex != null && trackName != null) {
            throw invalid("track_index and track_name cannot be used together");
        }
        if (clipIndex != null && trackIndex == null) {
            throw invalid("clip_index requires track_index");
        }
        if (detail == ArrangementNoteQuery.Detail.NOTES && (trackIndex == null || clipIndex == null)) {
            throw invalid("detail=notes requires track_index and clip_index from a summary response");
        }
        if (maxNotes < 1 || maxNotes > MAX_NOTES) {
            throw invalid("max_notes must be between 1 and " + MAX_NOTES);
        }

        return new ArrangementNoteQuery(detail, trackIndex, trackName, clipIndex, maxNotes);
    }

    private static ArrangementNoteQuery.Detail parseDetail(Object value) {
        if (value == null) {
            return ArrangementNoteQuery.Detail.SUMMARY;
        }
        if (!(value instanceof String stringValue)) {
            throw invalid("detail must be a string");
        }
        try {
            return ArrangementNoteQuery.Detail.valueOf(stringValue.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("detail must be one of: summary, notes");
        }
    }

    private static Integer optionalInteger(Map<String, Object> arguments, String name) {
        Object value = arguments.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw invalid(name + " must be an integer");
        }
        int result = number.intValue();
        if (result < 0) {
            throw invalid(name + " must be non-negative");
        }
        return result;
    }

    private static int optionalInteger(Map<String, Object> arguments, String name, int defaultValue) {
        Integer value = optionalInteger(arguments, name);
        return value == null ? defaultValue : value;
    }

    private static String optionalString(Map<String, Object> arguments, String name) {
        Object value = arguments.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String stringValue)) {
            throw invalid(name + " must be a string");
        }
        String trimmed = stringValue.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, TOOL_NAME, message);
    }
}
