package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

public final class ArrangementInventoryTool {
    private ArrangementInventoryTool() {}

    public static McpServerFeatures.SyncToolSpecification audio(
            ArrangementController controller, StructuredLogger logger) {
        String name = "arrangement_get_audio_clips";
        var tool = McpSchema.Tool.builder().name(name)
            .description("List arranger audio clips with start/end quarter-note beats and source file paths.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                    "track_index":{"type":"integer","minimum":0,"description":"Optional exact arranger track index"}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(name, logger, () -> {
                var args = request.arguments();
                Integer index = null;
                if (args != null && args.containsKey("track_index")) {
                    if (!(args.get("track_index") instanceof Number n) || n.doubleValue() < 0
                            || n.doubleValue() > Integer.MAX_VALUE || n.doubleValue() != Math.rint(n.doubleValue())) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, name, "Invalid track_index");
                    }
                    index = n.intValue();
                }
                return controller.listArrangerAudio(index);
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification markers(
            ArrangementController controller, StructuredLogger logger) {
        String name = "arrangement_get_cue_markers";
        var tool = McpSchema.Tool.builder().name(name)
            .description("List the names and zero-based quarter-note positions of arranger cue markers.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) ->
                McpErrorHandler.executeWithErrorHandling(name, logger, controller::listCueMarkers))
            .build();
    }
}
