package io.github.march7.bitwigmcp.common.data;

public record MsegCurveRequest(int trackIndex, int deviceIndex, Integer modulatorIndex,
                              String action, Integer pointIndex, Double phase, Double value,
                              Double curvature) {
    public static final String OPERATION = "mseg_curve";
}
