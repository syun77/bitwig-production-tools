package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.AutomationClipRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.common.data.AutomationClipRequest.OPERATION;

final class BitwigAutomationClips {
    private static final double EPSILON = 1e-7;

    static Map<String, Object> execute(BitwigArrangementReader reader, AutomationClipRequest request) {
        return reader.readProject(OPERATION, (project, noteClipType, groupType) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.trackIndex() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            Object track = tracks.get(request.trackIndex());
            Object mixer = invoke(track, "mixer");
            Object atom = invoke(invoke(mixer, request.parameter().equals("volume") ? "getVolume" : "getPan"), "getTarget");
            var lane = new Lane(project.getClass().getClassLoader(), atom, invoke(track, "getTarget"));
            if (!request.action().equals("list")) {
                modifyProject(project, () -> {
                    lane.edit(request);
                    return null;
                });
            }
            List<Map<String, Object>> clips = new ArrayList<>();
            Map<Object, Integer> contentRefs = new IdentityHashMap<>();
            for (Object clip : lane.clips()) {
                Object content = invoke(clip, "xcC");
                int ref = contentRefs.computeIfAbsent(content, ignored -> contentRefs.size());
                clips.add(lane.snapshot(clip, content, ref));
            }
            return Map.of("track_index", request.trackIndex(), "parameter", request.parameter(), "clips", clips);
        });
    }

    private record Lane(ClassLoader loader, Object atom, Object track) {
        private List<?> clips() throws ReflectiveOperationException {
            Object lane = invoke(atom, "xgN");
            return lane == null ? List.of() : asList(invoke(invoke(lane, "eGv"), "JN"));
        }

        private Object policy(Object lane) throws ReflectiveOperationException {
            return invoke(invoke(lane, "jRZ"), "JN");
        }

        private double beat(double input) throws ReflectiveOperationException {
            return doubleValue(loader.loadClass("YO").getMethod("gfE", double.class).invoke(null, input));
        }

        private Map<String, Object> snapshot(Object clip, Object content, int ref) throws ReflectiveOperationException {
            Object curve = invoke(content, "SoY");
            Object lane = invoke(atom, "xgN");
            List<Map<String, Object>> points = new ArrayList<>();
            for (Object point : asList(invoke(curve, "MFM"))) {
                points.add(Map.of("beat", invoke(point, "jRZ"), "value",
                    invoke(policy(lane), "DkT", new Class<?>[]{loader.loadClass("qgG")}, point),
                    "shape", ((Enum<?>) invoke(point, "gDu")).name().toLowerCase(java.util.Locale.ROOT),
                    "curvature", invoke(point, "ep_")));
            }
            return Map.of("start_beat", invoke(clip, "jRZ"), "duration_beats", invoke(clip, "zXc"),
                "content_ref", ref, "name", java.util.Objects.toString(invoke(wrap(clip), "getTitle"), ""), "points", points);
        }

        private Object wrap(Object clip) throws ReflectiveOperationException {
            return loader.loadClass("com.bitwig.flt.document.api.document.ApiAutomationClipEvent")
                .getConstructor(loader.loadClass("Fyy")).newInstance(clip);
        }

        void edit(AutomationClipRequest request) throws ReflectiveOperationException {
            double start = beat(request.startBeat());
            Object lane = invoke(atom, "xgN");
            Object found = null;
            List<?> all = clips();
            for (Object clip : all) {
                if (Math.abs(doubleValue(invoke(clip, "jRZ")) - start) <= EPSILON) {
                    found = clip;
                    break;
                }
            }
            if (request.action().equals("create")) {
                double duration = beat(start + request.duration()) - start;
                if (duration <= 0) throw invalid("Clip duration is below Bitwig's time resolution");
                requireNoClipOverlap(all, start, duration);
                validatePoints(request, duration);
                boolean newLane = lane == null;
                if (newLane) {
                    invoke(atom, "rLo");
                    lane = invoke(track, "EsT", new Class<?>[]{loader.loadClass("PPv")}, atom);
                }
                Object model = invoke(lane, "eGv");
                for (Object point : List.copyOf(asList(invoke(model, "MFM")))) {
                    double position = doubleValue(invoke(point, "jRZ"));
                    if (position >= start && position < start + duration) {
                        if (!newLane) throw invalid("The destination contains loose automation points");
                        // Creating the lane seeds an initial point at beat zero.
                        invoke(invoke(model, "Vgr"), "EsT", new Class<?>[]{loader.loadClass("yse")}, point);
                    }
                }
                Object clip = loader.loadClass("Fyy").getMethod("DkT", loader.loadClass("kOl"), double.class, double.class)
                    .invoke(null, policy(lane), start, duration);
                invoke(model, "gDu", new Class<?>[]{loader.loadClass("yse")}, clip);
                writePoints(clip, lane, request);
                return;
            }

            if (found == null) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "No automation clip starts at start_beat");
            }
            if (request.action().equals("alias")) {
                double target = beat(request.targetBeat());
                double duration = doubleValue(invoke(found, "zXc"));
                if (target + duration > 1e7) throw invalid("The destination is beyond the supported beat range");
                requireNoClipOverlap(all, target, duration);
                Object model = invoke(lane, "eGv");
                for (Object point : asList(invoke(model, "MFM"))) {
                    double position = doubleValue(invoke(point, "jRZ"));
                    if (position >= target && position < target + duration) {
                        throw invalid("The destination contains loose automation points");
                    }
                }
                Object copy = invoke(found, "clone");
                invoke(wrap(copy), "setTime", new Class<?>[]{double.class}, target);
                if (invoke(found, "xcC") != invoke(copy, "xcC")) {
                    throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, "Bitwig did not share the source pattern");
                }
                invoke(model, "gDu", new Class<?>[]{loader.loadClass("yse")}, copy);
                return;
            }
            if (request.action().equals("make_unique")) {
                invoke(found, "FRo");
                return;
            }
            if (request.action().equals("delete")) {
                invoke(invoke(lane, "eGv"), "EsT", new Class<?>[]{loader.loadClass("yse")}, found);
                return;
            }
            // A trimmed or looping instance can still reference points beyond its visible length.
            // Replacement is expressed in pattern-relative time and may span that whole pattern.
            validatePoints(request, Double.POSITIVE_INFINITY);
            writePoints(found, lane, request);
        }

        private void requireNoClipOverlap(List<?> clips, double start, double duration)
                throws ReflectiveOperationException {
            for (Object clip : clips) {
                if (start < doubleValue(invoke(clip, "ACo")) && start + duration > doubleValue(invoke(clip, "jRZ"))) {
                    throw invalid("The destination overlaps an automation clip");
                }
            }
        }

        private void validatePoints(AutomationClipRequest request, double limit) throws ReflectiveOperationException {
            double previous = -1;
            for (var point : request.points()) {
                double beat = beat(point.beat());
                if (beat <= previous || beat > limit + EPSILON) {
                    throw invalid("Point beats must increase after quantization and fit within a new clip");
                }
                previous = beat;
            }
        }

        private void writePoints(Object clip, Object lane, AutomationClipRequest request) throws ReflectiveOperationException {
            Object curve = invoke(invoke(clip, "xcC"), "SoY");
            Object policy = policy(lane);
            Class<?> shapeType = loader.loadClass("xkV");
            Class<?> eventType = loader.loadClass("yse");
            List<Object> replacement = new ArrayList<>();
            for (var point : request.points()) {
                Object shape = shapeType.getMethod("valueOf", String.class).invoke(null,
                    point.shape().toUpperCase(java.util.Locale.ROOT));
                replacement.add(invoke(curve, "DkT",
                    new Class<?>[]{double.class, double.class, shapeType, double.class, loader.loadClass("GBN")},
                    beat(point.beat()), point.value(), shape, point.curvature(), policy));
            }
            for (Object event : List.copyOf(asList(invoke(curve, "MFM")))) {
                invoke(curve, "EsT", new Class<?>[]{eventType}, event);
            }
            for (Object point : replacement) {
                invoke(curve, "gDu", new Class<?>[]{eventType}, point);
            }
            if (request.name() != null) {
                invoke(wrap(clip), "setTitle", new Class<?>[]{String.class}, request.name());
            }
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
