package io.github.march7.bitwigmcp.common.data;

public record CueMarkerChange(String action, double beat, String name, Double newBeat, String newName) {
    public static final String OPERATION = "arrangement_edit_cue_marker";
}
