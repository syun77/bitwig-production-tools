package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.data.AudioExportRequest.OPERATION;

public final class AudioExportTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Render the active project's arranger master or stems to 24-bit WAV using Bitwig's native exporter.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string"},
                  "mode":{"type":"string","enum":["master","stems"]},
                  "output_path":{"type":"string","description":"New absolute .wav path for master or new directory path for stems"},
                  "start_beat":{"type":"number","minimum":0},
                  "end_beat":{"type":"number","minimum":0}
                },"required":["project_name","mode","output_path","start_beat","end_beat"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, AudioExportTool::validate, arranger::exportAudio)).build();
    }

    private static AudioExportRequest validate(Map<String, Object> args, String operation) {
        if (!(args.get("project_name") instanceof String name) || name.isBlank()
                || !(args.get("output_path") instanceof String pathText) || pathText.isBlank()
                || !(args.get("mode") instanceof String mode) || !("master".equals(mode) || "stems".equals(mode))) {
            throw invalid("Specify the project name, export mode and output path");
        }
        boolean stems = mode.equals("stems");
        Path path;
        try {
            path = Path.of(pathText).normalize();
        } catch (InvalidPathException error) {
            throw invalid("output_path is not valid");
        }
        if (!path.isAbsolute() || path.getParent() == null
                || (!stems && !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav"))) {
            throw invalid("Use an absolute output path and a .wav extension for the master");
        }
        double start = beat(args, "start_beat");
        double end = beat(args, "end_beat");
        if (start >= end) {
            throw invalid("end_beat must be after start_beat");
        }
        return new AudioExportRequest(name, stems, path, start, end);
    }

    private static double beat(Map<String, Object> args, String field) {
        if (args.get(field) instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() >= 0) {
            return n.doubleValue();
        }
        throw invalid(field + " must be a finite non-negative beat");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
