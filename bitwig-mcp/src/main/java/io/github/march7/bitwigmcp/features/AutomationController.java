package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.AutomationRampResult;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;

import java.util.Map;

/**
 * Controller for scheduling automation-style parameter ramps.
 */
public class AutomationController {
    private static final int MAX_RAMP_DURATION_MS = 600_000;
    private static final int MAX_RAMP_STEPS = 256;

    private final BitwigApiFacade bitwigApiFacade;
    private final Logger logger;

    public AutomationController(BitwigApiFacade bitwigApiFacade, Logger logger) {
        this.bitwigApiFacade = bitwigApiFacade;
        this.logger = logger;
    }

    public AutomationRampResult rampSelectedDeviceParameter(
            int parameterIndex,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) {
        logger.info("AutomationController: Scheduling selected device parameter ramp");
        String operation = "automation_ramp_parameter";
        validateRamp(fromValue, toValue, durationMs, steps, writeMode, operation);
        ParameterValidator.validateStep(parameterIndex, "parameter_index", operation);

        return bitwigApiFacade.rampSelectedDeviceParameter(
            parameterIndex,
            fromValue,
            toValue,
            durationMs,
            steps,
            automationWrite,
            normalizeWriteMode(writeMode, operation),
            restoreControl
        );
    }

    public AutomationRampResult rampTrackParameter(
            Integer trackIndex,
            String trackName,
            String instrumentName,
            String parameter,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) {
        logger.info("AutomationController: Scheduling track parameter ramp");
        String operation = "automation_ramp_parameter";
        validateTrackTarget(trackIndex, trackName, instrumentName, operation);
        validateRamp(fromValue, toValue, durationMs, steps, writeMode, operation);

        return bitwigApiFacade.rampTrackParameter(
            trackIndex,
            trackName,
            instrumentName,
            normalizeTrackParameter(parameter, operation),
            fromValue,
            toValue,
            durationMs,
            steps,
            automationWrite,
            normalizeWriteMode(writeMode, operation),
            restoreControl
        );
    }

    public AutomationRampResult rampTargetDeviceParameter(
            Integer trackIndex,
            String trackName,
            Integer deviceIndex,
            String deviceName,
            int parameterIndex,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) {
        String operation = "automation_ramp_parameter";
        validateRamp(fromValue, toValue, durationMs, steps, writeMode, operation);
        ParameterValidator.validateStep(parameterIndex, "parameter_index", operation);
        return bitwigApiFacade.rampTargetDeviceParameter(
            trackIndex,
            trackName,
            deviceIndex,
            deviceName,
            parameterIndex,
            fromValue,
            toValue,
            durationMs,
            steps,
            automationWrite,
            normalizeWriteMode(writeMode, operation),
            restoreControl
        );
    }

    private void validateRamp(double fromValue, double toValue, int durationMs, int steps, String writeMode, String operation) {
        ParameterValidator.validateNormalizedValue(fromValue, "from_value", operation);
        ParameterValidator.validateNormalizedValue(toValue, "to_value", operation);
        ParameterValidator.validateRange(durationMs, 1, MAX_RAMP_DURATION_MS, "duration_ms", operation);
        ParameterValidator.validateRange(steps, 2, MAX_RAMP_STEPS, "steps", operation);
        normalizeWriteMode(writeMode, operation);
    }

    private void validateTrackTarget(Integer trackIndex, String trackName, String instrumentName, String operation) {
        boolean hasTrackIndex = trackIndex != null;
        boolean hasTrackName = trackName != null && !trackName.trim().isEmpty();
        boolean hasInstrumentName = instrumentName != null && !instrumentName.trim().isEmpty();

        if (!hasTrackIndex && !hasTrackName && !hasInstrumentName) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either track_index, track_name, or instrument_name must be provided for track parameter automation"
            );
        }
        if (hasTrackIndex) {
            ParameterValidator.validateStep(trackIndex, "track_index", operation);
        }
    }

    private String normalizeWriteMode(String writeMode, String operation) {
        String normalized = ParameterValidator.validateNotEmpty(writeMode, "write_mode", operation).toLowerCase();
        if (!normalized.equals("touch") && !normalized.equals("latch") && !normalized.equals("write")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "write_mode must be one of: touch, latch, write",
                Map.of("write_mode", writeMode)
            );
        }
        return normalized;
    }

    private String normalizeTrackParameter(String parameter, String operation) {
        String normalized = ParameterValidator.validateNotEmpty(parameter, "parameter", operation).toLowerCase();
        if (!normalized.equals("volume") && !normalized.equals("pan")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "parameter must be one of: volume, pan",
                Map.of("parameter", parameter)
            );
        }
        return normalized;
    }
}
