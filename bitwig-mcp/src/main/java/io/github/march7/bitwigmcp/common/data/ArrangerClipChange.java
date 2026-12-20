package io.github.march7.bitwigmcp.common.data;

public record ArrangerClipChange(int trackIndex, double clipStart, Action action) {
    public static final String OPERATION = "arrangement_manage_clip";

    public static final String ATTRIBUTES = "clip_attributes";

    public record Attributes(int trackIndex, Double clipStart, Integer sceneIndex, String name, String color,
                             Boolean muted, Double playStart, Boolean loopEnabled, Double loopStart,
                             Double loopDuration, Boolean loopQuantizationReference) {
        public boolean changesRequested() {
            return name != null || color != null || muted != null || playStart != null || loopEnabled != null
                || loopStart != null || loopDuration != null || loopQuantizationReference != null;
        }
    }

    public record LauncherAlias(int trackIndex, int sceneIndex, Integer targetSceneIndex) {}

    public sealed interface Action permits Rename, Delete, Place, Trim, Loop, Split, MakeUnique {}
    public record Rename(String name) implements Action {}
    public record Delete() implements Action {}
    public record Place(int trackIndex, double start, Placement placement) implements Action {}
    public enum Placement { MOVE, DUPLICATE, ALIAS }
    public record MakeUnique() implements Action {}
    public record Trim(double start, double end) implements Action {}
    public record Loop(Double start, Double duration, Boolean enabled) implements Action {}
    public record Split(double beat) implements Action {}
}
