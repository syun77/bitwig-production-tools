package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import java.nio.file.Path;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Session.*;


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
            return SynthParameters.trackNames(project, group, a);
        });
        return facade.auditionSynth("PHAZ6", a, names, note, velocity, durationMs);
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
        var scan = SynthParameters.read(project, group, address.project(), address.track(), address.device(),
            "phaz6", SynthPlugin.PHAZ6);
        Object device = scan.device();
        var identity = new Identity(scan.project(), scan.track(), device);
        if (expected != null) expected.check(scan.project(), scan.track(), device, "phaz6");
        var raw = scan.raw();
        var paths = new LinkedHashMap<String, String>();
        var values = new LinkedHashMap<String, Integer>();
        Phaz6Macros.ALL.forEach((key, spec) -> {
            String path = scan.uniquePath(spec.label());
            if (path == null) return;
            double value = raw.get(path).value();
            int decoded = spec.decode(value);
            if (!(value >= 0 && value <= 1 && Math.abs(spec.normalized(decoded) - value) < 1e-5)) return;
            paths.put(key, path);
            values.put(key, decoded);
        });
        // Keep UI-only changes out of voice revisions, factory comparisons and rollback.
        View view = null;
        String viewPath = scan.uniquePath(VIEW);
        if (viewPath != null) {
            String path = viewPath;
            double value = raw.remove(path).value();
            if (value == 0 || value == 1) view = new View(path, value == 1);
        }
        var state = new State(address, identity, raw, paths, values, view, scan.pluginId());
        if (before == null) return state;
        before.check(state);
        boolean switching = edits.containsKey(VIEW);
        if (switching) {
            require(edits.size() == 1 && view != null && view.equals(before.view()), "View changed. Read it again.");
            require(facade.isAudioEngineActive(), "Activate the audio engine first");
        }
        boolean factory = edits.containsKey(FACTORY);
        if (factory) require(facade.isAudioEngineActive(), "Activate the audio engine first");
        // Bank selection changes the entire voice, including non-FM-LAB DX7 parameters.
        Collection<String> guarded = factory ? raw.keySet() : switching ? List.of(view.path()) : edits.keySet().stream().map(paths::get).toList();
        scan.write("phaz6", facade, guarded, edits, sent,
            key -> factory ? scan.uniquePath(FACTORY) : switching ? viewPath : paths.get(key));
        return state;
    }
}
