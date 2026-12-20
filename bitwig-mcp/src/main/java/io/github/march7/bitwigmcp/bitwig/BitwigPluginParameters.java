package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class BitwigPluginParameters {
    public static final String OPERATION = "plugin_parameters";
    private static final String CORE_DEVICE = "com.bitwig.flt.document.core.master.device.";

    static Map<String, Object> execute(BitwigArrangementReader reader, int trackIndex, int deviceIndex,
            String path, Double value) {
        return reader.readProject(OPERATION, (project, note, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            if (trackIndex >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            List<?> devices = asList(invoke(invoke(tracks.get(trackIndex), "deviceChain"), "getDevices"));
            if (deviceIndex >= devices.size()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, OPERATION, "No main-chain device at that index");
            }
            Object device = invoke(devices.get(deviceIndex), "getTarget");
            ClassLoader loader = project.getClass().getClassLoader();
            if (!isPlugin(loader, device)) {
                throw invalid("The device is not an external plug-in");
            }

            Class<?> atomType = loader.loadClass(CORE_DEVICE + "VLT");
            var wrapper = loader.loadClass("com.bitwig.flt.document.api.document.ApiPluginDeviceParameterAtom")
                .getConstructor(atomType);
            if (path != null) {
                Object atom = parameter(device, path);
                if (!atomType.isInstance(atom)) {
                    throw invalid("Unknown plug-in parameter path. List parameters first.");
                }
                Object parameter = wrapper.newInstance(atom);
                if (value != null) {
                    modifyProject(project, () -> {
                        invoke(parameter, "setValue", new Class<?>[]{Double.class}, value);
                        return null;
                    });
                }
                return Map.of("track_index", trackIndex, "device_index", deviceIndex,
                    "parameters", List.of(snapshot(path, atom, parameter)));
            }

            List<Map<String, Object>> parameters = new ArrayList<>();
            for (String candidate : paths(device)) {
                Object atom = parameter(device, candidate);
                if (atomType.isInstance(atom)) {
                    parameters.add(snapshot(candidate, atom, wrapper.newInstance(atom)));
                }
            }
            return Map.of("track_index", trackIndex, "device_index", deviceIndex, "parameters", parameters);
        });
    }

    static boolean isPlugin(ClassLoader loader, Object device) throws ClassNotFoundException {
        return loader.loadClass(CORE_DEVICE + "KBo").isInstance(device);
    }

    static String[] paths(Object device) throws ReflectiveOperationException {
        return (String[]) invoke(device, "ELQ");
    }

    static Object parameter(Object device, String path) throws ReflectiveOperationException {
        return invoke(device, "EsT", new Class<?>[]{String.class}, path);
    }

    private static Map<String, Object> snapshot(String path, Object atom, Object parameter)
            throws ReflectiveOperationException {
        return Map.of("parameter", path, "name", java.util.Objects.toString(invoke(atom, "aG_"), path),
            "value", invoke(parameter, "getValue"));
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
