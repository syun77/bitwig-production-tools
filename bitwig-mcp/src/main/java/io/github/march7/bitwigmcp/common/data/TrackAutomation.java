package io.github.march7.bitwigmcp.common.data;

public record TrackAutomation(int track, String parameter, Integer deviceIndex, String action, Double beat,
                              Double destinationBeat, Double value, String shape, Double curvature) {
    public static final String OPERATION = "arrangement_track_automation";
}
