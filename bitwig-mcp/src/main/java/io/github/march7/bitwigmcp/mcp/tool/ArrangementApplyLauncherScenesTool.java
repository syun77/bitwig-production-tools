package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ClipSceneController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool that applies a generated launcher-scene arrangement in one request.
 */
public class ArrangementApplyLauncherScenesTool {
    private static final String TOOL_NAME = "arrangement_apply_launcher_scenes";

    public static McpServerFeatures.SyncToolSpecification specification(
            ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "scenes": {
                  "type": "array",
                  "minItems": 1,
                  "items": {
                    "type": "object",
                    "properties": {
                      "scene_index": {
                        "type": "integer",
                        "minimum": 0,
                        "description": "Zero-based Bitwig scene / launcher slot index"
                      },
                      "scene_name": {
                        "type": "string",
                        "description": "Optional scene name to apply when the scene already exists"
                      },
                      "clips": {
                        "type": "array",
                        "minItems": 1,
                        "items": {
                          "type": "object",
                          "properties": {
                            "track_index": {"type": "integer", "minimum": 0},
                            "track_name": {"type": "string"},
                            "instrument_name": {"type": "string"},
                            "length_in_beats": {"type": "integer", "minimum": 1, "default": 4},
                            "write_mode": {"type": "string", "enum": ["replace", "merge"], "default": "replace", "description": "replace recreates the clip before writing; merge keeps existing notes"},
                            "channel": {"type": "integer", "minimum": 0, "maximum": 15, "default": 0},
                            "step_size_beats": {"type": "number", "exclusiveMinimum": 0.0, "default": 0.25},
                            "notes": {
                              "type": "array",
                              "items": {
                                "type": "object",
                                "properties": {
                                  "step": {"type": "integer", "minimum": 0, "description": "Clip-local note start step"},
                                  "midi_note": {"type": "integer", "minimum": 0, "maximum": 127, "description": "MIDI note number"},
                                  "velocity": {"type": "number", "minimum": 0.0, "maximum": 1.0, "default": 0.8},
                                  "duration": {"type": "number", "exclusiveMinimum": 0.0, "default": 1.0}
                                },
                                "required": ["step", "midi_note"],
                                "additionalProperties": false
                              }
                            }
                          },
                          "required": ["notes"],
                          "additionalProperties": false
                        }
                      }
                    },
                    "required": ["scene_index", "clips"],
                    "additionalProperties": false
                  }
                }
              },
              "required": ["scenes"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Apply generated Bitwig launcher scenes in batches. Clips are deleted and recreated by default so old notes and clip lengths cannot leak into the result; use write_mode=merge only to preserve existing content.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                TOOL_NAME,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    return clipSceneController.applyLauncherArrangement(requireSceneSpecs(args));
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> requireSceneSpecs(Map<String, Object> args) {
        Object value = args.get("scenes");
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                TOOL_NAME,
                "scenes must contain at least one scene"
            );
        }

        List<Map<String, Object>> scenes = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?>)) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER_TYPE,
                    TOOL_NAME,
                    "scenes items must be objects",
                    Map.of("parameter", "scenes")
                );
            }
            scenes.add((Map<String, Object>) item);
        }
        return scenes;
    }
}
