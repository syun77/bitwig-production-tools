package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.BitwigMcpExtensionDefinition;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.ParameterInfo;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** Read-only project, transport, and explicit current-selection snapshot. */
public final class ProjectSnapshotTool {
    private static final String TOOL_NAME = "project_snapshot";

    private ProjectSnapshotTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(
            BitwigMcpExtensionDefinition definition,
            BitwigApiFacade facade,
            StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {},
              "additionalProperties": false
            }""";
        var tool = McpSchema.Tool.builder()
            .name(TOOL_NAME)
            .description("Read a project snapshot with MCP version, project and audio-engine state, transport, global scale, project parameters, and the current user-selected track/device. Does not change selection.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> McpErrorHandler.executeWithErrorHandling(TOOL_NAME, logger, () -> {
                Map<String, Object> response = new LinkedHashMap<>();
                List<String> partialFailures = new ArrayList<>();
                response.put("bitwig_mcp_version", definition.getVersion());
                try { response.put("project_name", facade.getProjectName()); }
                catch (Exception e) { response.put("project_name", "Unknown Project"); partialFailures.add("project_name: " + e.getMessage()); }
                try { response.put("audio_engine_active", facade.isAudioEngineActive()); }
                catch (Exception e) { response.put("audio_engine_active", false); partialFailures.add("audio_engine_active: " + e.getMessage()); }
                try { response.put("transport", facade.getTransportStatus()); }
                catch (Exception e) { response.put("transport", Map.of("error", "Transport snapshot unavailable")); partialFailures.add("transport: " + e.getMessage()); }
                try { response.put("global_scale", facade.getGlobalScale()); }
                catch (Exception e) { response.put("global_scale", null); partialFailures.add("global_scale: " + e.getMessage()); }
                try { response.put("project_parameters", parameters(facade.getProjectParameters())); }
                catch (Exception e) { response.put("project_parameters", List.of()); partialFailures.add("project_parameters: " + e.getMessage()); }
                try { response.put("selected_track", facade.getSelectedTrackInfo()); }
                catch (Exception e) { response.put("selected_track", null); partialFailures.add("selected_track: " + e.getMessage()); }
                try { response.put("selected_device", facade.getSelectedDeviceInfo()); }
                catch (Exception e) { response.put("selected_device", null); partialFailures.add("selected_device: " + e.getMessage()); }
                if (!partialFailures.isEmpty()) response.put("partial_failures", partialFailures);
                return response;
            });

        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler(handler).build();
    }

    private static List<Map<String, Object>> parameters(List<ParameterInfo> parameters) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ParameterInfo parameter : parameters) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("index", parameter.index());
            value.put("name", parameter.name());
            value.put("value", parameter.value());
            value.put("display_value", parameter.display_value());
            result.add(value);
        }
        return result;
    }
}
