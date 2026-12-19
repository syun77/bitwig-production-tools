package io.github.march7.bitwigmcp.common.data;

/**
 * Filters and detail level for an arranger note-clip snapshot.
 */
public record ArrangementNoteQuery(
    Detail detail,
    Integer trackIndex,
    String trackName,
    Integer clipIndex,
    int maxNotes
) {
    public enum Detail {
        SUMMARY,
        NOTES
    }

    public ArrangementNoteQuery {
        if (detail == null) {
            throw new IllegalArgumentException("detail is required");
        }
        trackName = trackName == null || trackName.isBlank() ? null : trackName.trim();
        if (trackIndex != null && trackIndex < 0) {
            throw new IllegalArgumentException("trackIndex must be non-negative");
        }
        if (clipIndex != null && clipIndex < 0) {
            throw new IllegalArgumentException("clipIndex must be non-negative");
        }
        if (trackIndex != null && trackName != null) {
            throw new IllegalArgumentException("trackIndex and trackName are mutually exclusive");
        }
        if (clipIndex != null && trackIndex == null) {
            throw new IllegalArgumentException("clipIndex requires trackIndex");
        }
        if (detail == Detail.NOTES && (trackIndex == null || clipIndex == null)) {
            throw new IllegalArgumentException("notes detail requires trackIndex and clipIndex");
        }
        if (maxNotes <= 0) {
            throw new IllegalArgumentException("maxNotes must be greater than zero");
        }
    }

    public boolean matchesTrack(int index, String name) {
        if (trackIndex != null) {
            return trackIndex == index;
        }
        return trackName == null || trackName.equalsIgnoreCase(name);
    }
}
