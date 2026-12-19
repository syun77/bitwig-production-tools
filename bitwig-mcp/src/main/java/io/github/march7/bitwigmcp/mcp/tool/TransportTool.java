package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.TransportController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tools for transport control in Bitwig using unified error handling architecture.
 */
public class TransportTool {
    private static final String TRANSPORT_SET_TEMPO_TOOL = "transport_set_tempo";
    private static final String TRANSPORT_SET_TIME_SIGNATURE_TOOL = "transport_set_time_signature";

    /**
     * Creates a "transport_start" tool specification using the unified error handling system.
     *
     * @param transportController The controller for transport operations
     * @param logger The structured logger for logging operations
     * @return A SyncToolSpecification for the "transport_start" tool
     */
    public static McpServerFeatures.SyncToolSpecification transportStartSpecification(
            TransportController transportController, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {}
            }""";
        var tool = McpSchema.Tool.builder()
            .name("transport_start")
            .description("Start Bitwig's transport playbook.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                "transport_start",
                logger,
                () -> {
                    String resultMessage = transportController.startTransport();
                    return Map.of(
                        "action", "transport_started",
                        "message", resultMessage
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "transport_stop" tool specification using the unified error handling system.
     *
     * @param transportController The controller for transport operations
     * @param logger The structured logger for logging operations
     * @return A SyncToolSpecification for the "transport_stop" tool
     */
    public static McpServerFeatures.SyncToolSpecification transportStopSpecification(
            TransportController transportController, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {}
            }""";
        var tool = McpSchema.Tool.builder()
            .name("transport_stop")
            .description("Stop Bitwig's transport playback.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                "transport_stop",
                logger,
                () -> {
                    String resultMessage = transportController.stopTransport();
                    return Map.of(
                        "action", "transport_stopped",
                        "message", resultMessage
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "transport_set_tempo" tool specification.
     *
     * @param transportController The controller for transport operations
     * @param logger The structured logger for logging operations
     * @return A SyncToolSpecification for the "transport_set_tempo" tool
     */
    public static McpServerFeatures.SyncToolSpecification transportSetTempoSpecification(
            TransportController transportController, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {
                "bpm": {
                  "type": "number",
                  "minimum": 20.0,
                  "maximum": 999.0,
                  "description": "Project tempo in beats per minute"
                }
              },
              "required": ["bpm"]
            }""";
        var tool = McpSchema.Tool.builder()
            .name(TRANSPORT_SET_TEMPO_TOOL)
            .description("Set Bitwig's project tempo in BPM.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                TRANSPORT_SET_TEMPO_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    double bpm = ParameterValidator.validateRequiredDouble(args, "bpm", TRANSPORT_SET_TEMPO_TOOL);
                    String resultMessage = transportController.setTempo(bpm);
                    return Map.of(
                        "action", "tempo_set",
                        "bpm", bpm,
                        "message", resultMessage
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "transport_set_time_signature" tool specification.
     *
     * @param transportController The controller for transport operations
     * @param logger The structured logger for logging operations
     * @return A SyncToolSpecification for the "transport_set_time_signature" tool
     */
    public static McpServerFeatures.SyncToolSpecification transportSetTimeSignatureSpecification(
            TransportController transportController, StructuredLogger logger) {

        var schema = """
            {
              "type": "object",
              "properties": {
                "numerator": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 64,
                  "description": "Time signature numerator"
                },
                "denominator": {
                  "type": "integer",
                  "enum": [1, 2, 4, 8, 16, 32, 64],
                  "description": "Time signature denominator"
                }
              },
              "required": ["numerator", "denominator"]
            }""";
        var tool = McpSchema.Tool.builder()
            .name(TRANSPORT_SET_TIME_SIGNATURE_TOOL)
            .description("Set Bitwig's project time signature, for example 4/4, 3/4, or 6/8.")
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                TRANSPORT_SET_TIME_SIGNATURE_TOOL,
                logger,
                () -> {
                    Map<String, Object> args = req.arguments() == null ? Map.of() : req.arguments();
                    int numerator = ParameterValidator.validateRequiredInteger(args, "numerator", TRANSPORT_SET_TIME_SIGNATURE_TOOL);
                    int denominator = ParameterValidator.validateRequiredInteger(args, "denominator", TRANSPORT_SET_TIME_SIGNATURE_TOOL);
                    String resultMessage = transportController.setTimeSignature(numerator, denominator);
                    return Map.of(
                        "action", "time_signature_set",
                        "time_signature", numerator + "/" + denominator,
                        "numerator", numerator,
                        "denominator", denominator,
                        "message", resultMessage
                    );
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }
}
