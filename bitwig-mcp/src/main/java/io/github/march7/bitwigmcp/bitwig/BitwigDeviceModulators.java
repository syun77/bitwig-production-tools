package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigDeviceModulators {
    static final String OPERATION = "arrangement_device_modulators";

    static Map<String, Object> execute(BitwigArrangementReader reader, int trackIndex, int deviceIndex,
            Integer removeIndex, String projectName) {
        return reader.readProject(OPERATION, (project, noteType, groupType) -> {
            if (removeIndex != null && !projectName.equals(invoke(invoke(project, "getTarget"), "wAo"))) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "Active project name does not match");
            }
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (trackIndex >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            List<?> devices = asList(invoke(invoke(tracks.get(trackIndex), "deviceChain"), "getDevices"));
            if (deviceIndex >= devices.size()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, OPERATION, "No main-chain device at that index");
            }
            Object grid = invoke(invoke(devices.get(deviceIndex), "getTarget"), "BcB");
            if (grid == null && removeIndex != null) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "This device has no modulators");
            }
            if (removeIndex != null) {
                List<?> modulators = asList(invoke(grid, "RXB"));
                if (removeIndex >= modulators.size()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "No modulator at that index");
                }
                Object modulator = modulators.get(removeIndex);
                modifyProject(project, () -> {
                    invoke(modulator, "dMJ");
                    return null;
                });
            }

            List<Map<String, Object>> result = new ArrayList<>();
            if (grid != null) {
                List<?> modulators = asList(invoke(grid, "RXB"));
                for (int i = 0; i < modulators.size(); i++) {
                    Object modulator = modulators.get(i);
                    Object definition = invoke(modulator, "aMd");
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("modulator_index", i);
                    entry.put("name", invoke(modulator, "B1k"));
                    if (definition != null && invoke(definition, "Daj") instanceof java.util.UUID uuid) {
                        entry.put("uuid", uuid.toString());
                    }
                    result.add(entry);
                }
            }
            return Map.of("track_index", trackIndex, "device_index", deviceIndex, "modulators", result);
        });
    }
}
