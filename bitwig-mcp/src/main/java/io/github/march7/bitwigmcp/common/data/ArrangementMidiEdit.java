package io.github.march7.bitwigmcp.common.data;

public record ArrangementMidiEdit(int trackIndex, int clipIndex, Action action) {
    public static final String OPERATION = "arrangement_edit_midi_notes";

    public sealed interface Action permits Add, Delete, Update, Quantize, Transpose {}
    public record Add(NotePatch note) implements Action {}
    public record Delete(int noteIndex) implements Action {}
    public record Update(int noteIndex, NotePatch note) implements Action {}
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
