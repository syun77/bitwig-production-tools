package io.github.march7.bitwigmcp.common.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Notes found in one launcher clip grid window.
 */
public record ClipSliceInfo(
    String source,
    NoteClipTarget target,
    double stepSizeBeats,
    NoteRange range,
    List<NoteInfo> notes
) {
    public ClipSliceInfo {
        notes = List.copyOf(notes);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("source", source);
        if (target != null) {
            clip.put("target", target.toMap());
        }
        clip.put("step_size_beats", stepSizeBeats);
        clip.put("range", range.toMap());

        List<Map<String, Object>> noteMaps = new ArrayList<>(notes.size());
        for (NoteInfo note : notes) {
            noteMaps.add(note.toMap());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clip", clip);
        result.put("note_cell_count", noteMaps.size());
        result.put("notes", noteMaps);
        return result;
    }
}
