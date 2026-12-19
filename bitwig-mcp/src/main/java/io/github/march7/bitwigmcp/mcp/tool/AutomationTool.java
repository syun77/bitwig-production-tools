package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.AutomationRampResult;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.AutomationController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for scheduling parameter automation ramps.
 */
public class AutomationTool {
    private static final String RAMP_PARAMETER_TOOL = "automation_ramp_parameter";

    public static McpServerFeatures.SyncToolSpecification rampParameterSpecification(
            AutomationController automationController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "target_type": {
                  "type": "string",
                  "enum": ["selected_device_remote_control", "device_remote_control", "track_volume", "track_pan"],
                  "description": "Parameter target to ramp"
                },
                "parameter_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Remote-control index, required for either device target type"
                },
                "track_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based Bitwig track index. Takes precedence over track_name when provided."
                },
                "track_name": {
                  "type": "string",
                  "description": "Bitwig track name, used when track_index is omitted"
                },
                "instrument_name": {
                  "type": "string",
                  "description": "Device/instrument name on a track, used when track_index and track_name are omitted"
                },
                "device_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Device index for device_remote_control"
                },
                "device_name": {
                  "type": "string",
                  "description": "Device name for device_remote_control when device_index is omitted"
                },
                "from_value": {
                  "type": "number",
                  "minimum": 0.0,
                  "maximum": 1.0,
                  "description": "Starting normalized parameter value"
                },
                "to_value": {
                  "type": "number",
                  "minimum": 0.0,
                  "maximum": 1.0,
                  "description": "Ending normalized parameter value"
                },
                "duration_ms": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 600000,
                  "description": "Ramp duration in milliseconds"
                },
                "steps": {
                  "type": "integer",
                  "minimum": 2,
                  "maximum": 256,
                  "description": "Number of scheduled value changes"
                },
                "automation_write": {
                  "type": "boolean",
                  "default": true,
                  "description": "Enable arranger automation write before scheduling the ramp"
                },
                "write_mode": {
                  "type": "string",
                  "enum": ["touch", "latch", "write"],
                  "default": "touch",
                  "description": "Bitwig automation write mode"
                },
                "restore_control": {
                  "type": "boolean",
                  "default": true,
                  "description": "Release automation override after the ramp"
                }
              },
              "required": ["target_type", "from_value", "to_value", "duration_ms", "steps"]
            }""";

        var tool = McpSchema.Tool.builder()
            .name(RAMP_PARAMETER_TOOL)
            .description("Schedule a normalized ramp on an explicitly selected device control, a directly targeted device control, track volume, or track pan. Direct targeting does not change Bitwig selection.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                RAMP_PARAMETER_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    AutomationRampResult result = executeRamp(automationController, args);
                    return result.toMap();
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    private static AutomationRampResult executeRamp(AutomationController automationController, Map<String, Object> args) {
        String targetType = ParameterValidator.validateRequiredString(args, "target_type", RAMP_PARAMETER_TOOL);
        double fromValue = ParameterValidator.validateRequiredDouble(args, "from_value", RAMP_PARAMETER_TOOL);
        double toValue = ParameterValidator.validateRequiredDouble(args, "to_value", RAMP_PARAMETER_TOOL);
        int durationMs = ParameterValidator.validateRequiredInteger(args, "duration_ms", RAMP_PARAMETER_TOOL);
        int steps = ParameterValidator.validateRequiredInteger(args, "steps", RAMP_PARAMETER_TOOL);
        boolean automationWrite = optionalBoolean(args, "automation_write", true);
        String writeMode = optionalString(args, "write_mode", "touch");
        boolean restoreControl = optionalBoolean(args, "restore_control", true);

        return switch (targetType) {
            case "selected_device_remote_control" -> automationController.rampSelectedDeviceParameter(
                ParameterValidator.validateRequiredInteger(args, "parameter_index", RAMP_PARAMETER_TOOL),
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                writeMode,
                restoreControl
            );
            case "device_remote_control" -> automationController.rampTargetDeviceParameter(
                optionalInteger(args, "track_index"),
                optionalString(args, "track_name", null),
                optionalInteger(args, "device_index"),
                optionalString(args, "device_name", null),
                ParameterValidator.validateRequiredInteger(args, "parameter_index", RAMP_PARAMETER_TOOL),
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                writeMode,
                restoreControl
            );
            case "track_volume" -> automationController.rampTrackParameter(
                optionalInteger(args, "track_index"),
                optionalString(args, "track_name", null),
                optionalString(args, "instrument_name", null),
                "volume",
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                writeMode,
                restoreControl
            );
            case "track_pan" -> automationController.rampTrackParameter(
                optionalInteger(args, "track_index"),
                optionalString(args, "track_name", null),
                optionalString(args, "instrument_name", null),
                "pan",
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                writeMode,
                restoreControl
            );
            default -> throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                RAMP_PARAMETER_TOOL,
                "target_type must be one of: selected_device_remote_control, device_remote_control, track_volume, track_pan",
                Map.of("target_type", targetType)
            );
        };
    }

    private static Integer optionalInteger(Map<String, Object> args, String parameterName) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                RAMP_PARAMETER_TOOL,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return ((Number) value).intValue();
    }

    private static String optionalString(Map<String, Object> args, String parameterName, String defaultValue) {
        Object value = args.get(parameterName);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof String)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                RAMP_PARAMETER_TOOL,
                parameterName + " must be a string",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        String text = ((String) value).trim();
        return text.isEmpty() ? defaultValue : text;
    }

    private static boolean optionalBoolean(Map<String, Object> args, String parameterName, boolean defaultValue) {
        Object value = args.get(parameterName);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Boolean)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                RAMP_PARAMETER_TOOL,
                parameterName + " must be a boolean",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return (Boolean) value;
    }
}
