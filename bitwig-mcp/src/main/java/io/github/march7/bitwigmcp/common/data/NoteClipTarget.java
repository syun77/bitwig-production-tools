package io.github.march7.bitwigmcp.common.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Identifies a launcher clip slot by track and scene.
 */
public record NoteClipTarget(
    Integer trackIndex,
    String trackName,
    String instrumentName,
    Integer sceneIndex,
    String sceneName
) {
    public NoteClipTarget(Integer trackIndex, String trackName, Integer sceneIndex, String sceneName) {
        this(trackIndex, trackName, null, sceneIndex, sceneName);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("track_index", trackIndex);
        map.put("track_name", trackName);
        map.put("instrument_name", instrumentName);
        map.put("scene_index", sceneIndex);
        map.put("scene_name", sceneName);
        return map;
    }
}
