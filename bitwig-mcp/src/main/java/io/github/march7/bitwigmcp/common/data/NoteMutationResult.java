package io.github.march7.bitwigmcp.common.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Result of a selected launcher clip note mutation.
 */
public record NoteMutationResult(
    String action,
    NoteClipTarget target,
    NoteRange range,
    NoteInfo note,
    String message
) {
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("action", action);
        if (target != null) {
            map.put("target", target.toMap());
        }
        map.put("range", range.toMap());
        if (note != null) {
            map.put("note", note.toMap());
        }
        map.put("message", message);
        return map;
    }
}
