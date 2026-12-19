package io.github.march7.bitwigmcp.common.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Window into the selected launcher clip note grid.
 */
public record NoteRange(
    int startStep,
    int stepCount,
    int baseKey,
    int keyCount,
    int channel
) {
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("start_step", startStep);
        map.put("step_count", stepCount);
        map.put("base_key", baseKey);
        map.put("key_count", keyCount);
        map.put("channel", channel);
        return map;
    }
}
