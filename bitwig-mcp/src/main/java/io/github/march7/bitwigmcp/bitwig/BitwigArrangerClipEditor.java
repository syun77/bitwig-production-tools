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
            Target source = target(tracks, group, request.trackIndex(), OPERATION);
            Object clip = findClip(source.timeline(), request.clipStart(), OPERATION);
            double start = time(clip);
            double end = start + duration(clip);
            ClassLoader loader = project.getClass().getClassLoader();
            if (request.action() instanceof Split split) {
                double beat = nativeBeat(loader, split.beat());
                if (beat <= start || beat >= end) {
                    throw invalid("split_beat must be strictly inside the clip");
                }
                BitwigArrangementAudio.splitNative(project, clip, beat);
                findClip(source.timeline(), start, OPERATION);
                findClip(source.timeline(), beat, OPERATION);
                return Map.of("track_index", request.trackIndex(), "start_beat", start, "split_beat", beat);
            }
            if (request.action() instanceof Place place) {
                Target destination = target(tracks, group, place.trackIndex(), OPERATION);
                double beat = nativeBeat(loader, place.start());
                boolean sameTimeline = source.timeline().equals(destination.timeline());
                if (sameTimeline && beat == start && place.placement() == Placement.MOVE) {
                    return summary(request.trackIndex(), clip);
                }
                String type = noteClip.isInstance(clip) ? "INSTRUMENT" : "AUDIO";
                if (!destination.type().equals(type) && !destination.type().equals("HYBRID")) {
                    throw invalid("Destination track does not support the source clip type");
                }
                for (Object existing : asList(invoke(destination.timeline(), "getEvents"))) {
                    double otherStart = time(existing);
                    if (existing.equals(clip) && sameTimeline && place.placement() == Placement.MOVE) {
                        continue;
                    }
                    if (beat < otherStart + duration(existing) && otherStart < beat + duration(clip)) {
                        throw invalid("Destination overlaps an existing clip");
                    }
                }
                BitwigArrangementReader.modifyProject(project, () -> {
                    Object copy = copyClip(clip);
                    set(copy, "setTime", beat);
                    if (place.placement() == Placement.MOVE) {
                        remove(source.timeline(), clip, loader);
                    }
                    invoke(destination.timeline(), "addEvent", new Class<?>[]{
                        loader.loadClass("com.bitwig.extension.api.project.timeline.Event")}, copy);
                    if (place.placement() == Placement.DUPLICATE) {
                        // Bitwig's raw clip clone initially shares content. Run its Make Unique operation.
                        invoke(invoke(copy, "getTarget"), "FRo");
                    }
                    return null;
                });
                Object result = findClip(destination.timeline(), beat, OPERATION);
                if (place.placement() != Placement.MOVE) {
                    boolean shared = invoke(clip, "getContent").equals(invoke(result, "getContent"));
                    if (shared != (place.placement() == Placement.ALIAS)) {
                        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION,
                            "Bitwig returned an unexpected clip pattern assignment");
                    }
                }
                return summary(place.trackIndex(), result);
            }
            BitwigArrangementReader.modifyProject(project, () -> {
                switch (request.action()) {
                    case Rename rename -> invoke(clip, "setTitle", new Class<?>[]{String.class}, rename.name());
                    case MakeUnique ignored -> invoke(invoke(clip, "getTarget"), "FRo");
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

    static Map<String, Object> attributes(BitwigArrangementReader reader, Attributes request) {
        String operation = ArrangerClipChange.ATTRIBUTES;
        return reader.readProject(operation, (project, noteClip, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            Object clip;
            if (request.sceneIndex() == null) {
                clip = findClip(target(tracks, group, request.trackIndex(), operation).timeline(), request.clipStart(), operation);
            } else {
                clip = invoke(launcherSlot(tracks, group, request.trackIndex(), request.sceneIndex(), operation), "getClip");
                if (clip == null) {
                    throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, operation, "The Launcher slot is empty");
                }
            }
            if (request.changesRequested()) {
                Class<?> colorType = project.getClass().getClassLoader().loadClass("com.bitwig.extension.api.Color");
                Object color = request.color() == null ? null : colorType.getMethod("fromHex", String.class)
                    .invoke(null, request.color());
                BitwigArrangementReader.modifyProject(project, () -> {
                    if (request.name() != null) invoke(clip, "setTitle", new Class<?>[]{String.class}, request.name());
                    if (color != null) invoke(clip, "setColor", new Class<?>[]{colorType}, color);
                    if (request.muted() != null) setFlag(clip, "setIsMuted", request.muted());
                    if (request.loopStart() != null) set(clip, "setLoopStart", request.loopStart());
                    if (request.loopDuration() != null) set(clip, "setLoopDuration", request.loopDuration());
                    if (request.loopEnabled() != null) setFlag(clip, "setIsLoopEnabled", request.loopEnabled());
                    if (request.playStart() != null) set(clip, "setPlayStartOffset", request.playStart());
                    if (request.loopQuantizationReference() != null) {
                        setFlag(clip, "setUseLoopStartAsQuantizationReference", request.loopQuantizationReference());
                    }
                    return null;
                });
            }
            Map<String, Object> result = new java.util.LinkedHashMap<>(summary(request.trackIndex(), clip));
            if (request.sceneIndex() != null) {
                result.remove("start_beat");
                result.remove("end_beat");
                result.put("scene_index", request.sceneIndex());
            }
            result.put("play_start_offset_beats", invoke(clip, "getPlayStartOffset"));
            result.put("muted", invoke(clip, "isMuted"));
            result.put("color", invoke(invoke(clip, "getColor"), "toHex"));
            result.put("use_loop_start_for_quantization", invoke(clip, "useLoopStartAsQuantizationReference"));
            return result;
        });
    }

    private static void setFlag(Object object, String method, boolean value) throws ReflectiveOperationException {
        invoke(object, method, new Class<?>[]{boolean.class}, value);
    }

    private static Object launcherSlot(List<Object> tracks, Class<?> group, int trackIndex, int sceneIndex,
                                       String operation) throws ReflectiveOperationException {
        if (trackIndex >= tracks.size() || group.isInstance(tracks.get(trackIndex))) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No main track at that index");
        }
        Object track = invoke(tracks.get(trackIndex), "asTrack");
        int slots = ((Number) invoke(invoke(track, "getTarget"), "ct_")).intValue();
        if (sceneIndex >= slots) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Use an existing Launcher slot");
        }
        return invoke(track, "clipSlot", new Class<?>[]{int.class}, sceneIndex);
    }

    static Map<String, Object> launcherAlias(BitwigArrangementReader reader, LauncherAlias request) {
        String operation = "launcher_clip_alias";
        return reader.readProject(operation, (project, noteClip, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            Object sourceSlot = launcherSlot(tracks, group, request.trackIndex(), request.sceneIndex(), operation);
            Object clip = invoke(sourceSlot, "getClip");
            if (clip == null) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, operation, "The source slot is empty");
            }
            if (request.targetSceneIndex() == null) {
                BitwigArrangementReader.modifyProject(project, () -> invoke(invoke(clip, "getTarget"), "FRo"));
                return Map.of("track_index", request.trackIndex(), "scene_index", request.sceneIndex(), "made_unique", true);
            }
            Object targetSlot = launcherSlot(tracks, group, request.trackIndex(), request.targetSceneIndex(), operation);
            if (invoke(targetSlot, "getClip") != null) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The target slot must be empty");
            }
            Class<?> clipType = project.getClass().getClassLoader().loadClass("com.bitwig.extension.api.project.timeline.Clip");
            BitwigArrangementReader.modifyProject(project, () -> {
                invoke(targetSlot, "setClip", new Class<?>[]{clipType}, copyClip(clip));
                return null;
            });
            Object result = invoke(targetSlot, "getClip");
            if (result == null || !invoke(result, "getContent").equals(invoke(clip, "getContent"))) {
                throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "Bitwig did not report a shared pattern");
            }
            return Map.of("track_index", request.trackIndex(), "scene_index", request.targetSceneIndex(),
                "source_scene_index", request.sceneIndex(), "shared_pattern", true);
        });
    }

    private static Target target(List<Object> tracks, Class<?> group, int index, String operation) throws ReflectiveOperationException {
        if (index < 0 || index >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "Arranger track was not found");
        }
        if (group.isInstance(tracks.get(index))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Use an audio, instrument or hybrid track");
        }
        Object track = invoke(tracks.get(index), "asTrack");
        return new Target(invoke(track, "clipTimeline"), ((Enum<?>) invoke(track, "getTrackType")).name());
    }

    private static Object findClip(Object timeline, double beat, String operation) throws ReflectiveOperationException {
        Object found = null;
        for (Object clip : asList(invoke(timeline, "getEvents"))) {
            if (Math.abs(time(clip) - beat) <= BEAT_EPSILON) {
                if (found != null) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "clip_start_beat is ambiguous on this track");
                }
                found = clip;
            }
        }
        if (found == null) {
            throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, operation, "No clip starts at clip_start_beat");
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
