package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.Phaz6Session;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import java.util.function.Function;

public final class Phaz6Tool {
    private static final String STRING = "{\"type\":\"string\",\"minLength\":1}";
    private static final String INDEX = "{\"type\":\"integer\",\"minimum\":0}";

    private static SyncToolSpecification tool(String op, StructuredLogger logger, String description,
            Map<String, String> properties, Function<Map<String, Object>, Object> action) {
        var fields = new StringJoiner(",");
        var required = new StringJoiner(",");
        properties.forEach((key, schema) -> {
            fields.add("\"" + key + "\":" + schema);
            required.add("\"" + key + "\"");
        });
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
            """.formatted(fields, required);
        var tool = McpSchema.Tool.builder().name(op).description(description).inputSchema(McpJson.MAPPER, schema).build();
        return SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) ->
            McpErrorHandler.executeWithErrorHandling(op, logger, () -> {
                var args = request.arguments();
                if (args == null || !args.keySet().equals(properties.keySet())) throw invalid(op);
                properties.forEach((key, type) -> {
                    Object value = args.get(key);
                    if (type.equals(STRING) ? !(value instanceof String s && !s.isBlank())
                        : type.startsWith("{\"type\":\"integer\"") ? !(value instanceof Integer i && i >= 0)
                        : !(value instanceof List<?>)) throw invalid(op);
                });
                return action.apply(args);
            })).build();
    }

    private static BitwigApiException invalid(String op) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, "Invalid PHAZ6 arguments. Check the tool schema.");
    }

    public static SyncToolSpecification inspect(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_inspect", logger, "Read PHAZ6 FM LAB integer values, paths and routing on a zero-based arranger main chain.",
            Map.of("project_name", STRING, "track_index", INDEX, "device_index", INDEX),
            a -> session.inspect((String) a.get("project_name"), (int) a.get("track_index"), (int) a.get("device_index")));
    }

    public static SyncToolSpecification plan(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_plan", logger, "Preview edits using inspect keys and exact integer from/to values. No writes. Valid for five minutes.",
            Map.of("target_id", STRING, "revision", STRING, "changes", """
                {"type":"array","minItems":1,"maxItems":86,"items":{"type":"object","additionalProperties":false,
                "properties":{"key":{"type":"string"},"from":{"type":"integer"},"to":{"type":"integer"}},
                "required":["key","from","to"]}}
                """), a -> session.plan((String) a.get("target_id"), (String) a.get("revision"), (List<?>) a.get("changes")));
    }

    public static SyncToolSpecification apply(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_apply", logger, "Apply and verify a PHAZ6 plan while stopped. Retain change_id for revert. Check status.",
            Map.of("plan_id", STRING), a -> session.apply((String) a.get("plan_id")));
    }

    public static SyncToolSpecification revert(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_revert", logger, "Restore a session edit while stopped. Leaves conflicting edits untouched. Check unrestored.",
            Map.of("change_id", STRING), a -> session.revert((String) a.get("change_id")));
    }

    public static SyncToolSpecification audition(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_audition", logger, "Play one live note through the stopped PHAZ6 track. Use the latest inspect/apply IDs. For A/B use the same note, velocity and duration_ms, e.g. 60, 80, 600.",
            Map.of("target_id", STRING, "revision", STRING,
                "note", "{\"type\":\"integer\",\"minimum\":0,\"maximum\":127}",
                "velocity", "{\"type\":\"integer\",\"minimum\":1,\"maximum\":127}",
                "duration_ms", "{\"type\":\"integer\",\"minimum\":50,\"maximum\":5000}"),
            a -> session.audition((String) a.get("target_id"), (String) a.get("revision"),
                (int) a.get("note"), (int) a.get("velocity"), (int) a.get("duration_ms")));
    }

    public static SyncToolSpecification save(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_save_preset", logger, "Save the current PHAZ6 device to a new absolute .bwpreset path in an existing folder. Never overwrites. Use the latest inspect/apply IDs.",
            Map.of("target_id", STRING, "revision", STRING, "output_path", STRING),
            a -> session.save((String) a.get("target_id"), (String) a.get("revision"), (String) a.get("output_path")));
    }

    public static SyncToolSpecification search(StructuredLogger logger) {
        String op = "phaz6_preset_search";
        var tool = McpSchema.Tool.builder().name(op)
            .description("Search all 1056 PHAZ6 factory voices by name, bank or category. Optional exact bank/category filters. Slots are 1-based. Use the returned preset_id unchanged.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "query":{"type":"string"},"bank":{"type":"string"},
                  "category":{"type":"string","description":"Bass, Bell, Brass, Keys, Lead, Pad, Pluck, Strings, FX, Percussion or Other"},
                  "offset":{"type":"integer","minimum":0,"default":0},
                  "limit":{"type":"integer","minimum":1,"maximum":100,"default":20}}}
                """).build();
        return SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) ->
            McpErrorHandler.executeWithErrorHandling(op, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                for (var e : args.entrySet()) {
                    boolean valid = switch (e.getKey()) {
                        case "query", "bank", "category" -> e.getValue() instanceof String;
                        case "offset", "limit" -> e.getValue() instanceof Integer;
                        default -> false;
                    };
                    if (!valid) throw invalid(op);
                }
                return Phaz6Session.search((String) args.getOrDefault("query", ""), (String) args.getOrDefault("bank", ""),
                    (String) args.getOrDefault("category", ""), (int) args.getOrDefault("offset", 0),
                    (int) args.getOrDefault("limit", 20));
            })).build();
    }

    public static SyncToolSpecification select(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_preset_select", logger, "Load a factory bank and voice while stopped, replacing the current edit. Verify 86 values. Use returned target_id and revision with phaz6_audition. Only the latest selection can be restored.",
            Map.of("target_id", STRING, "revision", STRING, "preset_id", STRING),
            a -> session.select((String) a.get("target_id"), (String) a.get("revision"), (String) a.get("preset_id")));
    }

    public static SyncToolSpecification restore(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_preset_restore", logger, "Restore the bank and edited voice immediately before the latest factory selection. Requires unchanged selection.",
            Map.of("target_id", STRING, "revision", STRING, "restore_id", STRING),
            a -> session.restore((String) a.get("target_id"), (String) a.get("revision"), (String) a.get("restore_id")));
    }
}
