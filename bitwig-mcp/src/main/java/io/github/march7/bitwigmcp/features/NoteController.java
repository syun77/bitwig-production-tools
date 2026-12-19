package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.ClipSliceInfo;
import io.github.march7.bitwigmcp.common.data.NoteBatchMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.data.NoteMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteRange;
import io.github.march7.bitwigmcp.common.data.NoteVelocityUpdate;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;

import java.util.List;
import java.util.Map;

/**
 * Controller for selected launcher clip note editing.
 */
public class NoteController {
    private final BitwigApiFacade bitwigApiFacade;
    private final Logger logger;

    public NoteController(BitwigApiFacade bitwigApiFacade, Logger logger) {
        this.bitwigApiFacade = bitwigApiFacade;
        this.logger = logger;
    }

    public ClipSliceInfo readSelectedClipNotes(NoteRange range, double stepSizeBeats) {
        logger.info("NoteController: Reading selected launcher clip notes");
        validateRange(range, stepSizeBeats, "note_read");
        return bitwigApiFacade.readSelectedLauncherClipNotes(range, stepSizeBeats);
    }

    public ClipSliceInfo readLauncherClipNotes(
            NoteClipTarget target, NoteRange range, double stepSizeBeats) {
        logger.info("NoteController: Reading targeted launcher clip notes");
        validateTarget(target, "note_read");
        validateRange(range, stepSizeBeats, "note_read");
        return bitwigApiFacade.readLauncherClipNotes(target, range, stepSizeBeats);
    }

    public NoteMutationResult addSelectedClipNote(
            NoteRange range, double stepSizeBeats, int x, int y, double velocity, double duration) {
        logger.info("NoteController: Adding selected clip note");
        validateRange(range, stepSizeBeats, "note_add_selected_clip");
        validateGridCoordinate(x, y, range, "note_add_selected_clip");
        ParameterValidator.validateNormalizedValue(velocity, "velocity", "note_add_selected_clip");
        ParameterValidator.validatePositiveDuration(duration, "duration", "note_add_selected_clip");

        return bitwigApiFacade.addSelectedLauncherClipNote(range, stepSizeBeats, x, y, velocity, duration);
    }

    public NoteMutationResult addLauncherClipNote(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y, double velocity, double duration) {
        logger.info("NoteController: Adding targeted launcher clip note");
        validateTarget(target, "note_add_launcher_clip");
        validateRange(range, stepSizeBeats, "note_add_launcher_clip");
        validateGridCoordinate(x, y, range, "note_add_launcher_clip");
        ParameterValidator.validateNormalizedValue(velocity, "velocity", "note_add_launcher_clip");
        ParameterValidator.validatePositiveDuration(duration, "duration", "note_add_launcher_clip");

        return bitwigApiFacade.addLauncherClipNote(target, range, stepSizeBeats, x, y, velocity, duration);
    }

    public NoteMutationResult deleteSelectedClipNote(NoteRange range, double stepSizeBeats, int x, int y) {
        logger.info("NoteController: Deleting selected clip note");
        validateRange(range, stepSizeBeats, "note_delete_selected_clip");
        validateGridCoordinate(x, y, range, "note_delete_selected_clip");

        return bitwigApiFacade.deleteSelectedLauncherClipNote(range, stepSizeBeats, x, y);
    }

    public NoteMutationResult deleteLauncherClipNote(NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y) {
        logger.info("NoteController: Deleting targeted launcher clip note");
        validateTarget(target, "note_delete_launcher_clip");
        validateRange(range, stepSizeBeats, "note_delete_launcher_clip");
        validateGridCoordinate(x, y, range, "note_delete_launcher_clip");

        return bitwigApiFacade.deleteLauncherClipNote(target, range, stepSizeBeats, x, y);
    }

    public NoteMutationResult updateSelectedClipNote(
            NoteRange range, double stepSizeBeats, int x, int y, Map<String, Object> attributes) {
        logger.info("NoteController: Updating selected clip note");
        validateRange(range, stepSizeBeats, "note_update_selected_clip");
        validateGridCoordinate(x, y, range, "note_update_selected_clip");

        if (attributes == null || attributes.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                "note_update_selected_clip",
                "attributes must contain at least one mutable note attribute"
            );
        }

        return bitwigApiFacade.updateSelectedLauncherClipNote(range, stepSizeBeats, x, y, attributes);
    }

    public NoteMutationResult updateLauncherClipNote(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y, Map<String, Object> attributes) {
        logger.info("NoteController: Updating targeted launcher clip note");
        validateTarget(target, "note_update_launcher_clip");
        validateRange(range, stepSizeBeats, "note_update_launcher_clip");
        validateGridCoordinate(x, y, range, "note_update_launcher_clip");

        if (attributes == null || attributes.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                "note_update_launcher_clip",
                "attributes must contain at least one mutable note attribute"
            );
        }

        return bitwigApiFacade.updateLauncherClipNote(target, range, stepSizeBeats, x, y, attributes);
    }

    public NoteBatchMutationResult updateSelectedClipVelocities(
            NoteRange range, double stepSizeBeats, List<NoteVelocityUpdate> updates) {
        logger.info("NoteController: Updating selected clip note velocities");
        String operation = "note_velocity_batch_selected_clip";
        validateRange(range, stepSizeBeats, operation);
        validateVelocityUpdates(updates, range, operation);

        return bitwigApiFacade.updateSelectedLauncherClipVelocities(range, stepSizeBeats, updates);
    }

    public NoteBatchMutationResult updateLauncherClipVelocities(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, List<NoteVelocityUpdate> updates) {
        logger.info("NoteController: Updating targeted launcher clip note velocities");
        String operation = "note_velocity_batch_launcher_clip";
        validateTarget(target, operation);
        validateRange(range, stepSizeBeats, operation);
        validateVelocityUpdates(updates, range, operation);

        return bitwigApiFacade.updateLauncherClipVelocities(target, range, stepSizeBeats, updates);
    }

    private void validateTarget(NoteClipTarget target, String operation) {
        if (target == null) {
            throw new BitwigApiException(ErrorCode.MISSING_REQUIRED_PARAMETER, operation, "target is required");
        }

        boolean hasTrackIndex = target.trackIndex() != null;
        boolean hasTrackName = target.trackName() != null && !target.trackName().trim().isEmpty();
        boolean hasInstrumentName = target.instrumentName() != null && !target.instrumentName().trim().isEmpty();
        boolean hasSceneIndex = target.sceneIndex() != null;
        boolean hasSceneName = target.sceneName() != null && !target.sceneName().trim().isEmpty();

        if (!hasTrackIndex && !hasTrackName && !hasInstrumentName) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either track_index, track_name, or instrument_name must be provided"
            );
        }
        if (!hasSceneIndex && !hasSceneName) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either scene_index or scene_name must be provided"
            );
        }
        if (hasTrackIndex) {
            ParameterValidator.validateStep(target.trackIndex(), "track_index", operation);
        }
        if (hasSceneIndex) {
            ParameterValidator.validateSceneIndex(target.sceneIndex(), operation);
        }
    }

    private void validateRange(NoteRange range, double stepSizeBeats, String operation) {
        if (range == null) {
            throw new BitwigApiException(ErrorCode.MISSING_REQUIRED_PARAMETER, operation, "range is required");
        }
        ParameterValidator.validateStep(range.startStep(), "start_step", operation);
        ParameterValidator.validatePositiveCount(range.stepCount(), "step_count", operation);
        ParameterValidator.validateMidiNote(range.baseKey(), "base_key", operation);
        ParameterValidator.validatePositiveCount(range.keyCount(), "key_count", operation);
        ParameterValidator.validateMidiChannel(range.channel(), operation);
        ParameterValidator.validatePositiveDuration(stepSizeBeats, "step_size_beats", operation);

        int maxMidiNote = range.baseKey() + range.keyCount() - 1;
        if (maxMidiNote > 127) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "base_key + key_count - 1 must be <= 127, got: " + maxMidiNote
            );
        }
    }

    private void validateGridCoordinate(int x, int y, NoteRange range, String operation) {
        ParameterValidator.validateRange(x, 0, range.stepCount() - 1, "x", operation);
        ParameterValidator.validateRange(y, 0, range.keyCount() - 1, "y", operation);
    }

    private void validateVelocityUpdates(List<NoteVelocityUpdate> updates, NoteRange range, String operation) {
        if (updates == null || updates.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "updates must contain at least one note velocity update"
            );
        }

        for (NoteVelocityUpdate update : updates) {
            validateGridCoordinate(update.x(), update.y(), range, operation);
            ParameterValidator.validateNormalizedValue(update.velocity(), "velocity", operation);
        }
    }
}
