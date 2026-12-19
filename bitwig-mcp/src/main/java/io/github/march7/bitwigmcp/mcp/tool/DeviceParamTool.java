package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.ParameterSetting;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** MCP tool for explicit selected-device or directly targeted remote-control writes. */
public final class DeviceParamTool {
    private static final String TOOL_NAME = "device_set_remote_controls";

    private DeviceParamTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(
            BitwigApiFacade facade, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "device_target": {
                  "type": "string",
                  "enum": ["selected", "device"],
                  "description": "selected writes the user-selected device; device writes the explicit track/device target without changing Bitwig selection"
                },
                "track_index": {"type": "integer", "minimum": 0, "description": "Target track index for device_target=device"},
                "track_name": {"type": "string", "description": "Target track name when track_index is omitted"},
                "device_index": {"type": "integer", "minimum": 0, "description": "Device index on the target track"},
                "device_name": {"type": "string", "description": "Device name when device_index is omitted"},
                "parameters": {
                  "type": "array",
                  "minItems": 1,
                  "maxItems": 8,
                  "items": {
                    "type": "object",
                    "properties": {
                      "parameter_index": {"type": "integer", "minimum": 0, "description": "Remote-control index on the current page"},
                      "value": {"type": "number", "minimum": 0.0, "maximum": 1.0, "description": "Normalized value"}
                    },
                    "required": ["parameter_index", "value"],
                    "additionalProperties": false
                  }
                }
              },
              "required": ["device_target", "parameters"],
              "additionalProperties": false
            }""";

        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Set one or more remote controls on an explicitly selected or directly targeted device. Use get_device_details to read the same remote-control page.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> McpErrorHandler.executeWithErrorHandling(TOOL_NAME, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                String target = ParameterValidator.validateRequiredString(args, "device_target", TOOL_NAME);
                List<ParameterSetting> settings = parseSettings(args);
                TargetIdentifiers identifiers = parseIdentifiers(args, target);

                if ("selected".equals(target)) {
                    for (ParameterSetting setting : settings) {
                        facade.setSelectedDeviceParameter(setting.parameter_index(), setting.value());
                    }
                } else if ("device".equals(target)) {
                    facade.setTargetDeviceParameters(
                        identifiers.trackIndex(),
                        identifiers.trackName(),
                        identifiers.deviceIndex(),
                        identifiers.deviceName(),
                        settings
                    );
                } else {
                    throw new BitwigApiException(
                        ErrorCode.INVALID_PARAMETER, TOOL_NAME, "device_target must be selected or device"
                    );
                }

                List<Map<String, Object>> applied = new ArrayList<>();
                for (ParameterSetting setting : settings) {
                    applied.add(Map.of(
                        "parameter_index", setting.parameter_index(),
                        "value", setting.value()
                    ));
                }
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("action", "device_remote_controls_set");
                result.put("device_target", target);
                result.put("target", identifiers.toMap());
                result.put("parameters", applied);
                result.put("selection_changed", false);
                return result;
            });

        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler(handler).build();
    }

    @SuppressWarnings("unchecked")
    private static List<ParameterSetting> parseSettings(Map<String, Object> args) {
        Object value = ParameterValidator.validateRequired(args, "parameters", TOOL_NAME);
        if (!(value instanceof List<?> items) || items.isEmpty()) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, TOOL_NAME, "parameters must be a non-empty array");
        }
        List<ParameterSetting> settings = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> map)) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, TOOL_NAME, "each parameter must be an object");
            }
            Map<String, Object> setting = (Map<String, Object>) map;
            int index = ParameterValidator.validateRequiredInteger(setting, "parameter_index", TOOL_NAME);
            double parameterValue = ParameterValidator.validateRequiredDouble(setting, "value", TOOL_NAME);
            ParameterValidator.validateParameterIndex(index, 8, TOOL_NAME);
            ParameterValidator.validateParameterValue(parameterValue, TOOL_NAME);
            settings.add(new ParameterSetting(index, parameterValue));
        }
        return settings;
    }

    private static TargetIdentifiers parseIdentifiers(Map<String, Object> args, String target) {
        Integer trackIndex = optionalInteger(args, "track_index");
        String trackName = optionalString(args, "track_name");
        Integer deviceIndex = optionalInteger(args, "device_index");
        String deviceName = optionalString(args, "device_name");
        boolean hasIdentifiers = trackIndex != null || trackName != null || deviceIndex != null || deviceName != null;

        if ("selected".equals(target) && hasIdentifiers) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER, TOOL_NAME,
                "device_target=selected cannot be combined with track or device identifiers"
            );
        }
        if ("device".equals(target)) {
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
        return new TargetIdentifiers(trackIndex, trackName, deviceIndex, deviceName);
    }

    private static Integer optionalInteger(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null) return null;
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER_TYPE, TOOL_NAME, name + " must be an integer");
        }
        return number.intValue();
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

    private record TargetIdentifiers(
        Integer trackIndex, String trackName, Integer deviceIndex, String deviceName
    ) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            if (trackIndex != null) map.put("track_index", trackIndex);
            if (trackName != null) map.put("track_name", trackName);
            if (deviceIndex != null) map.put("device_index", deviceIndex);
            if (deviceName != null) map.put("device_name", deviceName);
            return map;
        }
    }
}
