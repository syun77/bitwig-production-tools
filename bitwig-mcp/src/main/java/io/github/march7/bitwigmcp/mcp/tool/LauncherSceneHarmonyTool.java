package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;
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
 * MCP tool for aligned harmonic and orchestration analysis of launcher scenes.
 */
public final class LauncherSceneHarmonyTool {
    private static final String TOOL_NAME = "scene_analyze_harmony";
    private static final int MAX_TRACKS = 8;

    private LauncherSceneHarmonyTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController arrangementController,
            StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "scene_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based launcher scene index; use list_scenes to resolve scene names"
                },
                "track_indices": {
                  "type": "array",
                  "minItems": 1,
                  "maxItems": 8,
                  "uniqueItems": true,
                  "items": {"type": "integer", "minimum": 0},
                  "description": "Launcher tracks to align for harmony and orchestration analysis"
                },
                "primary_track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Primary track shown solid; defaults to the first track index"
                }
              },
              "required": ["scene_index", "track_indices"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Analyze complete launcher clips from selected tracks in one Bitwig scene. Returns scene and loop metadata plus an aligned PNG piano-roll view; shorter clips repeat to the longest selected clip cycle. Reads the internal project model without changing Bitwig selection.")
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
            LauncherScenePianoRollQuery query = validateParameters(arguments);
            ArrangementPianoRollImage image =
                arrangementController.renderLauncherSceneHarmony(query);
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

    static LauncherScenePianoRollQuery validateParameters(Map<String, Object> arguments) {
        int sceneIndex = requiredInteger(arguments.get("scene_index"), "scene_index");
        if (sceneIndex < 0) {
            throw invalid("scene_index must be non-negative");
        }
        List<Integer> trackIndices = requiredTrackIndices(arguments.get("track_indices"));
        int primaryTrackIndex = arguments.get("primary_track_index") == null
            ? trackIndices.getFirst()
            : requiredInteger(arguments.get("primary_track_index"), "primary_track_index");
        if (primaryTrackIndex < 0 || !trackIndices.contains(primaryTrackIndex)) {
            throw invalid("primary_track_index must be included in track_indices");
        }
        return new LauncherScenePianoRollQuery(sceneIndex, trackIndices, primaryTrackIndex);
    }

    private static List<Integer> requiredTrackIndices(Object value) {
        if (!(value instanceof List<?> rawTracks)
                || rawTracks.isEmpty()
                || rawTracks.size() > MAX_TRACKS) {
            throw invalid("track_indices must contain between 1 and " + MAX_TRACKS + " items");
        }
        List<Integer> trackIndices = new ArrayList<>(rawTracks.size());
        Set<Integer> unique = new HashSet<>();
        for (Object valueItem : rawTracks) {
            int trackIndex = requiredInteger(valueItem, "track_indices item");
            if (trackIndex < 0) {
                throw invalid("track_indices items must be non-negative");
            }
            if (!unique.add(trackIndex)) {
                throw invalid("track_indices must not contain duplicates");
            }
            trackIndices.add(trackIndex);
        }
        return trackIndices;
    }

    private static int requiredInteger(Object value, String name) {
        if (!(value instanceof Number number)
                || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw invalid(name + " must be an integer");
        }
        return number.intValue();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, TOOL_NAME, message);
    }
}
