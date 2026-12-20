package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangerClipChange;
import io.github.march7.bitwigmcp.common.data.ArrangerClipChange.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.ArrangerClipChange.OPERATION;

final class BitwigArrangerClipEditor {
    private static final double BEAT_EPSILON = 1e-6;

    private record Target(Object timeline, String type) {}

    static Map<String, Object> edit(BitwigArrangementReader reader, ArrangerClipChange request) {
        return reader.readProject(OPERATION, (project, noteClip, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            Target source = target(tracks, group, request.trackIndex());
            Object clip = findClip(source.timeline(), request.clipStart());
            double start = time(clip);
            double end = start + duration(clip);
            ClassLoader loader = project.getClass().getClassLoader();
            if (request.action() instanceof Split split) {
                double beat = nativeBeat(loader, split.beat());
                if (beat <= start || beat >= end) {
                    throw invalid("split_beat must be strictly inside the clip");
                }
                BitwigArrangementAudio.splitNative(project, clip, beat);
                findClip(source.timeline(), start);
                findClip(source.timeline(), beat);
                return Map.of("track_index", request.trackIndex(), "start_beat", start, "split_beat", beat);
            }
            if (request.action() instanceof Place place) {
                Target destination = target(tracks, group, place.trackIndex());
                double beat = nativeBeat(loader, place.start());
                boolean sameTimeline = source.timeline().equals(destination.timeline());
                if (sameTimeline && beat == start && !place.duplicate()) {
                    return summary(request.trackIndex(), clip);
                }
                String type = noteClip.isInstance(clip) ? "INSTRUMENT" : "AUDIO";
                if (!destination.type().equals(type) && !destination.type().equals("HYBRID")) {
                    throw invalid("Destination track does not support the source clip type");
                }
                for (Object existing : asList(invoke(destination.timeline(), "getEvents"))) {
                    double otherStart = time(existing);
                    if (existing.equals(clip) && sameTimeline && !place.duplicate()) {
                        continue;
                    }
                    if (beat < otherStart + duration(existing) && otherStart < beat + duration(clip)) {
                        throw invalid("Destination overlaps an existing clip");
                    }
                }
                BitwigArrangementReader.modifyProject(project, () -> {
                    Object copy = copyClip(clip);
                    set(copy, "setTime", beat);
                    if (!place.duplicate()) {
                        remove(source.timeline(), clip, loader);
                    }
                    invoke(destination.timeline(), "addEvent", new Class<?>[]{
                        loader.loadClass("com.bitwig.extension.api.project.timeline.Event")}, copy);
                    if (place.duplicate()) {
                        // Bitwig's raw clip clone initially shares content. Run its Make Unique operation.
                        invoke(invoke(copy, "getTarget"), "FRo");
                    }
                    return null;
                });
                return summary(place.trackIndex(), findClip(destination.timeline(), beat));
            }
            BitwigArrangementReader.modifyProject(project, () -> {
                switch (request.action()) {
                    case Rename rename -> invoke(clip, "setTitle", new Class<?>[]{String.class}, rename.name());
                    case Delete ignored -> remove(source.timeline(), clip, loader);
                    case Loop loop -> {
                        if (loop.start() != null) {
                            set(clip, "setLoopStart", loop.start());
                            set(clip, "setLoopDuration", loop.duration());
                        }
                        if (loop.enabled() != null) {
                            invoke(clip, "setIsLoopEnabled", new Class<?>[]{boolean.class}, loop.enabled());
                        }
                    }
                    case Trim trim -> {
                        double newStart = nativeBeat(loader, trim.start());
                        double newEnd = nativeBeat(loader, trim.end());
                        if (newStart < start || newEnd > end || newStart >= newEnd) {
                            throw invalid("Trim bounds must be inside the original clip and have positive duration");
                        }
                        if (newStart != start) {
                            double offset = doubleValue(invoke(clip, "getPlayStartOffset")) + newStart - start;
                            set(clip, "setPlayStartOffset", offset);
                            set(clip, "setTime", newStart);
                        }
                        set(clip, "setDuration", newEnd - newStart);
                    }
                    default -> throw invalid("Unsupported arranger clip action");
                }
                return null;
            });
            if (request.action() instanceof Delete) {
                return Map.of("track_index", request.trackIndex(), "start_beat", start, "deleted", true);
            }
            return summary(request.trackIndex(), clip);
        });
    }

    private static Target target(List<Object> tracks, Class<?> group, int index) throws ReflectiveOperationException {
        if (index < 0 || index >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
        }
        if (group.isInstance(tracks.get(index))) {
            throw invalid("Use an audio, instrument or hybrid track");
        }
        Object track = invoke(tracks.get(index), "asTrack");
        return new Target(invoke(track, "clipTimeline"), ((Enum<?>) invoke(track, "getTrackType")).name());
    }

    private static Object findClip(Object timeline, double beat) throws ReflectiveOperationException {
        Object found = null;
        for (Object clip : asList(invoke(timeline, "getEvents"))) {
            if (Math.abs(time(clip) - beat) <= BEAT_EPSILON) {
                if (found != null) {
                    throw invalid("clip_start_beat is ambiguous on this track");
                }
                found = clip;
            }
        }
        if (found == null) {
            throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "No clip starts at clip_start_beat");
        }
        return found;
    }

    private static Object copyClip(Object clip) throws ReflectiveOperationException {
        Object raw = invoke(invoke(clip, "getTarget"), "clone");
        for (var constructor : clip.getClass().getConstructors()) {
            if (constructor.getParameterCount() == 1 && constructor.getParameterTypes()[0].isInstance(raw)) {
                return constructor.newInstance(raw);
            }
        }
        throw new NoSuchMethodException("No API clip wrapper accepts the copied arranger clip");
    }

    private static void remove(Object timeline, Object clip, ClassLoader loader) throws ReflectiveOperationException {
        invoke(invoke(timeline, "getTarget"), "EsT", new Class<?>[]{loader.loadClass("yse")},
            invoke(clip, "getTarget"));
    }

    private static double nativeBeat(ClassLoader loader, double value) throws ReflectiveOperationException {
        return doubleValue(loader.loadClass("YO").getMethod("DkT", double.class).invoke(null, value));
    }

    private static Map<String, Object> summary(int index, Object clip) throws ReflectiveOperationException {
        double start = time(clip);
        return Map.of("track_index", index, "start_beat", start, "end_beat", start + duration(clip),
            "name", java.util.Objects.toString(invoke(clip, "getTitle"), ""),
            "loop_enabled", invoke(clip, "isLoopEnabled"), "loop_start_beat", invoke(clip, "getLoopStart"),
            "loop_duration_beats", invoke(clip, "getLoopDuration"));
    }

    private static double time(Object clip) throws ReflectiveOperationException {
        return doubleValue(invoke(clip, "getTime"));
    }

    private static double duration(Object clip) throws ReflectiveOperationException {
        return doubleValue(invoke(clip, "getDuration"));
    }

    private static void set(Object clip, String method, double value) throws ReflectiveOperationException {
        invoke(clip, method, new Class<?>[]{double.class}, value);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
