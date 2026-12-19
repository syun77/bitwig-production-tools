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

public final class ProjectHistoryTool {
    private ProjectHistoryTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(
            BitwigApiFacade facade, StructuredLogger logger, boolean undo) {
        String name = undo ? "project_undo" : "project_redo";
        var tool = McpSchema.Tool.builder().name(name)
            .description((undo ? "Undo" : "Redo") + " one action on the active project with the given name.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                    "project_name":{"type":"string","minLength":1,"description":"Expected active project name"}
                },"required":["project_name"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                name, request.arguments(), logger, (args, operation) -> {
                    if (args.get("project_name") instanceof String project && !project.isBlank()) {
                        return project;
                    }
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                        "project_name must be a non-empty string");
                }, project -> Map.of("project_name", project, "changed", facade.editProjectHistory(project, undo))))
            .build();
    }
}
