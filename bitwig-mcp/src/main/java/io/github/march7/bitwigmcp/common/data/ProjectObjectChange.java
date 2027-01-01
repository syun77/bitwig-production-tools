package io.github.march7.bitwigmcp.common.data;

public record ProjectObjectChange(String projectName, int trackIndex, Action action) {
    public static final String TRACK = "track_control";
    public static final String DEVICE = "device_manage";
    public static final String LAUNCHER = "launcher_clip_manage";

    public sealed interface Action permits TrackName, TrackSwitch, TrackLevel, MixerLevel, TrackStructural, MoveTrack,
        DeviceEnable, DeviceDelete, DeviceMove, DevicePage, DeviceResource, DevicePreset, LauncherCopy, LauncherAction, LauncherRename, LauncherLoop, LauncherQuantize {}

    public record TrackName(String name) implements Action {}
    public record TrackSwitch(String control, boolean enabled) implements Action {}
    public record MixerLevel(String control,double value) implements Action {}
    public record TrackLevel(String control, double value) implements Action {}
    public record TrackStructural(boolean duplicate) implements Action {}
    public record MoveTrack(int anchorIndex, boolean before, boolean inside) implements Action {}
    public record DeviceEnable(int deviceIndex, boolean enabled) implements Action {}
    public record DeviceDelete(int deviceIndex) implements Action {}
    public record DeviceMove(int deviceIndex, int anchorIndex, boolean before) implements Action {}
    public record DevicePreset(int deviceIndex, String path) implements Action {}
    public record DeviceResource(int deviceIndex, String path) implements Action {}
    public record DevicePage(int deviceIndex, int pageIndex) implements Action {}
    public record LauncherCopy(int sceneIndex, int targetTrack, int targetScene, boolean move) implements Action {}
    public record LauncherAction(int sceneIndex, String command) implements Action {}
    public record LauncherRename(int sceneIndex, String name) implements Action {}
    public record LauncherQuantize(int sceneIndex, double amount, double gridBeats) implements Action {}
    public record LauncherLoop(int sceneIndex, Double start, Double duration, Boolean enabled) implements Action {}
}
