package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.ClipSceneController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for scene CRUD and simple scene-level operations.
 */
public class SceneManageTool {
    private static final String TOOL_NAME = "scene_manage";

    public static McpServerFeatures.SyncToolSpecification specification(
            ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "action": {
                  "type": "string",
                  "enum": ["create", "rename", "delete", "duplicate", "insert", "move", "launch"],
                  "description": "Scene operation to perform"
                },
                "scene_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based scene index for rename, delete, duplicate, move, launch, or as insert reference"
                },
                "destination_scene_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based destination scene index for duplicate or move"
                },
                "position": {
                  "type": "string",
                  "enum": ["before", "after"],
                  "default": "after",
                  "description": "Insert position relative to scene_index"
                },
                "name": {
                  "type": "string",
                  "description": "Scene name for create, insert, or rename"
                }
              },
              "required": ["action"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Create, insert, rename, delete, duplicate, move, or launch Bitwig scenes using observer-confirmed absolute scene indices. Use list_scenes and get_clips_in_scene for reads.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                TOOL_NAME,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    String action = ParameterValidator.validateRequiredString(args, "action", TOOL_NAME).trim().toLowerCase();
                    return switch (action) {
                        case "create" -> clipSceneController.createScene(optionalString(args, "name"));
                        case "rename" -> clipSceneController.renameScene(
                            requiredSceneIndex(args, "scene_index"),
                            ParameterValidator.validateRequiredString(args, "name", TOOL_NAME)
                        );
                        case "delete" -> clipSceneController.deleteScene(requiredSceneIndex(args, "scene_index"));
                        case "duplicate" -> clipSceneController.duplicateScene(
                            requiredSceneIndex(args, "scene_index"),
                            optionalInteger(args, "destination_scene_index")
                        );
                        case "insert" -> clipSceneController.insertScene(
                            requiredSceneIndex(args, "scene_index"),
                            optionalPosition(args),
                            optionalString(args, "name")
                        );
                        case "move" -> clipSceneController.moveScene(
                            requiredSceneIndex(args, "scene_index"),
                            requiredSceneIndex(args, "destination_scene_index")
                        );
                        case "launch" -> {
                            var result = clipSceneController.launchSceneByIndex(requiredSceneIndex(args, "scene_index"));
                            if (!result.isSuccess()) {
                                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, TOOL_NAME, result.getMessage());
                            }
                            yield Map.of(
                                "action", "scene_launched",
                                "scene_index", requiredSceneIndex(args, "scene_index"),
                                "message", result.getMessage()
                            );
                        }
                        default -> throw new BitwigApiException(
                            ErrorCode.INVALID_PARAMETER,
                            TOOL_NAME,
                            "Unsupported scene_manage action: " + action,
                            Map.of("action", action)
                        );
                    };
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static int requiredSceneIndex(Map<String, Object> args, String parameterName) {
        int sceneIndex = ParameterValidator.validateRequiredInteger(args, parameterName, TOOL_NAME);
        return ParameterValidator.validateSceneIndex(sceneIndex, TOOL_NAME);
    }

    private static Integer optionalInteger(Map<String, Object> args, String parameterName) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                TOOL_NAME,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName)
            );
        }
        return ParameterValidator.validateSceneIndex(number.intValue(), TOOL_NAME);
    }

    private static String optionalString(Map<String, Object> args, String parameterName) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                TOOL_NAME,
                parameterName + " must be a string",
                Map.of("parameter", parameterName)
            );
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String optionalPosition(Map<String, Object> args) {
        Object value = args.get("position");
        if (value == null) {
            return "after";
        }
        if (!(value instanceof String text)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                TOOL_NAME,
                "position must be a string",
                Map.of("parameter", "position")
            );
        }
        String normalized = text.trim().toLowerCase();
        if (!normalized.equals("before") && !normalized.equals("after")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                TOOL_NAME,
                "position must be one of: before, after",
                Map.of("position", text)
            );
        }
        return normalized;
    }
}
