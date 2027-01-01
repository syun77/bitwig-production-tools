package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest;
import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest.Point;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest.OPERATION;

final class BitwigArrangerExpression {
    private static final String API = "com.bitwig.extension.api.project.";

    static Map<String, Object> execute(BitwigArrangementReader reader, ArrangerExpressionRequest request) {
        return reader.readProject(OPERATION, (project, noteClipType, groupType) -> {
            if (request.revision() != null) {
                var target = BitwigArrangementReader.editorTarget(
                    BitwigArrangementReader.editorSelection(project, noteClipType, groupType), request.revision());
                if (!request.revision().equals(target.get("edit_revision"))
                        || !Integer.valueOf(request.track()).equals(target.get("edit_track"))
                        || !request.clip().equals(target.get("edit_clip"))) throw invalid("編集対象が変わりました");
            }
            ClassLoader loader = project.getClass().getClassLoader();
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.track() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
            }
            Object track = invoke(tracks.get(request.track()), "asTrack");
            List<?> clips = asList(invoke(invoke(track, "clipTimeline"), "getEvents"));
            Object clip = findClip(clips, noteClipType, loader, request);
            List<?> events = asList(invoke(invoke(invoke(clip, "getContent"), "getEventTimeline"), "getEvents"));
            if (request.eventIndex() >= events.size()) {
                throw invalid("Event index is outside the selected clip");
            }
            Object event = events.get(request.eventIndex());
            Object expression = invoke(event, request.kind().accessor);
            Class<?> unitType = loader.loadClass(API + "parameter.Unit");
            Object unit = unitType.getField(request.kind().unit).get(null);
            if (request.replacement() != null) {
                if (request.revision() != null && !curveRevision(readPoints(expression, unit, loader))
                        .equals(request.curveRevision())) throw invalid("表現が変更されました。再取得してください");
                double duration = doubleValue(invoke(event, "getDuration"));
                for (Point point : request.replacement()) {
                    if (point.beat() > duration + 1e-6) {
                        throw invalid("An expression point lies past the end of the event");
                    }
                }
                BitwigArrangementReader.modifyProject(project, () -> {
                    Object automation = invoke(invoke(project, "getFactory"), "createDoubleAutomationEvents",
                        new Class<?>[]{unitType}, unit);
                    for (Point point : request.replacement()) {
                        invoke(automation, "addPoint", new Class<?>[]{double.class, Object.class},
                            point.beat(), point.value());
                    }
                    invoke(expression, "setEvents", new Class<?>[]{
                        loader.loadClass(API + "parameter.AutomationEvents"), unitType}, automation, unit);
                    return null;
                });
            }
            var points = readPoints(expression, unit, loader);
            return Map.of("curve_revision", curveRevision(points), "track_index", request.track(), "event_index", request.eventIndex(),
                "expression", request.kind().name().toLowerCase(java.util.Locale.ROOT),
                "unit", request.kind().unit, "points", points);
        });
    }

    private static String curveRevision(List<Map<String, Object>> points) {
        var coordinates = java.nio.ByteBuffer.allocate(points.size() * 16);
        for (var point : points) {
            coordinates.putDouble(((Number) point.get("beat")).doubleValue());
            coordinates.putDouble(((Number) point.get("value")).doubleValue());
        }
        return java.util.UUID.nameUUIDFromBytes(coordinates.array()).toString();
    }

    private static Object findClip(List<?> clips, Class<?> noteClip, ClassLoader loader, ArrangerExpressionRequest request)
            throws ReflectiveOperationException {
        if (request.clip() != null) {
            List<?> notes = clips.stream().filter(noteClip::isInstance).toList();
            if (request.clip() < notes.size()) {
                return notes.get(request.clip());
            }
        } else {
            Class<?> audioClip = loader.loadClass(API + "timeline.AudioClip");
            for (Object clip : clips) {
                if (audioClip.isInstance(clip)
                        && Math.abs(doubleValue(invoke(clip, "getTime")) - request.audioClipBeat()) <= 1e-6) {
                    return clip;
                }
            }
        }
        throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "The specified arranger clip was not found");
    }

    private static List<Map<String, Object>> readPoints(Object expression, Object unit, ClassLoader loader)
            throws ReflectiveOperationException {
        // ApiNoteExpression only exposes setters. The native envelope is indexed by its expression kind.
        var model = expression.getClass().getDeclaredField("mNoteEvent");
        var kind = expression.getClass().getDeclaredField("mNoteExpressionKind");
        var valueType = expression.getClass().getDeclaredField("mValueType");
        if (!model.trySetAccessible() || !kind.trySetAccessible() || !valueType.trySetAccessible()) {
            throw new IllegalAccessException("Bitwig expression model is inaccessible");
        }
        Object collection = invoke(model.get(expression), "mWI");
        Object curve = invoke(collection, "EsT", new Class<?>[]{loader.loadClass("Uxw"), boolean.class},
            kind.get(expression), false);
        if (curve == null) {
            return List.of();
        }
        Class<?> nativeUnit = loader.loadClass("wCy");
        Object outputUnit = nativeUnit.getMethod("DkT", int.class).invoke(null, invoke(unit, "getID"));
        Object format = invoke(valueType.get(expression), "frz");
        var convert = loader.loadClass("Zu2").getMethod("DkT", double.class, loader.loadClass("lIH"), nativeUnit);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object point : asList(invoke(curve, "DkT"))) {
            result.add(Map.of("beat", invoke(point, "jRZ"), "value", convert.invoke(null,
                doubleValue(invoke(point, "rkv")), format, outputUnit)));
        }
        return result;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
