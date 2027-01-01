package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.Phaz6Session;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import static io.github.march7.bitwigmcp.mcp.tool.SynthTool.*;

public final class Phaz6Tool {
    public static SyncToolSpecification inspect(Phaz6Session session, StructuredLogger logger) {
        return inspectTool("phaz6_inspect", logger, "Read PHAZ6 0.9 macro assignments, effective values, FM LAB integer values, paths and routing on a zero-based arranger main chain.",
            session::inspect);
    }

    public static SyncToolSpecification getView(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_get_view", logger, "Read the PHAZ6 editor mode using target_id from phaz6_inspect. Requires 0.9.4+.",
            Map.of("target_id", STRING), a -> session.getView((String) a.get("target_id")));
    }

    public static SyncToolSpecification setView(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_set_view", logger, "Switch only the PHAZ6 editor mode while stopped. Use target_id from phaz6_inspect. Does not open the window or change the voice revision.",
            Map.of("target_id", STRING, "view", "{\"type\":\"string\",\"enum\":[\"fm_lab\",\"expert\"]}"),
            a -> session.setView((String) a.get("target_id"), (String) a.get("view")));
    }

    public static SyncToolSpecification plan(Phaz6Session session, StructuredLogger logger) {
        return tool("phaz6_plan", logger, "Preview FM integer edits, pluck (integer 0..100 if available), or macro1..4.name (string), .value (0..100), .route1..8 (null or {target,depth}, signed 1..99). Use exact from/to. No writes. Valid for five minutes.",
            Map.of("target_id", STRING, "revision", STRING, "changes", """
                {"type":"array","minItems":1,"maxItems":127,"items":{"type":"object","additionalProperties":false,
                "properties":{"key":{"type":"string"},"from":{"oneOf":[{"type":"integer"},{"type":"string"},{"type":"null"},{"type":"object","additionalProperties":false,"required":["target","depth"],"properties":{"target":{"type":"string"},"depth":{"type":"integer","minimum":-99,"maximum":99}}}]},
                "to":{"oneOf":[{"type":"integer"},{"type":"string"},{"type":"null"},{"type":"object","additionalProperties":false,"required":["target","depth"],"properties":{"target":{"type":"string"},"depth":{"type":"integer","minimum":-99,"maximum":99}}}]}},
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
        return auditionTool("phaz6_audition", "PHAZ6", logger, session::audition);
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
