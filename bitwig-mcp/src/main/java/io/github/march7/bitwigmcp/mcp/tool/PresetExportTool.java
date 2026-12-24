package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetExport;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static io.github.march7.bitwigmcp.bitwig.BitwigPresetExport.OPERATION;
import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class PresetExportTool {
    public static McpServerFeatures.SyncToolSpecification specification(BitwigPresetExport exporter,
            BitwigApiFacade facade, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("""
                Batch-convert external preset files in a directory tree to Bitwig .bwpreset files.
                Start with an empty arranger scratch track and active audio engine. Poll status using
                job_id and next_offset. Cancel stops between files. Existing outputs are skipped.
                Supports .vstpreset, .fxp and .h2p files that Bitwig can load.
                """)
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"enum":["start","status","cancel"]},
                  "project_name":{"type":"string","minLength":1},
                  "track_index":{"type":"integer","minimum":0,"description":"Empty scratch track index from arrangement_get_note_clips"},
                  "input_directory":{"type":"string","minLength":1},
                  "output_directory":{"type":"string","minLength":1},
                  "job_id":{"type":"string","minLength":1},
                  "offset":{"type":"integer","minimum":0,"default":0}
                },"required":["action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, PresetExportTool::parse, command -> command.run(exporter, facade))).build();
    }

    public static McpServerFeatures.SyncToolSpecification saveSpecification(BitwigPresetExport exporter,
            BitwigApiFacade facade, StructuredLogger logger) {
        String operation = BitwigPresetExport.SAVE_OPERATION;
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Save an arranger track's main-chain device as a new .bwpreset with its samples embedded.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string","minLength":1},
                  "track_index":{"type":"integer","minimum":0,"description":"Arranger track index"},
                  "device_index":{"type":"integer","minimum":0,"description":"Main-chain device index"},
                  "output_path":{"type":"string","minLength":1,"description":"New absolute .bwpreset path"}
                },"required":["project_name","track_index","device_index","output_path"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation,
                request.arguments(), logger, (args, op) -> {
                    fields(args, Set.of("project_name", "track_index", "device_index", "output_path"), op);
                    String project = validateRequiredString(args, "project_name", op);
                    int track = integer(args.get("track_index"), "track_index", op);
                    int device = integer(args.get("device_index"), "device_index", op);
                    Path output = path(args, "output_path", op);
                    return (Command) (service, api) -> {
                        if (!api.isAudioEngineActive()) {
                            throw new BitwigApiException(ErrorCode.ENGINE_NOT_ACTIVE, op, "Enable the project audio engine");
                        }
                        return service.saveDevice(project, track, device, output);
                    };
                }, command -> command.run(exporter, facade))).build();
    }

    private static Command parse(Map<String, Object> args, String operation) {
        String action = validateRequiredString(args, "action", operation);
        return switch (action) {
            case "start" -> {
                fields(args, Set.of("action", "project_name", "track_index", "input_directory", "output_directory"));
                String project = validateRequiredString(args, "project_name", operation);
                int track = integer(args.get("track_index"), "track_index");
                Path input = path(args, "input_directory");
                Path output = path(args, "output_directory");
                yield (exporter, facade) -> {
                    if (!facade.isAudioEngineActive()) {
                        throw new BitwigApiException(ErrorCode.ENGINE_NOT_ACTIVE, OPERATION, "Enable the project audio engine");
                    }
                    return exporter.start(project, track, input, output);
                };
            }
            case "status", "cancel" -> {
                fields(args, Set.of("action", "job_id", "offset"));
                String id = validateRequiredString(args, "job_id", operation);
                int offset = integer(args.getOrDefault("offset", 0), "offset");
                yield (exporter, facade) -> exporter.status(id, offset, action.equals("cancel"));
            }
            default -> throw invalid("action must be start, status or cancel");
        };
    }

    private static Path path(Map<String, Object> args, String field) {
        return path(args, field, OPERATION);
    }

    private static Path path(Map<String, Object> args, String field, String operation) {
        try {
            return Path.of(validateRequiredString(args, field, operation));
        } catch (InvalidPathException e) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, field + " is not a valid path");
        }
    }

    private static int integer(Object value, String field) {
        return integer(value, field, OPERATION);
    }

    private static int integer(Object value, String field, String operation) {
        if (value instanceof Number number) {
            double n = number.doubleValue();
            if (n == Math.rint(n) && n >= 0 && n <= Integer.MAX_VALUE) {
                return (int) n;
            }
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, field + " must be a nonnegative integer");
    }

    private static void fields(Map<String, Object> args, Set<String> allowed) {
        fields(args, allowed, OPERATION);
    }

    private static void fields(Map<String, Object> args, Set<String> allowed, String operation) {
        if (!allowed.containsAll(args.keySet())) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Unexpected parameter for this action");
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }

    @FunctionalInterface
    private interface Command {
        Map<String, Object> run(BitwigPresetExport exporter, BitwigApiFacade facade);
    }
}
