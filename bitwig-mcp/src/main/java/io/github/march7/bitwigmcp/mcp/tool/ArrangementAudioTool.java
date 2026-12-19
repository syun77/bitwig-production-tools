package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;

public final class ArrangementAudioTool {
    public static McpServerFeatures.SyncToolSpecification split(ArrangementController controller, StructuredLogger logger) {
        return specification(controller, logger, "arrangement_split_audio_clip",
            "Split the single arranger audio clip containing split_beat on the exact track. "
                + "An existing audio clip boundary is a no-op.",
            """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "split_beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"}
                },"required":["track_index","split_beat"]}
                """, false);
    }

    public static McpServerFeatures.SyncToolSpecification bounce(ArrangementController controller, StructuredLogger logger) {
        return specification(controller, logger, "arrangement_bounce_audio_in_place",
            "Bounce exactly one arranger audio clip in place using Bitwig's native pre-FX bounce. "
                + "Both bounds must exactly match the clip. Returns the verified local WAV path.",
            """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "start_beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"},
                  "end_beat":{"type":"number","exclusiveMinimum":0,"description":"Exclusive end in quarter-note beats"}
                },"required":["track_index","start_beat","end_beat"]}
                """, true);
    }

    private static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController controller, StructuredLogger logger,
            String name, String description, String schema, boolean bounce) {
        var tool = McpSchema.Tool.builder()
            .name(name)
            .description(description)
            .inputSchema(McpJson.MAPPER, schema)
            .build();
        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                name, request.arguments(), logger, (arguments, operation) -> validate(arguments, operation, bounce),
                controller::editArrangerAudio))
            .build();
    }

    private static ArrangementAudioEdit validate(Map<String, Object> args, String operation, boolean bounce) {
        double index = number(args, "track_index", operation);
        if (index > Integer.MAX_VALUE || index != Math.rint(index)) {
            throw invalid(operation, "track_index must be a non-negative integer");
        }
        double start = number(args, bounce ? "start_beat" : "split_beat", operation);
        Double end = bounce ? number(args, "end_beat", operation) : null;
        if (end != null && end <= start) {
            throw invalid(operation, "end_beat must be greater than start_beat");
        }
        return new ArrangementAudioEdit((int) index, start, end);
    }

    private static double number(Map<String, Object> args, String key, String operation) {
        if (args.get(key) instanceof Number number && Double.isFinite(number.doubleValue())
                && number.doubleValue() >= 0) {
            return number.doubleValue();
        }
        throw invalid(operation, key + " must be a finite non-negative number");
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
