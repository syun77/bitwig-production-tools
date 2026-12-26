package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresetRecommendationToolTest {
    @Test void acceptsBasicRequestAndRejectsInvalidFilters() {
        var args=new HashMap<String,Object>(Map.of("genre","EDM","role","Pluck"));
        assertEquals(5,PresetRecommendationTool.parse(args).limit());
        for (var entry:Map.of("limit",0,"plugins",List.of("unknown"),"avoid",List.of("incorrect"),
                "bpm",Double.NaN,"prefer_favorites","yes","profile_fallback","yes","extra",true).entrySet()) {
            var bad=new HashMap<>(args);
            bad.put(entry.getKey(),entry.getValue());
            assertThrows(BitwigApiException.class,()->PresetRecommendationTool.parse(bad));
        }
        for (Object strength:List.of(-1,1.01,Double.NaN,"1")) {
            args.put("profile_strength",strength);
            assertThrows(BitwigApiException.class,()->PresetRecommendationTool.parse(args));
            args.remove("profile_strength");
            args.put("personalization_strength",strength);
            assertThrows(BitwigApiException.class,()->PresetRecommendationTool.parse(args));
        }
        args.remove("personalization_strength");
        args.put("unrated_only",true);
        args.put("use_ratings",false);
        assertThrows(BitwigApiException.class,()->PresetRecommendationTool.parse(args));
        args.remove("use_ratings");
        args.put("avoid",List.of("wide"));
        args.put("audio_tags",List.of("wide"));
        assertThrows(BitwigApiException.class,()->PresetRecommendationTool.parse(args));
    }
}
