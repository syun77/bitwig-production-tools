package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tools for creating tracks and launcher clips.
 */
public class CreationTool {
    private static final String CREATE_TRACK_TOOL = "create_track";
    private static final String CREATE_LAUNCHER_CLIP_TOOL = "create_launcher_clip";

    public static McpServerFeatures.SyncToolSpecification createTrackSpecification(
            BitwigApiFacade bitwigApiFacade, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "type": {
                  "type": "string",
                  "enum": ["instrument", "audio", "effect"],
                  "default": "instrument",
                  "description": "Type of track to create"
                },
                "position": {
                  "type": "integer",
                  "default": -1,
                  "description": "Main track insertion position, or -1 to append"
                }
              }
            }""";

        var tool = McpSchema.Tool.builder()
            .name(CREATE_TRACK_TOOL)
            .description("Create a Bitwig track.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                CREATE_TRACK_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    String type = optionalString(args, "type", CREATE_TRACK_TOOL);
                    if (type == null) {
                        type = "instrument";
                    }
                    int position = optionalInteger(args, "position", CREATE_TRACK_TOOL, -1);
                    return bitwigApiFacade.createTrack(type, position);
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    public static McpServerFeatures.SyncToolSpecification createLauncherClipSpecification(
            BitwigApiFacade bitwigApiFacade, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based Bitwig track index"
                },
                "track_name": {
                  "type": "string",
                  "description": "Bitwig track name, used when track_index is omitted"
                },
                "instrument_name": {
                  "type": "string",
                  "description": "Device/instrument name on a track, used when track_index and track_name are omitted"
                },
                "scene_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based scene or launcher slot index"
                },
                "scene_name": {
                  "type": "string",
                  "description": "Bitwig scene name, used when scene_index is omitted"
                },
                "length_in_beats": {
                  "type": "integer",
                  "minimum": 1,
                  "default": 4,
                  "description": "New clip length in beats"
                }
              },
              "required": ["length_in_beats"]
            }""";

        var tool = McpSchema.Tool.builder()
            .name(CREATE_LAUNCHER_CLIP_TOOL)
            .description("Create an empty launcher clip in a target slot.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                CREATE_LAUNCHER_CLIP_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    NoteClipTarget target = new NoteClipTarget(
                        optionalIntegerOrNull(args, "track_index", CREATE_LAUNCHER_CLIP_TOOL),
                        optionalString(args, "track_name", CREATE_LAUNCHER_CLIP_TOOL),
                        optionalString(args, "instrument_name", CREATE_LAUNCHER_CLIP_TOOL),
                        optionalIntegerOrNull(args, "scene_index", CREATE_LAUNCHER_CLIP_TOOL),
                        optionalString(args, "scene_name", CREATE_LAUNCHER_CLIP_TOOL)
                    );
                    int lengthInBeats = optionalInteger(args, "length_in_beats", CREATE_LAUNCHER_CLIP_TOOL, 4);
                    ParameterValidator.validatePositiveCount(lengthInBeats, "length_in_beats", CREATE_LAUNCHER_CLIP_TOOL);
                    return bitwigApiFacade.createLauncherClip(target, lengthInBeats);
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static Integer optionalIntegerOrNull(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, operation,
                parameterName + " must be an integer", Map.of("parameter", parameterName, "value", value));
        }
        return ((Number) value).intValue();
    }

    private static int optionalInteger(Map<String, Object> args, String parameterName, String operation, int defaultValue) {
        Integer value = optionalIntegerOrNull(args, parameterName, operation);
        return value == null ? defaultValue : value;
    }

    private static String optionalString(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, operation,
                parameterName + " must be a string", Map.of("parameter", parameterName, "value", value));
        }
        String text = ((String) value).trim();
        return text.isEmpty() ? null : text;
    }
}
