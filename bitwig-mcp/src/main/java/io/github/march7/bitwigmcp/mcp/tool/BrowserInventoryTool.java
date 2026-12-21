package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class BrowserInventoryTool {
    public static McpServerFeatures.SyncToolSpecification browser(BitwigApiFacade facade, StructuredLogger logger) {
        String operation = "browser_search";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Search Bitwig's insertion browser and filter by category, creator, and tag. Returns available filter values.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0,"description":"Index from list_tracks"},
                  "query":{"type":"string"},
                  "category":{"type":"string","minLength":1},
                  "creator":{"type":"string","minLength":1},
                  "tag":{"type":"string","minLength":1},
                  "limit":{"type":"integer","minimum":1,"maximum":64}
                },"required":["track_index"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                Map<String, Object> args = request.arguments();
                int track = index(args, "track_index", Integer.MAX_VALUE, operation);
                int limit = args.containsKey("limit") ? index(args, "limit", 64, operation) : 20;
                if (limit == 0) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "limit must be positive");
                String query = args.get("query") instanceof String value ? value : "";
                Map<String, String> filters = new LinkedHashMap<>();
                for (String field : java.util.List.of("category", "creator", "tag")) {
                    if (args.containsKey(field)) filters.put(field, validateRequiredString(args, field, operation));
                }
                return facade.searchPopupBrowser(track, query, filters, limit, operation);
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification chains(ArrangementController arranger, StructuredLogger logger) {
        String operation = "device_chain_list";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("List the arranger track's main device chain and the nested chains within its native containers.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0,"description":"Arranger track index"}
                },"required":["track_index"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger,
                () -> arranger.deviceChains(index(request.arguments(), "track_index", Integer.MAX_VALUE, operation))))
            .build();
    }

    private static int index(Map<String, Object> args, String field, int max, String operation) {
        if (args != null && args.get(field) instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= 0 && value <= max) return (int) value;
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, field + " must be an integer in range");
    }
}
