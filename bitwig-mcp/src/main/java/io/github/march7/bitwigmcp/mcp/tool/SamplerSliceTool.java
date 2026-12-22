package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SamplerSliceTool {
    private static final String TARGET_PROPERTIES = """
        "track_index":{"type":"integer","minimum":0,"description":"Zero-based arranger track index"},
        "device_index":{"type":"integer","minimum":0,"description":"Zero-based device index in the track's main chain"},
        "nested_path":{"type":"array","maxItems":32,"items":{"type":"object","additionalProperties":false,
          "properties":{"component":{"type":"string","minLength":1},"chain_index":{"type":"integer","minimum":0},
          "device_index":{"type":"integer","minimum":0}},"required":["component","device_index"]}}
        """;

    public static List<McpServerFeatures.SyncToolSpecification> specifications(
            ArrangementController controller, StructuredLogger logger) {
        return List.of(
            specification(controller, logger, SamplerSliceRequest.GET,
                "Read Sliced Sampler mode, sample bounds, and slice positions in source seconds. "
                    + "Manual markers include position_seconds for subsequent editing.",
                """
                {"type":"object","additionalProperties":false,"properties":{%s},
                 "required":["track_index","device_index"]}
                """.formatted(TARGET_PROPERTIES)),
            specification(controller, logger, SamplerSliceRequest.AVERAGE_PITCH,
                "Read Bitwig's detected average pitch over the entire loaded source file of a Single or Sliced Sampler. "
                    + "Starts pitch analysis if needed. Does not change the root key or require playback.",
                """
                {"type":"object","additionalProperties":false,"properties":{%s},
                 "required":["track_index","device_index"]}
                """.formatted(TARGET_PROPERTIES)),
            specification(controller, logger, SamplerSliceRequest.EDIT,
                "Add, move or delete a manual marker or set the slicing mode of an existing Sliced Sampler. "
                    + "Each edit uses Bitwig's native undo history.",
                """
                {"type":"object","additionalProperties":false,"properties":{%s,
                  "action":{"type":"string","enum":["add","move","delete","set_mode"]},
                  "position_seconds":{"type":"number","minimum":0,"description":"Source sample position to add, or existing manual marker position from sampler_get_slices"},
                  "new_position_seconds":{"type":"number","minimum":0,"description":"Destination in source sample seconds for move"},
                  "mode":{"type":"string","enum":["divisions","beats","onsets","pitch","manual"]}
                },"required":["track_index","device_index","action"]}
                """.formatted(TARGET_PROPERTIES)));
    }

    private static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController controller, StructuredLogger logger, String name, String description, String schema) {
        var tool = McpSchema.Tool.builder().name(name).description(description).inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                name, request.arguments(), logger, SamplerSliceTool::validate, controller::samplerSlices))
            .build();
    }

    private static SamplerSliceRequest validate(Map<String, Object> args, String operation) {
        int track = index(args, "track_index", operation);
        int device = index(args, "device_index", operation);
        var path = nestedPath(args, operation);
        if (operation.equals(SamplerSliceRequest.GET)) {
            requireFields(args, operation, Set.of());
            return new SamplerSliceRequest(track, device, path, new SamplerSliceRequest.Read());
        }
        if (operation.equals(SamplerSliceRequest.AVERAGE_PITCH)) {
            requireFields(args, operation, Set.of());
            return new SamplerSliceRequest(track, device, path, new SamplerSliceRequest.AveragePitch());
        }
        if (!(args.get("action") instanceof String action)) {
            throw invalid(operation, "action is required");
        }
        SamplerSliceRequest.Action edit = switch (action) {
            case "add" -> {
                requireFields(args, operation, Set.of("action", "position_seconds"));
                yield new SamplerSliceRequest.Add(number(args, "position_seconds", operation));
            }
            case "move" -> {
                requireFields(args, operation, Set.of("action", "position_seconds", "new_position_seconds"));
                yield new SamplerSliceRequest.Move(number(args, "position_seconds", operation),
                    number(args, "new_position_seconds", operation));
            }
            case "delete" -> {
                requireFields(args, operation, Set.of("action", "position_seconds"));
                yield new SamplerSliceRequest.Delete(number(args, "position_seconds", operation));
            }
            case "set_mode" -> {
                requireFields(args, operation, Set.of("action", "mode"));
                SamplerSliceRequest.Mode mode = null;
                for (SamplerSliceRequest.Mode candidate : SamplerSliceRequest.Mode.values()) {
                    if (candidate.name().toLowerCase(Locale.ROOT).equals(args.get("mode"))) {
                        mode = candidate;
                        break;
                    }
                }
                if (mode == null) {
                    throw invalid(operation, "mode must be divisions, beats, onsets, pitch, or manual");
                }
                yield new SamplerSliceRequest.SetMode(mode);
            }
            default -> throw invalid(operation, "Unknown sampler slice action");
        };
        return new SamplerSliceRequest(track, device, path, edit);
    }

    private static List<SamplerSliceRequest.NestedStep> nestedPath(Map<String, Object> args, String operation) {
        if (!args.containsKey("nested_path")) {
            return List.of();
        }
        if (!(args.get("nested_path") instanceof List<?> path) || path.size() > 32) {
            throw invalid(operation, "nested_path must be an array of at most 32 steps");
        }
        var result = new ArrayList<SamplerSliceRequest.NestedStep>();
        for (Object item : path) {
            if (!(item instanceof Map<?, ?> step) || !(step.get("component") instanceof String component)
                    || component.isBlank() || !Set.of("component", "chain_index", "device_index").containsAll(step.keySet())) {
                throw invalid(operation, "A nested path step must identify a chain component and a device index");
            }
            int device = index(Map.of("device_index", step.get("device_index") instanceof Number n ? n : -1),
                "device_index", operation);
            Integer chain = step.containsKey("chain_index")
                ? index(Map.of("chain_index", step.get("chain_index") instanceof Number n ? n : -1), "chain_index", operation)
                : null;
            result.add(new SamplerSliceRequest.NestedStep(component, chain, device));
        }
        return result;
    }

    private static void requireFields(Map<String, Object> args, String operation, Set<String> fields) {
        for (String key : args.keySet()) {
            if (!key.equals("track_index") && !key.equals("device_index") && !key.equals("nested_path") && !fields.contains(key)) {
                throw invalid(operation, key + " is not supported for this operation");
            }
        }
    }

    private static double number(Map<String, Object> args, String key, String operation) {
        if (args.get(key) instanceof Number value && Double.isFinite(value.doubleValue()) && value.doubleValue() >= 0) {
            return value.doubleValue();
        }
        throw invalid(operation, key + " must be a finite non-negative number");
    }

    private static int index(Map<String, Object> args, String key, String operation) {
        double value = number(args, key, operation);
        if (value > Integer.MAX_VALUE || value != Math.rint(value)) {
            throw invalid(operation, key + " must be a non-negative integer");
        }
        return (int) value;
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
