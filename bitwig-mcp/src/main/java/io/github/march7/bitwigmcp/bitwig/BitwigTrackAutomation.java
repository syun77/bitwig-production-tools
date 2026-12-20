package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.common.data.TrackAutomation.OPERATION;

final class BitwigTrackAutomation {
    static Map<String, Object> execute(BitwigArrangementReader reader, TrackAutomation request) {
        return reader.readProject(OPERATION, (project, noteType, groupType) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.track() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            Object track = tracks.get(request.track());
            ClassLoader loader = project.getClass().getClassLoader();
            Object atom;
            if (request.deviceIndex() == null) {
                Object mixer = invoke(track, "mixer");
                atom = invoke(invoke(mixer, request.parameter().equals("volume") ? "getVolume" : "getPan"), "getTarget");
            } else {
                List<?> devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
                if (request.deviceIndex() >= devices.size()) {
                    throw invalid("No main-chain device at that index");
                }
                Object device = invoke(devices.get(request.deviceIndex()), "getTarget");
                Class<?> decimal = loader.loadClass("lZW");
                if (request.action().equals("list_parameters")) {
                    List<String> parameters = new ArrayList<>();
                    for (String path : (String[]) invoke(device, "Yy1")) {
                        if (decimal.isInstance(invoke(device, "lmR", new Class<?>[]{String.class}, path))) {
                            parameters.add(path);
                        }
                    }
                    return Map.of("track_index", request.track(), "device_index", request.deviceIndex(),
                        "parameters", parameters);
                }
                atom = invoke(device, "lmR", new Class<?>[]{String.class}, request.parameter());
                if (!decimal.isInstance(atom)) {
                    throw invalid("Unknown continuous device parameter path");
                }
            }
            var lane = new Lane(atom, loader);
            if (!request.action().equals("list")) {
                modifyProject(project, () -> {
                    lane.edit(request, invoke(track, "getTarget"));
                    return null;
                });
            }
            return Map.of("track_index", request.track(), "parameter", request.parameter(), "points", lane.read(request));
        });
    }

    private record Lane(Object atom, ClassLoader loader) {
        private Object lane() throws ReflectiveOperationException {
            return invoke(atom, "xgN");
        }

        private Object points(Object lane) throws ReflectiveOperationException {
            return invoke(invoke(lane, "eGv"), "Vgr");
        }

        private List<?> events(Object points) throws ReflectiveOperationException {
            return asList(invoke(points, "MFM"));
        }

        private double canonicalBeat(double beat) throws ReflectiveOperationException {
            return doubleValue(loader.loadClass("YO").getMethod("gfE", double.class).invoke(null, beat));
        }

        private Object at(Object points, double beat) throws ReflectiveOperationException {
            for (Object point : events(points)) {
                if (Math.abs(doubleValue(invoke(point, "jRZ")) - beat) <= 1e-7) {
                    return point;
                }
            }
            return null;
        }

        List<Map<String, Object>> read(TrackAutomation request) throws ReflectiveOperationException {
            Object lane = lane();
            if (lane == null) {
                return List.of();
            }
            Double beat = request.action().equals("list") && request.beat() != null
                ? canonicalBeat(request.beat()) : null;
            Object policy = policy(lane);
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object point : events(points(lane))) {
                double position = doubleValue(invoke(point, "jRZ"));
                if (beat == null || Math.abs(position - beat) <= 1e-7) {
                    result.add(Map.of("beat", position, "value", normalizedValue(policy, point),
                        "shape", ((Enum<?>) invoke(point, "gDu")).name().toLowerCase(java.util.Locale.ROOT),
                        "curvature", invoke(point, "ep_")));
                }
            }
            return result;
        }

        private Object policy(Object lane) throws ReflectiveOperationException {
            return invoke(invoke(lane, "jRZ"), "JN");
        }

        private double normalizedValue(Object policy, Object point) throws ReflectiveOperationException {
            return doubleValue(invoke(policy, "DkT", new Class<?>[]{loader.loadClass("qgG")}, point));
        }

        void edit(TrackAutomation request, Object track) throws ReflectiveOperationException {
            Object lane = lane();
            Object points = lane == null ? null : points(lane);
            double source = canonicalBeat(request.beat());
            double destination = request.destinationBeat() == null ? source : canonicalBeat(request.destinationBeat());
            Object current = points == null ? null : at(points, source);
            boolean add = request.action().equals("add");
            if (add != (current == null)) {
                throw invalid(add ? "An automation point already exists at beat" : "No automation point at beat");
            }
            if (destination != source && points != null && at(points, destination) != null) {
                throw invalid("The destination already contains an automation point");
            }
            if (lane == null) {
                invoke(atom, "rLo");
                lane = invoke(track, "EsT", new Class<?>[]{loader.loadClass("PPv")}, atom);
                points = points(lane);
            }
            Class<?> eventType = loader.loadClass("yse");
            if (request.action().equals("delete")) {
                invoke(points, "EsT", new Class<?>[]{eventType}, current);
                return;
            }
            Class<?> shapeType = loader.loadClass("xkV");
            Object shape = request.shape() == null && current != null ? invoke(current, "gDu")
                : shapeType.getMethod("valueOf", String.class).invoke(null, "hold".equals(request.shape()) ? "HOLD" : "LINEAR");
            double curvature = request.curvature() == null
                ? current == null ? 0 : doubleValue(invoke(current, "ep_")) : request.curvature();
            Object policy = policy(lane);
            double value = request.value() == null ? normalizedValue(policy, current) : request.value();
            Object next = invoke(points, "DkT",
                new Class<?>[]{double.class, double.class, shapeType, double.class, loader.loadClass("GBN")},
                destination, value, shape, curvature, policy);
            if (current != null) {
                invoke(points, "EsT", new Class<?>[]{eventType}, current);
            }
            invoke(points, "gDu", new Class<?>[]{eventType}, next);
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
