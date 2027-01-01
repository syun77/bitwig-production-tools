package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.presets.PresetRecommender;
import io.github.march7.bitwigmcp.features.presets.PresetSearch;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;

import static io.github.march7.bitwigmcp.features.presets.PresetRecommender.OP;

public final class PresetRecommendationTool {
    private static final Set<String> TAGS=Set.of("fast_attack","medium_attack","slow_attack","low","low_mid",
        "high_mid","high","wide","narrow","moderate_width","side_dominant","short_release","medium_release",
        "long_release","release_truncated","bright","dark","warm","steady","evolving","clean","noisy",
        "tonal","inharmonic","smooth","punchy","fading","sustained","defined","diffuse","correlated",
        "decorrelated","phase_risk","percussive","balanced");

    private static final String PROPERTIES = PresetMidiTarget.PROPERTIES + """
                  "genre":{"type":"string","description":"Required for recommendations, e.g. Kawaii Future Bass, Electro Swing, Uplifting Trance, Jazz House. Japanese aliases accepted."},
                  "role":{"type":"string","description":"Required, e.g. Main Lead, Background Pad, Chord, Pluck, Sub Bass, Mid Bass, Arpeggio, FX, Electric Piano, Brass."},
                  "description":{"type":"string","description":"Optional Japanese or English tone, mood and scene preferences, e.g. 幻想的な夜. Tag matches add a ranking bonus. Recognized categories and plugins constrain results."},
                  "bpm":{"type":"number","minimum":20,"maximum":400,"description":"Use to penalize long tails in beats. Does not change project tempo."},
                  "plugins":{"type":"array","items":{"type":"string"}},
                  "audio_tags":{"type":"array","items":{"type":"string"},"description":"Require all measured tags, e.g. clean, wide."},
                  "avoid":{"type":"array","items":{"type":"string"},"description":"Exclude any given tag or heuristic: heavy_bass, harsh."},
                  "use_ratings":{"type":"boolean","default":true,"description":"Use direct and inferred feedback. False disables both. fit stays unchanged."},
                  "personalization_strength":{"type":"number","minimum":0,"maximum":1,"default":1,"description":"Scale similar-preview inference and default profile_strength. 0 keeps only direct ratings unless overridden."},
                  "profile_strength":{"type":"number","minimum":0,"maximum":1,"description":"Defaults to personalization_strength. Scale preference profile for unrated candidates. Needs 3 positive and 3 negative presets. Set 0 to disable profile only."},
                  "profile_fallback":{"type":"boolean","default":true,"description":"When exact feedback is sparse, try same role, same genre, then overall. False uses exact genre and role only. See preference_profile.attempts."},
                  "unrated_only":{"type":"boolean","default":false,"description":"Discover candidates without direct feedback in this context. Requires use_ratings=true."},
                  "prefer_favorites":{"type":"boolean","default":false,"description":"Read Bitwig Favorites and add 5 ranking points."},
                  "diverse":{"type":"boolean","default":false,"description":"Reduce ranking by 3 points per prior pick from the same plugin."},
                  "limit":{"type":"integer","minimum":1,"maximum":20,"default":5}
                """;
    static final String RECOMMEND_SCHEMA = """
                {"type":"object","additionalProperties":false,"required":["genre","role"],"properties":{%s}}
                """.formatted(PROPERTIES);
    private static final String SCHEMA = """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"type":"string","enum":["recommend","list"],"default":"recommend"},
                  %s
                }}
                """.formatted(PROPERTIES);

    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index,ClassLoader loader,StructuredLogger logger,PresetMidiTarget target) {
        var tool=McpSchema.Tool.builder().name(OP)
            .description("Use plugins=[DENS8,PHAZ6] for factory metadata ranking, otherwise recommend measured Bitwig presets for genre + musical role. Read only. Use action=list for supported names. fit is acoustic target match (0-100), not probability. Use preset_search with preset_id=id for paths and measurements.")
            .inputSchema(McpJson.MAPPER,SCHEMA).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange,call)->McpErrorHandler.executeWithErrorHandling(OP,logger,()->{
                var args=call.arguments()==null?Map.<String,Object>of():call.arguments();
                if (args.equals(Map.of("action","list"))) {
                    var catalog=new LinkedHashMap<>(PresetRecommender.catalog());
                    catalog.put("factory_plugins",List.of("DENS8","PHAZ6"));
                    catalog.put("audio_tags",new TreeSet<>(TAGS));
                    return catalog;
                }
                var request=parse(args,target);
                if (!Collections.disjoint(request.plugins(),List.of("DENS8","PHAZ6"))) {
                    if (!Set.of("DENS8","PHAZ6").containsAll(request.plugins()) ||
                            !Set.of("action","genre","role","description","plugins","diverse","limit").containsAll(args.keySet()))
                        throw invalid("Factory ranking accepts only DENS8/PHAZ6, genre, role, description, diverse and limit");
                    return io.github.march7.bitwigmcp.bitwig.SynthFactory.recommend(request);
                }
                return PresetRecommender.recommend(index,loader,request);
            })).build();
    }

    static PresetRecommender.Request parse(Map<String,Object> args) {
        return parse(args,null);
    }

    static PresetRecommender.Request parse(Map<String,Object> args, PresetMidiTarget target) {
        if (!Set.of("track_index","match_midi","action","genre","role","description","bpm","plugins","audio_tags","avoid",
                    "prefer_favorites","diverse","limit","use_ratings","personalization_strength","unrated_only","profile_strength","profile_fallback").containsAll(args.keySet())
                || !"recommend".equals(args.getOrDefault("action","recommend")))
            throw invalid("Expected genre and role or action=list alone");
        if (!(args.get("genre") instanceof String genre) || genre.isBlank()
                || !(args.get("role") instanceof String role) || role.isBlank())
            throw invalid("Provide genre and role. Use action=list for choices");
        if (!(args.getOrDefault("description","") instanceof String description) || description.length()>512)
            throw invalid("Expected description up to 512 characters");
        if (!(args.getOrDefault("limit",5) instanceof Number limit) || limit.intValue()!=limit.doubleValue()
                || limit.intValue()<1 || limit.intValue()>20) throw invalid("Expected integer limit 1..20");
        if (!(args.getOrDefault("diverse",false) instanceof Boolean diverse)
                || !(args.getOrDefault("prefer_favorites",false) instanceof Boolean favorites))
            throw invalid("Expected boolean diverse and prefer_favorites");
        if (!(args.getOrDefault("use_ratings",true) instanceof Boolean useRatings))
            throw invalid("Expected boolean use_ratings");
        if (!(args.getOrDefault("personalization_strength",1) instanceof Number strength)
                || !Double.isFinite(strength.doubleValue()) || strength.doubleValue()<0 || strength.doubleValue()>1)
            throw invalid("Expected personalization_strength 0..1");
        if (!(args.getOrDefault("profile_strength",strength) instanceof Number profileStrength)
                || !Double.isFinite(profileStrength.doubleValue()) || profileStrength.doubleValue()<0 || profileStrength.doubleValue()>1)
            throw invalid("Expected profile_strength 0..1");
        if (!(args.getOrDefault("profile_fallback",true) instanceof Boolean fallback))
            throw invalid("Expected boolean profile_fallback");
        if (!(args.getOrDefault("unrated_only",false) instanceof Boolean unrated) || unrated && !useRatings)
            throw invalid("Expected boolean unrated_only, true requires use_ratings=true");
        Double bpm=null;
        if (args.containsKey("bpm")) {
            if (!(args.get("bpm") instanceof Number n) || !Double.isFinite(n.doubleValue())
                    || n.doubleValue()<20 || n.doubleValue()>400) throw invalid("Expected bpm 20..400");
            bpm=n.doubleValue();
        }
        var plugins=strings(args,"plugins").stream().map(s->Set.of("dens8","phaz6").contains(s.toLowerCase(Locale.ROOT)) ? s.toUpperCase(Locale.ROOT) : PresetSearch.plugin(s)).distinct().toList();
        if (plugins.contains("")) throw invalid("Supported plugins: "+PresetIndex.PLUGINS);
        var required=strings(args,"audio_tags");
        var avoid=strings(args,"avoid");
        if (!TAGS.containsAll(required) || !avoid.stream().allMatch(t->TAGS.contains(t)||Set.of("harsh","heavy_bass").contains(t)))
            throw invalid("Unknown tag. Use measured audio_tags or avoid harsh/heavy_bass");
        if (!Collections.disjoint(required,avoid)) throw invalid("Cannot require and avoid the same tag");
        return new PresetRecommender.Request(genre,role,description,bpm,plugins,required,avoid,favorites,diverse,limit.intValue(),
            useRatings,strength.doubleValue(),unrated,profileStrength.doubleValue(),fallback, PresetMidiTarget.resolve(target,args,OP));
    }

    private static List<String> strings(Map<String,Object> args,String key) {
        if (!(args.getOrDefault(key,List.of()) instanceof List<?> list)
                || list.stream().anyMatch(v->!(v instanceof String text)||text.isBlank()))
            throw invalid("Expected strings in "+key);
        return list.stream().map(String.class::cast).map(PresetSearch::fold).distinct().toList();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }
}
