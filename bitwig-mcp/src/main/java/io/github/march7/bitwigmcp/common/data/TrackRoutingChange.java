package io.github.march7.bitwigmcp.common.data;

public record TrackRoutingChange(int trackIndex, Action action) {
    public static final String OPERATION = "track_routing_control";

    public sealed interface Action permits Send, Input, Output {}
    public record Send(int sendIndex, double gainDb) implements Action {}
    public record Input(int sourceTrack, boolean preFader) implements Action {}
    public record Output(int destinationTrack) implements Action {}
}
