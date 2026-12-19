package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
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
    private static final String AUDIO_CLIP = "com.bitwig.extension.api.project.timeline.AudioClip";

    private record Clip(Object api, double start, double end) {}
    private record Track(String name, Object timeline, Class<?> audioClipType) {}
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
                Track track = new Track((String) invoke(target, "getTitle"),
                    invoke(invoke(target, "asTrack"), "clipTimeline"), audioType);
                List<Map<String, Object>> clips = new ArrayList<>();
                for (Clip clip : audioClips(track)) {
                    clips.add(Map.of("name", java.util.Objects.toString(invoke(clip.api(), "getTitle"), ""),
                        "start_beat", clip.start(), "end_beat", clip.end(),
                        "source_paths", audioFiles(clip).stream().map(Path::toString).sorted().toList()));
                }
                if (!clips.isEmpty() || trackIndex != null) {
                    result.add(Map.of("track_index", i, "track_name", track.name(), "clips", clips));
                }
            }
            return Map.of("tracks", result);
        });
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
        List<Clip> result = audioClips(track);
        if (result.stream().noneMatch(left -> same(left.start(), clip.start()) && same(left.end(), at))
                || result.stream().noneMatch(right -> same(right.start(), at) && same(right.end(), clip.end()))) {
            throw failure(request, "Bitwig did not report both expected clip ranges after splitting");
        }
        return Map.of("track_index", request.trackIndex(), "track_name", track.name(), "split_beat", at,
            "left_start_beat", clip.start(), "right_end_beat", clip.end(), "changed", true);
    }

    private static Bounce beginBounce(Object project, Class<?> groupClass, ArrangementAudioEdit request)
            throws ReflectiveOperationException {
        Track track = track(project, groupClass, request);
        Clip clip = exactClip(track, request);
        Set<Path> originals = audioFiles(clip);
        Object document = invoke(project, "getTarget");
        Command command = command(project, clip);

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

    private static Command command(Object project, Clip clip) throws ReflectiveOperationException {
        Object document = invoke(project, "getTarget");
        Object editor = invoke(invoke(document, "yQw"), "aMd");
        List<?> clips = List.of(invoke(clip.api(), "getTarget"));
        // UPV's arranger clip provider is independent of the current UI selection.
        Object provider = invoke(editor, "gk_");
        ClassLoader loader = project.getClass().getClassLoader();
        return new Command(provider, editor, loader.loadClass("FFQ"), clips, loader);
    }

    private static Track track(Object project, Class<?> groupClass, ArrangementAudioEdit request)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
        if (request.trackIndex() >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, request.operation(),
                "No arranger track exists at index " + request.trackIndex());
        }
        Object track = tracks.get(request.trackIndex());
        if (groupClass.isInstance(track)) {
            throw invalid(request, "Target an audio clip track rather than a group");
        }
        return new Track((String) invoke(track, "getTitle"), invoke(invoke(track, "asTrack"), "clipTimeline"),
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
        Object timeline = invoke(invoke(clip.api(), "getContent"), "getEventTimeline");
        Set<Path> paths = new HashSet<>();
        for (Object note : asList(invoke(timeline, "getEvents"))) {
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
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, request.operation(), message);
    }

    private static BitwigApiException failure(ArrangementAudioEdit request, String message) {
        return new BitwigApiException(ErrorCode.BITWIG_API_ERROR, request.operation(), message);
    }
}
