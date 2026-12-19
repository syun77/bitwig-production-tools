package io.github.march7.bitwigmcp.common.data;

import java.util.List;

/**
 * Render-ready arranger data with notes projected onto the project timeline.
 */
public record ArrangementPianoRollSnapshot(
    int startBar,
    int endBar,
    int timeSignatureNumerator,
    int timeSignatureDenominator,
    double startBeat,
    double endBeat,
    List<TrackLane> tracks,
    int noteOccurrenceCount,
    int lowestMidiNote,
    int highestMidiNote
) {
    public ArrangementPianoRollSnapshot {
        tracks = List.copyOf(tracks);
    }

    public double beatsPerBar() {
        return timeSignatureNumerator * 4.0d / timeSignatureDenominator;
    }

    public record TrackLane(
        int index,
        String name,
        int colorRgb,
        boolean primary,
        List<ClipLane> clips,
        List<NoteOccurrence> notes
    ) {
        public TrackLane {
            clips = List.copyOf(clips);
            notes = List.copyOf(notes);
        }
    }

    public record ClipLane(
        int index,
        String name,
        double startBeat,
        double endBeat,
        boolean muted
    ) {}

    public record NoteOccurrence(
        double startBeat,
        double endBeat,
        int midiNote
    ) {}
}
