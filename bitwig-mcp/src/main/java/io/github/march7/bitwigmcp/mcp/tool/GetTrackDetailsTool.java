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
 * MCP tool for retrieving detailed information about a specific track by index, name,
 * or the currently selected track.
 */
public class GetTrackDetailsTool {

    private static final String TOOL_NAME = "get_track_details";

    /**
     * Creates a "get_track_details" tool specification using the unified error handling system.
     *
     * @param bitwigApiFacade The BitwigApiFacade for track operations
     * @param logger          The structured logger for logging operations
     * @return A SyncToolSpecification for the "get_track_details" tool
     */
    public static McpServerFeatures.SyncToolSpecification specification(
            BitwigApiFacade bitwigApiFacade, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {
                "track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "0-based index of the track"
                },
                "track_name": {
                  "type": "string",
                  "description": "Name of the track (case-sensitive)"
                },
                "track_target": {
                  "type": "string",
                  "enum": ["track", "selected"],
                  "description": "track requires track_index or track_name; selected explicitly reads the user-selected track"
                }
              },
              "required": ["track_target"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Read one explicit track or the explicitly requested user-selected track, including devices, mixer state, sends, and launcher slots.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithValidation(
                TOOL_NAME,
                req.arguments(),
                logger,
                GetTrackDetailsTool::validateParameters,
                (validated) -> switch (validated.target()) {
                    case INDEX -> bitwigApiFacade.getTrackDetailsByIndex(validated.trackIndex());
                    case NAME -> bitwigApiFacade.getTrackDetailsByName(validated.trackName());
                    case SELECTED -> {
                        Map<String, Object> details = bitwigApiFacade.getSelectedTrackDetails();
                        if (details == null) {
                            throw new BitwigApiException(
                                ErrorCode.TRACK_NOT_FOUND,
                                TOOL_NAME,
                                "No track is currently selected"
                            );
                        }
                        yield details;
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private enum Target { INDEX, NAME, SELECTED }

    private record ValidatedParams(Target target, int trackIndex, String trackName) {}

    /** Validates an explicit track_target contract. */
    static ValidatedParams validateParameters(Map<String, Object> arguments, String operation) {
        boolean hasIndex = arguments.containsKey("track_index");
        boolean hasName = arguments.containsKey("track_name");
        Object targetObj = arguments.get("track_target");
        if (!(targetObj instanceof String targetText)) {
            throw new IllegalArgumentException("Parameter 'track_target' is required and must be a string");
        }
        String target = targetText.trim();
        if ("selected".equals(target)) {
            if (hasIndex || hasName) {
                throw new IllegalArgumentException("track_target=selected cannot include track_index or track_name");
            }
            return new ValidatedParams(Target.SELECTED, -1, null);
        }
        if (!"track".equals(target)) {
            throw new IllegalArgumentException("track_target must be track or selected");
        }
        if (hasIndex == hasName) {
            throw new IllegalArgumentException("track_target=track requires exactly one of track_index or track_name");
        }

        if (hasIndex) {
            Object idxObj = arguments.get("track_index");
            if (!(idxObj instanceof Number)) {
                throw new IllegalArgumentException("Parameter 'track_index' must be an integer");
            }
            int index = ((Number) idxObj).intValue();
            if (index < 0) {
                throw new IllegalArgumentException("Parameter 'track_index' must be >= 0");
            }
            return new ValidatedParams(Target.INDEX, index, null);
        }

        if (hasName) {
            Object nameObj = arguments.get("track_name");
            if (!(nameObj instanceof String)) {
                throw new IllegalArgumentException("Parameter 'track_name' must be a string");
            }
            String name = ((String) nameObj).trim();
            if (name.isEmpty()) {
                throw new IllegalArgumentException("Parameter 'track_name' cannot be empty");
            }
            return new ValidatedParams(Target.NAME, -1, name);
        }

        throw new IllegalArgumentException("track_target=track requires track_index or track_name");
    }
}
