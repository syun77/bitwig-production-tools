package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollQuery;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * MCP tool for reading note content from an aligned range of arranger tracks.
 */
public class ArrangementNoteRangeTool {
    private static final String TOOL_NAME = "arrangement_read_note_range";
    private static final int MAX_TRACKS = 8;
    private static final int MAX_BARS = 32;

    public static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController arrangementController,
            StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "track_indices": {
                  "type": "array",
                  "minItems": 1,
                  "maxItems": 8,
                  "uniqueItems": true,
                  "items": {"type": "integer", "minimum": 0},
                  "description": "Arranger track indices to read together"
                },
                "primary_track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Primary analysis track shown solid in the aligned view; defaults to the first track index"
                },
                "start_bar": {
                  "type": "integer",
                  "minimum": 1,
                  "description": "First one-based project bar to include"
                },
                "end_bar": {
                  "type": "integer",
                  "minimum": 1,
                  "description": "Last one-based project bar to include, inclusive"
                }
              },
              "required": ["track_indices", "start_bar", "end_bar"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Read MIDI note content from selected Bitwig arranger tracks over an inclusive bar range. Returns compact range metadata plus an aligned PNG analysis view, with the primary track solid and other tracks shown as ghost notes.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> execute(
                request.arguments() == null ? Map.of() : request.arguments(),
                arrangementController,
                logger
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static McpSchema.CallToolResult execute(
            Map<String, Object> arguments,
            ArrangementController arrangementController,
            StructuredLogger logger) {
        String operationId = logger.generateOperationId();
        StructuredLogger.TimedOperation timedOperation =
            logger.startTimedOperation(operationId, TOOL_NAME, arguments);
        try {
            ArrangementPianoRollQuery query = validateParameters(arguments);
            ArrangementPianoRollImage image = arrangementController.renderPianoRoll(query);
            timedOperation.success(image.metadata());
            return McpErrorHandler.createImageSuccessResponse(image.metadata(), image.png());
        } catch (BitwigApiException e) {
            timedOperation.failure(e.getErrorCode(), e.getMessage());
            return McpErrorHandler.createErrorResponse(e, logger);
        } catch (Exception e) {
            ErrorCode errorCode = ErrorCode.fromException(e);
            timedOperation.failure(errorCode, e.getMessage());
            return McpErrorHandler.createErrorResponse(e, TOOL_NAME, logger);
        }
    }

    private static ArrangementPianoRollQuery validateParameters(Map<String, Object> arguments) {
        List<Integer> trackIndices = requiredTrackIndices(arguments.get("track_indices"));
        int startBar = requiredPositiveInteger(arguments.get("start_bar"), "start_bar");
        int endBar = requiredPositiveInteger(arguments.get("end_bar"), "end_bar");
        int primaryTrackIndex = optionalNonNegativeInteger(
            arguments.get("primary_track_index"),
            "primary_track_index",
            trackIndices.getFirst()
        );

        if (endBar < startBar) {
            throw invalid("end_bar must be greater than or equal to start_bar");
        }
        if ((endBar - startBar + 1) > MAX_BARS) {
            throw invalid("A note range may contain at most " + MAX_BARS + " bars");
        }
        if (!trackIndices.contains(primaryTrackIndex)) {
            throw invalid("primary_track_index must be included in track_indices");
        }
        return new ArrangementPianoRollQuery(trackIndices, primaryTrackIndex, startBar, endBar);
    }

    private static List<Integer> requiredTrackIndices(Object value) {
        if (!(value instanceof List<?> rawTracks)) {
            throw invalid("track_indices must be an array of arranger track indices");
        }
        if (rawTracks.isEmpty() || rawTracks.size() > MAX_TRACKS) {
            throw invalid("track_indices must contain between 1 and " + MAX_TRACKS + " items");
        }

        List<Integer> tracks = new ArrayList<>(rawTracks.size());
        Set<Integer> uniqueTracks = new HashSet<>();
        for (Object rawTrack : rawTracks) {
            int trackIndex = requiredInteger(rawTrack, "track_indices item");
            if (trackIndex < 0) {
                throw invalid("track_indices items must be non-negative");
            }
            if (!uniqueTracks.add(trackIndex)) {
                throw invalid("track_indices must not contain duplicates");
            }
            tracks.add(trackIndex);
        }
        return tracks;
    }

    private static int requiredPositiveInteger(Object value, String name) {
        int result = requiredInteger(value, name);
        if (result < 1) {
            throw invalid(name + " must be at least 1");
        }
        return result;
    }

    private static int optionalNonNegativeInteger(Object value, String name, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        int result = requiredInteger(value, name);
        if (result < 0) {
            throw invalid(name + " must be non-negative");
        }
        return result;
    }

    private static int requiredInteger(Object value, String name) {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw invalid(name + " must be an integer");
        }
        return number.intValue();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, TOOL_NAME, message);
    }
}
