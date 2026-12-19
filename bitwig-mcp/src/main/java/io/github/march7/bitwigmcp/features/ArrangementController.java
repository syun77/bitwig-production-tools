package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioMaterial;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollQuery;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;

import java.util.Map;

/**
 * Domain controller for arranger operations.
 */
public class ArrangementController {
    private final BitwigArrangementReader arrangementReader;
    private final Logger logger;

    public ArrangementController(BitwigArrangementReader arrangementReader, Logger logger) {
        this.arrangementReader = arrangementReader;
        this.logger = logger;
    }

    public Map<String, Object> getNoteClips(ArrangementNoteQuery query) {
        logger.info("ArrangementController: Reading arranger note clips (" + query.detail() + ")");
        return arrangementReader.readNoteClips(query).toMap();
    }

    public Map<String, Object> listArrangerAudio(Integer trackIndex) {
        return arrangementReader.listArrangerAudio(trackIndex);
    }

    public Map<String, Object> listCueMarkers() {
        return arrangementReader.listCueMarkers();
    }

    public Map<String, Object> editAudioMaterial(ArrangementAudioMaterial request) {
        return arrangementReader.editAudioMaterial(request);
    }

    public Map<String, Object> editArrangerAudio(ArrangementAudioEdit request) {
        return arrangementReader.editArrangerAudio(request);
    }

    public Map<String, Object> samplerSlices(SamplerSliceRequest request) {
        return arrangementReader.samplerSlices(request);
    }

    public Map<String, Object> editMidiNotes(ArrangementMidiEdit request) {
        return arrangementReader.editMidiNotes(request);
    }

    public Map<String, Object> importMidiNotes(ArrangementMidiImport request) {
        return arrangementReader.importMidiNotes(request);
    }

    public ArrangementPianoRollImage renderPianoRoll(ArrangementPianoRollQuery query) {
        logger.info(
            "ArrangementController: Rendering arranger bars " + query.startBar() + "-" + query.endBar()
                + " for tracks " + query.trackIndices()
        );
        return createPianoRollRenderer().render(arrangementReader.readPianoRoll(query));
    }

    public ArrangementPianoRollImage renderLauncherSceneHarmony(
            LauncherScenePianoRollQuery query) {
        logger.info(
            "ArrangementController: Rendering launcher scene " + query.sceneIndex()
                + " for tracks " + query.trackIndices()
        );
        return createPianoRollRenderer().render(
            arrangementReader.readLauncherScenePianoRoll(query)
        );
    }

    private static ArrangementPianoRollRenderer createPianoRollRenderer() {
        if (ModuleLayer.boot().findModule("java.desktop").isEmpty()) {
            throw new UnsupportedOperationException(
                "Piano roll PNG rendering requires java.desktop, which is unavailable in this Bitwig runtime."
            );
        }
        return new ArrangementPianoRollRenderer();
    }
}
