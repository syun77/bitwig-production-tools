package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tools for browsing and loading Bitwig instruments/devices.
 */
public class InstrumentTool {
    private static final String SEARCH_TOOL = "instrument_search";
    private static final String LOAD_TOOL = "instrument_load";

    public static McpServerFeatures.SyncToolSpecification searchSpecification(
            BitwigApiFacade bitwigApiFacade, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Case-insensitive device or preset name query"
                },
                "scope": {
                  "type": "string",
                  "enum": ["all", "device", "preset"],
                  "default": "all",
                  "description": "Browser scope to search"
                },
                "limit": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 64,
                  "default": 10,
                  "description": "Maximum number of matching browser results to return"
                }
              },
              "required": ["query"]
            }""";

        var tool = McpSchema.Tool.builder()
            .name(SEARCH_TOOL)
            .description("Search Bitwig's device/preset browser for instruments or devices by name.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                SEARCH_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    return bitwigApiFacade.searchInstruments(
                        requiredString(args, "query", SEARCH_TOOL),
                        optionalString(args, "scope", SEARCH_TOOL),
                        optionalInteger(args, "limit", SEARCH_TOOL, 10)
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    public static McpServerFeatures.SyncToolSpecification loadSpecification(
            BitwigApiFacade bitwigApiFacade, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Device or preset name to load"
                },
                "scope": {
                  "type": "string",
                  "enum": ["all", "device", "preset"],
                  "default": "all",
                  "description": "Browser scope to search before loading"
                },
                "track_target": {
                  "type": "string",
                  "enum": ["track", "selected"],
                  "description": "track requires track_index or track_name; selected explicitly uses the user-selected track"
                },
                "track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Target track index for track_target=track"
                },
                "track_name": {
                  "type": "string",
                  "description": "Target track name, used when track_index is omitted"
                },
                "exact": {
                  "type": "boolean",
                  "default": false,
                  "description": "Require an exact case-insensitive name match"
                }
              },
              "required": ["query", "track_target"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(LOAD_TOOL)
            .description("Load a Bitwig device or preset onto an explicit track or the explicitly requested selected track. Direct track targeting does not change Bitwig selection.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                LOAD_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    Integer trackIndex = optionalIntegerOrNull(args, "track_index", LOAD_TOOL);
                    String trackName = optionalString(args, "track_name", LOAD_TOOL);
                    String trackTarget = requiredString(args, "track_target", LOAD_TOOL);
                    if ("selected".equals(trackTarget)) {
                        if (trackIndex != null || trackName != null) {
                            throw new BitwigApiException(
                                ErrorCode.INVALID_PARAMETER,
                                LOAD_TOOL,
                                "track_target=selected cannot include track_index or track_name"
                            );
                        }
                    } else if ("track".equals(trackTarget)) {
                        if ((trackIndex == null) == (trackName == null)) {
                            throw new BitwigApiException(
                                ErrorCode.INVALID_PARAMETER,
                                LOAD_TOOL,
                                "track_target=track requires exactly one of track_index or track_name"
                            );
                        }
                    } else {
                        throw new BitwigApiException(
                            ErrorCode.INVALID_PARAMETER,
                            LOAD_TOOL,
                            "track_target must be track or selected"
                        );
                    }
                    return bitwigApiFacade.loadInstrument(
                        requiredString(args, "query", LOAD_TOOL),
                        optionalString(args, "scope", LOAD_TOOL),
                        trackIndex,
                        trackName,
                        optionalBoolean(args, "exact", LOAD_TOOL, false)
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static String requiredString(Map<String, Object> args, String parameterName, String operation) {
        String value = optionalString(args, parameterName, operation);
        if (value == null) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                parameterName + " is required",
                Map.of("parameter", parameterName)
            );
        }
        return value;
    }

    private static Integer optionalIntegerOrNull(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName, "value", value)
            );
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
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a string",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        String text = ((String) value).trim();
        return text.isEmpty() ? null : text;
    }

    private static boolean optionalBoolean(Map<String, Object> args, String parameterName, String operation, boolean defaultValue) {
        Object value = args.get(parameterName);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Boolean)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a boolean",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return (Boolean) value;
    }
}
