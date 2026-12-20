package io.github.march7.bitwigmcp.common.data;

public record TransportChange(String projectName, Action action) {
    public static final String OPERATION = "transport_control";

    public sealed interface Action permits Seek, Loop, Metronome, Punch, Record {}
    public record Seek(double beat) implements Action {}
    public record Loop(Double startBeat, Double lengthBeats, Boolean enabled) implements Action {}
    public record Metronome(boolean enabled) implements Action {}
    public record Punch(Boolean in, Boolean out) implements Action {}
    public record Record(boolean enabled) implements Action {}
}
