package io.github.march7.bitwigmcp.common.data;

public record DrumMachineRequest(String projectName, int trackIndex, Integer deviceIndex, Action action) {
    public static final String OPERATION = "drum_machine";

    public sealed interface Action permits Insert, ListPads, LoadSample, InsertDevice, SetPad {}
    public record Insert() implements Action {}
    public record ListPads(Integer note) implements Action {}
    public record LoadSample(int note, String path, String trackName, boolean dryRun, Runnable guard) implements Action {
        public LoadSample(int note, String path, String trackName, boolean dryRun) {
            this(note, path, trackName, dryRun, null);
        }
        public LoadSample(int note, String path) { this(note, path, null, false); }
    }
    public record InsertDevice(int note, java.util.UUID id) implements Action {}
    public record SetPad(int note, String control, Object value) implements Action {}
}
