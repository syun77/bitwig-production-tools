package io.github.march7.bitwigmcp.common.data;

public record ArrangementMidiEdit(int trackIndex, int clipIndex, Action action, String expectedRevision) {
    public ArrangementMidiEdit(int trackIndex, int clipIndex, Action action) {
        this(trackIndex, clipIndex, action, null);
    }
    public static final String OPERATION = "arrangement_edit_midi_notes";

    public sealed interface Action permits Single, Batch, Quantize, Transpose {}
    public sealed interface Single extends Action permits Add, Delete, Update, Copy {}
    public record Batch(java.util.List<Single> edits) implements Action {
        public Batch { edits = java.util.List.copyOf(edits); }
    }
    public record Copy(int noteIndex, NotePatch note) implements Single {}
    public record Add(NotePatch note) implements Single {}
    public record Delete(int noteIndex) implements Single {}
    public record Update(int noteIndex, NotePatch note) implements Single {}
    public record Quantize(Range range, double gridBeats) implements Action {}
    public record Transpose(Range range, int semitones) implements Action {}

    public record Range(double startBeat, double endBeat) {
        public boolean contains(double beat) {
            return beat >= startBeat && beat < endBeat;
        }
    }

    public record NotePatch(Double beat, Double duration, Integer key, Integer channel,
                            Double velocity, Double releaseVelocity, Boolean muted) {}
}
