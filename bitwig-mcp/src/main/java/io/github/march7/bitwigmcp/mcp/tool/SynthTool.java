package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigDens8;
import io.github.march7.bitwigmcp.bitwig.BitwigMorph;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import java.util.function.Function;

public final class SynthTool {
    public static SyncToolSpecification morph(BitwigMorph synth, StructuredLogger logger) {
        return inspectTool("morph_inspect", logger, "Read MORPH CLAP oscillator, filter, amplifier, LFO, Pluck, VowelPos, VowelQ, VowelMix and StepGlide controls. Indices start at zero.",
            synth::inspect);
    }

    public static SyncToolSpecification plan(BitwigMorph session, StructuredLogger logger) {
        return tool("morph_plan", logger,
            "Preview MORPH changes. Pluck uses steps of 0.01. Use normalized from/to (0..1), not display units. No writes.",
            Map.of("target_id", STRING, "revision", STRING, "changes", """
                {"type":"array","minItems":1,"maxItems":32,"items":{"type":"object","additionalProperties":false,
                 "required":["key","from","to"],"properties":{"key":{"type":"string","minLength":1},
                 "from":{"type":"number","minimum":0,"maximum":1},"to":{"type":"number","minimum":0,"maximum":1}}}}
                """), a -> session.plan((String) a.get("target_id"), (String) a.get("revision"), (List<?>) a.get("changes")));
    }

    public static SyncToolSpecification apply(BitwigMorph session, StructuredLogger logger) {
        return tool("morph_apply", logger, "Apply a MORPH plan while stopped. Verify status, retain change_id and use the returned revision.",
            Map.of("plan_id", STRING), a -> session.apply((String) a.get("plan_id")));
    }

    public static SyncToolSpecification revert(BitwigMorph session, StructuredLogger logger) {
        return tool("morph_revert", logger, "Revert a MORPH change while stopped. Check conflicts and unrestored, then inspect again.",
            Map.of("change_id", STRING), a -> session.revert((String) a.get("change_id")));
    }

    public static SyncToolSpecification audition(BitwigMorph session, StructuredLogger logger) {
        return auditionTool("morph_audition", "MORPH", logger, session::audition);
    }

    public static SyncToolSpecification dens8(BitwigDens8 synth, StructuredLogger logger) {
        return tool("dens8_inspect", logger,
            "Set all_parameters=true for all synth controls. Default reads 12 DENS8 controls and Dens8Edge on v0.7. Set include_macros=true to also inspect and edit M1-M4 levels. Includes routes and effective values when available.",
            Map.of("project_name", STRING, "track_index", INDEX, "device_index", INDEX,
                "all_parameters", "{\"type\":\"boolean\"}", "include_macros", "{\"type\":\"boolean\"}"), a -> synth.inspect((String)a.get("project_name"),
                (int)a.get("track_index"), (int)a.get("device_index"), Boolean.TRUE.equals(a.get("include_macros")), Boolean.TRUE.equals(a.get("all_parameters"))),
            Set.of("include_macros","all_parameters"));
    }

    public static SyncToolSpecification preset(BitwigDens8 synth, StructuredLogger logger) {
        return tool("dens8_preset_plan",logger,"Preview factory preset from preset_recommend or template:supersaw. Requires all_parameters. Leaves macros and Edge unchanged.",
            Map.of("target_id",STRING,"revision",STRING,"preset_id",STRING),
            a->synth.preset((String)a.get("target_id"),(String)a.get("revision"),(String)a.get("preset_id")));
    }

    public static SyncToolSpecification getView(BitwigDens8 synth, StructuredLogger logger) {
        return tool("dens8_get_view", logger, "Read DENS8 view selection, editor state and busy flag.",
            Map.of("target_id", STRING), a -> synth.getView((String)a.get("target_id")));
    }

    public static SyncToolSpecification setView(BitwigDens8 synth, StructuredLogger logger) {
        return tool("dens8_set_view", logger, "Select expert, analog_lab or macros while stopped. Does not open a closed window.",
            Map.of("target_id", STRING, "view", """
                {"type":"string","enum":["expert","analog_lab","macros"]}
                """), a -> synth.setView((String)a.get("target_id"), (String)a.get("view")));
    }

    public static SyncToolSpecification routes(BitwigDens8 synth, StructuredLogger logger) {
        return tool("dens8_get_routes", logger, "Read 32 macro slots, signed depths and base/now values from the inspected DENS8.",
            Map.of("target_id", STRING), a -> synth.getRoutes((String)a.get("target_id")));
    }

    public static SyncToolSpecification plan(BitwigDens8 session, StructuredLogger logger) {
        return tool("dens8_plan", logger,
            "Preview inspected controls plus M1-M4 if inspected with include_macros. Use normalized from/to (0..1), not display units. No writes.",
            Map.of("target_id", STRING, "revision", STRING, "changes", """
                {"type":"array","minItems":1,"maxItems":109,"items":{"type":"object","additionalProperties":false,
                 "required":["key","from","to"],"properties":{"key":{"type":"string","minLength":1},
                 "from":{"type":"number","minimum":0,"maximum":1},"to":{"type":"number","minimum":0,"maximum":1}}}}
                """), a -> session.plan((String) a.get("target_id"), (String) a.get("revision"), (List<?>) a.get("changes")));
    }

    public static SyncToolSpecification apply(BitwigDens8 session, StructuredLogger logger) {
        return tool("dens8_apply", logger, "Apply a DENS8 plan while stopped. Verify status, retain change_id and use the returned revision.",
            Map.of("plan_id", STRING), a -> session.apply((String) a.get("plan_id")));
    }

    public static SyncToolSpecification revert(BitwigDens8 session, StructuredLogger logger) {
        return tool("dens8_revert", logger, "Revert a DENS8 change while stopped. Check conflicts and unrestored, then inspect again.",
            Map.of("change_id", STRING), a -> session.revert((String) a.get("change_id")));
    }

    interface Audition {
        Object play(String target, String revision, int note, int velocity, int durationMs);
    }

    public static SyncToolSpecification audition(BitwigDens8 session, StructuredLogger logger) {
        return auditionTool("dens8_audition", "DENS8", logger, session::audition);
    }

    static final String STRING = "{\"type\":\"string\",\"minLength\":1}";
    static final String INDEX = "{\"type\":\"integer\",\"minimum\":0}";

    static SyncToolSpecification tool(String op, StructuredLogger logger, String description,
            Map<String, String> properties, Function<Map<String, Object>, Object> action) {
        return tool(op, logger, description, properties, action, Set.of());
    }

    private static SyncToolSpecification tool(String op, StructuredLogger logger, String description,
            Map<String, String> properties, Function<Map<String, Object>, Object> action, Set<String> optional) {
        var fields = new StringJoiner(",");
        var required = new StringJoiner(",");
        properties.forEach((key, schema) -> {
            fields.add("\"" + key + "\":" + schema);
            if (!optional.contains(key)) required.add("\"" + key + "\"");
        });
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
            """.formatted(fields, required);
        var tool = McpSchema.Tool.builder().name(op).description(description).inputSchema(McpJson.MAPPER, schema).build();
        return SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) ->
            McpErrorHandler.executeWithErrorHandling(op, logger, () -> {
                var args = request.arguments();
                if (args == null || !properties.keySet().containsAll(args.keySet())) throw invalid(op);
                properties.forEach((key, type) -> {
                    if (!args.containsKey(key) && optional.contains(key)) return;
                    Object value = args.get(key);
                    if (type.startsWith("{\"type\":\"string\"") ? !(value instanceof String s && !s.isBlank())
                        : type.startsWith("{\"type\":\"integer\"") ? !(value instanceof Integer i && i >= 0)
                        : type.startsWith("{\"type\":\"boolean\"") ? !(value instanceof Boolean)
                        : !(value instanceof List<?>)) throw invalid(op);
                });
                return action.apply(args);
            })).build();
    }

    static BitwigApiException invalid(String op) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, "Invalid " + op.split("_", 2)[0].toUpperCase(Locale.ROOT) + " arguments. Check the tool schema.");
    }

    interface Inspector {
        Object inspect(String project, int track, int device);
    }

    static SyncToolSpecification inspectTool(String operation, StructuredLogger logger, String description,
                                              Inspector inspector) {
        return tool(operation, logger, description,
            Map.of("project_name", STRING, "track_index", INDEX, "device_index", INDEX),
            a -> inspector.inspect((String) a.get("project_name"), (int) a.get("track_index"), (int) a.get("device_index")));
    }

    static SyncToolSpecification auditionTool(String operation, String product, StructuredLogger logger, Audition play) {
        return tool(operation, logger, "Play one live note through the stopped " + product + " track. Use the latest inspect/apply IDs. For A/B use the same note, velocity and duration_ms, e.g. 60, 80, 600.",
            Map.of("target_id", STRING, "revision", STRING,
                "note", "{\"type\":\"integer\",\"minimum\":0,\"maximum\":127}",
                "velocity", "{\"type\":\"integer\",\"minimum\":1,\"maximum\":127}",
                "duration_ms", "{\"type\":\"integer\",\"minimum\":50,\"maximum\":5000}"),
            a -> play.play((String) a.get("target_id"), (String) a.get("revision"),
                (int) a.get("note"), (int) a.get("velocity"), (int) a.get("duration_ms")));
    }
}
