package io.github.march7.bitwigmcp.common.data;

import java.util.List;

/**
 * Explicit arranger range and tracks to include in a piano-roll render.
 */
public record ArrangementPianoRollQuery(
    List<Integer> trackIndices,
    int primaryTrackIndex,
    int startBar,
    int endBar
) {
    public ArrangementPianoRollQuery {
        trackIndices = List.copyOf(trackIndices);
    }

    public int barCount() {
        return endBar - startBar + 1;
    }
}
