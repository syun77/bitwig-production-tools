package io.github.march7.bitwigmcp.common.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Result returned after scheduling a parameter automation ramp.
 */
public record AutomationRampResult(
    String action,
    Map<String, Object> target,
    double fromValue,
    double toValue,
    int durationMs,
    int steps,
    boolean automationWrite,
    String writeMode,
    boolean restoreControl,
    String message
) {
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("action", action);
        map.put("target", target);
        map.put("from_value", fromValue);
        map.put("to_value", toValue);
        map.put("duration_ms", durationMs);
        map.put("steps", steps);
        map.put("automation_write", automationWrite);
        map.put("write_mode", writeMode);
        map.put("restore_control", restoreControl);
        map.put("message", message);
        return map;
    }
}
