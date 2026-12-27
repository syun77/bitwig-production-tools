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
            .description("Filter the insertion browser by category, creator and tag. Match all query words against up to 1024 result names. result_count counts scanned matches only when truncated.")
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

    public static McpServerFeatures.SyncToolSpecification panel(BitwigApiFacade facade, StructuredLogger logger) {
        String operation = "browser_panel_search";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Search the main window's right-hand Browser Panel and read its result names. "
                + "Translate the requested use into Bitwig search keywords, for example kick or rimshot. "
                + "Use the Samples + Clips or Drum Hits source for samples. Omit source to keep the current "
                + "source and discover its available_sources. Read filter_options for available filter sections and values.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "query":{"type":"string","maxLength":256,"description":"Bitwig search text; an empty string clears it"},
                  "source":{"type":"string","minLength":1,"description":"Exact display name from available_sources"},
                  "filters":{"type":"object","maxProperties":12,
                             "additionalProperties":{"type":"string","minLength":1,"maxLength":256},
                             "description":"Map displayed filter section names to exact option names"},
                  "reset_filters":{"type":"boolean","description":"Clear existing panel filters; defaults to true when query or source is supplied"},
                  "limit":{"type":"integer","minimum":1,"maximum":64,"default":20,
                           "description":"Maximum names returned to MCP"}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                Object query = args.get("query");
                Object reset = args.get("reset_filters");
                if ((args.containsKey("query") && (!(query instanceof String text) || text.length() > 256))
                        || (args.containsKey("reset_filters") && !(reset instanceof Boolean))
                        || !java.util.Set.of("query", "source", "reset_filters", "limit", "filters").containsAll(args.keySet())) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Invalid Browser Panel search arguments");
                }
                String source = args.containsKey("source") ? validateRequiredString(args, "source", operation) : null;
                int limit = args.containsKey("limit") ? index(args, "limit", 64, operation) : 20;
                if (limit == 0) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "limit must be positive");
                Map<String, String> filters = new LinkedHashMap<>();
                if (args.containsKey("filters")) {
                    if (!(args.get("filters") instanceof Map<?, ?> values) || values.size() > 12) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "filters must be an object of up to 12 sections");
                    }
                    for (var entry : values.entrySet()) {
                        if (!(entry.getKey() instanceof String name) || name.isBlank()
                                || !(entry.getValue() instanceof String value) || value.isBlank() || value.length() > 256) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                                "Each filter needs a displayed section name and option name");
                        }
                        filters.put(name, value);
                    }
                }
                return facade.searchBrowserPanel(source, (String) query,
                    reset instanceof Boolean value ? value : source != null || query != null, filters, limit, operation);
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
