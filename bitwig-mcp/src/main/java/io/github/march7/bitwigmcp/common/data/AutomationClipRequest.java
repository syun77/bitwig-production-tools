package io.github.march7.bitwigmcp.common.data;

import java.util.List;

public record AutomationClipRequest(int trackIndex, String parameter, String action, Double startBeat,
                                    Double duration, Double targetBeat, String name, List<Point> points) {
    public static final String OPERATION = "arrangement_automation_clip";

    public record Point(double beat, double value, String shape, double curvature) {}
}
