package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PresetAuditionBatchToolTest {
    @Test void rejectsBadRequestsBeforeOpeningIndex() {
        var ids = List.of(UUID.randomUUID().toString());
        var rec = Map.of("genre","Trance","role","Pluck");
        for (var args : List.<Map<String,Object>>of(Map.of(), Map.of("preset_ids",List.of()),
                Map.of("preset_ids",List.of("test.wav")), Map.of("preset_ids",Collections.nCopies(21,ids.getFirst())),
                Map.of("preset_ids",ids,"recommend",rec), Map.of("recommend",Map.of("action","list")),
                Map.of("recommend",rec,"target_lufs",Double.NaN), Map.of("preset_ids",ids,"gap_ms",0.5),
                Map.of("preset_ids",ids,"target_lufs",-1), Map.of("preset_ids",ids,"output","elsewhere"))) {
            assertThrows(BitwigApiException.class,()->PresetAuditionBatchTool.run(null,null,args));
        }
    }
}
