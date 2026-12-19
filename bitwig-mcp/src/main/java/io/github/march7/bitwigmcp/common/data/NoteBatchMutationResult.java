package io.github.march7.bitwigmcp.common.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Result of a batch launcher clip note mutation.
 */
public record NoteBatchMutationResult(
    String action,
    NoteClipTarget target,
    NoteRange range,
    List<NoteInfo> notes,
    String message
) {
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("action", action);
        if (target != null) {
            map.put("target", target.toMap());
        }
        map.put("range", range.toMap());
        map.put("updated_count", notes.size());

        List<Map<String, Object>> noteMaps = new ArrayList<>();
        for (NoteInfo note : notes) {
            noteMaps.add(note.toMap());
        }
        map.put("notes", noteMaps);
        map.put("message", message);
        return map;
    }
}
