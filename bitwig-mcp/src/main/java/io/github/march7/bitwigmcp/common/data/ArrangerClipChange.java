package io.github.march7.bitwigmcp.common.data;

public record ArrangerClipChange(int trackIndex, double clipStart, Action action) {
    public static final String OPERATION = "arrangement_manage_clip";

    public sealed interface Action permits Rename, Delete, Place, Trim, Loop, Split {}
    public record Rename(String name) implements Action {}
    public record Delete() implements Action {}
    public record Place(int trackIndex, double start, boolean duplicate) implements Action {}
    public record Trim(double start, double end) implements Action {}
    public record Loop(Double start, Double duration, Boolean enabled) implements Action {}
    public record Split(double beat) implements Action {}
}
