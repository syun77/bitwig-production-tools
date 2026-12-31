package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

// Keep Bitwig object references inside the document callback.
record SynthParameters(Object project, Object track, Object device, Map<String, Raw> raw,
                       Map<String, Object> parameters, Map<String, List<String>> labels) {
    record Raw(String name, double value) {}

    static boolean matchesPlugin(String expected, String id) {
        // Bitwig may append a version to the VST3 class ID.
        int version = id.indexOf(':', "vst3:".length());
        return expected.equalsIgnoreCase(version < 0 ? id : id.substring(0, version));
    }

    String uniquePath(String label) {
        var paths = labels.get(label);
        return paths != null && paths.size() == 1 ? paths.getFirst() : null;
    }

    static Map<String, List<String>> index(Map<String, Raw> raw) {
        var labels = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        raw.forEach((path, entry) -> labels.computeIfAbsent(entry.name().trim(), k -> new ArrayList<>()).add(path));
        return labels;
    }

    static SynthParameters read(Object project, Class<?> group, String projectName, int trackIndex,
            int deviceIndex, String op, String product, String pluginId) throws ReflectiveOperationException {
        return readExternal(project, group, projectName, trackIndex, deviceIndex, op, product, Objects.requireNonNull(pluginId));
    }

    static SynthParameters readExternal(Object project, Class<?> group, String projectName, int trackIndex,
            int deviceIndex, String op, String product, String pluginId) throws ReflectiveOperationException {
        BitwigFm4.requireProject(project, projectName, op);
        var tracks = new ArrayList<Object>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
        if (trackIndex < 0 || trackIndex >= tracks.size()) throw invalid(op, "Missing arranger track");
        Object track = tracks.get(trackIndex);
        var devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
        if (deviceIndex < 0 || deviceIndex >= devices.size()) throw invalid(op, "Missing main-chain device");
        Object device = invoke(devices.get(deviceIndex), "getTarget");
        var loader = project.getClass().getClassLoader();
        if (!BitwigPluginParameters.isPlugin(loader, device)) throw invalid(op, "Expected external plug-in");
        if (pluginId != null && !matchesPlugin(pluginId, Objects.toString(invoke(device, "OBw"), "")))
            throw invalid(op, "Expected the " + product + " VST3 class ID");

        var atomType = loader.loadClass("com.bitwig.flt.document.core.master.device.VLT");
        var constructor = loader.loadClass("com.bitwig.flt.document.api.document.ApiPluginDeviceParameterAtom")
            .getConstructor(atomType);
        var raw = new TreeMap<String, Raw>();
        var parameters = new HashMap<String, Object>();
        for (String path : BitwigPluginParameters.paths(device)) {
            Object atom = BitwigPluginParameters.parameter(device, path);
            if (!atomType.isInstance(atom)) continue;
            Object parameter = constructor.newInstance(atom);
            String label = Objects.toString(invoke(atom, "aG_"), "").trim();
            double value = ((Number) invoke(parameter, "getValue")).doubleValue();
            if (raw.put(path, new Raw(label, value)) != null) throw invalid(op, "Duplicate parameter path");
            parameters.put(path, parameter);
        }
        return new SynthParameters(invoke(project, "getTarget"), invoke(track, "getTarget"), device,
            raw, parameters, index(raw));
    }

    static List<String> trackNames(Object project, Class<?> group, SynthEdits.Address a)
            throws ReflectiveOperationException {
        var tracks = new ArrayList<Object>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
        var prefix = new ArrayList<String>();
        for (int i = 0; i <= a.track(); i++) prefix.add((String) invoke(tracks.get(i), "getTitle"));
        return prefix;
    }

    void write(String op, BitwigApiFacade facade, Collection<String> guarded, Map<String,Double> edits,
            List<String> sent, java.util.function.Function<String,String> pathFor) throws ReflectiveOperationException {
        for (String path : guarded) {
            Object atom = BitwigPluginParameters.parameter(device, path);
            Object lane = invoke(atom, "xgN");
            if (lane != null && !asList(invoke(invoke(invoke(lane, "eGv"), "Vgr"), "MFM")).isEmpty())
                throw invalid(op, "Arranger automation on " + (raw.containsKey(path) ? raw.get(path).name() : path));
        }
        if (facade.synthWriteBlocked()) throw invalid(op, "Stop playback, recording and automation writing first");
        for (var edit : edits.entrySet()) {
            String path = pathFor.apply(edit.getKey());
            invoke(parameters.get(path), "setValue", new Class<?>[]{Double.class}, edit.getValue());
            sent.add(edit.getKey());
        }
    }

    private static BitwigApiException invalid(String op, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, message);
    }
}
