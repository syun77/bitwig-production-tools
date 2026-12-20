package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.MsegCurveRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.common.data.MsegCurveRequest.OPERATION;

final class BitwigMsegCurve {
    private static final Class<?>[] INDEX = {int.class};

    static Map<String, Object> execute(BitwigArrangementReader reader, MsegCurveRequest request) {
        return reader.readProject(OPERATION, (project, noteType, groupType) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.trackIndex() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            Object track = tracks.get(request.trackIndex());
            List<?> devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
            if (request.deviceIndex() >= devices.size()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, OPERATION, "No main-chain device at that index");
            }
            Object owner = invoke(devices.get(request.deviceIndex()), "getTarget");
            if (request.modulatorIndex() != null) {
                List<?> modulators = asList(invoke(invoke(owner, "BcB"), "RXB"));
                if (request.modulatorIndex() >= modulators.size()) {
                    throw invalid("No modulator at that index");
                }
                owner = modulators.get(request.modulatorIndex());
            }
            Object atom = invoke(owner, "f_", new Class<?>[]{String.class}, "CONTENTS/CURVE");
            if (!project.getClass().getClassLoader().loadClass("CrA").isInstance(atom)) {
                throw invalid("The target has no native MSEG curve");
            }
            Object curve = invoke(atom, "xxZ");
            if (curve == null) {
                throw invalid("The target has no initialized curve");
            }
            if (!request.action().equals("list")) {
                modifyProject(project, () -> {
                    edit(curve, request);
                    return null;
                });
            }
            List<Point> points = read(curve);
            List<Map<String, Object>> result = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                Point point = points.get(i);
                result.add(Map.of("point_index", i, "phase", point.phase(), "value", point.value(),
                    "curvature", point.curvature()));
            }
            return Map.of("kind", ((Enum<?>) invoke(curve, "xFN")).name().toLowerCase(java.util.Locale.ROOT),
                "points", result);
        });
    }

    private static List<Point> read(Object curve) throws ReflectiveOperationException {
        List<Point> points = new ArrayList<>();
        for (Object point : asList(invoke(curve, "VbI"))) {
            points.add(new Point(doubleValue(invoke(point, "gDu")), doubleValue(invoke(point, "DkT")),
                doubleValue(invoke(point, "gfE"))));
        }
        return points;
    }

    private static void edit(Object curve, MsegCurveRequest request) throws ReflectiveOperationException {
        List<Point> points = read(curve);
        if (request.action().equals("add")) {
            checkPhase(curve, request.phase());
            if (points.stream().anyMatch(point -> Math.abs(point.phase() - request.phase()) < 1e-9)) {
                throw invalid("A point already exists at that phase");
            }
            invoke(curve, "gDu", new Class<?>[]{double.class, double.class}, request.phase(), request.value());
            return;
        }

        int index = request.pointIndex();
        if (index >= points.size()) {
            throw invalid("No point at that index");
        }
        if (request.action().equals("delete")) {
            if (index == 0) {
                throw invalid("The first curve point cannot be deleted");
            }
            invoke(curve, "FU", INDEX, index);
            return;
        }

        Point old = points.get(index);
        double phase = request.phase() == null ? old.phase() : request.phase();
        checkPhase(curve, phase);
        if ((index == 0 && phase != old.phase())
                || (index > 0 && phase <= points.get(index - 1).phase())
                || (index + 1 < points.size() && phase >= points.get(index + 1).phase())) {
            throw invalid("The first phase is fixed and other points must stay between their neighbors");
        }
        invoke(curve, "DkT", new Class<?>[]{int.class, double.class, double.class, double.class},
            index, phase, request.value() == null ? old.value() : request.value(),
            request.curvature() == null ? old.curvature() : request.curvature());
    }

    private static void checkPhase(Object curve, double phase) throws ReflectiveOperationException {
        if (!(Boolean) invoke(curve, "pjD", new Class<?>[]{double.class}, phase)) {
            throw invalid("Phase is outside the range accepted by this curve");
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }

    private record Point(double phase, double value, double curvature) {}
}
