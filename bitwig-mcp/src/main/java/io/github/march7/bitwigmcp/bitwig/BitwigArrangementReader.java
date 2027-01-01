package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.RemotePageMapping;

import io.github.march7.bitwigmcp.common.data.AutomationClipRequest;
import io.github.march7.bitwigmcp.common.data.MsegCurveRequest;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest;
import io.github.march7.bitwigmcp.common.data.TrackRoutingChange;
import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import io.github.march7.bitwigmcp.common.data.ArrangerClipChange;
import io.github.march7.bitwigmcp.common.data.MidiExportRequest;
import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.data.CueMarkerChange;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioMaterial;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollQuery;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot;
import io.github.march7.bitwigmcp.common.data.ArrangementSnapshot;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollSnapshot;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;

/**
 * Reads Bitwig's complete arranger model through the internal project API.
 * Hidden Bitwig objects never leave the document thread.
 */
public class BitwigArrangementReader {
    private static final String OPERATION = "arrangement_get_note_clips";
    private static final String NOTE_RANGE_OPERATION = "arrangement_read_note_range";
    private static final String SCENE_HARMONY_OPERATION = "scene_analyze_harmony";
    private static final long DOCUMENT_CAPTURE_TIMEOUT_MS = 2_000;
    private static final int MAX_RENDERED_NOTE_OCCURRENCES = 50_000;
    private static final int MAX_SCENE_ANALYSIS_BARS = 128;
    private static final String API_PROJECT_CLASS = "com.bitwig.flt.document.api.document.ApiProject";
    private static final String NOTE_CLIP_CLASS = "com.bitwig.extension.api.project.timeline.NoteClip";
    private static final String TRACK_GROUP_CLASS = "com.bitwig.extension.api.project.track.TrackGroup";
    private static final int[] FALLBACK_TRACK_COLORS = {
        0x3EBB72, 0xD84C7F, 0x4A90D9, 0xE15A45,
        0xE4AE25, 0x30A6A6, 0x9B68C7, 0xD67B2C
    };

    private final ControllerHost host;
    private final Logger logger;
    private final IntFunction<String> sceneNameResolver;

    public BitwigArrangementReader(ControllerHost host, Logger logger) {
        this(host, logger, null);
    }

    public BitwigArrangementReader(
            ControllerHost host,
            Logger logger,
            IntFunction<String> sceneNameResolver) {
        this.host = host;
        this.logger = logger;
        this.sceneNameResolver = sceneNameResolver;
    }

    public ArrangementSnapshot readNoteClips(ArrangementNoteQuery query) {
        return readProject(
            OPERATION,
            (apiProject, noteClipClass, trackGroupClass) ->
                mapProject(apiProject, noteClipClass, trackGroupClass, query)
        );
    }

    public Map<String, Object> selectedNoteClips(boolean identityOnly, boolean selectedTracks) {
        return readProject("arrangement_selected_note_clips", (project, noteType, groupType) -> {
            Object document = invoke(project, "getTarget");
            String id = Integer.toHexString(System.identityHashCode(document));
            if (identityOnly) return Map.of("document", id);
            Object context = invoke(document, "yQw");
            if (selectedTracks) {
                List<?> tracks = asList(invoke(invoke(context, "hzB"), "gDu"));
                return mapSelection(project, noteType, groupType, tracks, id, true);
            }
            Object editor = invoke(context, "aMd");
            List<?> selection = asList(invoke(invoke(editor, "fsT"), "gDu"));
            return mapSelection(project, noteType, groupType, selection, id, false);
        });
    }

    public Map<String, Object> editorSelection() {
        return readProject("arrangement_selected_note_clips", BitwigArrangementReader::editorSelection);
    }

    static Map<String, Object> editorSelection(Object project, Class<?> noteType, Class<?> groupType)
            throws ReflectiveOperationException {
        Object document = invoke(project, "getTarget");
        Object editor = invoke(invoke(document, "yQw"), "aMd");
        List<?> selection = asList(invoke(invoke(editor, "fsT"), "gDu"));
        return mapSelection(project, noteType, groupType, selection,
            Integer.toHexString(System.identityHashCode(document)), false, true);
    }

    // Selection and timeline wrappers point to the same events, even for linked clips.
    static Map<String, Object> mapSelection(Object project, Class<?> noteType, Class<?> groupType,
            List<?> selection, String document, boolean selectedTracks) throws ReflectiveOperationException {
        return mapSelection(project, noteType, groupType, selection, document, selectedTracks, false);
    }

    static Map<String, Object> mapSelection(Object project, Class<?> noteType, Class<?> groupType,
            List<?> selection, String document, boolean selectedTracks, boolean editor) throws ReflectiveOperationException {
        var selectedEvents = new ArrayList<Object>();
        Set<Object> pending = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        pending.addAll(selection);
        var state = new MappingState(ArrangementNoteQuery.Detail.NOTES, 20000);
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
        int excluded = 0;
        for (int index = 0; index < tracks.size() && !pending.isEmpty(); index++) {
            Object item = tracks.get(index);
            if (selectedTracks && !pending.remove(invoke(item, "getTarget"))) continue;
            Object track = invoke(item, "asTrack");
            var clips = new ArrayList<ArrangementSnapshot.ClipInfo>();
            int midiIndex = 0;
            for (Object event : asList(invoke(invoke(track, "clipTimeline"), "getEvents"))) {
                boolean midi = noteType.isInstance(event);
                if (selectedTracks || pending.remove(invoke(event, "getTarget"))) {
                    if (midi) {
                        var clip = mapClip(event, midiIndex, state);
                        state.clipCount++;
                        state.selectedNotes += clip.contentNoteCount();
                        if (state.truncated || state.selectedNotes > state.maxNotes || state.clipCount > 128) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,
                                "arrangement_selected_note_clips", "選択を128クリップ、合計20000音以内に減らしてください");
                        }
                        clips.add(clip);
                        if (editor) selectedEvents.add(event);
                    } else {
                        excluded++;
                    }
                }
                if (midi) midiIndex++;
            }
            if (selectedTracks || !clips.isEmpty()) {
                state.tracks.add(new ArrangementSnapshot.TrackInfo(index, stringValue(invoke(item, "getTitle")),
                    readColorRgb(item), List.of(), booleanValue(invoke(track, "isActive")), groupType.isInstance(item), clips));
            }
        }
        var result = new ArrangementSnapshot(state.detail, state.tracks, state.clipCount,
            state.contents.size(), state.selectedNotes, false).toMap();
        result.put("document", document);
        result.put("scope", selectedTracks ? "tracks" : "clips");
        result.put("excluded", excluded);
        result.put("unmatched", pending.size());
        if (editor && !selection.isEmpty() && selection.size() == state.clipCount && pending.isEmpty()) {
            var counts = new java.util.IdentityHashMap<Object, Integer>();
            for (Object item : tracks) {
                Object clips = invoke(invoke(item, "asTrack"), "clipTimeline");
                for (Object event : asList(invoke(clips, "getEvents"))) {
                    if (noteType.isInstance(event)) counts.merge(contentTarget(event), 1, Integer::sum);
                }
            }
            var options = new ArrayList<Map<String, Object>>();
            var events = selectedEvents.iterator();
            for (var track : state.tracks) {
                for (var clip : track.clips()) {
                    Object event = events.next();
                    var option = editorOption(track, clip, event, document, tracks,
                        counts.getOrDefault(contentTarget(event), 0) != 1);
                    if (state.clipCount == 1) result.putAll(option);
                    else if (!option.containsKey("edit_error")) options.add(option);
                }
            }
            if (state.clipCount > 1) result.put("edit_options", options);
        }
        return result;
    }

    private static Object contentTarget(Object event) throws ReflectiveOperationException {
        return invoke(invoke(invoke(event, "getContent"), "getEventTimeline"), "getTarget");
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> editorTarget(Map<String, Object> selection, String revision) {
        if (selection.get("edit_options") instanceof List<?> options) {
            for (Object item : options) {
                if (item instanceof Map<?, ?> row && revision.equals(row.get("edit_revision")))
                    return (Map<String, Object>) row;
            }
            return Map.of();
        }
        return selection;
    }

    private static Map<String, Object> editorOption(ArrangementSnapshot.TrackInfo track,
            ArrangementSnapshot.ClipInfo clip, Object event, String document, List<Object> tracks, boolean shared)
            throws ReflectiveOperationException {
        var result = new LinkedHashMap<String, Object>();
        double start = clip.loopEnabled() ? clip.loopStartBeats() : 0;
        double length = clip.loopEnabled() ? clip.loopDurationBeats() : clip.durationBeats();
        if (!Double.isFinite(start + length) || start < 0 || length <= 0 || clip.durationBeats() <= 0
                || clip.playStartBeats() != start) {
            result.put("edit_error", "クリップの再生開始位置と編集範囲の先頭が一致しません");
        } else if (clip.loopEnabled() && clip.notes().stream().anyMatch(n ->
                n.contentTimeBeats() < start || n.contentTimeBeats() + n.durationBeats() > start + length + 1e-6)) {
            result.put("edit_error", "ループ外または境界をまたぐノートがあります");
        } else if (shared) {
            result.put("edit_error", "他のアレンジャークリップと内容を共有しています");
        } else {
            // ClipInfo contains unrounded times and original event indices, even after display sorting.
            String identity = document + "/" + track.index() + "/" + System.identityHashCode(invoke(event, "getTarget"))
                + "/" + System.identityHashCode(invoke(tracks.get(track.index()), "getTarget"));
            String version = identity + "/" + clip;
            result.put("edit_target", identity);
            result.put("edit_batch", true);
            result.put("edit_expression", true);
            if (clip.loopEnabled()) {
                result.put("edit_loop_start", start);
                result.put("edit_loop_length", length);
            }
            result.put("edit_revision", java.util.UUID.nameUUIDFromBytes(
                version.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
            result.put("edit_track", track.index());
            result.put("edit_track_name", track.name());
            result.put("edit_clip", clip.index());
        }
        return result;
    }

    public ArrangementPianoRollSnapshot readPianoRoll(ArrangementPianoRollQuery query) {
        return readProject(
            NOTE_RANGE_OPERATION,
            (apiProject, noteClipClass, trackGroupClass) ->
                mapPianoRollProject(apiProject, noteClipClass, trackGroupClass, query)
        );
    }

    public LauncherScenePianoRollSnapshot readLauncherScenePianoRoll(
            LauncherScenePianoRollQuery query) {
        LauncherScenePianoRollSnapshot snapshot = readProject(
            SCENE_HARMONY_OPERATION,
            (apiProject, noteClipClass, trackGroupClass) ->
                mapLauncherSceneProject(apiProject, noteClipClass, trackGroupClass, query)
        );
        if (!snapshot.sceneName().isBlank() || sceneNameResolver == null) {
            return snapshot;
        }

        String resolvedName = sceneNameResolver.apply(query.sceneIndex());
        if (resolvedName == null || resolvedName.isBlank()) {
            return snapshot;
        }
        return new LauncherScenePianoRollSnapshot(
            snapshot.sceneIndex(),
            resolvedName,
            snapshot.longestClipCycleBeats(),
            snapshot.pianoRoll(),
            snapshot.clips()
        );
    }

    private static final String MIDI_IMPORT_OPERATION = "arrangement_import_midi_notes";

    public Map<String,Object> nativePresetSearch(String query,java.util.UUID device,int offset,int limit) {
        return NativePresetCatalog.local(host.getClass().getClassLoader()).search(query,device,offset,limit);
    }

    public synchronized Map<String, Object> insertNestedDevice(String project, int track, int parent, String component,
            java.util.UUID uuid, boolean atStart, String preset) {
        var selected = preset == null ? null : NativePresetCatalog.local(host.getClass().getClassLoader()).resolve(preset,uuid);
        return BitwigNestedDevices.insert(this, project, track, parent, component, uuid, atStart, selected);
    }

    public Map<String, Object> nestedDeviceParameters(String project, int track, int parent, String component,
            int device, Map<String, Double> values) {
        return BitwigNestedDevices.parameters(this, project, track, parent, component, device, values);
    }

    public Map<String,Object> renderTrack(AudioExportRequest request,int index,String expectedName) {
        var out = new java.util.LinkedHashMap<String,Object>();
        out.putAll(BitwigAudioExport.render(this,request,null,null,(project,note,group)-> {
            var tracks = new java.util.ArrayList<Object>();
            collectArrangerTracks(invoke(project,"getTrackGroup"),group,tracks);
            if (index<0 || index>=tracks.size()) throw new IllegalArgumentException("Unknown track_index");
            var track = tracks.get(index);
            String name = String.valueOf(invoke(track,"getTitle"));
            if (expectedName!=null && !expectedName.equals(name)) throw new IllegalArgumentException("track_name mismatch");
            out.put("track_name",name);
            return java.util.Objects.requireNonNull(invoke(track,"getTarget"));
        }));
        out.put("mode","track");
        out.put("track_index",index);
        return out;
    }

    public Map<String, Object> deviceChains(int trackIndex) {
        return BitwigNestedChains.read(this, trackIndex);
    }

    public Map<String, Object> listDevicePresetPages(int track, int device) {
        return BitwigDevicePresetPage.list(this, track, device);
    }

    public Map<String, Object> editDevicePresetPage(int track, int device, String project, String page,
            List<RemotePageMapping> mappings) {
        return BitwigDevicePresetPage.edit(this, track, device, project, page, mappings);
    }

    public Map<String, Object> createDevicePresetPage(int track, int device, String project, String page,
            List<RemotePageMapping> mappings) {
        return BitwigDevicePresetPage.create(this, track, device, project, page, mappings);
    }

    public Map<String, Object> fm4Adsr(int track, int device, Integer modulator, Integer operator,
            Double amount, Map<String, Double> envelopeValues, String projectName) {
        return BitwigFm4Modulation.execute(this, BitwigFm4Modulation.Source.ADSR, track, device, modulator, operator,
            amount, envelopeValues, projectName);
    }

    public Map<String, Object> fm4Velocity(int track, int device, Integer modulator, Integer operator,
            Double amount, String projectName) {
        return BitwigFm4Modulation.execute(this, BitwigFm4Modulation.Source.VELOCITY, track, device, modulator, operator,
            amount, Map.of(), projectName);
    }

    public Map<String,Object> mixerLevel(BitwigApiFacade api,String name,int track,String control,double value) {
        var model=new MixModel(this,api);
        String key=control.equals("volume")?"volume_db":"pan";
        var before=model.access(name,track,null,Map.of(),false);
        model.access(name,track,before,Map.of(key,value),true);
        double actual=model.access(name,track,before,Map.of(),false).values().get(key);
        MixSession.require(MixSession.close(value,actual),"Mixer readback mismatch; inspect track");
        return Map.of("project_name",name,"track_index",track,"parameter",key,"verified",true,
            "value",actual,"display_value",control.equals("volume")?actual+" dB":actual*100+" %");
    }

    public Map<String, Object> nativeParameters(String project, int track, int device,
            Map<String, ?> values, boolean display) {
        return NativeDeviceParameters.execute(this, project, track, device, values, display);
    }

    public Map<String,Object> polymerCurve(String project,int track,int device,Integer layer,String path,java.util.List<?> points) {
        return ScrawlCurve.run(this,project,track,device,layer,path,points);
    }

    public Map<String,Object> polymerLayer(String project,int track,int device,int layer,String action,
            Map<String,?> values,String source,String target,double amount) {
        return Polymer.layer(this,project,track,device,layer,action,values,source,target,amount);
    }

    public Map<String,Object> phasePatch(String op, String project, int track, int device, String action,
            Map<String,?> values, String source, String target, double amount) {
        return PhasePatch.execute(this, op,project,track,device,action,values,source,target,amount);
    }

    public Map<String,Object> fm4Patch(String project, int track, int device, String action,
            Map<String,?> values, String source, String target, double amount) {
        return Fm4Patch.execute(this, project, track, device, action, values, source, target, amount);
    }

    public Map<String, Object> polymerPatch(String project, int track, int device,
            String action, String source, String target, double amount) {
        return Polymer.edit(this, project, track, device, action, source, target, amount);
    }

    public Map<String, Object> polymerParameters(String project, int track, int device,
            Map<String, ?> values, boolean display) {
        return NativeDeviceParameters.execute(this, project, track, device, values, display, false, null, true);
    }

    public Map<String, Object> fm4Parameters(int track, int device, Map<String, Double> values, String projectName) {
        return BitwigFm4.parameters(this, track, device, values, projectName);
    }

    public Map<String, Object> fm4Matrix(int track, int device, String source, Integer destination,
            Float amount, String projectName) {
        return BitwigFm4.matrix(this, track, device, source, destination, amount, projectName);
    }

    public Map<String, Object> deviceModulators(int trackIndex, int deviceIndex, Integer removeIndex, String projectName) {
        return BitwigDeviceModulators.execute(this, trackIndex, deviceIndex, removeIndex, projectName);
    }

    public Map<String, Object> msegCurve(MsegCurveRequest request) {
        return BitwigMsegCurve.execute(this, request);
    }

    public Map<String, Object> samplerSlices(SamplerSliceRequest request) {
        return BitwigSamplerSlices.execute(this, request);
    }

    public Map<String, Object> editMidiNotes(ArrangementMidiEdit request) {
        return BitwigArrangementMidi.edit(this, request);
    }

    public Map<String, Object> importMidiNotes(ArrangementMidiImport request) {
        MidiNoteFile midi;
        try {
            if (!Files.isRegularFile(request.midiPath())) {
                throw new IOException("Path is not a regular MIDI file");
            }
            midi = MidiNoteFile.read(request.midiPath());
        } catch (IOException exception) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                exception.getMessage());
        }
        Double clipLength = request.clipLengthBeats();
        if (clipLength != null && (!Double.isFinite(clipLength) || clipLength <= 0
                || clipLength < Math.nextDown(midi.durationBeats()))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                "clip_length_beats must be positive, finite, and cover all MIDI notes");
        }
        return readProject(MIDI_IMPORT_OPERATION, (project, noteClipClass, groupClass) ->
            insertMidiNotes(project, groupClass, request, midi));
    }

    static Map<String, Object> insertMidiNotes(
            Object project, Class<?> groupClass, ArrangementMidiImport request, MidiNoteFile midi)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
        if (request.trackIndex() >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, MIDI_IMPORT_OPERATION,
                "No arranger track exists at index " + request.trackIndex());
        }
        Object target = tracks.get(request.trackIndex());
        Object track = invoke(target, "asTrack");
        String trackName = stringValue(invoke(target, "getTitle"));
        String type = ((Enum<?>) invoke(track, "getTrackType")).name();
        if (groupClass.isInstance(target) || (!type.equals("INSTRUMENT") && !type.equals("HYBRID"))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                "Destination must be an instrument or hybrid track");
        }

        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> eventClass = loader.loadClass("com.bitwig.extension.api.project.timeline.Event");
        Object timeline = invoke(track, "clipTimeline");
        Object factory = invoke(project, "getFactory");
        String filename = request.midiPath().getFileName().toString();
        int extension = filename.lastIndexOf('.');
        String name = extension > 0 ? filename.substring(0, extension) : filename;
        return modifyProject(project, () -> buildAndInsertMidiClip(factory, timeline, eventClass,
            request, midi, trackName, name));
    }

    @FunctionalInterface
    interface ProjectChange<T> {
        T run() throws ReflectiveOperationException;
    }

    static <T> T modifyProject(Object project, ProjectChange<T> change) throws ReflectiveOperationException {
        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> modificationClass = loader.loadClass(API_PROJECT_CLASS + "$RunnableThrowsIO");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<T> result = new AtomicReference<>();

        Object modification = Proxy.newProxyInstance(loader, new Class<?>[]{modificationClass},
            (proxy, method, arguments) -> {
                try {
                    result.set(change.run());
                } catch (ReflectiveOperationException | RuntimeException exception) {
                    failure.set(unwrap(exception));
                }
                return null;
            });
        // The live document needs an undo transaction in addition to the import API's edit scope.
        Object document = invoke(project, "getTarget");
        Runnable write = () -> {
            try {
                invoke(project, "modifyExcept", new Class<?>[]{modificationClass}, modification);
            } catch (ReflectiveOperationException | RuntimeException exception) {
                failure.compareAndSet(null, unwrap(exception));
            }
        };
        Object transaction = invoke(document, "uIz");
        try {
            invoke(transaction, "appendChanges", new Class<?>[]{Runnable.class}, write);
        } finally {
            invoke(document, "hIy");
        }
        if (failure.get() instanceof RuntimeException exception) {
            throw exception;
        }
        if (failure.get() != null) {
            throw new ReflectiveOperationException("Could not modify arranger project", failure.get());
        }
        return result.get();
    }

    static void collectArrangerTracks(Object group, Class<?> groupClass, List<Object> tracks)
            throws ReflectiveOperationException {
        for (Object track : asList(invoke(group, "mainTracks"))) {
            tracks.add(track);
            if (groupClass.isInstance(track)) {
                collectArrangerTracks(track, groupClass, tracks);
            }
        }
    }

    private static Map<String, Object> buildAndInsertMidiClip(
            Object factory, Object timeline, Class<?> eventClass, ArrangementMidiImport request,
            MidiNoteFile midi, String trackName, String name) throws ReflectiveOperationException {
        PreparedClip prepared = prepareClip(factory,timeline,eventClass,request,midi,trackName,name);
        prepared.insert();
        return prepared.info();
    }

    record PreparedClip(Object timeline,Object clip,Class<?> eventClass,Map<String,Object> info) {
        void insert() throws ReflectiveOperationException {
            invoke(timeline,"addEvent",new Class<?>[]{eventClass},clip);
        }
    }

    static PreparedClip prepareClip(Object factory,Object timeline,Class<?> eventClass,
            ArrangementMidiImport request,MidiNoteFile midi,String trackName,String name) throws ReflectiveOperationException {
        Object clip = invoke(factory, "createNoteClip", new Class<?>[]{boolean.class}, false);
        invoke(clip, "setTitle", new Class<?>[]{String.class}, name);
        invoke(clip, "setTime", new Class<?>[]{double.class}, request.startBeat());
        double requestedLength = request.clipLengthBeats() == null
            ? midi.durationBeats() : request.clipLengthBeats();
        invoke(clip, "setDuration", new Class<?>[]{double.class}, requestedLength);
        invoke(clip, "setIsLoopEnabled", new Class<?>[]{boolean.class}, false);

        double start = doubleValue(invoke(clip, "getTime"));
        List<?> existingClips = asList(invoke(timeline, "getEvents"));
        Object replacement = null;
        if (request.replaceClipName() != null) {
            Class<?> noteClip = factory.getClass().getClassLoader().loadClass(NOTE_CLIP_CLASS);
            for (Object existing : existingClips) {
                if (noteClip.isInstance(existing) && doubleValue(invoke(existing, "getTime")) == start
                        && request.replaceClipName().equals(invoke(existing, "getTitle"))) {
                    if (replacement != null) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                            "More than one note clip matches the replacement");
                    }
                    replacement = existing;
                }
            }
            if (replacement == null) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, MIDI_IMPORT_OPERATION,
                    "No note clip matches replace_clip_name and start_beat");
            }
            double duration = Math.max(requestedLength, doubleValue(invoke(replacement, "getDuration")));
            invoke(clip, "setDuration", new Class<?>[]{double.class}, duration);
        }

        double end = start + doubleValue(invoke(clip, "getDuration"));
        if (!Double.isFinite(end) || start < 0 || end <= start) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                "MIDI clip is outside the supported arranger time range");
        }
        for (Object existing : existingClips) {
            double existingStart = doubleValue(invoke(existing, "getTime"));
            double existingEnd = existingStart + doubleValue(invoke(existing, "getDuration"));
            if (existing != replacement && start < existingEnd && existingStart < end) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                    "Destination overlaps another arranger clip");
            }
        }

        Object noteTimeline = invoke(invoke(clip, "getContent"), "getEventTimeline");
        Class<?>[] noteTypes = {int.class, int.class, double.class, double.class, double.class, double.class};
        Class<?>[] eventTypes = {eventClass};
        for (MidiNoteFile.Note note : midi.notes()) {
            Object event = invoke(factory, "createInstrumentNote", noteTypes, note.channel(), note.key(),
                note.start(), note.duration(), note.velocity() / 127.0, note.releaseVelocity() / 127.0);
            if (doubleValue(invoke(event, "getDuration")) <= 0) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, MIDI_IMPORT_OPERATION,
                    "A MIDI note is shorter than Bitwig's supported time resolution");
            }
            invoke(noteTimeline, "addEvent", eventTypes, event);
        }
        if (asList(invoke(noteTimeline, "getEvents")).size() != midi.notes().size()) {
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, MIDI_IMPORT_OPERATION,
                "Bitwig did not retain every imported note");
        }

        return new PreparedClip(timeline,clip,eventClass,Map.of("track_index", request.trackIndex(), "track_name", trackName,
            "clip_name", name, "start_beat", start, "end_beat", end, "note_count", midi.notes().size(),
            "replaced", replacement != null));
    }

    public Map<String, Object> listArrangerAudio(Integer trackIndex) {
        return BitwigArrangementAudio.list(this, trackIndex);
    }

    public Map<String, Object> listCueMarkers() {
        return readProject("arrangement_get_cue_markers", (project, noteClass, groupClass) ->
            readCueMarkers(invoke(project, "getCueMarkers")));
    }

    private static Map<String, Object> readCueMarkers(Object timeline) throws ReflectiveOperationException {
        List<Map<String, Object>> markers = new ArrayList<>();
        for (Object marker : asList(invoke(timeline, "getEvents"))) {
            markers.add(Map.of("name", java.util.Objects.toString(invoke(marker, "getTitle"), ""),
                "beat", doubleValue(invoke(marker, "getTime"))));
        }
        return Map.of("markers", markers);
    }

    public Map<String, Object> arrangerExpression(ArrangerExpressionRequest request) {
        return BitwigArrangerExpression.execute(this, request);
    }

    public Map<String, Object> automationClip(AutomationClipRequest request) {
        return BitwigAutomationClips.execute(this, request);
    }

    public Map<String, Object> automation(TrackAutomation request) {
        return BitwigTrackAutomation.execute(this, request);
    }

    public Map<String, Object> moveTrack(ProjectObjectChange request, ProjectObjectChange.MoveTrack move) {
        String operation = ProjectObjectChange.TRACK;
        return readProject(operation, (project, noteType, groupType) -> {
            Object document = invoke(project, "getTarget");
            if (!request.projectName().equals(invoke(document, "wAo"))) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Active project name does not match");
            }
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.trackIndex() >= tracks.size() || move.anchorIndex() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No arranger track at that index");
            }
            Object track = invoke(tracks.get(request.trackIndex()), "getTarget");
            Object anchor = invoke(tracks.get(move.anchorIndex()), "getTarget");
            Object parent = invoke(track, "oZJ");
            if (move.inside() && !groupType.isInstance(tracks.get(move.anchorIndex()))) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Inside placement requires a group anchor");
            }
            Object newParent = move.inside() ? anchor : invoke(anchor, "oZJ");
            if (parent == null || newParent == null) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Move requires main tracks");
            }
            List<?> before = List.copyOf(asList(invoke(parent, "Pc")));
            List<?> targetTracks = parent == newParent ? before : asList(invoke(newParent, "Pc"));
            int anchorPosition = targetTracks.indexOf(anchor);
            int insertion = move.inside() ? targetTracks.size() : anchorPosition + (move.before() ? 0 : 1);
            int original = before.indexOf(track);
            if (original < 0 || (!move.inside() && anchorPosition < 0)) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Move requires main tracks");
            }
            if (parent != newParent) {
                for (Object ancestor = newParent; ancestor != null; ancestor = invoke(ancestor, "oZJ")) {
                    if (ancestor == track) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                            "A group cannot be moved into itself or one of its descendants");
                    }
                }
                var transfer = newParent.getClass().getDeclaredMethod("DkT",
                    newParent.getClass(), List.class, int.class, int.class);
                if (!transfer.trySetAccessible()) {
                    throw new ReflectiveOperationException("Bitwig track transfer command is inaccessible");
                }
                return modifyProject(project, () -> {
                    transfer.invoke(newParent, parent, List.of(track), insertion, 0);
                    if (invoke(track, "oZJ") != newParent || asList(invoke(newParent, "Pc")).indexOf(track) != insertion) {
                        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "Bitwig did not transfer the track");
                    }
                    return Map.of("requested", true, "changed", true);
                });
            }
            int destination = insertion > original ? insertion - 1 : insertion;
            if (destination == original) {
                return Map.of("requested", true, "changed", false);
            }
            var reorder = parent.getClass().getDeclaredMethod("DkT", List.class, int.class, List.class,
                parent.getClass().getClassLoader().loadClass("q1f"));
            if (!reorder.trySetAccessible()) {
                throw new ReflectiveOperationException("Bitwig track reorder command is inaccessible");
            }
            return modifyProject(project, () -> {
                reorder.invoke(parent, List.of(track), insertion, before, null);
                if (asList(invoke(parent, "Pc")).indexOf(track) != destination) {
                    throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "Bitwig did not move the track");
                }
                return Map.of("requested", true, "changed", true);
            });
        });
    }

    public Map<String, Object> groupTracks(List<Integer> indexes) {
        String operation = "track_group";
        return readProject(operation, (project, noteType, groupType) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            List<Object> members = new ArrayList<>();
            Object parent = null;
            for (int index : indexes) {
                if (index >= tracks.size()) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No track at index " + index);
                }
                Object member = invoke(tracks.get(index), "getTarget");
                Object currentParent = invoke(member, "oZJ");
                if (currentParent == null || (parent != null && currentParent != parent)
                        || !(Boolean) invoke(member, "gVF")) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                        "All tracks must be main tracks with the same parent");
                }
                parent = currentParent;
                members.add(member);
            }
            Object groupParent = parent;
            var group = groupParent.getClass().getDeclaredMethod("HdR", List.class);
            if (!group.trySetAccessible()) {
                throw new ReflectiveOperationException("Bitwig track grouping command is inaccessible");
            }
            return modifyProject(project, () -> {
                // This is the edit callback of Bitwig's group-tracks command.
                group.invoke(groupParent, members);
                Object result = invoke(members.getFirst(), "oZJ");
                if (result == groupParent || result == null) {
                    throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "No group was created");
                }
                for (Object member : members) {
                    if (invoke(member, "oZJ") != result) {
                        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "A track did not enter the new group");
                    }
                }
                return Map.of("track_indices_before_grouping", indexes, "grouped", true, "member_count", members.size());
            });
        });
    }

    public Map<String, Object> drumPadSample(BitwigDrumPadSample.Request request) {
        return BitwigDrumPadSample.execute(this, request);
    }

    public Map<String, Object> pluginParameters(int trackIndex, int deviceIndex, String parameter, Double value, List<Double> displayValues) {
        return BitwigPluginParameters.execute(this, trackIndex, deviceIndex, parameter, value, displayValues);
    }

    public Map<String, Object> changeTrackRouting(TrackRoutingChange request) {
        return BitwigTrackRouting.change(this, request);
    }

    public Map<String, Object> clipAttributes(ArrangerClipChange.Attributes request) {
        return BitwigArrangerClipEditor.attributes(this, request);
    }

    public Map<String, Object> launcherAlias(ArrangerClipChange.LauncherAlias request) {
        return BitwigArrangerClipEditor.launcherAlias(this, request);
    }

    public Map<String, Object> manageClip(ArrangerClipChange request) {
        return BitwigArrangerClipEditor.edit(this, request);
    }

    public Map<String, Object> exportAudio(AudioExportRequest request) {
        return BitwigAudioExport.export(this, request);
    }

    public Map<String, Object> exportMidi(MidiExportRequest request) {
        return BitwigMidiExport.export(this, request);
    }

    public Map<String, Object> manageProjectFile(String expected, String action, Path path) {
        String operation = "project_manage";
        boolean open = action.equals("open");
        if (open ? !Files.isRegularFile(path)
                : Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(path.getParent())) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                open ? "The Bitwig project file does not exist" : "The save path must be new and the parent must exist");
        }
        return readProject(operation, (project, noteType, groupType) -> {
            Object doc = invoke(project, "getTarget");
            if (!expected.equals(invoke(doc, "wAo"))) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Active project name does not match");
            }
            ClassLoader loader = doc.getClass().getClassLoader();
            Class<?> applicationType = loader.loadClass("com.bitwig.flt.app.HJJ");
            Object application = applicationType.getMethod("rts").invoke(null);
            Path expectedPath = path;
            if (open) {
                Class<?> flagType = loader.loadClass("com.bitwig.flt.app.qcA");
                Object select = flagType.getMethod("valueOf", String.class).invoke(null, "SELECT");
                Object activate = flagType.getMethod("valueOf", String.class).invoke(null, "ACTIVATE_ENGINE");
                var flags = new java.util.HashSet<>(List.of(select, activate));
                invoke(application, "DkT", new Class<?>[]{String.class,
                    loader.loadClass("com.bitwig.flt.document.core.master.YWa"), java.util.Set.class,
                    loader.loadClass("com.bitwig.base.async.yef")}, path.toString(), application, flags, null);
            } else {
                if ((Boolean) invoke(doc, "xxZ") || (Boolean) invoke(doc, "TdV")) {
                    throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                        "Bitwig is already saving or recording");
                }
                Class<?> folders = loader.loadClass("com.bitwig.flt.document.file.tgJ");
                if (folders.getMethod("pjD", java.io.File.class).invoke(null, path.getParent().toFile()) == null) {
                    String fileName = path.getFileName().toString();
                    String stem = fileName.substring(0, fileName.length() - ".bwproject".length());
                    String folder = (String) loader.loadClass("TtL").getMethod("bXk", String.class).invoke(null, stem);
                    expectedPath = path.resolveSibling(folder).resolve(fileName);
                }
                if (Files.exists(expectedPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The resulting save path already exists");
                }
                invoke(application, "DkT", new Class<?>[]{
                    loader.loadClass("com.bitwig.flt.document.core.master.DGJ"), String.class}, doc, path.toString());
            }
            return Map.of("previous_project_name", expected, "requested", true, "action", action,
                "path", expectedPath.toString());
        });
    }

    public double beatForBar(int bar) {
        return readProject("transport_control", (project, noteType, groupType) -> {
            Object transport = invoke(invoke(project, "getTransport"), "getTarget");
            Object meter = invoke(transport, "vTC");
            Class<?> sectionType = transport.getClass().getClassLoader().loadClass("eUq");
            Object measure = sectionType.getMethod("valueOf", String.class).invoke(null, "MEASURE");
            Method format = meter.getClass().getMethod("DkT", double.class, sectionType, int.class, boolean.class);
            int target = nativeBar(format, meter, measure, 0) + bar - 1;
            double low = 0;
            double high = 4;
            while (nativeBar(format, meter, measure, high) < target && high < 1e8) {
                high *= 2;
            }
            if (nativeBar(format, meter, measure, high) < target) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "transport_control", "Bar is outside the timeline");
            }
            for (int iteration = 0; iteration < 56; iteration++) {
                double middle = (low + high) / 2;
                if (nativeBar(format, meter, measure, middle) < target) {
                    low = middle;
                } else {
                    high = middle;
                }
            }
            return Math.rint(high * 960_000) / 960_000;
        });
    }

    private static int nativeBar(Method format, Object meter, Object measure, double beat)
            throws ReflectiveOperationException {
        String formatted = (String) format.invoke(meter, beat, measure, 0, false);
        String bar = formatted.split("\\.", 2)[0].strip();
        return Integer.parseInt(bar);
    }

    public Map<String, Object> editCueMarker(CueMarkerChange change) {
        return readProject(CueMarkerChange.OPERATION, (project, noteClass, groupClass) -> {
            Object timeline = invoke(project, "getCueMarkers");
            ClassLoader loader = project.getClass().getClassLoader();
            double start = markerBeat(loader, change.beat());
            Double end = change.newBeat() == null ? null : markerBeat(loader, change.newBeat());
            List<?> events = List.copyOf(asList(invoke(timeline, "getEvents")));
            Object marker = null;
            for (Object candidate : events) {
                if (start == doubleValue(invoke(candidate, "getTime"))
                        && change.name().equals(java.util.Objects.toString(invoke(candidate, "getTitle"), ""))) {
                    if (marker != null || change.action().equals("add")) {
                        throw cueError("A cue marker with this name and beat already exists");
                    }
                    marker = candidate;
                }
            }
            if (marker == null && !change.action().equals("add")) {
                throw cueError("No marker matches the specified beat and name");
            }
            Object target = marker;
            if (end != null || change.newName() != null) {
                double destination = end == null ? start : end;
                String title = change.newName() == null ? change.name() : change.newName();
                for (Object candidate : events) {
                    if (candidate != target && destination == doubleValue(invoke(candidate, "getTime"))
                            && title.equals(java.util.Objects.toString(invoke(candidate, "getTitle"), ""))) {
                        throw cueError("An identical marker would already exist at the destination");
                    }
                }
            }
            modifyProject(project, () -> {
                switch (change.action()) {
                    case "add" -> {
                        Object added = invoke(invoke(project, "getFactory"), "createCueMarker",
                            new Class<?>[]{double.class}, start);
                        invoke(added, "setTitle", new Class<?>[]{String.class}, change.name());
                        invoke(timeline, "addEvent", new Class<?>[]{
                            loader.loadClass("com.bitwig.extension.api.project.timeline.Event")}, added);
                    }
                    case "delete" -> invoke(invoke(timeline, "getTarget"), "EsT",
                        new Class<?>[]{loader.loadClass("yse")}, invoke(target, "getTarget"));
                    case "update" -> {
                        if (end != null) {
                            invoke(target, "setTime", new Class<?>[]{double.class}, end);
                        }
                        if (change.newName() != null) {
                            invoke(target, "setTitle", new Class<?>[]{String.class}, change.newName());
                        }
                    }
                    default -> throw cueError("Unknown cue marker action");
                }
                return null;
            });
            return readCueMarkers(timeline);
        });
    }

    private static double markerBeat(ClassLoader loader, double beat) throws ReflectiveOperationException {
        return doubleValue(loader.loadClass("YO").getMethod("DkT", double.class).invoke(null, beat));
    }

    private static BitwigApiException cueError(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, CueMarkerChange.OPERATION, message);
    }

    public Map<String, Object> editAudioMaterial(ArrangementAudioMaterial request) {
        return BitwigArrangementAudio.material(this, request);
    }

    public Map<String, Object> editArrangerAudio(ArrangementAudioEdit request) {
        return BitwigArrangementAudio.edit(this, request);
    }

    <T> T readProject(String operation, ProjectMapper<T> mapper) {
        Object document = captureCurrentDocument(operation);
        ClassLoader bitwigClassLoader = host.getClass().getClassLoader();

        try {
            Class<?> apiProjectClass = Class.forName(API_PROJECT_CLASS, true, bitwigClassLoader);
            Class<?> noteClipClass = Class.forName(NOTE_CLIP_CLASS, true, bitwigClassLoader);
            Class<?> trackGroupClass = Class.forName(TRACK_GROUP_CLASS, true, bitwigClassLoader);

            AtomicReference<T> result = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Runnable documentRead = () -> readOnDocumentThread(
                document,
                apiProjectClass,
                noteClipClass,
                trackGroupClass,
                mapper,
                result,
                failure
            );

            dispatchDocumentRead(document, documentRead);

            if (failure.get() != null) {
                Throwable cause = unwrap(failure.get());
                if (cause instanceof BitwigApiException bitwigApiException) {
                    throw bitwigApiException;
                }
                throw asBitwigException(operation, cause);
            }
            if (result.get() == null) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_API_ERROR,
                    operation,
                    "Bitwig's internal project API returned no result"
                );
            }
            return result.get();
        } catch (BitwigApiException e) {
            throw e;
        } catch (Throwable e) {
            throw asBitwigException(operation, e);
        }
    }

    private static void dispatchDocumentRead(Object document, Runnable documentRead)
            throws ReflectiveOperationException {
        Method dispatcherAccessor;
        String dispatchMethod;
        try {
            dispatcherAccessor = document.getClass().getMethod("mSv");
            dispatchMethod = "eOi";
        } catch (NoSuchMethodException legacyAccessorMissing) {
            // V_() returns the calling thread's dispatcher, which is absent on MCP workers.
            // Use the dispatcher associated with the project document.
            dispatcherAccessor = document.getClass().getMethod("nis");
            dispatchMethod = "EsT";
        }

        Object dispatcher = dispatcherAccessor.invoke(document);
        if (dispatcher == null) {
            throw new IllegalStateException("Bitwig project document has no event dispatcher");
        }
        Method dispatch = dispatcherAccessor.getReturnType().getMethod(dispatchMethod, Runnable.class);
        dispatch.invoke(dispatcher, documentRead);
    }

    private <T> void readOnDocumentThread(
            Object document,
            Class<?> apiProjectClass,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            ProjectMapper<T> mapper,
            AtomicReference<T> result,
            AtomicReference<Throwable> failure) {
        Object apiProject = null;
        try {
            apiProject = createApiProject(apiProjectClass, document);
            result.set(mapper.map(apiProject, noteClipClass, trackGroupClass));
        } catch (Throwable e) {
            failure.set(unwrap(e));
        } finally {
            if (apiProject != null) {
                try {
                    invoke(apiProject, "dispose");
                } catch (Throwable disposeFailure) {
                    Throwable unwrapped = unwrap(disposeFailure);
                    if (failure.get() == null) {
                        failure.set(unwrapped);
                    } else {
                        failure.get().addSuppressed(unwrapped);
                    }
                }
            }
        }
    }

    private Object captureCurrentDocument(String operation) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Object> document = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        host.scheduleTask(() -> {
            try {
                Field documentField = findField(host.getClass(), "mDocument");
                if (!documentField.trySetAccessible()) {
                    throw new IllegalAccessException("Cannot access BitwigStudioHost.mDocument");
                }
                document.set(documentField.get(host));
            } catch (Throwable e) {
                failure.set(e);
            } finally {
                latch.countDown();
            }
        }, 0);

        try {
            if (!latch.await(DOCUMENT_CAPTURE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out while obtaining Bitwig's current project document"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while obtaining Bitwig's current project document",
                e
            );
        }

        if (failure.get() != null) {
            throw new BitwigApiException(
                ErrorCode.RESOURCE_UNAVAILABLE,
                operation,
                "This Bitwig version does not expose the internal project document to Bitwig MCP",
                unwrap(failure.get())
            );
        }
        if (document.get() == null) {
            throw new BitwigApiException(
                ErrorCode.PROJECT_NOT_LOADED,
                operation,
                "No Bitwig project document is currently connected"
            );
        }
        return document.get();
    }

    static ArrangementSnapshot mapProject(
            Object apiProject,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            ArrangementNoteQuery query) throws ReflectiveOperationException {
        MappingState state = new MappingState(query.detail(), query.maxNotes());
        Object rootTrackGroup = invoke(apiProject, "getTrackGroup");
        mapTrackGroup(rootTrackGroup, noteClipClass, trackGroupClass, query, List.of(), state);

        if ((query.trackIndex() != null || query.trackName() != null) && !state.trackMatched) {
            throw new BitwigApiException(
                ErrorCode.TRACK_NOT_FOUND,
                OPERATION,
                query.trackIndex() != null
                    ? "No arranger track exists at index " + query.trackIndex()
                    : "No arranger track is named '" + query.trackName() + "'"
            );
        }
        if (query.clipIndex() != null && !state.clipMatched) {
            throw new BitwigApiException(
                ErrorCode.CLIP_NOT_FOUND,
                OPERATION,
                "Track " + query.trackIndex() + " has no MIDI clip at index " + query.clipIndex()
            );
        }

        return new ArrangementSnapshot(
            query.detail(),
            state.tracks,
            state.clipCount,
            state.contents.size(),
            state.returnedNoteCount,
            state.truncated
        );
    }

    private static void mapTrackGroup(
            Object trackGroup,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            ArrangementNoteQuery query,
            List<String> parentPath,
            MappingState state) throws ReflectiveOperationException {
        for (Object trackOrGroup : asList(invoke(trackGroup, "mainTracks"))) {
            int trackIndex = state.nextTrackIndex++;
            String name = stringValue(invoke(trackOrGroup, "getTitle"));
            List<String> path = new ArrayList<>(parentPath);
            path.add(name);
            boolean isGroup = trackGroupClass.isInstance(trackOrGroup);

            if (query.matchesTrack(trackIndex, name)) {
                state.trackMatched = true;
                Object track = invoke(trackOrGroup, "asTrack");
                ArrangementSnapshot.TrackInfo mappedTrack =
                    mapTrack(track, trackIndex, name, path, isGroup, noteClipClass, query, state);
                if (!mappedTrack.clips().isEmpty()) {
                    state.tracks.add(mappedTrack);
                }
            }

            if (isGroup) {
                mapTrackGroup(trackOrGroup, noteClipClass, trackGroupClass, query, path, state);
            }
        }
    }

    private static ArrangementSnapshot.TrackInfo mapTrack(
            Object track,
            int index,
            String name,
            List<String> path,
            boolean isGroup,
            Class<?> noteClipClass,
            ArrangementNoteQuery query,
            MappingState state) throws ReflectiveOperationException {
        List<ArrangementSnapshot.ClipInfo> clips = new ArrayList<>();
        Object clipTimeline = invoke(track, "clipTimeline");
        int clipIndex = 0;

        for (Object clip : asList(invoke(clipTimeline, "getEvents"))) {
            if (noteClipClass.isInstance(clip)) {
                int currentClipIndex = clipIndex++;
                if (query.clipIndex() == null || query.clipIndex() == currentClipIndex) {
                    if (query.clipIndex() != null) {
                        state.clipMatched = true;
                    }
                    clips.add(mapClip(clip, currentClipIndex, state));
                    state.clipCount++;
                }
            }
        }

        return new ArrangementSnapshot.TrackInfo(
            index,
            name,
            readColorRgb(track),
            path,
            booleanValue(invoke(track, "isActive")),
            isGroup,
            clips
        );
    }

    private static ArrangementSnapshot.ClipInfo mapClip(Object clip, int clipIndex, MappingState state)
            throws ReflectiveOperationException {
        Object content = invoke(clip, "getContent");
        ContentData contentData = state.contents.get(content);
        if (contentData == null) {
            contentData = mapContent(content, state);
            state.contents.put(content, contentData);
        }

        return new ArrangementSnapshot.ClipInfo(
            clipIndex,
            stringValue(invoke(clip, "getTitle")),
            readColorRgb(clip),
            doubleValue(invoke(clip, "getTime")),
            doubleValue(invoke(clip, "getDuration")),
            doubleValue(invoke(clip, "getPlayStartOffset")),
            booleanValue(invoke(clip, "isLoopEnabled")),
            doubleValue(invoke(clip, "getLoopStart")),
            doubleValue(invoke(clip, "getLoopDuration")),
            booleanValue(invoke(clip, "isMuted")),
            contentData.ref(),
            contentData.noteCount(),
            contentData.lowestMidiNote(),
            contentData.highestMidiNote(),
            contentData.notes()
        );
    }

    private static ContentData mapContent(Object content, MappingState state)
            throws ReflectiveOperationException {
        Object noteTimeline = invoke(content, "getEventTimeline");
        List<?> events = asList(invoke(noteTimeline, "getEvents"));
        List<ArrangementSnapshot.NoteInfo> notes = new ArrayList<>();
        Integer lowestMidiNote = null;
        Integer highestMidiNote = null;

        for (int noteIndex = 0; noteIndex < events.size(); noteIndex++) {
            Object note = events.get(noteIndex);
            int midiNote = intValue(invoke(note, "getKey"));
            lowestMidiNote = lowestMidiNote == null ? midiNote : Math.min(lowestMidiNote, midiNote);
            highestMidiNote = highestMidiNote == null ? midiNote : Math.max(highestMidiNote, midiNote);

            if (state.detail == ArrangementNoteQuery.Detail.NOTES
                    && notes.size() < state.maxNotes) {
                notes.add(new ArrangementSnapshot.NoteInfo(
                    doubleValue(invoke(note, "getTime")),
                    doubleValue(invoke(note, "getDuration")),
                    midiNote,
                    booleanValue(invoke(note, "isMuted")),
                    noteIndex,
                    intValue(invoke(note, "getChannel")),
                    doubleValue(invoke(note, "getOnVelocity")),
                    doubleValue(invoke(note, "getOffVelocity"))
                ));
            }
        }

        notes.sort((left, right) -> {
            int timeOrder = Double.compare(left.contentTimeBeats(), right.contentTimeBeats());
            return timeOrder != 0 ? timeOrder : Integer.compare(left.midiNote(), right.midiNote());
        });
        state.returnedNoteCount += notes.size();
        state.truncated |= notes.size() < events.size();

        return new ContentData(
            "content-" + Integer.toHexString(content.hashCode()),
            events.size(),
            lowestMidiNote,
            highestMidiNote,
            notes
        );
    }

    private static ArrangementPianoRollSnapshot mapPianoRollProject(
            Object apiProject,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            ArrangementPianoRollQuery query) throws ReflectiveOperationException {
        TimeSignatureInfo timeSignature = readTimeSignature(apiProject);
        double beatsPerBar = timeSignature.numerator() * 4.0d / timeSignature.denominator();
        double startBeat = (query.startBar() - 1) * beatsPerBar;
        double endBeat = query.endBar() * beatsPerBar;
        PianoRollMappingState state = new PianoRollMappingState(query, startBeat, endBeat);

        Object rootTrackGroup = invoke(apiProject, "getTrackGroup");
        mapPianoRollTrackGroup(rootTrackGroup, noteClipClass, trackGroupClass, state);

        Set<Integer> missingTracks = new HashSet<>(query.trackIndices());
        missingTracks.removeAll(state.foundTrackIndices);
        if (!missingTracks.isEmpty()) {
            List<Integer> sortedMissingTracks = new ArrayList<>(missingTracks);
            sortedMissingTracks.sort(Integer::compareTo);
            throw new BitwigApiException(
                ErrorCode.TRACK_NOT_FOUND,
                NOTE_RANGE_OPERATION,
                "No arranger tracks exist at indices " + sortedMissingTracks
            );
        }

        int lowestMidiNote = state.noteOccurrenceCount == 0 ? 60 : state.lowestMidiNote;
        int highestMidiNote = state.noteOccurrenceCount == 0 ? 60 : state.highestMidiNote;
        return new ArrangementPianoRollSnapshot(
            query.startBar(),
            query.endBar(),
            timeSignature.numerator(),
            timeSignature.denominator(),
            startBeat,
            endBeat,
            new ArrayList<>(state.tracks.values()),
            state.noteOccurrenceCount,
            lowestMidiNote,
            highestMidiNote
        );
    }

    static TimeSignatureInfo readTimeSignature(Object apiProject)
            throws ReflectiveOperationException {
        Object transport = invoke(apiProject, "getTransport");
        Object timeSignature = invoke(transport, "getTimeSignature");
        int numerator = intValue(invoke(timeSignature, "getNumerator"));
        int denominator = intValue(invoke(timeSignature, "getDenominator"));
        if (numerator <= 0 || denominator <= 0) {
            throw new IllegalStateException("Bitwig returned an invalid time signature");
        }
        return new TimeSignatureInfo(numerator, denominator);
    }

    static LauncherScenePianoRollSnapshot mapLauncherSceneProject(
            Object apiProject,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            LauncherScenePianoRollQuery query) throws ReflectiveOperationException {
        Object scene = invoke(
            apiProject,
            "getScene",
            new Class<?>[]{int.class},
            query.sceneIndex()
        );
        if (scene == null) {
            throw new BitwigApiException(
                ErrorCode.SCENE_NOT_FOUND,
                SCENE_HARMONY_OPERATION,
                "No launcher scene exists at index " + query.sceneIndex()
            );
        }

        String sceneName = stringValue(invoke(scene, "getTitle"));
        LauncherSceneMappingState launcherState = new LauncherSceneMappingState(query);
        Object rootTrackGroup = invoke(apiProject, "getTrackGroup");
        mapLauncherSceneTrackGroup(
            rootTrackGroup,
            noteClipClass,
            trackGroupClass,
            launcherState
        );

        Set<Integer> missingTracks = new HashSet<>(query.trackIndices());
        missingTracks.removeAll(launcherState.foundTrackIndices);
        if (!missingTracks.isEmpty()) {
            List<Integer> sortedMissingTracks = new ArrayList<>(missingTracks);
            sortedMissingTracks.sort(Integer::compareTo);
            throw new BitwigApiException(
                ErrorCode.TRACK_NOT_FOUND,
                SCENE_HARMONY_OPERATION,
                "No launcher tracks exist at indices " + sortedMissingTracks
            );
        }

        TimeSignatureInfo timeSignature = readTimeSignature(apiProject);
        double beatsPerBar = timeSignature.numerator() * 4.0d / timeSignature.denominator();
        double longestCycle = launcherState.tracks.stream()
            .mapToDouble(LauncherTrackSource::cycleLengthBeats)
            .max()
            .orElse(0.0d);
        int barCount = Math.max(1, (int) Math.ceil((longestCycle / beatsPerBar) - 1.0e-9d));
        if (barCount > MAX_SCENE_ANALYSIS_BARS) {
            throw new BitwigApiException(
                ErrorCode.RESOURCE_UNAVAILABLE,
                SCENE_HARMONY_OPERATION,
                "The longest selected launcher clip spans " + barCount
                    + " bars; scene harmony analysis supports at most "
                    + MAX_SCENE_ANALYSIS_BARS + " bars"
            );
        }

        double endBeat = barCount * beatsPerBar;
        ArrangementPianoRollQuery renderQuery = new ArrangementPianoRollQuery(
            query.trackIndices(),
            query.primaryTrackIndex(),
            1,
            barCount
        );
        PianoRollMappingState pianoState = new PianoRollMappingState(renderQuery, 0.0d, endBeat);
        List<LauncherScenePianoRollSnapshot.LauncherClipInfo> clipInfo = new ArrayList<>();

        for (LauncherTrackSource source : launcherState.tracks) {
            List<ArrangementPianoRollSnapshot.ClipLane> clips = new ArrayList<>();
            List<ArrangementPianoRollSnapshot.NoteOccurrence> notes = new ArrayList<>();
            if (source.clip() != null) {
                String label = source.clipName().isBlank() ? source.trackName() : source.clipName();
                clips.add(new ArrangementPianoRollSnapshot.ClipLane(
                    query.sceneIndex(),
                    label,
                    0.0d,
                    endBeat,
                    source.muted()
                ));
                if (source.noteClip() && !source.muted()) {
                    projectClipNotes(
                        source.clip(),
                        0.0d,
                        endBeat,
                        source.contentNotes(),
                        notes,
                        pianoState
                    );
                }
            }
            notes.sort((left, right) -> {
                int timeOrder = Double.compare(left.startBeat(), right.startBeat());
                return timeOrder != 0 ? timeOrder : Integer.compare(left.midiNote(), right.midiNote());
            });
            pianoState.tracks.put(source.trackIndex(), new ArrangementPianoRollSnapshot.TrackLane(
                source.trackIndex(),
                source.trackName(),
                source.colorRgb(),
                source.trackIndex() == query.primaryTrackIndex(),
                clips,
                notes
            ));
            clipInfo.add(source.toClipInfo());
        }

        int lowestMidiNote = pianoState.noteOccurrenceCount == 0 ? 60 : pianoState.lowestMidiNote;
        int highestMidiNote = pianoState.noteOccurrenceCount == 0 ? 60 : pianoState.highestMidiNote;
        ArrangementPianoRollSnapshot pianoRoll = new ArrangementPianoRollSnapshot(
            1,
            barCount,
            timeSignature.numerator(),
            timeSignature.denominator(),
            0.0d,
            endBeat,
            new ArrayList<>(pianoState.tracks.values()),
            pianoState.noteOccurrenceCount,
            lowestMidiNote,
            highestMidiNote
        );
        return new LauncherScenePianoRollSnapshot(
            query.sceneIndex(),
            sceneName,
            longestCycle,
            pianoRoll,
            clipInfo
        );
    }

    private static void mapLauncherSceneTrackGroup(
            Object trackGroup,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            LauncherSceneMappingState state) throws ReflectiveOperationException {
        for (Object trackOrGroup : asList(invoke(trackGroup, "mainTracks"))) {
            int trackIndex = state.nextTrackIndex++;
            boolean isGroup = trackGroupClass.isInstance(trackOrGroup);
            if (state.selectedTrackIndices.contains(trackIndex)) {
                state.foundTrackIndices.add(trackIndex);
                Object track = invoke(trackOrGroup, "asTrack");
                Object slot = invoke(
                    track,
                    "clipSlot",
                    new Class<?>[]{int.class},
                    state.query.sceneIndex()
                );
                Object clip = slot == null ? null : invoke(slot, "getClip");
                state.tracks.add(readLauncherTrackSource(
                    trackOrGroup,
                    trackIndex,
                    clip,
                    noteClipClass
                ));
            }
            if (isGroup) {
                mapLauncherSceneTrackGroup(trackOrGroup, noteClipClass, trackGroupClass, state);
            }
        }
    }

    private static LauncherTrackSource readLauncherTrackSource(
            Object trackOrGroup,
            int trackIndex,
            Object clip,
            Class<?> noteClipClass) throws ReflectiveOperationException {
        String trackName = stringValue(invoke(trackOrGroup, "getTitle"));
        int colorRgb = readTrackColor(trackOrGroup, trackIndex);
        if (clip == null) {
            return LauncherTrackSource.empty(trackIndex, trackName, colorRgb);
        }

        boolean isNoteClip = noteClipClass.isInstance(clip);
        String clipName = stringValue(invoke(clip, "getTitle"));
        boolean muted = booleanValue(invoke(clip, "isMuted"));
        boolean loopEnabled = booleanValue(invoke(clip, "isLoopEnabled"));
        double playStart = doubleValue(invoke(clip, "getPlayStartOffset"));
        double loopStart = doubleValue(invoke(clip, "getLoopStart"));
        double loopLength = Math.max(0.0d, doubleValue(invoke(clip, "getLoopDuration")));
        List<ContentNote> notes = isNoteClip
            ? readContentNotes(invoke(clip, "getContent"))
            : List.of();
        double contentEnd = notes.stream()
            .mapToDouble(note -> note.contentTimeBeats() + note.durationBeats())
            .max()
            .orElse(0.0d);
        double initialLoopSpan = Math.max(0.0d, loopStart + loopLength - playStart);
        double cycleLength = Math.max(loopLength, initialLoopSpan);
        if (cycleLength <= 0.0d) {
            cycleLength = Math.max(0.0d, contentEnd - playStart);
        }

        return new LauncherTrackSource(
            trackIndex,
            trackName,
            colorRgb,
            clip,
            isNoteClip,
            clipName,
            muted,
            loopEnabled,
            playStart,
            loopStart,
            loopLength,
            cycleLength,
            notes
        );
    }

    private static void mapPianoRollTrackGroup(
            Object trackGroup,
            Class<?> noteClipClass,
            Class<?> trackGroupClass,
            PianoRollMappingState state) throws ReflectiveOperationException {
        for (Object trackOrGroup : asList(invoke(trackGroup, "mainTracks"))) {
            int trackIndex = state.nextTrackIndex++;
            boolean isGroup = trackGroupClass.isInstance(trackOrGroup);
            if (state.selectedTrackIndices.contains(trackIndex)) {
                state.foundTrackIndices.add(trackIndex);
                Object track = invoke(trackOrGroup, "asTrack");
                ArrangementPianoRollSnapshot.TrackLane lane = mapPianoRollTrack(
                    trackOrGroup,
                    track,
                    trackIndex,
                    noteClipClass,
                    state
                );
                state.tracks.put(trackIndex, lane);
            }
            if (isGroup) {
                mapPianoRollTrackGroup(trackOrGroup, noteClipClass, trackGroupClass, state);
            }
        }
    }

    private static ArrangementPianoRollSnapshot.TrackLane mapPianoRollTrack(
            Object trackOrGroup,
            Object track,
            int trackIndex,
            Class<?> noteClipClass,
            PianoRollMappingState state) throws ReflectiveOperationException {
        String trackName = stringValue(invoke(trackOrGroup, "getTitle"));
        int colorRgb = readTrackColor(trackOrGroup, trackIndex);
        List<ArrangementPianoRollSnapshot.ClipLane> clips = new ArrayList<>();
        List<ArrangementPianoRollSnapshot.NoteOccurrence> notes = new ArrayList<>();
        int clipIndex = 0;

        Object clipTimeline = invoke(track, "clipTimeline");
        for (Object clip : asList(invoke(clipTimeline, "getEvents"))) {
            if (!noteClipClass.isInstance(clip)) {
                continue;
            }
            int currentClipIndex = clipIndex++;
            double clipStart = doubleValue(invoke(clip, "getTime"));
            double clipDuration = doubleValue(invoke(clip, "getDuration"));
            double clipEnd = clipStart + clipDuration;
            if (clipStart >= state.endBeat || clipEnd <= state.startBeat) {
                continue;
            }

            boolean clipMuted = booleanValue(invoke(clip, "isMuted"));
            clips.add(new ArrangementPianoRollSnapshot.ClipLane(
                currentClipIndex,
                stringValue(invoke(clip, "getTitle")),
                clipStart,
                clipEnd,
                clipMuted
            ));
            if (clipMuted) {
                continue;
            }

            Object content = invoke(clip, "getContent");
            List<ContentNote> contentNotes = state.contentNotes.get(content);
            if (contentNotes == null) {
                contentNotes = readContentNotes(content);
                state.contentNotes.put(content, contentNotes);
            }
            projectClipNotes(clip, clipStart, clipEnd, contentNotes, notes, state);
        }

        notes.sort((left, right) -> {
            int timeOrder = Double.compare(left.startBeat(), right.startBeat());
            return timeOrder != 0 ? timeOrder : Integer.compare(left.midiNote(), right.midiNote());
        });
        return new ArrangementPianoRollSnapshot.TrackLane(
            trackIndex,
            trackName,
            colorRgb,
            trackIndex == state.query.primaryTrackIndex(),
            clips,
            notes
        );
    }

    private static List<ContentNote> readContentNotes(Object content)
            throws ReflectiveOperationException {
        Object noteTimeline = invoke(content, "getEventTimeline");
        List<ContentNote> notes = new ArrayList<>();
        for (Object note : asList(invoke(noteTimeline, "getEvents"))) {
            notes.add(new ContentNote(
                doubleValue(invoke(note, "getTime")),
                doubleValue(invoke(note, "getDuration")),
                intValue(invoke(note, "getKey")),
                booleanValue(invoke(note, "isMuted"))
            ));
        }
        return List.copyOf(notes);
    }

    private static void projectClipNotes(
            Object clip,
            double clipStart,
            double clipEnd,
            List<ContentNote> contentNotes,
            List<ArrangementPianoRollSnapshot.NoteOccurrence> output,
            PianoRollMappingState state) throws ReflectiveOperationException {
        double playStart = doubleValue(invoke(clip, "getPlayStartOffset"));
        boolean loopEnabled = booleanValue(invoke(clip, "isLoopEnabled"));
        double loopStart = doubleValue(invoke(clip, "getLoopStart"));
        double loopDuration = doubleValue(invoke(clip, "getLoopDuration"));
        double visibleStart = Math.max(clipStart, state.startBeat);
        double visibleEnd = Math.min(clipEnd, state.endBeat);

        for (ContentNote note : contentNotes) {
            if (note.muted() || note.durationBeats() <= 0.0d) {
                continue;
            }

            double baseStart = clipStart + note.contentTimeBeats() - playStart;
            if (!loopEnabled || loopDuration <= 0.0d) {
                addNoteOccurrence(baseStart, note, clipStart, clipEnd, state, output);
                continue;
            }

            double loopEnd = loopStart + loopDuration;
            double audibleContentStart = Math.min(loopStart, playStart);
            if (note.contentTimeBeats() < audibleContentStart || note.contentTimeBeats() >= loopEnd) {
                continue;
            }
            if (note.contentTimeBeats() < loopStart) {
                addNoteOccurrence(baseStart, note, clipStart, clipEnd, state, output);
                continue;
            }

            int firstIteration = Math.max(
                0,
                (int) Math.floor((visibleStart - baseStart - note.durationBeats()) / loopDuration) + 1
            );
            for (int iteration = firstIteration; ; iteration++) {
                double occurrenceStart = baseStart + (iteration * loopDuration);
                if (occurrenceStart >= visibleEnd) {
                    break;
                }
                addNoteOccurrence(occurrenceStart, note, clipStart, clipEnd, state, output);
            }
        }
    }

    private static void addNoteOccurrence(
            double occurrenceStart,
            ContentNote note,
            double clipStart,
            double clipEnd,
            PianoRollMappingState state,
            List<ArrangementPianoRollSnapshot.NoteOccurrence> output) {
        double occurrenceEnd = occurrenceStart + note.durationBeats();
        double visibleStart = Math.max(Math.max(occurrenceStart, clipStart), state.startBeat);
        double visibleEnd = Math.min(Math.min(occurrenceEnd, clipEnd), state.endBeat);
        if (visibleEnd <= visibleStart) {
            return;
        }
        if (state.noteOccurrenceCount >= MAX_RENDERED_NOTE_OCCURRENCES) {
            throw new BitwigApiException(
                ErrorCode.RESOURCE_UNAVAILABLE,
                NOTE_RANGE_OPERATION,
                "The selected range contains more than " + MAX_RENDERED_NOTE_OCCURRENCES
                    + " note occurrences; select fewer tracks or bars"
            );
        }

        output.add(new ArrangementPianoRollSnapshot.NoteOccurrence(
            visibleStart,
            visibleEnd,
            note.midiNote()
        ));
        state.noteOccurrenceCount++;
        state.lowestMidiNote = Math.min(state.lowestMidiNote, note.midiNote());
        state.highestMidiNote = Math.max(state.highestMidiNote, note.midiNote());
    }

    private static int readTrackColor(Object trackOrGroup, int trackIndex) {
        Integer rgb = readColorRgb(trackOrGroup);
        return rgb != null ? rgb : FALLBACK_TRACK_COLORS[Math.floorMod(trackIndex, FALLBACK_TRACK_COLORS.length)];
    }

    private static Integer readColorRgb(Object item) {
        try {
            Object color = invoke(item, "getColor");
            if (intValue(invoke(color, "getAlpha255")) == 0) return null;
            int red = intValue(invoke(color, "getRed255"));
            int green = intValue(invoke(color, "getGreen255"));
            int blue = intValue(invoke(color, "getBlue255"));
            return (red << 16) | (green << 8) | blue;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Object createApiProject(Class<?> apiProjectClass, Object document)
            throws ReflectiveOperationException {
        for (Constructor<?> constructor : apiProjectClass.getConstructors()) {
            Class<?>[] parameterTypes = constructor.getParameterTypes();
            if (parameterTypes.length == 1 && parameterTypes[0].isAssignableFrom(document.getClass())) {
                return constructor.newInstance(document);
            }
        }
        throw new NoSuchMethodException("No ApiProject constructor accepts " + document.getClass().getName());
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    static Object invoke(Object target, String methodName) throws ReflectiveOperationException {
        return invoke(target, methodName, new Class<?>[0]);
    }

    static Object invoke(Object target, String methodName, Class<?>[] parameterTypes, Object... arguments)
            throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(methodName, parameterTypes);
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException e) {
            Throwable cause = unwrap(e);
            if (cause instanceof ReflectiveOperationException reflectiveOperationException) {
                throw reflectiveOperationException;
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new ReflectiveOperationException(cause);
        }
    }

    static List<?> asList(Object value) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw new IllegalStateException("Expected a List from Bitwig's project API");
    }

    private static String stringValue(Object value) {
        return value == null ? "" : value.toString();
    }

    private static int intValue(Object value) {
        return ((Number) value).intValue();
    }

    static double doubleValue(Object value) {
        return ((Number) value).doubleValue();
    }

    private static boolean booleanValue(Object value) {
        return (Boolean) value;
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof InvocationTargetException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private BitwigApiException asBitwigException(String operation, Throwable throwable) {
        Throwable cause = unwrap(throwable);
        logger.error("BitwigArrangementReader: " + operation + " failed", cause);
        return new BitwigApiException(
            ErrorCode.BITWIG_API_ERROR,
            operation,
            "Failed through Bitwig's internal project API: " + cause.getMessage()
                + ((MIDI_IMPORT_OPERATION.equals(operation) || operation.equals("arrangement_split_audio_clip")
                    || operation.equals("arrangement_bounce_audio_in_place")) && cause.getStackTrace().length > 0
                    ? " (" + cause.getStackTrace()[0] + ")" : ""),
            cause
        );
    }

    @FunctionalInterface
    interface ProjectMapper<T> {
        T map(Object apiProject, Class<?> noteClipClass, Class<?> trackGroupClass)
            throws ReflectiveOperationException;
    }

    private static final class MappingState {
        private final ArrangementNoteQuery.Detail detail;
        private final int maxNotes;
        private int selectedNotes;
        private final Map<Object, ContentData> contents = new HashMap<>();
        private final List<ArrangementSnapshot.TrackInfo> tracks = new ArrayList<>();
        private int nextTrackIndex;
        private int clipCount;
        private int returnedNoteCount;
        private boolean trackMatched;
        private boolean clipMatched;
        private boolean truncated;

        private MappingState(ArrangementNoteQuery.Detail detail, int maxNotes) {
            this.detail = detail;
            this.maxNotes = maxNotes;
        }
    }

    private static final class PianoRollMappingState {
        private final ArrangementPianoRollQuery query;
        private final Set<Integer> selectedTrackIndices;
        private final Set<Integer> foundTrackIndices = new HashSet<>();
        private final Map<Integer, ArrangementPianoRollSnapshot.TrackLane> tracks = new LinkedHashMap<>();
        private final Map<Object, List<ContentNote>> contentNotes = new HashMap<>();
        private final double startBeat;
        private final double endBeat;
        private int nextTrackIndex;
        private int noteOccurrenceCount;
        private int lowestMidiNote = Integer.MAX_VALUE;
        private int highestMidiNote = Integer.MIN_VALUE;

        private PianoRollMappingState(
                ArrangementPianoRollQuery query,
                double startBeat,
                double endBeat) {
            this.query = query;
            this.selectedTrackIndices = Set.copyOf(query.trackIndices());
            this.startBeat = startBeat;
            this.endBeat = endBeat;
        }
    }

    private static final class LauncherSceneMappingState {
        private final LauncherScenePianoRollQuery query;
        private final Set<Integer> selectedTrackIndices;
        private final Set<Integer> foundTrackIndices = new HashSet<>();
        private final List<LauncherTrackSource> tracks = new ArrayList<>();
        private int nextTrackIndex;

        private LauncherSceneMappingState(LauncherScenePianoRollQuery query) {
            this.query = query;
            this.selectedTrackIndices = Set.copyOf(query.trackIndices());
        }
    }

    private record LauncherTrackSource(
        int trackIndex,
        String trackName,
        int colorRgb,
        Object clip,
        boolean noteClip,
        String clipName,
        boolean muted,
        boolean loopEnabled,
        double playStartOffsetBeats,
        double loopStartBeats,
        double loopLengthBeats,
        double cycleLengthBeats,
        List<ContentNote> contentNotes
    ) {
        private static LauncherTrackSource empty(int trackIndex, String trackName, int colorRgb) {
            return new LauncherTrackSource(
                trackIndex, trackName, colorRgb, null, false, "", false, false,
                0.0d, 0.0d, 0.0d, 0.0d, List.of()
            );
        }

        private LauncherScenePianoRollSnapshot.LauncherClipInfo toClipInfo() {
            return new LauncherScenePianoRollSnapshot.LauncherClipInfo(
                trackIndex,
                trackName,
                clip != null,
                noteClip,
                clipName,
                muted,
                loopEnabled,
                playStartOffsetBeats,
                loopStartBeats,
                loopLengthBeats,
                cycleLengthBeats
            );
        }
    }

    record TimeSignatureInfo(int numerator, int denominator) {}

    private record ContentNote(
        double contentTimeBeats,
        double durationBeats,
        int midiNote,
        boolean muted
    ) {}

    private record ContentData(
        String ref,
        int noteCount,
        Integer lowestMidiNote,
        Integer highestMidiNote,
        List<ArrangementSnapshot.NoteInfo> notes
    ) {}
}
