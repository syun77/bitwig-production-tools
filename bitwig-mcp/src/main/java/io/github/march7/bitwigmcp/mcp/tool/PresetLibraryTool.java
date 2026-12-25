package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.presets.PresetSearch;
import io.github.march7.bitwigmcp.features.presets.PresetSimilarity;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PresetLibraryTool {
    public static List<McpServerFeatures.SyncToolSpecification> specifications(StructuredLogger logger) {
        return specifications(logger, PresetIndex.local());
    }

    public static List<McpServerFeatures.SyncToolSpecification> specifications(StructuredLogger logger, PresetIndex index) {
        var refresh = McpSchema.Tool.builder().name("preset_index")
            .description("Refresh or inspect native Serum 2, Hive, Spire, Sylenth1 and .bwpreset indexes for Serum 2, Spire, VPS Avenger, Hive, ZENOLOGY, Sylenth1 and Xpand!2. Does not change presets.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["refresh","status"],"default":"status"}
                }}
                """).build();
        var search = McpSchema.Tool.builder().name("preset_search")
            .description("Search indexed Bitwig and native presets. Only bwpreset results have preset_path. Run preset_index refresh first. No loading. Use similar_to with a measured preset ID to rank by audio similarity (0-1, higher is closer). Defaults to other plugins and same audition recipe.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "query":{"type":"string","description":"All whitespace-separated words must match across name, folder, plugin, category, tags or description."},
                  "plugins":{"type":"array","items":{"type":"string"},"description":"Any of Serum 2, Spire, Avenger, Hive, ZENOLOGY, Xpand!2, Sylenth1"},
                  "category":{"type":"string","description":"Exact preset category with aliases, e.g. Pad or パッド"},
                  "bank":{"type":"string","description":"Substring of bank or folder"},
                  "format":{"type":"string","enum":["all","bwpreset","native","serumpreset","spire","h2p","fxb"],"default":"all"},
                  "library":{"type":"string","enum":["all","factory","user","packs","system"],"description":"Native library: Serum 2 factory/packs/user, Spire factory/user, Hive system/user, Sylenth1 factory/user. all includes Bitwig presets."},
                  "similar_to":{"type":"string","minLength":1,"description":"Reference preset_search ID with valid preview. Filters apply to candidates. Metadata and diverse only break similarity ties."},
                  "other_plugins_only":{"type":"boolean","default":true,"description":"With similar_to, exclude the reference plugin. The reference itself is always excluded."},
                  "same_recipe":{"type":"boolean","default":true,"description":"With similar_to, require matching audition MIDI and note-off. Set false to broaden if empty; pitch and rhythm may bias results."},
                  "has_preview":{"type":"boolean"},
                  "render_revision":{"type":"string","description":"Exact audition recipe revision"},
                  "audio_tags":{"type":"array","items":{"type":"string"},"description":"All measured tags required, e.g. slow_attack, wide, short_release"},
                  "prefer":{"type":"array","items":{"type":"string"},"description":"Optional literal metadata terms for ranking"},
                  "diverse":{"type":"boolean","default":false},
                  "limit":{"type":"integer","minimum":1,"maximum":100,"default":20},
                  "offset":{"type":"integer","minimum":0,"default":0}
                }}
                """).build();
        return List.of(
            McpServerFeatures.SyncToolSpecification.builder().tool(refresh)
                .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation("preset_index",
                    request.arguments() == null ? Map.of() : request.arguments(), logger,
                    (args, op) -> {
                        Object action = args.getOrDefault("action", "status");
                        if (!Set.of("action").containsAll(args.keySet()) ||
                                !("refresh".equals(action) || "status".equals(action)))
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, "Expected action refresh or status");
                        return "refresh".equals(action);
                    }, update -> update ? index.refresh() : index.status())).build(),
            McpServerFeatures.SyncToolSpecification.builder().tool(search)
                .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation("preset_search",
                    request.arguments() == null ? Map.of() : request.arguments(), logger,
                    PresetLibraryTool::parse, index::search)).build());
    }

    static PresetSearch parse(Map<String, Object> args, String op) {
        if (!Set.of("query", "plugins", "category", "bank", "format", "library", "prefer", "diverse", "limit", "offset", "has_preview", "render_revision", "audio_tags",
                "similar_to", "other_plugins_only", "same_recipe")
                .containsAll(args.keySet())) throw invalid("Unexpected parameter");
        String format = args.containsKey("format") ? string(args, "format") : "all";
        if (!Set.of("all", "bwpreset", "native", "serumpreset", "spire", "h2p", "fxb").contains(format))
            throw invalid("Invalid preset format");
        String library = args.containsKey("library") ? string(args, "library") : "all";
        if (!Set.of("all", "factory", "user", "packs", "system").contains(library))
            throw invalid("Invalid native library");
        if (!(args.getOrDefault("diverse", false) instanceof Boolean diverse)) throw invalid("Expected boolean diverse");
        var plugins = strings(args, "plugins").stream().map(PresetSearch::plugin).distinct().toList();
        if (plugins.contains("")) throw invalid("Supported plugins: " + PresetIndex.PLUGINS);
        if (args.containsKey("has_preview") && !(args.get("has_preview") instanceof Boolean))
            throw invalid("Expected boolean has_preview");
        PresetSimilarity similarity = null;
        if (args.containsKey("similar_to") || args.containsKey("other_plugins_only") || args.containsKey("same_recipe")) {
            String id = string(args, "similar_to");
            if (id.isBlank()) throw invalid("Expected nonempty similar_to preset ID");
            if (!(args.getOrDefault("other_plugins_only", true) instanceof Boolean other)
                    || !(args.getOrDefault("same_recipe", true) instanceof Boolean same))
                throw invalid("Expected boolean other_plugins_only and same_recipe");
            if (Boolean.FALSE.equals(args.get("has_preview"))) throw invalid("similar_to requires measured previews");
            similarity = new PresetSimilarity(id, other, same);
        }
        return new PresetSearch(string(args, "query"), string(args, "category"), plugins, string(args, "bank"), format, library,
            strings(args, "prefer"), diverse, integer(args, "limit", 20, 1, 100),
            integer(args, "offset", 0, 0, Integer.MAX_VALUE), (Boolean) args.get("has_preview"),
            string(args, "render_revision"), strings(args, "audio_tags"), similarity);
    }

    private static String string(Map<String, Object> args, String key) {
        if (args.getOrDefault(key, "") instanceof String value) return value.strip();
        throw invalid("Expected string " + key);
    }

    private static List<String> strings(Map<String, Object> args, String key) {
        if (args.getOrDefault(key, List.of()) instanceof List<?> list &&
                list.stream().allMatch(o -> o instanceof String s && !s.isBlank()))
            return list.stream().map(String.class::cast).map(String::strip).distinct().toList();
        throw invalid("Expected nonempty strings in " + key);
    }

    private static int integer(Map<String, Object> args, String key, int fallback, int min, int max) {
        if (args.getOrDefault(key, fallback) instanceof Number n && n.doubleValue() == n.intValue()
                && n.intValue() >= min && n.intValue() <= max) return n.intValue();
        throw invalid("Invalid integer " + key);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, "preset_search", message);
    }
}
