package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ClipSceneController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for retrieving detailed information about all clips within a specific scene.
 * Provides clip properties including track context, content details, and playback states.
 */
public class GetClipsInSceneTool {

    /**
     * Creates a "get_clips_in_scene" tool specification using the unified error handling system.
     *
     * @param clipSceneController The controller for clip and scene operations
     * @param logger The structured logger for logging operations
     * @return A SyncToolSpecification for the "get_clips_in_scene" tool
     */
    public static McpServerFeatures.SyncToolSpecification getClipsInSceneSpecification(
            ClipSceneController clipSceneController, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {
                "scene_index": {
                  "type": "integer",
                  "description": "Zero-based scene index. Takes precedence over scene_name when both are provided.",
                  "minimum": 0
                },
                "scene_name": {
                  "type": "string",
                  "minLength": 1,
                  "description": "Exact scene name matched case-insensitively when scene_index is omitted"
                },
                "include_empty": {
                  "type": "boolean",
                  "default": false,
                  "description": "Include empty launcher slots; defaults to false to return only clips with content"
                }
              },
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name("get_clips_in_scene")
            .description("Read one Bitwig scene and its launcher slots, including scene metadata, clip names, colors, and playback states.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithValidation(
                "get_clips_in_scene",
                req.arguments(),
                logger,
                (arguments, operation) -> {
                    // Validate that at least one parameter is provided
                    Object sceneIndexObj = arguments.get("scene_index");
                    Object sceneNameObj = arguments.get("scene_name");

                    if (sceneNameObj != null && !(sceneNameObj instanceof String)) {
                        throw new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                            io.github.march7.bitwigmcp.common.error.ErrorCode.INVALID_PARAMETER_TYPE,
                            operation,
                            "Scene name must be a string",
                            Map.of("parameter", "scene_name")
                        );
                    }
                    String sceneName = (String) sceneNameObj;

                    if (sceneIndexObj == null && (sceneName == null || sceneName.trim().isEmpty())) {
                        throw new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                            io.github.march7.bitwigmcp.common.error.ErrorCode.MISSING_REQUIRED_PARAMETER,
                            operation,
                            "At least one of 'scene_index' or 'scene_name' must be provided",
                            Map.of()
                        );
                    }

                    // Validate scene_index if provided
                    Integer sceneIndex = null;
                    if (sceneIndexObj != null) {
                        if (sceneIndexObj instanceof Number) {
                            int index = ((Number) sceneIndexObj).intValue();
                            if (index < 0) {
                                throw new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                                    io.github.march7.bitwigmcp.common.error.ErrorCode.INVALID_PARAMETER,
                                    operation,
                                    "Scene index must be >= 0, got: " + index,
                                    Map.of("scene_index", index)
                                );
                            }
                            sceneIndex = index;
                        } else {
                            throw new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                                io.github.march7.bitwigmcp.common.error.ErrorCode.INVALID_PARAMETER_TYPE,
                                operation,
                                "Scene index must be a number",
                                Map.of("scene_index", sceneIndexObj)
                            );
                        }
                    }

                    // Normalize scene name if provided (case-insensitive, trimmed)
                    if (sceneName != null) {
                        sceneName = sceneName.trim();
                        if (sceneName.isEmpty()) {
                            sceneName = null;
                        }
                    }

                    Object includeEmptyObj = arguments.get("include_empty");
                    if (includeEmptyObj != null && !(includeEmptyObj instanceof Boolean)) {
                        throw new io.github.march7.bitwigmcp.common.error.BitwigApiException(
                            io.github.march7.bitwigmcp.common.error.ErrorCode.INVALID_PARAMETER_TYPE,
                            operation,
                            "include_empty must be a boolean",
                            Map.of("parameter", "include_empty")
                        );
                    }

                    return new GetClipsInSceneArguments(
                        sceneIndex,
                        sceneName,
                        includeEmptyObj instanceof Boolean includeEmpty && includeEmpty
                    );
                },
                (validatedArgs) -> clipSceneController.getClipsInScene(
                    validatedArgs.sceneIndex(),
                    validatedArgs.sceneName(),
                    validatedArgs.includeEmpty()
                )
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Validated arguments for the get_clips_in_scene tool.
     */
    public record GetClipsInSceneArguments(Integer sceneIndex, String sceneName, boolean includeEmpty) {}
}
