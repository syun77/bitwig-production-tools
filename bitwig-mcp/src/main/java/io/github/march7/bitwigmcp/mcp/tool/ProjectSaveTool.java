package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;

public final class ProjectSaveTool {
    private static final String NAME = "project_save";

    private ProjectSaveTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(
            BitwigApiFacade facade, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder()
            .name(NAME)
            .description("Invoke Bitwig's Save action for the active project if its name matches project_name. "
                + "Returns when the action is invoked. First-time saves can open Bitwig's Save dialog.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                    "project_name":{"type":"string","minLength":1,"description":"Expected active project name from project_snapshot"}
                },"required":["project_name"]}
                """)
            .build();
        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                NAME, request.arguments(), logger, (args, operation) -> {
                    if (args.get("project_name") instanceof String name && !name.isBlank()) {
                        return name;
                    }
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "project_name must be a non-empty string");
                },
                name -> Map.of("project_name", facade.requestProjectSave(name), "save_requested", true)))
            .build();
    }
}
