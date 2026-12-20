package io.github.march7.bitwigmcp.common.data;

import java.util.List;

public record SamplerSliceRequest(int trackIndex, int deviceIndex, List<NestedStep> nestedPath, Action action) {
    public SamplerSliceRequest {
        nestedPath = List.copyOf(nestedPath);
    }

    public record NestedStep(String component, Integer chainIndex, int deviceIndex) {}

    public static final String GET = "sampler_get_slices";
    public static final String EDIT = "sampler_edit_slices";

    public String operation() {
        return action instanceof Read ? GET : EDIT;
    }

    public enum Mode {
        DIVISIONS("EQUAL_DIVISION"), BEATS("BEAT_DIVISION"), ONSETS("ONSETS"),
        PITCH("PITCH"), MANUAL("MANUAL");

        private final String modelName;

        Mode(String modelName) {
            this.modelName = modelName;
        }

        public String modelName() {
            return modelName;
        }
    }

    public sealed interface Action permits Read, Add, Move, Delete, SetMode {}
    public record Read() implements Action {}
    public record Add(double position) implements Action {}
    public record Move(double position, double destination) implements Action {}
    public record Delete(double position) implements Action {}
    public record SetMode(Mode mode) implements Action {}
}
