package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class UtilityDeviceTool {
    private static final Map<String, UUID> MODULATORS = Map.of(
        "lfo", UUID.fromString("ad947004-f1d3-40a1-bd15-3ec721ee7c65"),
        "segments", UUID.fromString("f892ec59-fe4f-4e32-8951-ee1fa3e941ad"));

    public static McpServerFeatures.SyncToolSpecification modulators(BitwigApiFacade api, StructuredLogger logger) {
        String operation = "device_modulators";
        return tool(operation, "List live modulation sources on a device, or insert a Bitwig modulator on the device.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list_sources","insert"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "modulator":{"type":"string","description":"lfo, segments, or a Bitwig modulator UUID"}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                String action = validateRequiredString(args, "action", operation);
                return switch (action) {
                    case "list_sources" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield api.readModulationSources(track, device, operation);
                    }
                    case "insert" -> {
                        fields(args, operation, "action", "track_index", "device_index", "project_name", "modulator");
                        String name = validateRequiredString(args, "project_name", operation);
                        String modulator = validateRequiredString(args, "modulator", operation);
                        UUID id = MODULATORS.get(modulator);
                        if (id == null) {
                            try {
                                id = UUID.fromString(modulator);
                            } catch (IllegalArgumentException error) {
                                throw invalid(operation, "modulator must be lfo, segments, or a Bitwig modulator UUID");
                            }
                            if (!id.toString().equalsIgnoreCase(modulator)) {
                                throw invalid(operation, "Use a complete Bitwig modulator UUID");
                            }
                        }
                        yield api.insertModulator(name, track, device, id, operation);
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification instances(ArrangementController arranger, StructuredLogger logger) {
        String operation = "arrangement_device_modulators";
        return tool(operation, "List or remove individual modulator instances. The arranger track and modulator indices match mseg_curve.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","delete"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "modulator_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                return switch (validateRequiredString(args, "action", operation)) {
                    case "list" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield arranger.deviceModulators(track, device, null, null);
                    }
                    case "delete" -> {
                        fields(args, operation, "action", "track_index", "device_index", "modulator_index", "project_name");
                        yield arranger.deviceModulators(track, device, index(args, "modulator_index", operation),
                            validateRequiredString(args, "project_name", operation));
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification utility(BitwigApiFacade api, StructuredLogger logger) {
        String operation = "utility_device";
        return tool(operation, "Insert Bitwig Tool, Tuner, or Sampler at the end of a track's device chain, or read a Tuner's live pitch.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["insert","read_tuner"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "utility":{"type":"string","enum":["tool","tuner","sampler"]}
            },"required":["action","track_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                String action = validateRequiredString(args, "action", operation);
                return switch (action) {
                    case "insert" -> {
                        fields(args, operation, "action", "track_index", "project_name", "utility");
                        String name = validateRequiredString(args, "project_name", operation);
                        String utility = validateRequiredString(args, "utility", operation);
                        if (!Set.of("tool", "tuner", "sampler").contains(utility)) throw invalid(operation, "Choose tool, tuner, or sampler");
                        yield api.insertUtility(name, track, utility, operation);
                    }
                    case "read_tuner" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield api.readTuner(track, index(args, "device_index", operation), operation);
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    private static McpServerFeatures.SyncToolSpecification tool(String operation, String description, String schema,
            Function<Map<String, Object>, Map<String, Object>> handler, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(operation).description(description)
            .inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger,
                () -> handler.apply(request.arguments() == null ? Map.of() : request.arguments()))).build();
    }

    private static int index(Map<String, Object> args, String field, String operation) {
        if (args.get(field) instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= 0 && value <= Integer.MAX_VALUE) return (int) value;
        }
        throw invalid(operation, field + " must be a non-negative integer");
    }

    private static void fields(Map<String, Object> args, String operation, String... expected) {
        if (!args.keySet().equals(Set.of(expected))) throw invalid(operation, "Supply the fields for the chosen action");
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
