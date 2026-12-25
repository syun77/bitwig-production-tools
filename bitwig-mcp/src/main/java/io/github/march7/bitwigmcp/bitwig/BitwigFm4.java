package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigFm4 {
    private static final String OPERATION = "fm4_matrix";
    private static final List<String> SOURCES = List.of("OP1", "OP2", "OP3", "OP4", "noise");
    private static final int OPERATORS = 4;
    private static final Class<?>[] PATH_ARGUMENT = {String.class};

    static Map<String, Object> matrix(BitwigArrangementReader reader, int trackIndex, int deviceIndex,
            String source, Integer destination, Float amount, String projectName) {
        return reader.readProject(OPERATION, (project, noteType, groupType) -> {
            requireProject(project, projectName, OPERATION);
            Object device = device(project, groupType, trackIndex, deviceIndex, OPERATION);
            Object matrix = invoke(device, "f_", PATH_ARGUMENT, "CONTENTS/MATRIX");
            if (!project.getClass().getClassLoader().loadClass("fQE").isInstance(matrix)) {
                throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, "Unsupported FM-4 matrix model");
            }
            float[] values = read(matrix);
            if (source == null) {
                List<Map<String, Object>> cells = new ArrayList<>();
                for (String entry : SOURCES) {
                    for (int operator = 1; operator <= OPERATORS; operator++) {
                        cells.add(cell(values, entry, operator));
                    }
                }
                return Map.of("track_index", trackIndex, "device_index", deviceIndex, "cells", cells);
            }
            int index = index(source, destination);
            if (amount != null && values[index] != amount) {
                float[] updated = values.clone();
                updated[index] = amount;
                modifyProject(project, () -> {
                    invoke(matrix, "EsT", new Class<?>[]{float[].class}, updated);
                    return null;
                });
                values = read(matrix);
            }
            return Map.of("track_index", trackIndex, "device_index", deviceIndex, "cell", cell(values, source, destination));
        });
    }

    static Map<String, Object> parameters(BitwigArrangementReader reader, int track, int deviceIndex,
            Map<String, Double> values, String projectName) {
        String operation = "fm4_parameters";
        return reader.readProject(operation, (project, noteType, groupType) -> {
            requireProject(project, projectName, operation);
            Object device = device(project, groupType, track, deviceIndex, operation);
            ClassLoader loader = project.getClass().getClassLoader();
            Map<String, BitwigNativeParameter> parameters = BitwigNativeParameter.read(device, loader);

            for (var change : values.entrySet()) {
                String path = change.getKey();
                double value = change.getValue();
                BitwigNativeParameter parameter = parameters.get(path);
                if (parameter == null || !parameter.accepts(value)) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                        "Unknown parameter or value outside its native range: " + path);
                }
            }
            if (!values.isEmpty()) {
                Class<?> editSourceType = loader.loadClass("com.bitwig.ramona.core.nFb");
                Object editSource = loader.loadClass("GGv").getField("DkT").get(null);
                modifyProject(project, () -> {
                    for (var change : values.entrySet()) {
                        parameters.get(change.getKey()).set(change.getValue(), editSourceType, editSource);
                    }
                    return null;
                });
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            for (var entry : parameters.entrySet()) {
                if (values.isEmpty() || values.containsKey(entry.getKey())) {
                    rows.add(entry.getValue().snapshot(entry.getKey()));
                }
            }
            return Map.of("track_index", track, "device_index", deviceIndex, "parameters", rows);
        });
    }

    static void requireProject(Object project, String projectName, String operation)
            throws ReflectiveOperationException {
        if (projectName != null && !projectName.equals(invoke(invoke(project, "getTarget"), "wAo"))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Active project name does not match");
        }
    }

    static Object device(Object project, Class<?> groupType, int trackIndex, int deviceIndex, String operation)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
        if (trackIndex >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No arranger track at that index");
        }
        List<?> devices = asList(invoke(invoke(tracks.get(trackIndex), "deviceChain"), "getDevices"));
        if (deviceIndex >= devices.size()) {
            throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, operation, "No main-chain device at that index");
        }
        Object device = invoke(devices.get(deviceIndex), "getTarget");
        if (invoke(device, "lmR", PATH_ARGUMENT, "CONTENTS/OP1_RATIO") == null) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The target device is not FM-4");
        }
        return device;
    }

    private static float[] read(Object matrix) throws ReflectiveOperationException {
        if (invoke(matrix, "Daj") instanceof float[] values && values.length == SOURCES.size() * OPERATORS) {
            return values;
        }
        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, "Unexpected FM-4 matrix size");
    }

    private static Map<String, Object> cell(float[] values, String source, int destination) {
        return Map.of("source", source, "destination", destination, "amount", values[index(source, destination)]);
    }

    private static int index(String source, int destination) {
        // The oscillator bank stores one contiguous column per modulation source.
        return SOURCES.indexOf(source) * OPERATORS + destination - 1;
    }
}
