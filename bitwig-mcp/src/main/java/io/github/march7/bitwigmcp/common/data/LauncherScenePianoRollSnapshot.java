package io.github.march7.bitwigmcp.common.data;

import java.util.List;

/**
 * Render-ready launcher scene data read directly from Bitwig's project model.
 */
public record LauncherScenePianoRollSnapshot(
    int sceneIndex,
    String sceneName,
    double longestClipCycleBeats,
    ArrangementPianoRollSnapshot pianoRoll,
    List<LauncherClipInfo> clips
) {
    public LauncherScenePianoRollSnapshot {
        clips = List.copyOf(clips);
    }

    public record LauncherClipInfo(
        int trackIndex,
        String trackName,
        boolean hasClip,
        boolean noteClip,
        String clipName,
        boolean muted,
        boolean loopEnabled,
        double playStartOffsetBeats,
        double loopStartBeats,
        double loopLengthBeats,
        double cycleLengthBeats
    ) {}
}
