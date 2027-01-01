package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.common.data.RemotePageMapping;

import io.github.march7.bitwigmcp.bitwig.BitwigDrumPadSample;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.SampleTargets;

import io.github.march7.bitwigmcp.common.data.AutomationClipRequest;
import io.github.march7.bitwigmcp.common.data.MsegCurveRequest;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader;
import io.github.march7.bitwigmcp.bitwig.BitwigTranscription;
import io.github.march7.bitwigmcp.common.data.TranscriptionRequest;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest;
import io.github.march7.bitwigmcp.common.data.TrackRoutingChange;
import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import io.github.march7.bitwigmcp.common.data.ArrangerClipChange;
import io.github.march7.bitwigmcp.common.data.MidiExportRequest;
import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.data.CueMarkerChange;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioMaterial;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollQuery;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.TrackLane;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;

import java.nio.file.Path;
import java.util.List;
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

    public TrackLane presetNotes(int track) {
        // Project the entire track with the same mute, trim, loop and note limit as the piano roll.
        var query = new ArrangementPianoRollQuery(List.of(track), track, 1, Integer.MAX_VALUE);
        return arrangementReader.readPianoRoll(query).tracks().getFirst();
    }

    public Map<String, Object> editorSelection() {
        return arrangementReader.editorSelection();
    }

    public Map<String, Object> selectedNoteClips(boolean identityOnly, boolean selectedTracks) {
        return arrangementReader.selectedNoteClips(identityOnly, selectedTracks);
    }

    public Map<String, Object> getNoteClips(ArrangementNoteQuery query) {
        logger.info("ArrangementController: Reading arranger note clips (" + query.detail() + ")");
        return arrangementReader.readNoteClips(query).toMap();
    }

    public Map<String, Object> listArrangerAudio(Integer trackIndex) {
        return arrangementReader.listArrangerAudio(trackIndex);
    }

    public Map<String, Object> arrangerExpression(ArrangerExpressionRequest request) {
        return arrangementReader.arrangerExpression(request);
    }

    public Map<String, Object> automationClip(AutomationClipRequest request) {
        return arrangementReader.automationClip(request);
    }

    public Map<String, Object> automation(TrackAutomation request) {
        return arrangementReader.automation(request);
    }

    public Map<String, Object> moveTrack(ProjectObjectChange request, ProjectObjectChange.MoveTrack move) {
        return arrangementReader.moveTrack(request, move);
    }

    public Map<String, Object> groupTracks(List<Integer> indexes) {
        return arrangementReader.groupTracks(indexes);
    }

    public Map<String, Object> sampleTargets(BitwigApiFacade api) {
        return SampleTargets.read(arrangementReader, api);
    }

    public Map<String, Object> drumPadSample(BitwigDrumPadSample.Request request) {
        return arrangementReader.drumPadSample(request);
    }

    public Map<String,Object> awaitPlugin(String project, int track, int device, String id, long deadline) {
        return io.github.march7.bitwigmcp.bitwig.DeviceReadiness.await(arrangementReader, project, track, device, id, deadline);
    }

    public Map<String, Object> pluginParameters(int trackIndex, int deviceIndex, String parameter, Double value, List<Double> displayValues) {
        return arrangementReader.pluginParameters(trackIndex, deviceIndex, parameter, value, displayValues);
    }

    public Map<String, Object> changeTrackRouting(TrackRoutingChange request) {
        return arrangementReader.changeTrackRouting(request);
    }

    public Map<String, Object> clipAttributes(ArrangerClipChange.Attributes request) {
        return arrangementReader.clipAttributes(request);
    }

    public Map<String, Object> launcherAlias(ArrangerClipChange.LauncherAlias request) {
        return arrangementReader.launcherAlias(request);
    }

    public Map<String, Object> manageClip(ArrangerClipChange request) {
        return arrangementReader.manageClip(request);
    }

    public Map<String, Object> transcribe(TranscriptionRequest request) {
        return BitwigTranscription.run(arrangementReader, request);
    }

    public Map<String,Object> renderTrack(AudioExportRequest request,int index,String name) {
        return arrangementReader.renderTrack(request,index,name);
    }

    public Map<String, Object> exportAudio(AudioExportRequest request) {
        return arrangementReader.exportAudio(request);
    }

    public Map<String, Object> exportMidi(MidiExportRequest request) {
        return arrangementReader.exportMidi(request);
    }

    public Map<String, Object> manageProjectFile(String expected, String action, Path path) {
        return arrangementReader.manageProjectFile(expected, action, path);
    }

    public double beatForBar(int bar) {
        return arrangementReader.beatForBar(bar);
    }

    public Map<String, Object> editCueMarker(CueMarkerChange change) {
        return arrangementReader.editCueMarker(change);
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

    public Map<String,Object> nativePresetSearch(String query,java.util.UUID device,int offset,int limit) {
        return arrangementReader.nativePresetSearch(query,device,offset,limit);
    }

    public Map<String, Object> insertNestedDevice(String project, int track, int parent, String component,
            java.util.UUID uuid, boolean atStart, String preset) {
        return arrangementReader.insertNestedDevice(project, track, parent, component, uuid, atStart, preset);
    }

    public Map<String, Object> nestedDeviceParameters(String project, int track, int parent, String component,
            int device, Map<String, Double> values) {
        return arrangementReader.nestedDeviceParameters(project, track, parent, component, device, values);
    }

    public Map<String, Object> deviceChains(int trackIndex) {
        return arrangementReader.deviceChains(trackIndex);
    }

    public Map<String, Object> listDevicePresetPages(int track, int device) {
        return arrangementReader.listDevicePresetPages(track, device);
    }

    public Map<String, Object> editDevicePresetPage(int track, int device, String project, String page,
            java.util.List<RemotePageMapping> mappings) {
        return arrangementReader.editDevicePresetPage(track, device, project, page, mappings);
    }

    public Map<String, Object> createDevicePresetPage(int track, int device, String project, String page,
            java.util.List<RemotePageMapping> mappings) {
        return arrangementReader.createDevicePresetPage(track, device, project, page, mappings);
    }

    public Map<String, Object> fm4Adsr(int track, int device, Integer modulator, Integer operator,
            Double amount, Map<String, Double> envelopeValues, String projectName) {
        return arrangementReader.fm4Adsr(track, device, modulator, operator, amount, envelopeValues, projectName);
    }

    public Map<String, Object> fm4Velocity(int track, int device, Integer modulator, Integer operator,
            Double amount, String projectName) {
        return arrangementReader.fm4Velocity(track, device, modulator, operator, amount, projectName);
    }

    public Map<String,Object> mixerLevel(BitwigApiFacade api,String name,int track,String control,double value) {
        return arrangementReader.mixerLevel(api,name,track,control,value);
    }

    public Map<String, Object> nativeParameters(String project, int track, int device,
            Map<String, ?> values, boolean display) {
        return arrangementReader.nativeParameters(project, track, device, values, display);
    }

    public Map<String,Object> polymerCurve(String project,int track,int device,Integer layer,String path,java.util.List<?> points) {
        return arrangementReader.polymerCurve(project,track,device,layer,path,points);
    }

    public Map<String,Object> polymerLayer(String project,int track,int device,int layer,String action,
            Map<String,?> values,String source,String target,double amount) {
        return arrangementReader.polymerLayer(project,track,device,layer,action,values,source,target,amount);
    }

    public Map<String,Object> phasePatch(String op, String project, int track, int device, String action,
            Map<String,?> values, String source, String target, double amount) {
        return arrangementReader.phasePatch(op,project,track,device,action,values,source,target,amount);
    }

    public Map<String,Object> fm4Patch(String project, int track, int device, String action,
            Map<String,?> values, String source, String target, double amount) {
        return arrangementReader.fm4Patch(project, track, device, action, values, source, target, amount);
    }

    public Map<String, Object> polymerPatch(String project, int track, int device,
            String action, String source, String target, double amount) {
        return arrangementReader.polymerPatch(project, track, device, action, source, target, amount);
    }

    public Map<String, Object> polymerParameters(String project, int track, int device,
            Map<String, ?> values, boolean display) {
        return arrangementReader.polymerParameters(project, track, device, values, display);
    }

    public Map<String, Object> fm4Parameters(int track, int device, Map<String, Double> values, String projectName) {
        return arrangementReader.fm4Parameters(track, device, values, projectName);
    }

    public Map<String, Object> fm4Matrix(int track, int device, String source, Integer destination,
            Float amount, String projectName) {
        return arrangementReader.fm4Matrix(track, device, source, destination, amount, projectName);
    }

    public Map<String, Object> deviceModulators(int trackIndex, int deviceIndex, Integer removeIndex, String projectName) {
        return arrangementReader.deviceModulators(trackIndex, deviceIndex, removeIndex, projectName);
    }

    public Map<String, Object> msegCurve(MsegCurveRequest request) {
        return arrangementReader.msegCurve(request);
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
