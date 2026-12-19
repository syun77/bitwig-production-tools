package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.DeviceController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/** Reads one explicit device or the explicitly requested user-selected device. */
public final class GetDeviceDetailsTool {
    private static final String TOOL_NAME = "get_device_details";

    private GetDeviceDetailsTool() {}

    public static McpServerFeatures.SyncToolSpecification getDeviceDetailsSpecification(
            DeviceController controller, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "device_target": {
                  "type": "string",
                  "enum": ["device", "selected"],
                  "description": "device requires explicit track and device identifiers; selected explicitly reads the user-selected device"
                },
                "track_index": {"type": "integer", "minimum": 0, "description": "Target track index"},
                "track_name": {"type": "string", "description": "Target track name when track_index is omitted"},
                "device_index": {"type": "integer", "minimum": 0, "description": "Device index on the target track"},
                "device_name": {"type": "string", "description": "Device name when device_index is omitted"}
              },
              "required": ["device_target"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Read one directly targeted device or the explicitly requested user-selected device, including its current remote-control page. Direct targeting does not change Bitwig selection.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> McpErrorHandler.executeWithErrorHandling(TOOL_NAME, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                String target = ParameterValidator.validateRequiredString(args, "device_target", TOOL_NAME);
                Identifiers identifiers = parseIdentifiers(args);
                return switch (target) {
                    case "selected" -> {
                        if (identifiers.hasAny()) {
                            throw new BitwigApiException(
                                ErrorCode.INVALID_PARAMETER, TOOL_NAME,
                                "device_target=selected cannot include track or device identifiers"
                            );
                        }
                        yield controller.getDeviceDetails(null, null, null, null, true).toMap();
                    }
                    case "device" -> {
                        identifiers.requireCompleteTarget();
                        yield controller.getDeviceDetails(
                            identifiers.trackIndex(),
                            identifiers.trackName(),
                            identifiers.deviceIndex(),
                            identifiers.deviceName(),
                            false
                        ).toMap();
                    }
                    default -> throw new BitwigApiException(
                        ErrorCode.INVALID_PARAMETER, TOOL_NAME, "device_target must be device or selected"
                    );
                };
            });

        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler(handler).build();
    }

    private static Identifiers parseIdentifiers(Map<String, Object> args) {
        return new Identifiers(
            optionalInteger(args, "track_index"),
            optionalString(args, "track_name"),
            optionalInteger(args, "device_index"),
            optionalString(args, "device_name")
        );
    }

    private static Integer optionalInteger(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null) return null;
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, TOOL_NAME, name + " must be an integer");
        }
        int result = number.intValue();
        if (result < 0) {
            throw new BitwigApiException(ErrorCode.INVALID_RANGE, TOOL_NAME, name + " must be non-negative");
        }
        return result;
    }

    private static String optionalString(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null) return null;
        if (!(value instanceof String text)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, TOOL_NAME, name + " must be a string");
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record Identifiers(
        Integer trackIndex, String trackName, Integer deviceIndex, String deviceName
    ) {
        boolean hasAny() {
            return trackIndex != null || trackName != null || deviceIndex != null || deviceName != null;
        }

        void requireCompleteTarget() {
            if ((trackIndex == null) == (trackName == null)) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER, TOOL_NAME,
                    "device_target=device requires exactly one of track_index or track_name"
                );
            }
            if ((deviceIndex == null) == (deviceName == null)) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER, TOOL_NAME,
                    "device_target=device requires exactly one of device_index or device_name"
                );
            }
        }
    }
}
