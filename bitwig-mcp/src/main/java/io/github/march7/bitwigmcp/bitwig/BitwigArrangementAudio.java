package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioMaterial;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;

/** Bridges Bitwig 6.2 Beta 3's native clip editing and rendering commands. */
final class BitwigArrangementAudio {
    private static final double BEAT_EPSILON = 1.0e-6;
    private static final String PROJECT_API = "com.bitwig.extension.api.project.";
    private static final String AUDIO_CLIP = "com.bitwig.extension.api.project.timeline.AudioClip";

    private record Clip(Object api, double start, double end) {}
    private record Track(String name, Object api, Object timeline, Class<?> audioClipType) {}
    private record Command(Object provider, Object context, Class<?> contextType, List<?> clips, ClassLoader loader) {}
    private record Bounce(Object documentIdentity, Set<Path> originals, CountDownLatch rendering) {}

    static Map<String, Object> list(BitwigArrangementReader reader, Integer trackIndex) {
        String operation = "arrangement_get_audio_clips";
        return reader.readProject(operation, (project, noteClass, groupClass) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
            if (trackIndex != null && trackIndex >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No arranger track at that index");
            }
            Class<?> audioType = project.getClass().getClassLoader().loadClass(AUDIO_CLIP);
            List<Map<String, Object>> result = new ArrayList<>();
            for (int i = 0; i < tracks.size(); i++) {
                Object target = tracks.get(i);
                if (groupClass.isInstance(target) || (trackIndex != null && trackIndex != i)) {
                    continue;
                }
                Track track = new Track((String) invoke(target, "getTitle"), target,
                    invoke(invoke(target, "asTrack"), "clipTimeline"), audioType);
                List<Map<String, Object>> clips = new ArrayList<>();
                for (Clip clip : audioClips(track)) {
                    List<Map<String, Object>> events = new ArrayList<>();
                    for (Object event : audioEvents(clip.api())) {
                        Map<String, Object> info = new LinkedHashMap<>();
                        info.put("event_index", events.size());
                        info.put("start_beat_in_clip", invoke(event, "getTime"));
                        info.put("duration_beats", invoke(event, "getDuration"));
                        info.put("warp_mode", ((Enum<?>) invoke(event, "getWarpMode")).name());
                        info.put("warp_markers", warpPoints(event));
                        if (invoke(event, "getAudioFile") instanceof File file) {
                            info.put("source_path", file.toPath().toAbsolutePath().normalize().toString());
                        }
                        events.add(info);
                    }
                    clips.add(Map.of("name", java.util.Objects.toString(invoke(clip.api(), "getTitle"), ""),
                        "start_beat", clip.start(), "end_beat", clip.end(),
                        "fade_in_beats", invoke(clip.api(), "getFadeInTime"),
                        "fade_out_beats", invoke(clip.api(), "getFadeOutTime"),
                        "events", events,
                        "source_paths", audioFiles(clip).stream().map(Path::toString).sorted().toList()));
                }
                if (!clips.isEmpty() || trackIndex != null) {
                    result.add(Map.of("track_index", i, "track_name", track.name(), "clips", clips));
                }
            }
            return Map.of("tracks", result);
        });
    }

    static Map<String, Object> material(BitwigArrangementReader reader, ArrangementAudioMaterial request) {
        return reader.readProject(request.operation(), (project, noteClass, groupClass) -> {
            Track track = track(project, groupClass, request.trackIndex(), request.operation());
            if (request instanceof ArrangementAudioMaterial.Insert insert) {
                return BitwigArrangementReader.modifyProject(project, () -> insert(project, track, insert));
            }
            List<Clip> clips = audioClips(track);
            List<Clip> matches = clips.stream().filter(clip -> same(clip.start(), request.startBeat())).toList();
            if (matches.size() != 1) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, request.operation(),
                    "start_beat must match exactly one audio clip on the target track");
            }
            Clip clip = matches.getFirst();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("track_index", request.trackIndex());
            result.put("track_name", track.name());
            result.put("start_beat", clip.start());
            switch (request) {
                case ArrangementAudioMaterial.Fades fades ->
                    result.putAll(BitwigArrangementReader.modifyProject(project, () -> setFades(clip, clips, fades)));
                case ArrangementAudioMaterial.Event event ->
                    result.putAll(BitwigArrangementReader.modifyProject(project, () -> setEvent(project, clip, event)));
                case ArrangementAudioMaterial.Crossfade crossfade ->
                    result.putAll(crossfade(project, track, clip, clips, crossfade));
                default -> throw new IllegalStateException("Unhandled audio edit");
            }
            return result;
        });
    }

    private static Map<String, Object> insert(
            Object project, Track track, ArrangementAudioMaterial.Insert request) throws ReflectiveOperationException {
        String type = ((Enum<?>) invoke(track.api(), "getTrackType")).name();
        if (!type.equals("AUDIO") && !type.equals("HYBRID")) {
            throw invalid(request.operation(), "Destination must be an audio or hybrid track");
        }
        ClassLoader loader = project.getClass().getClassLoader();
        double bpm = tempoBpm(project);
        Object factory = invoke(project, "getFactory");
        Object sample = invoke(factory, "createSampleReferenceForLocalFile", new Class<?>[]{File.class},
            request.audioPath().toFile());
        double seconds = doubleValue(invoke(sample, "getDurationInSeconds"));
        double duration = seconds * bpm / 60;
        if (!Double.isFinite(duration) || duration <= 0) {
            throw invalid(request.operation(), "The source file must have a positive duration and the project a valid tempo");
        }

        Object clip = invoke(factory, "createAudioClip", new Class<?>[]{boolean.class}, false);
        String filename = request.audioPath().getFileName().toString();
        int extension = filename.lastIndexOf('.');
        String name = extension > 0 ? filename.substring(0, extension) : filename;
        invoke(clip, "setTitle", new Class<?>[]{String.class}, name);
        setDouble(clip, "setTime", request.startBeat());
        setDouble(clip, "setDuration", duration);
        invoke(clip, "setIsLoopEnabled", new Class<?>[]{boolean.class}, false);
        double start = doubleValue(invoke(clip, "getTime"));
        double end = start + doubleValue(invoke(clip, "getDuration"));
        if (!Double.isFinite(end) || start < 0 || end <= start) {
            throw invalid(request.operation(), "The audio clip falls outside Bitwig's supported time range");
        }
        for (Object existing : asList(invoke(track.timeline(), "getEvents"))) {
            double existingStart = doubleValue(invoke(existing, "getTime"));
            double existingEnd = existingStart + doubleValue(invoke(existing, "getDuration"));
            if (start < existingEnd && existingStart < end) {
                throw invalid(request.operation(), "Destination overlaps an existing arranger clip");
            }
        }

        Class<?> sampleType = loader.loadClass(PROJECT_API + "file.SampleReference");
        Class<?> warpType = loader.loadClass(PROJECT_API + "timeline.WarpMode");
        Class<?>[] eventType = {loader.loadClass(PROJECT_API + "timeline.Event")};
        Object event = invoke(factory, "createAudioNote",
            new Class<?>[]{double.class, double.class, sampleType}, 0.0, end - start, sample);
        invoke(event, "setWarpMode", new Class<?>[]{warpType}, enumValue(warpType, "RAW"));
        Object content = invoke(clip, "getContent");
        invoke(invoke(content, "getEventTimeline"), "addEvent", eventType, event);
        if (audioEvents(clip).size() != 1) {
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, request.operation(),
                "Bitwig did not retain the audio event");
        }
        invoke(track.timeline(), "addEvent", eventType, clip);
        return Map.of("track_index", request.trackIndex(), "track_name", track.name(), "clip_name", name,
            "start_beat", start, "end_beat", end, "source_path", request.audioPath().toString(),
            "source_duration_seconds", seconds, "placement_bpm", bpm, "warp_mode", "RAW");
    }

    private static Map<String, Object> setFades(Clip clip, List<Clip> clips, ArrangementAudioMaterial.Fades request)
            throws ReflectiveOperationException {
        Object api = clip.api();
        double oldIn = doubleValue(invoke(api, "getFadeInTime"));
        double oldOut = doubleValue(invoke(api, "getFadeOutTime"));
        double fadeIn = request.fadeIn() == null ? oldIn : request.fadeIn();
        double fadeOut = request.fadeOut() == null ? oldOut : request.fadeOut();
        if (Math.max(0, fadeIn) + Math.max(0, fadeOut) > clip.end() - clip.start() + BEAT_EPSILON) {
            throw invalid(request.operation(), "Combined fade lengths exceed the clip duration");
        }
        if (request.fadeIn() != null && oldIn < 0 || request.fadeOut() != null && oldOut < 0) {
            throw invalid(request.operation(), "This edge is coupled to a crossfade");
        }
        for (Clip neighbor : clips) {
            if ((request.fadeOut() != null && same(neighbor.start(), clip.end())
                    && doubleValue(invoke(neighbor.api(), "getFadeInTime")) < 0)
                    || (request.fadeIn() != null && same(neighbor.end(), clip.start())
                    && doubleValue(invoke(neighbor.api(), "getFadeOutTime")) < 0)) {
                throw invalid(request.operation(), "This edge is coupled to a crossfade");
            }
        }
        if (request.fadeIn() != null) {
            setDouble(api, "setFadeInTime", fadeIn);
        }
        if (request.fadeOut() != null) {
            setDouble(api, "setFadeOutTime", fadeOut);
        }
        return Map.of("fade_in_beats", invoke(api, "getFadeInTime"),
            "fade_out_beats", invoke(api, "getFadeOutTime"));
    }

    private static Map<String, Object> setEvent(Object project, Clip clip, ArrangementAudioMaterial.Event request)
            throws ReflectiveOperationException {
        List<?> events = audioEvents(clip.api());
        if (request.eventIndex() >= events.size()) {
            throw invalid(request.operation(), "event_index is outside the clip's audio event list");
        }
        Object event = events.get(request.eventIndex());
        ClassLoader loader = event.getClass().getClassLoader();
        Class<?> warpType = loader.loadClass(PROJECT_API + "timeline.WarpMode");
        Class<?> unit = loader.loadClass(PROJECT_API + "parameter.Unit");
        Object mode = request.warpMode() == null ? null : enumValue(warpType, request.warpMode());
        Map<String, Object> result = new LinkedHashMap<>();
        if (request.splitBeat() != null) {
            return splitAudioEvent(project, clip, event, request);
        }
        if (request.eventStartBeat() != null || request.eventDuration() != null) {
            validateEventRange(clip, events, event, request);
        }
        if (request.warpMarkers() != null) {
            Object newMarkers = invoke(invoke(project, "getFactory"), "createWarpEvents");
            for (var marker : request.warpMarkers()) {
                if (marker.seconds() > doubleValue(invoke(event, "getAudioFileDurationInSeconds")) + 1e-6) {
                    throw invalid(request.operation(), "A warp marker exceeds the source duration");
                }
                invoke(newMarkers, "addWarpEvent", new Class<?>[]{double.class, double.class},
                    marker.beat(), marker.seconds());
            }
            if (!(Boolean) invoke(newMarkers, "areWarpMarkersValid")
                    || ((Number) invoke(newMarkers, "getWarpMarkerCount")).intValue() != request.warpMarkers().size()) {
                throw invalid(request.operation(), "Bitwig rejected the requested warp markers");
            }
            invoke(event, "setWarpEvents", new Class<?>[]{loader.loadClass(PROJECT_API + "timeline.WarpMarkers")},
                newMarkers);
            result.put("warp_markers", warpPoints(event));
        }
        if (request.gainDb() != null) {
            Object gain = invoke(event, "getGain");
            invoke(gain, "setValue", new Class<?>[]{double.class, unit}, request.gainDb(), enumValue(unit, "DECIBEL"));
            result.put("gain_db_requested", request.gainDb());
        }
        if (mode != null) {
            invoke(event, "setWarpMode", new Class<?>[]{warpType}, mode);
        }
        if (request.eventDuration() != null) {
            setDouble(event, "setDuration", request.eventDuration());
        }
        if (request.eventStartBeat() != null) {
            setDouble(event, "setTime", request.eventStartBeat());
        }
        result.put("event_start_beat", invoke(event, "getTime"));
        result.put("event_duration_beats", invoke(event, "getDuration"));
        result.put("warp_mode", ((Enum<?>) invoke(event, "getWarpMode")).name());
        result.put("event_index", request.eventIndex());
        return result;
    }

    private static Map<String, Object> splitAudioEvent(Object project, Clip clip, Object event,
                                                       ArrangementAudioMaterial.Event request)
            throws ReflectiveOperationException {
        double at = request.splitBeat();
        double start = doubleValue(invoke(event, "getTime"));
        double end = start + doubleValue(invoke(event, "getDuration"));
        if (at <= start + BEAT_EPSILON || at >= end - BEAT_EPSILON) {
            throw invalid(request.operation(), "The split or trim position must lie inside the event");
        }
        Object nativeClip = invoke(clip.api(), "getTarget");
        Object timeline = invoke(invoke(invoke(clip.api(), "getContent"), "getEventTimeline"), "getTarget");
        Object lane = invoke(timeline, "fab", new Class<?>[]{int.class, int.class, boolean.class}, 0, 0, false);
        Object nativeEvent = invoke(event, "getTarget");
        ClassLoader loader = nativeClip.getClass().getClassLoader();
        Class<?> contextType = loader.loadClass("AB1");
        Object document = invoke(project, "getTarget");
        Object context = contextType.getMethod("DkT", loader.loadClass("com.bitwig.flt.document.core.iface.WsE"))
            .invoke(null, document);
        context = invoke(context, "DkT", new Class<?>[]{loader.loadClass("yG2"), int.class}, nativeClip, 0);
        var split = loader.loadClass("com.bitwig.flt.document.core.master.oUY").getMethod("DkT",
            double.class, loader.loadClass("tFf"), loader.loadClass("otK"), List.class, contextType,
            java.util.function.Consumer.class);
        boolean changed = (Boolean) split.invoke(null, at, null, lane, List.of(nativeEvent), context, null);
        if (!changed) {
            throw invalid(request.operation(), "Bitwig could not split at this event position");
        }
        if (request.trimLeft()) {
            invoke(lane, "EsT", new Class<?>[]{loader.loadClass("yse")}, nativeEvent);
            return Map.of("event_index", request.eventIndex(), "event_trim_start_beat", at, "trimmed", true);
        }
        return Map.of("event_index", request.eventIndex(), "event_split_beat", at, "split", true);
    }

    private static void validateEventRange(Clip clip, List<?> events, Object event, ArrangementAudioMaterial.Event request)
            throws ReflectiveOperationException {
        double oldDuration = doubleValue(invoke(event, "getDuration"));
        double duration = request.eventDuration() == null ? oldDuration : request.eventDuration();
        double start = request.eventStartBeat() == null
            ? doubleValue(invoke(event, "getTime")) : request.eventStartBeat();
        if (duration > oldDuration + 1e-6) {
            throw invalid(request.operation(), "Audio event trim can only shorten its right edge");
        }
        if (start + duration > clip.end() - clip.start() + 1e-6) {
            throw invalid(request.operation(), "The edited event must fit within the clip duration");
        }
        for (Object other : events) {
            if (other == event) {
                continue;
            }
            double otherStart = doubleValue(invoke(other, "getTime"));
            double otherEnd = otherStart + doubleValue(invoke(other, "getDuration"));
            if (start < otherEnd - 1e-6 && start + duration > otherStart + 1e-6) {
                throw invalid(request.operation(), "The edited event would overlap another audio event");
            }
        }
    }

    private static List<Map<String, Object>> warpPoints(Object event) throws ReflectiveOperationException {
        Object markers = invoke(event, "getWarpEvents");
        if (markers == null) {
            return List.of();
        }
        int count = ((Number) invoke(markers, "getWarpMarkerCount")).intValue();
        List<Map<String, Object>> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            Object point = invoke(markers, "getWarpMarkerAt", new Class<?>[]{int.class}, index);
            result.add(Map.of("beat", invoke(point, "getBeatTime"), "seconds", invoke(point, "getSeconds")));
        }
        return result;
    }

    private static Map<String, Object> crossfade(Object project, Track track, Clip left, List<Clip> clips,
                                               ArrangementAudioMaterial.Crossfade request)
            throws ReflectiveOperationException {
        List<Clip> neighbors = clips.stream().filter(clip -> same(left.end(), clip.start())).toList();
        if (neighbors.size() != 1) {
            throw invalid(request.operation(), "An audio clip must start exactly where the specified left clip ends");
        }
        Clip right = neighbors.getFirst();
        double leftFadeIn = doubleValue(invoke(left.api(), "getFadeInTime"));
        double leftFadeOut = doubleValue(invoke(left.api(), "getFadeOutTime"));
        double rightFadeIn = doubleValue(invoke(right.api(), "getFadeInTime"));
        double rightFadeOut = doubleValue(invoke(right.api(), "getFadeOutTime"));
        if (request.duration() + Math.max(0, rightFadeOut) > right.end() - right.start() + BEAT_EPSILON
                || request.duration() + Math.max(0, leftFadeIn) > left.end() - left.start() + BEAT_EPSILON) {
            throw invalid(request.operation(), "Requested crossfade exceeds the usable length of the adjacent clips");
        }

        if (rightFadeIn < 0) {
            if (!same(-rightFadeIn, request.duration())) {
                // Bitwig stores the linked incoming fade as a negative offset.
                adjustLinkedFade(project, right, "DkT", -request.duration() - rightFadeIn);
            }
        } else if (!same(leftFadeOut, -request.duration())) {
            // The outgoing drag can reveal source audio past the current end of the left clip.
            adjustLinkedFade(project, left, "pjD", leftFadeOut - request.duration());
        }
        List<Clip> result = audioClips(track);
        Clip updatedRight = result.stream().filter(clip -> same(clip.start(), right.start())).findFirst().orElse(right);
        Clip updatedLeft = result.stream().filter(clip -> same(clip.start(), left.start())).findFirst().orElse(left);
        double actualIn = doubleValue(invoke(updatedRight.api(), "getFadeInTime"));
        double actualOut = doubleValue(invoke(updatedLeft.api(), "getFadeOutTime"));
        double actualDuration = Math.max(0, -Math.min(actualIn, actualOut));
        return Map.of("right_start_beat", updatedRight.start(), "left_end_beat", updatedLeft.end(),
            "left_fade_out_beats", actualOut, "right_fade_in_beats", actualIn,
            "requested_crossfade_beats", request.duration(), "crossfade_beats", actualDuration,
            "crossfade_applied", actualDuration > 0);
    }

    private static void adjustLinkedFade(Object project, Clip clip, String method, double delta)
            throws ReflectiveOperationException {
        Command command = command(project, clip.api());
        invoke(command.provider(), method, new Class<?>[]{List.class,
            command.loader().loadClass("com.bitwig.ramona.core.pLf"), double.class, boolean.class,
            command.contextType()}, command.clips(), command.clips().getFirst(), delta, true, command.context());
    }

    static double tempoBpm(Object project) throws ReflectiveOperationException {
        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> unit = loader.loadClass(PROJECT_API + "parameter.Unit");
        Object tempo = invoke(invoke(project, "getTransport"), "getTempo");
        return doubleValue(invoke(tempo, "getValue", new Class<?>[]{unit}, enumValue(unit, "BPM")));
    }

    private static Object enumValue(Class<?> type, String name) {
        for (Object value : type.getEnumConstants()) {
            if (((Enum<?>) value).name().equals(name)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + name);
    }

    private static void setDouble(Object object, String method, double value) throws ReflectiveOperationException {
        invoke(object, method, new Class<?>[]{double.class}, value);
    }

    private static List<?> audioEvents(Object clip) throws ReflectiveOperationException {
        return asList(invoke(invoke(invoke(clip, "getContent"), "getEventTimeline"), "getEvents"));
    }

    static Map<String, Object> edit(BitwigArrangementReader reader, ArrangementAudioEdit request) {
        if (!request.bounce()) {
            return reader.readProject(request.operation(), (project, noteClass, groupClass) ->
                split(project, groupClass, request));
        }

        Bounce bounce = reader.readProject(request.operation(), (project, noteClass, groupClass) ->
            beginBounce(project, groupClass, request));
        try {
            if (!bounce.rendering().await(45, TimeUnit.SECONDS)) {
                throw failure(request, "Bitwig is still rendering. Check the clip before retrying.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failure(request, "Interrupted while waiting for Bitwig to render. Check the clip before retrying.");
        }

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            Map<String, Object> result = readBounce(reader, request, bounce);
            if (!result.isEmpty()) {
                return result;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw failure(request, "Interrupted while confirming the bounced clip");
            }
        } while (System.nanoTime() < deadline);
        throw failure(request, "Bitwig did not replace the target clip with exactly one new WAV file");
    }

    private static Map<String, Object> readBounce(
            BitwigArrangementReader reader, ArrangementAudioEdit request, Bounce bounce) {
        return reader.readProject(request.operation(), (project, noteClass, groupClass) -> {
            if (invoke(project, "getTarget") != bounce.documentIdentity()) {
                throw failure(request, "The active project changed while Bitwig was rendering");
            }
            Track track = track(project, groupClass, request);
            Clip clip = exactClip(track, request);
            Set<Path> output = audioFiles(clip);
            output.removeAll(bounce.originals());
            if (output.size() != 1) {
                return Map.of();
            }
            Path path = output.iterator().next();
            if (!Files.isRegularFile(path) || !path.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".wav")) {
                return Map.of();
            }
            return Map.of("track_index", request.trackIndex(), "track_name", track.name(),
                "start_beat", clip.start(), "end_beat", clip.end(), "wav_path", path.toString());
        });
    }

    private static Map<String, Object> split(Object project, Class<?> groupClass, ArrangementAudioEdit request)
            throws ReflectiveOperationException {
        Track track = track(project, groupClass, request);
        double at = request.startBeat();
        List<Clip> clips = audioClips(track);
        List<Clip> containing = clips.stream()
            .filter(clip -> clip.start() < at - BEAT_EPSILON && at + BEAT_EPSILON < clip.end()).toList();
        if (containing.isEmpty() && clips.stream().anyMatch(clip -> same(clip.start(), at) || same(clip.end(), at))) {
            return Map.of("track_index", request.trackIndex(), "split_beat", at, "changed", false);
        }
        if (containing.size() != 1) {
            throw invalid(request, "split_beat must be inside exactly one audio clip on the target track");
        }
        Clip clip = containing.getFirst();
        splitNative(project, clip.api(), at);
        List<Clip> result = audioClips(track);
        if (result.stream().noneMatch(left -> same(left.start(), clip.start()) && same(left.end(), at))
                || result.stream().noneMatch(right -> same(right.start(), at) && same(right.end(), clip.end()))) {
            throw failure(request, "Bitwig did not report both expected clip ranges after splitting");
        }
        return Map.of("track_index", request.trackIndex(), "track_name", track.name(), "split_beat", at,
            "left_start_beat", clip.start(), "right_end_beat", clip.end(), "changed", true);
    }

    static void splitNative(Object project, Object clip, double at) throws ReflectiveOperationException {
        Command command = command(project, clip);
        Object document = invoke(project, "getTarget");
        String master = "com.bitwig.flt.document.core.master.";
        var split = command.loader().loadClass(master + "oUY").getMethod("DkT",
            command.loader().loadClass(master + "DGJ"), List.class, double[].class,
            command.contextType(), command.loader().loadClass("fYq"));
        // The arranger's split command takes lanes rather than clip objects.
        Object lane = invoke(command.clips().getFirst(), "ea_");
        Object laneProvider = command.loader().loadClass("La3").getMethod("rGm").invoke(null);
        split.invoke(null, document, List.of(lane), new double[]{at}, command.context(), laneProvider);
    }

    private static Bounce beginBounce(Object project, Class<?> groupClass, ArrangementAudioEdit request)
            throws ReflectiveOperationException {
        Track track = track(project, groupClass, request);
        Clip clip = exactClip(track, request);
        Set<Path> originals = audioFiles(clip);
        Object document = invoke(project, "getTarget");
        Command command = command(project, clip.api());

        Class<?> pointType = command.loader().loadClass("yI");
        Object preFx = pointType.getMethod("valueOf", String.class).invoke(null, "PRE_FX");
        // Use the clip replacement command behind Bounce In Place, not the new-track renderer.
        Object clipSelection = invoke(command.context(), "fsT");
        invoke(command.provider(), "DkT",
            new Class<?>[]{List.class, command.loader().loadClass("l2D"), pointType},
            command.clips(), clipSelection, preFx);
        var latch = (CountDownLatch) invoke(invoke(document, "BQx"), "vrv");
        return new Bounce(document, originals, latch);
    }

    private static Command command(Object project, Object clip) throws ReflectiveOperationException {
        Object document = invoke(project, "getTarget");
        Object editor = invoke(invoke(document, "yQw"), "aMd");
        List<?> clips = List.of(invoke(clip, "getTarget"));
        // UPV's arranger clip provider is independent of the current UI selection.
        Object provider = invoke(editor, "gk_");
        ClassLoader loader = project.getClass().getClassLoader();
        return new Command(provider, editor, loader.loadClass("FFQ"), clips, loader);
    }

    private static Track track(Object project, Class<?> groupClass, ArrangementAudioEdit request)
            throws ReflectiveOperationException {
        return track(project, groupClass, request.trackIndex(), request.operation());
    }

    private static Track track(Object project, Class<?> groupClass, int index, String operation)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
        if (index < 0 || index >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                "No arranger track exists at index " + index);
        }
        Object target = tracks.get(index);
        if (groupClass.isInstance(target)) {
            throw invalid(operation, "Target an audio clip track rather than a group");
        }
        Object track = invoke(target, "asTrack");
        return new Track((String) invoke(target, "getTitle"), track, invoke(track, "clipTimeline"),
            project.getClass().getClassLoader().loadClass(AUDIO_CLIP));
    }

    private static List<Clip> audioClips(Track track) throws ReflectiveOperationException {
        List<Clip> result = new ArrayList<>();
        for (Object event : asList(invoke(track.timeline(), "getEvents"))) {
            if (track.audioClipType().isInstance(event)) {
                double start = doubleValue(invoke(event, "getTime"));
                result.add(new Clip(event, start, start + doubleValue(invoke(event, "getDuration"))));
            }
        }
        return result;
    }

    private static Clip exactClip(Track track, ArrangementAudioEdit request) throws ReflectiveOperationException {
        List<Clip> matches = audioClips(track).stream().filter(clip ->
            same(clip.start(), request.startBeat()) && same(clip.end(), request.endBeat())).toList();
        if (matches.size() != 1) {
            throw invalid(request, "Bounce bounds must match exactly one entire audio clip on the target track");
        }
        return matches.getFirst();
    }

    private static Set<Path> audioFiles(Clip clip) throws ReflectiveOperationException {
        Set<Path> paths = new HashSet<>();
        for (Object note : audioEvents(clip.api())) {
            if (invoke(note, "getAudioFile") instanceof File file) {
                paths.add(file.toPath().toAbsolutePath().normalize());
            }
        }
        return paths;
    }

    private static boolean same(double a, double b) {
        return Math.abs(a - b) <= BEAT_EPSILON;
    }

    private static BitwigApiException invalid(ArrangementAudioEdit request, String message) {
        return invalid(request.operation(), message);
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private static BitwigApiException failure(ArrangementAudioEdit request, String message) {
        return new BitwigApiException(ErrorCode.BITWIG_API_ERROR, request.operation(), message);
    }
}
