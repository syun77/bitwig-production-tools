package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LauncherSceneHarmonyToolTest {
    @Test
    void defaultsPrimaryTrackToFirstSelectedTrack() {
        LauncherScenePianoRollQuery query = LauncherSceneHarmonyTool.validateParameters(Map.of(
            "scene_index", 3,
            "track_indices", List.of(4, 2)
        ));

        assertEquals(3, query.sceneIndex());
        assertEquals(List.of(4, 2), query.trackIndices());
        assertEquals(4, query.primaryTrackIndex());
    }

    @Test
    void rejectsPrimaryTrackOutsideSelectedTracks() {
        assertThrows(BitwigApiException.class, () ->
            LauncherSceneHarmonyTool.validateParameters(Map.of(
                "scene_index", 0,
                "track_indices", List.of(2, 3),
                "primary_track_index", 4
            ))
        );
    }
}
