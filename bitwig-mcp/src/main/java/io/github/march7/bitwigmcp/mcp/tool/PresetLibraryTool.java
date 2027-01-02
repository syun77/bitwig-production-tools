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
        return specifications(logger,index,null);
    }

    public static List<McpServerFeatures.SyncToolSpecification> specifications(StructuredLogger logger, PresetIndex index,
            PresetMidiTarget target) {
        var refresh = McpSchema.Tool.builder().name("preset_index")
            .description("Refresh or inspect native Serum 2, Hive, Spire, Sylenth1, VPS Avenger, ZENOLOGY, KORG M1 and .bwpreset indexes for Polymer, Serum, Serum 2, Spire, VPS Avenger, Hive, ZENOLOGY, Sylenth1 and Xpand!2. Does not change presets.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["refresh","status"],"default":"status"}
                }}
                """).build();
        var search = McpSchema.Tool.builder().name("preset_search")
            .description("Find indexed synth presets by Japanese request. Prefer view=agent, limit=5. Use has_preview=true for measured sounds. Omit it for Avenger browser tones (bank and category only), KORG M1 (bank Program or Combination) and ZENOLOGY factory tones (bank and bank_slot). semantic_score (0-1) ranks measured preferences, not confidence. Use preset_id for full details and .bwpreset path, preset_load for loadable M1 results, similar_to for audio neighbors. Read only.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  %s
                  "view":{"type":"string","enum":["agent","full"],"description":"agent: compact ranked candidates, default for interpreted requests. full: paths, tags and descriptions, default for legacy keyword searches and preset_id."},
                  "preset_id":{"type":"string","minLength":1,"description":"Retrieve one preset by its search result id. Omit previous search filters."},
                  "search_mode":{"type":"string","enum":["auto","semantic","keyword"],"default":"auto","description":"auto interprets Japanese and recognized timbre requests. semantic enables the local dictionary for English too. keyword requires all literal words."},
                  "query":{"type":"string","description":"Japanese or English genre, mood, scene, tone and keywords, e.g. 夜の都会のパッド. search_tags show sources, tag_score ranks matches, genre_fit estimates acoustic suitability."},
                  "plugins":{"type":"array","items":{"type":"string"},"description":"Any of Polymer, Serum, Serum 2, Spire, Avenger, Hive, ZENOLOGY, Xpand!2, Sylenth1, KORG M1"},
                  "category":{"type":"string","description":"Exact preset category with aliases, e.g. Pad or パッド"},
                  "bank":{"type":"string","description":"Substring of bank or folder"},
                  "format":{"type":"string","enum":["all","bwpreset","native","serumpreset","spire","h2p","fxb","zenology","avenger","m1"],"default":"all"},
                  "library":{"type":"string","enum":["all","factory","user","packs","system"],"description":"Native library: Serum 2 factory/packs/user, Spire factory/user, Hive system/user, Sylenth1 factory/user, Avenger factory/packs, KORG M1 factory, ZENOLOGY factory (browser CSV, no preview required). all includes Bitwig presets."},
                  "similar_to":{"type":"string","minLength":1,"description":"Reference preset_search ID with valid preview. Filters apply to candidates. Metadata and diverse only break similarity ties."},
                  "other_plugins_only":{"type":"boolean","default":true,"description":"With similar_to, exclude the reference plugin. The reference itself is always excluded."},
                  "same_recipe":{"type":"boolean","default":true,"description":"With similar_to, require matching audition MIDI and note-off. Set false to broaden if empty; pitch and rhythm may bias results."},
                  "has_preview":{"type":"boolean"},
                  "render_revision":{"type":"string","description":"Exact audition recipe revision"},
                  "voice_mode":{"type":"string","enum":["poly","mono","mixed","unknown"],"description":"Saved preset mode. Unanalyzed files are excluded."},
                  "min_voices":{"type":"integer","minimum":2,"maximum":256,"description":"Require verified polyphony at or above this count."},
                  "glide":{"type":"boolean","description":"Require confirmed glide setting. Use false to exclude portamento and unverified settings."},
                  "audio_tags":{"type":"array","items":{"type":"string"},"description":"All tags required. Timing/space: slow_attack, wide, short_release. Tone: bright/dark, warm, steady/evolving, clean/noisy, tonal/inharmonic, smooth/punchy, fading/sustained, defined/diffuse, correlated/decorrelated, phase_risk, percussive, balanced. Use query instead for soft preferences."},
                  "prefer":{"type":"array","items":{"type":"string"},"description":"Optional literal metadata terms for ranking"},
                  "diverse":{"type":"boolean","default":false},
                  "limit":{"type":"integer","minimum":1,"maximum":100,"description":"Default 5 for agent, 20 for full."},
                  "offset":{"type":"integer","minimum":0,"default":0}
                }}
                """.formatted(PresetMidiTarget.PROPERTIES)).build();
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
                    (args,op) -> parse(args,op,target), index::search)).build());
    }

    public static PresetSearch parse(Map<String, Object> args, String op) {
        return parse(args,op,null);
    }

    public static PresetSearch parse(Map<String,Object> args, String op, PresetMidiTarget target) {
        if (!Set.of("track_index","match_midi","query", "search_mode", "view", "preset_id", "plugins", "category", "bank", "format", "library", "prefer", "diverse", "limit", "offset", "has_preview", "render_revision", "audio_tags",
                "similar_to", "other_plugins_only", "same_recipe", "voice_mode", "min_voices", "glide")
                .containsAll(args.keySet())) throw invalid("Unexpected parameter");
        String mode=args.containsKey("search_mode")?string(args,"search_mode"):"auto";
        if (!Set.of("auto","semantic","keyword").contains(mode)) throw invalid("Invalid search_mode");
        String query=string(args,"query");
        String idFilter=string(args,"preset_id");
        if (args.containsKey("preset_id") && idFilter.isBlank()) throw invalid("Expected nonempty preset_id");
        String view=args.containsKey("view")?string(args,"view"):
            (idFilter.isEmpty() && PresetSearch.natural(query,mode)?"agent":"full");
        if (!Set.of("agent","full").contains(view)) throw invalid("Invalid view");
        String format = args.containsKey("format") ? string(args, "format") : "all";
        if (!Set.of("all", "bwpreset", "native", "serumpreset", "spire", "h2p", "fxb", "zenology", "avenger", "m1").contains(format))
            throw invalid("Invalid preset format");
        String library = args.containsKey("library") ? string(args, "library") : "all";
        if (!Set.of("all", "factory", "user", "packs", "system").contains(library))
            throw invalid("Invalid native library");
        if (!(args.getOrDefault("diverse", false) instanceof Boolean diverse)) throw invalid("Expected boolean diverse");
        var plugins = strings(args, "plugins").stream().map(PresetSearch::plugin).distinct().toList();
        if (plugins.contains("")) throw invalid("Supported plugins: " + PresetIndex.PLUGINS + ", KORG M1");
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
        String voiceMode = string(args,"voice_mode");
        if (args.containsKey("voice_mode") && !Set.of("poly","mono","mixed","unknown").contains(voiceMode))
            throw invalid("Invalid voice_mode");
        int minVoices = args.containsKey("min_voices") ? integer(args,"min_voices",2,2,256) : 0;
        if (args.containsKey("glide") && !(args.get("glide") instanceof Boolean)) throw invalid("Expected boolean glide");
        return new PresetSearch(query, string(args, "category"), plugins, string(args, "bank"), format, library,
            strings(args, "prefer"), diverse, integer(args, "limit", view.equals("agent")?5:20, 1, 100),
            integer(args, "offset", 0, 0, Integer.MAX_VALUE), (Boolean) args.get("has_preview"),
            string(args, "render_revision"), strings(args, "audio_tags"), similarity, mode, view, idFilter, voiceMode, minVoices, (Boolean) args.get("glide"),
            PresetMidiTarget.resolve(target,args,op));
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
