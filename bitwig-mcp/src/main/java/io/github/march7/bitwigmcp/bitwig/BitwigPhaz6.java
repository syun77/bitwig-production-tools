package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import java.nio.file.Path;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Session.*;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Model.PARAMETERS;

public final class BitwigPhaz6 implements Phaz6Session.Host {
    private final BitwigArrangementReader reader;
    private final BitwigApiFacade facade;
    private final BitwigPresetExport presets;

    public BitwigPhaz6(BitwigArrangementReader reader, BitwigApiFacade facade, BitwigPresetExport presets) {
        this.reader = reader;
        this.facade = facade;
        this.presets = presets;
    }

    public State read(Address address, Identity expected) {
        return reader.readProject("phaz6_inspect", (project, note, group) ->
            scan(project, group, address, expected, null, Map.of(), List.of()));
    }

    public void write(State expected, Map<String, Double> edits, List<String> sent) {
        reader.readProject("phaz6_edit", (project, note, group) -> modifyProject(project, () ->
            scan(project, group, expected.address(), expected.identity(), expected, edits, sent)));
    }

    public Map<String, Object> audition(State expected, int note, int velocity, int durationMs) {
        Address a = expected.address();
        var names = reader.readProject("phaz6_audition", (project, noteType, group) -> {
            verify(project, group, expected);
            var tracks = new ArrayList<Object>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            var prefix = new ArrayList<String>();
            for (int i = 0; i <= a.track(); i++) prefix.add((String) invoke(tracks.get(i), "getTitle"));
            return prefix;
        });
        return facade.auditionPhaz6(a, names, note, velocity, durationMs);
    }

    public Map<String, Object> save(State expected, Path path) {
        require(facade.isAudioEngineActive(), "Activate the audio engine first");
        Address a = expected.address();
        return presets.saveDevice(a.project(), a.track(), a.device(), path,
            (project, group) -> verify(project, group, expected));
    }

    private void verify(Object project, Class<?> group, State expected) throws ReflectiveOperationException {
        expected.check(scan(project, group, expected.address(), expected.identity(), null, Map.of(), List.of()));
    }

    private State scan(Object project, Class<?> group, Address address, Identity expected,
            State before, Map<String, Double> edits, List<String> sent) throws ReflectiveOperationException {
        BitwigFm4.requireProject(project, address.project(), "phaz6");
        var tracks = new ArrayList<Object>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
        require(address.track() < tracks.size(), "Missing arranger track");
        Object track = tracks.get(address.track());
        var devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
        require(address.device() < devices.size(), "Missing main-chain device");
        Object wrapper = devices.get(address.device()), device = invoke(wrapper, "getTarget");
        Object p = invoke(project, "getTarget"), t = invoke(track, "getTarget");
        if (expected != null) expected.check(p, t, device);
        var loader = project.getClass().getClassLoader();
        require(BitwigPluginParameters.isPlugin(loader, device), "Expected external plug-in");
        String pluginId = Objects.toString(invoke(device, "OBw"), "");
        require(Phaz6Model.matchesPlugin(pluginId), "Expected the PHAZ6 VST3 class ID");

        var atomType = loader.loadClass("com.bitwig.flt.document.core.master.device.VLT");
        var constructor = loader.loadClass("com.bitwig.flt.document.api.document.ApiPluginDeviceParameterAtom")
            .getConstructor(atomType);
        var raw = new TreeMap<String, Raw>();
        var labels = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        var parameters = new HashMap<String, Object>();
        for (String path : BitwigPluginParameters.paths(device)) {
            Object atom = BitwigPluginParameters.parameter(device, path);
            if (!atomType.isInstance(atom)) continue;
            Object parameter = constructor.newInstance(atom);
            String label = Objects.toString(invoke(atom, "aG_"), "").trim();
            double value = ((Number) invoke(parameter, "getValue")).doubleValue();
            require(raw.put(path, new Raw(label, value)) == null, "Duplicate parameter path");
            labels.computeIfAbsent(label, k -> new ArrayList<>()).add(path);
            parameters.put(path, parameter);
        }
        var paths = new LinkedHashMap<String, String>();
        var values = new LinkedHashMap<String, Integer>();
        PARAMETERS.forEach((key, spec) -> {
            var matches = labels.get(spec.label());
            if (matches == null || matches.size() != 1) return;
            String path = matches.getFirst();
            double value = raw.get(path).value();
            int decoded = spec.decode(value);
            if (!(value >= 0 && value <= 1 && Math.abs(spec.normalized(decoded) - value) < 1e-5)) return;
            paths.put(key, path);
            values.put(key, decoded);
        });
        var state = new State(address, new Identity(p, t, device), raw, paths, values);
        if (before == null) return state;
        before.check(state);
        boolean factory = edits.containsKey(FACTORY);
        if (factory) require(facade.isAudioEngineActive(), "Activate the audio engine first");
        // Bank selection changes the entire voice, including non-FM-LAB DX7 parameters.
        Collection<String> guarded = factory ? parameters.keySet() : edits.keySet().stream().map(paths::get).toList();
        for (String path : guarded) {
            Object atom = BitwigPluginParameters.parameter(device, path);
            Object lane = invoke(atom, "xgN");
            require(lane == null || asList(invoke(invoke(invoke(lane, "eGv"), "Vgr"), "MFM")).isEmpty(),
                "Arranger automation on " + raw.get(path).name());
        }
        require(!facade.phaz6WriteBlocked(), "Stop playback, recording and automation writing first");
        for (var edit : edits.entrySet()) {
            String key = edit.getKey();
            String path = factory ? labels.get(FACTORY).getFirst() : paths.get(key);
            invoke(parameters.get(path), "setValue", new Class<?>[]{Double.class},
                edit.getValue());
            sent.add(key);
        }
        return state;
    }
}
