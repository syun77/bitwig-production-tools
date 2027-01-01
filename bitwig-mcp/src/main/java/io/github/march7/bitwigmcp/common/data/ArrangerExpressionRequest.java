package io.github.march7.bitwigmcp.common.data;

import java.util.List;

public record ArrangerExpressionRequest(int track, Integer clip, Double audioClipBeat, int eventIndex,
                                         Kind kind, List<Point> replacement, String revision, String curveRevision) {
    public static final String OPERATION = "arrangement_event_expression";

    public enum Kind {
        GAIN("getGain", "DECIBEL", -96, 24),
        PAN("getPan", "PERCENT", -100, 100),
        TRANSPOSE("getTranspose", "SEMITONES", -127, 127),
        TIMBRE("getTimbre", "PERCENT", 0, 100),
        PRESSURE("getPressure", "PERCENT", 0, 100);

        public final String accessor;
        public final String unit;
        public final double minimum;
        public final double maximum;

        Kind(String accessor, String unit, double minimum, double maximum) {
            this.accessor = accessor;
            this.unit = unit;
            this.minimum = minimum;
            this.maximum = maximum;
        }
    }

    public record Point(double beat, double value) {}
}
