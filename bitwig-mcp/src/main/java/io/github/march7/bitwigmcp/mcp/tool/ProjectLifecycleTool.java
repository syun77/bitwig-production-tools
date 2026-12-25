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

import java.util.Set;
import java.nio.file.Path;
import java.nio.file.InvalidPathException;

public final class ProjectLifecycleTool {
    public static final String OPERATION = "project_manage";
    private static final Set<String> ACTIONS = Set.of("new", "open_dialog", "next", "previous", "activate_engine", "save_as_dialog", "open", "save_as");
    private record Request(String project, String action, Path path) {}

    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade api, ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Create a Bitwig project, switch between open projects, activate the audio engine with readback, open or save to a project file, or request a native dialog.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string","description":"Current active project name"},
                  "action":{"type":"string","enum":["new","open_dialog","next","previous","activate_engine","save_as_dialog","open","save_as"]},
                  "path":{"type":"string","description":"Absolute .bwproject path for open or save_as"}
                },"required":["project_name","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, call) -> McpErrorHandler.executeWithValidation(OPERATION, call.arguments(), logger,
                (args, operation) -> {
                    if (!(args.get("project_name") instanceof String name) || name.isBlank()
                            || !(args.get("action") instanceof String action) || !ACTIONS.contains(action)) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION,
                            "Provide the active project name and a supported project action");
                    }
                    boolean requiresPath = action.equals("open") || action.equals("save_as");
                    if (requiresPath != args.containsKey("path")) {
                        throw invalid("Supply path only for open or save_as");
                    }
                    return new Request(name, action, requiresPath ? projectPath(args.get("path")) : null);
                }, request -> request.path() == null ? api.manageProject(request.project(), request.action())
                    : arranger.manageProjectFile(request.project(), request.action(), request.path()))).build();
    }

    private static Path projectPath(Object value) {
        if (value instanceof String text) {
            try {
                Path path = Path.of(text).normalize();
                if (path.isAbsolute() && path.getFileName() != null
                        && path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".bwproject")) {
                    return path;
                }
            } catch (InvalidPathException ignored) {
                // Report path errors through MCP parameter validation.
            }
        }
        throw invalid("path must be an absolute .bwproject path");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
