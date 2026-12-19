package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.ClipSceneController;
import io.github.march7.bitwigmcp.features.ClipSceneController.ClipLaunchResult;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for launching launcher clips by track name and scene index.
 */
public class ClipTool {

    private static final String TOOL_NAME = "launch_launcher_clip";

    /**
     * Creates the MCP tool specification for clip launching.
     *
     * @param clipSceneController The controller for clip/scene operations
     * @param logger The structured logger for operation logging
     * @return MCP tool specification
     */
    public static McpServerFeatures.SyncToolSpecification launchClipSpecification(ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "track_name": {
                  "type": "string",
                  "description": "Name of the track containing the clip (case-sensitive)"
                },
                "scene_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based launcher scene / slot index"
                }
              },
              "required": ["track_name", "scene_index"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Launch one Bitwig launcher clip by exact track name and launcher scene index.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                TOOL_NAME,
                logger,
                () -> {
                    // Parse and validate arguments
                    LaunchClipArguments args = parseArguments(req.arguments());

                    // Perform clip launch operation
                    ClipLaunchResult result = clipSceneController.launchClip(args.trackName(), args.sceneIndex());

                    if (result.isSuccess()) {
                        return Map.of(
                            "action", "clip_launched",
                            "track_name", args.trackName(),
                            "scene_index", args.sceneIndex(),
                            "message", result.getMessage()
                        );
                    } else {
                        throw new BitwigApiException(ErrorCode.OPERATION_FAILED, TOOL_NAME, result.getMessage());
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Parses the MCP tool arguments into a structured format.
     *
     * @param arguments Raw arguments map from MCP request
     * @return Parsed and validated LaunchClipArguments
     * @throws IllegalArgumentException if arguments are invalid
     */
    private static LaunchClipArguments parseArguments(Map<String, Object> arguments) {
        // Validate required parameters
        String trackName = ParameterValidator.validateRequiredString(arguments, "track_name", TOOL_NAME);
        trackName = ParameterValidator.validateNotEmpty(trackName, "track_name", TOOL_NAME);

        int sceneIndex = ParameterValidator.validateRequiredInteger(arguments, "scene_index", TOOL_NAME);
        sceneIndex = ParameterValidator.validateSceneIndex(sceneIndex, TOOL_NAME);

        return new LaunchClipArguments(trackName, sceneIndex);
    }

    /**
     * Data record for validated launch clip arguments.
     *
     * @param trackName The name of the track (case-sensitive)
     * @param sceneIndex The zero-based launcher scene index
     */
    public record LaunchClipArguments(
        @JsonProperty("track_name") String trackName,
        @JsonProperty("scene_index") int sceneIndex
    ) {}
}
