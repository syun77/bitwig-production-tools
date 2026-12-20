package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.MidiExportRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.data.MidiExportRequest.OPERATION;

public final class MidiExportTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController controller, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Export the active arranger project or a single arranger note clip to a new .mid file using Bitwig's native MIDI exporter.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "output_path":{"type":"string","description":"Absolute path to a new MIDI file"},
                  "track_index":{"type":"integer","minimum":0},
                  "clip_index":{"type":"integer","minimum":0}
                },"required":["output_path"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION,
                request.arguments(), logger, MidiExportTool::validate, controller::exportMidi)).build();
    }

    private static MidiExportRequest validate(Map<String, Object> args, String operation) {
        if (!(args.get("output_path") instanceof String value) || value.isBlank()) {
            throw invalid("output_path is required");
        }
        Path path;
        try {
            path = Path.of(value).normalize();
        } catch (InvalidPathException exception) {
            throw invalid("output_path is invalid");
        }
        if (!path.isAbsolute() || path.getFileName() == null
                || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mid")
                || !Files.isDirectory(path.getParent()) || Files.exists(path)) {
            throw invalid("output_path must be an unused absolute .mid path in an existing directory");
        }
        Integer track = index(args, "track_index");
        Integer clip = index(args, "clip_index");
        if ((track == null) != (clip == null)) {
            throw invalid("Specify both track_index and clip_index for a clip export, or omit both for the project");
        }
        return new MidiExportRequest(path, track, clip);
    }

    private static Integer index(Map<String, Object> args, String key) {
        if (!args.containsKey(key)) {
            return null;
        }
        if (args.get(key) instanceof Number number) {
            double value = number.doubleValue();
            if (value >= 0 && value <= Integer.MAX_VALUE && value == Math.rint(value)) {
                return (int) value;
            }
        }
        throw invalid(key + " must be a non-negative integer");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
