package io.github.march7.bitwigmcp.common.data;

import java.util.List;

/**
 * Launcher scene and tracks to include in a complete-loop piano-roll render.
 */
public record LauncherScenePianoRollQuery(
    int sceneIndex,
    List<Integer> trackIndices,
    int primaryTrackIndex
) {
    public LauncherScenePianoRollQuery {
        trackIndices = List.copyOf(trackIndices);
    }
}
