package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.modifyProject;


public final class BitwigMorph {
    private final SynthEdits.Host<State> host;
    private final SynthEdits<Double,State> session;
    private static final double EPSILON = 1e-6;

    public BitwigMorph(BitwigArrangementReader reader, BitwigApiFacade facade) {
        this(new LiveHost(reader, facade), System::nanoTime);
    }

    BitwigMorph(SynthEdits.Host<State> host, java.util.function.LongSupplier clock) {
        this.host = host;
        session = new SynthEdits<>("morph", host, clock);
    }

    private static void require(boolean condition, String reason) {
        SynthEdits.require("morph", condition, reason);
    }

    // Unique controls, with 100 intervals for Pluck. Labels are checked against the CLAP bundle.
    static final Map<String,String> LABELS = labels();
    private static Map<String,String> labels() {
        var labels = new LinkedHashMap<String,String>();
        for (String osc : List.of("OSC1", "OSC2"))
            for (String name : List.of("Pos", "Fine Tune", "Detune", "Spread", "Pan", "Formant", "Bend"))
                labels.put("Osc" + osc.charAt(3) + name.replace(" ", ""), osc + " " + name);
        labels.put("FilterCutoff", "FLT Freq");
        labels.put("FilterResonance", "FLT Res");
        labels.put("FilterAmount", "FLT Amount");
        for (String name : List.of("Attack", "Decay", "Sustain", "Release")) {
            labels.put("Filter" + name, "FLT " + name);
            labels.put("Amp" + name, "AMP " + name);
        }
        for (int i = 1; i <= 3; i++)
            for (String name : List.of("Rate", "Depth"))
                labels.put("Lfo" + i + name, "LFO" + i + " " + name);
        labels.put("Pluck", "MORPH Pluck");
        labels.put("VowelPos", "Vowel Pos");
        labels.put("VowelQ", "Vowel Q");
        labels.put("VowelMix", "Vowel Mix");
        labels.put("StepGlide", "Step Glide");
        return Collections.unmodifiableMap(labels);
    }

    record State(Address address, Identity identity, Map<String, Raw> raw, Map<String,String> paths,
                 Map<String,Double> values, String pluginId) implements SynthEdits.Snapshot<Double> {
        public double normalized(String key, Double value) { return value; }
        public boolean matches(String key, Double expected) {
            return values.containsKey(key) && Math.abs(values.get(key) - expected) <= EPSILON;
        }
        void check(State now) {
            require(paths.equals(now.paths) && raw.equals(now.raw), "Stale revision. Inspect again.");
        }
        boolean complete() {
            // Earlier bundles omit the whole vowel/glide group and optionally Pluck.
            var group = List.of("VowelPos", "VowelQ", "VowelMix", "StepGlide");
            long found = group.stream().filter(values::containsKey).count();
            if (found != 0 && found != group.size()) return false;
            return LABELS.keySet().stream().allMatch(key ->
                key.equals("Pluck") || group.contains(key) || values.containsKey(key));
        }
        public Map<String,Object> response() {
            var entries = new LinkedHashMap<String,Object>();
            values.forEach((key,value) -> entries.put(key, Map.of("name", LABELS.get(key),
                "path", paths.get(key), "normalized", value)));
            return Map.of("project_name", address.project(), "track_index", address.track(),
                "device_index", address.device(), "plugin_id", pluginId, "values", entries,
                "unsupported", LABELS.keySet().stream().filter(k -> !values.containsKey(k)).toList(),
                "editable", complete());
        }
    }

    static State snapshot(Address address, SynthParameters scan) {
        var paths = new LinkedHashMap<String,String>();
        var values = new LinkedHashMap<String,Double>();
        LABELS.forEach((key,label) -> {
            String path = scan.uniquePath(label);
            if (path == null) return;
            double x = scan.raw().get(path).value();
            if (x >= 0 && x <= 1) {
                paths.put(key, path);
                values.put(key, x);
            }
        });
        return new State(address, new Identity(scan.project(), scan.track(), scan.device()),
            Map.copyOf(scan.raw()), paths, values, scan.pluginId());
    }

    private record LiveHost(BitwigArrangementReader reader, BitwigApiFacade facade) implements SynthEdits.Host<State> {
        private SynthParameters scan(Object project, Class<?> group, Address a, Identity expected)
                throws ReflectiveOperationException {
            var scan = SynthParameters.read(project, group, a.project(), a.track(), a.device(),
                "morph", SynthPlugin.MORPH);
            if (expected != null) expected.check(scan.project(), scan.track(), scan.device(), "morph");
            return scan;
        }
        public State read(Address a, Identity expected) {
            return reader.readProject("morph_inspect", (project, note, group) ->
                snapshot(a, scan(project, group, a, expected)));
        }
        public void write(State expected, Map<String,Double> edits, List<String> sent) {
            reader.readProject("morph_edit", (project, note, group) -> modifyProject(project, () -> {
                var scan = scan(project, group, expected.address, expected.identity);
                require(facade.isAudioEngineActive(), "Activate the audio engine first");
                State now = snapshot(expected.address, scan);
                expected.check(now);
                var paths = edits.keySet().stream().map(expected.paths::get).toList();
                scan.write("morph", facade, paths, edits, sent, expected.paths::get);
                return true;
            }));
        }
        public Map<String,Object> audition(State expected, int note, int velocity, int durationMs) {
            var names = reader.readProject("morph_audition", (project, noteType, group) -> {
                expected.check(snapshot(expected.address, scan(project, group, expected.address, expected.identity)));
                return SynthParameters.trackNames(project, group, expected.address);
            });
            return facade.auditionSynth("MORPH", expected.address, names, note, velocity, durationMs);
        }
    }

    public synchronized Map<String,Object> inspect(String project, int track, int device) {
        require(project != null && !project.isBlank() && track >= 0 && device >= 0, "Invalid target");
        State state = host.read(new Address(project, track, device), null);
        var result = new LinkedHashMap<>(state.response());
        String target = SynthEdits.id();
        result.put("target_id", target);
        result.put("revision", session.remember(target, state));
        return result;
    }

    private static double normalized(Object value) {
        require(value instanceof Number, "Expected a normalized number");
        double x = ((Number)value).doubleValue();
        require(x >= 0 && x <= 1, "Expected a value in [0,1]");
        return x;
    }

    public synchronized Map<String,Object> plan(String target, String revision, List<?> rows) {
        State state = session.target(target, revision);
        require(state.complete(), "Incomplete MORPH mapping");
        require(!rows.isEmpty() && rows.size() <= LABELS.size(), "Supply 1 to " + LABELS.size() + " changes");
        var edits = new LinkedHashMap<String,Double>();
        var preview = new ArrayList<Map<String,Object>>();
        for (Object item : rows) {
            require(item instanceof Map<?,?>, "Expected a change object");
            var row = (Map<?,?>)item;
            require(row.keySet().equals(Set.of("key","from","to")) && row.get("key") instanceof String,
                "Expected key, from and to");
            String key = (String)row.get("key");
            require(state.values.containsKey(key) && !edits.containsKey(key), "Invalid or duplicate key: " + key);
            double from = normalized(row.get("from")), to = normalized(row.get("to"));
            if (key.equals("Pluck")) to = Math.round(to * 100) / 100.;
            require(state.matches(key, from) && Math.abs(state.values.get(key) - to) > 2 * EPSILON,
                "Incorrect from or unchanged to: " + key);
            edits.put(key, to);
            preview.add(Map.of("key", key, "from", state.values.get(key), "to", to));
        }
        state.check(session.reread(state));
        return Map.of("plan_id", session.plan(target, revision, state, edits),
            "changes", preview, "expires_in_seconds", 300);
    }

    public synchronized Map<String,Object> apply(String plan) { return session.apply(plan); }
    public synchronized Map<String,Object> revert(String change) { return session.revert(change); }

    public synchronized Map<String,Object> audition(String target, String revision,
                                                   int note, int velocity, int durationMs) {
        SynthEdits.checkNote("morph", note, velocity, durationMs);
        State state = session.target(target, revision);
        require(state.complete(), "Incomplete MORPH mapping");
        return host.audition(state, note, velocity, durationMs);
    }
}
