package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.modifyProject;
import java.util.function.DoubleUnaryOperator;

public final class BitwigDens8 {
    static final String PLUGIN_ID = "vst3:ABCDEF019182FAEB5068417A446E7338";
    private final SynthEdits.Host<State> host;
    private final SynthEdits<Double,State> session;
    private static final double EPSILON = 1e-6;

    public BitwigDens8(BitwigArrangementReader reader, BitwigApiFacade facade) {
        this(new LiveHost(reader, facade), System::nanoTime);
    }

    BitwigDens8(SynthEdits.Host<State> host, java.util.function.LongSupplier clock) {
        this.host = host;
        session = new SynthEdits<>("dens8", host, clock);
    }

    // ParameterList.h and sst ParamMetadata::withOBXFLogScale. Keep ms and Hz
    // stable even when the editor switches to seconds or kHz.
    private static DoubleUnaryOperator logScale(double min, double max, double rolloff) {
        return x -> min + (max - min) * Math.expm1(x * Math.log1p(rolloff)) / rolloff;
    }

    record Spec(String id, String label, String unit, DoubleUnaryOperator convert) {}
    private static Spec time(String id, String label, double min) {
        return new Spec(id, label, "ms", logScale(min, 60000, 900));
    }
    private static Spec percent(String id, String label) {
        return new Spec(id, label, "%", x -> x * 100);
    }

    static final List<Spec> SPECS = List.of(
        new Spec("Osc2Detune", "Osc 2 Detune", "cents", logScale(0.1, 60, 0.001)),
        new Spec("FilterCutoff", "Filter Cutoff", "Hz", x -> 440 * Math.pow(2, (120 * x - 45) / 12)),
        percent("FilterResonance", "Filter Resonance"),
        percent("FilterEnvAmount", "Filter Env Amount"),
        time("FilterEnvAttack", "Filter Env Attack", 1),
        time("FilterEnvDecay", "Filter Env Decay", 1),
        percent("FilterEnvSustain", "Filter Env Sustain"),
        time("FilterEnvRelease", "Filter Env Release", 1),
        time("AmpEnvAttack", "Amp Env Attack", 4),
        time("AmpEnvDecay", "Amp Env Decay", 4),
        percent("AmpEnvSustain", "Amp Env Sustain"),
        time("AmpEnvRelease", "Amp Env Release", 8));

    static final List<Spec> MACROS = List.of(
        percent("M1", "DENS8 M1 Brightness"), percent("M2", "DENS8 M2 Detune"),
        percent("M3", "DENS8 M3 Attack"), percent("M4", "DENS8 M4 Tail"));
    static final Spec EDGE = percent("Dens8Edge", "DENS8 Edge");
    private static final List<Spec> BASE_EDGE = java.util.stream.Stream.concat(SPECS.stream(), java.util.stream.Stream.of(EDGE)).toList();
    private static final List<Spec> ALL_EDGE = java.util.stream.Stream.concat(BASE_EDGE.stream(), MACROS.stream()).toList();
    private static final List<Spec> ALL = java.util.stream.Stream.concat(SPECS.stream(), MACROS.stream()).toList();

    private static void require(boolean condition, String reason) {
        SynthEdits.require("dens8", condition, reason);
    }

    private static List<Spec> controls(Address address, boolean edge) {
        var base = address.includeMacros() ? (edge ? ALL_EDGE : ALL) : (edge ? BASE_EDGE : SPECS);
        if (!address.allParameters()) return base;
        var specs = new ArrayList<>(base);
        SynthFactory.DENS.labels().forEach((id,label) -> {
            if (base.stream().anyMatch(s -> s.id().equals(id))) return;
            specs.add(switch (id) {
                case "Polyphony", "UnisonVoices" -> new Spec(id,label,"voices",x->1+Math.round(x*31));
                case "Osc1Pitch","Osc2Pitch","Transpose" -> new Spec(id,label,"semitones",x->48*x-24);
                case "Tune" -> new Spec(id,label,"cents",x->200*x-100);
                default -> new Spec(id,label,"normalized",x->x);
            });
        });
        return specs;
    }

    record State(Address address, Identity identity, Map<String, Raw> raw, Map<String,String> paths,
                 Map<String,Double> values, Dens8Bridge.View view, boolean edge, String pluginId) implements SynthEdits.Snapshot<Double> {
        public double normalized(String key, Double value) { return value; }
        public boolean matches(String key, Double expected) {
            return values.containsKey(key) && Math.abs(values.get(key) - expected) <= EPSILON;
        }
        public void checkRouting(SynthEdits.Snapshot<Double> other) {
            require(routes(raw).equals(routes(other.raw())), "Macro routing changed. Inspect again.");
        }
        private static Map<String,Raw> routes(Map<String,Raw> raw) {
            var result = new HashMap<String,Raw>();
            raw.forEach((path, r) -> { if (Dens8Bridge.reserved(r.name())) result.put(path, r); });
            return result;
        }
        void check(State now) {
            require(paths.equals(now.paths) && raw.equals(now.raw), "Stale revision. Inspect again.");
        }
        List<Spec> baseSpecs() { return edge ? BASE_EDGE : SPECS; }
        List<Spec> specs() { return controls(address,edge); }
        boolean complete() { return values.size() == specs().size(); }
        public Map<String,Object> response() {
            var entries = new LinkedHashMap<String,Object>();
            var macros = new LinkedHashMap<String,Object>();
            var unsupported = new ArrayList<String>();
            for (Spec spec : specs()) {
                Double x = values.get(spec.id());
                if (x == null) {
                    unsupported.add(spec.id());
                    continue;
                }
                var group = MACROS.contains(spec) ? macros : entries;
                group.put(spec.id(), Map.of("name", spec.label(), "path", paths.get(spec.id()),
                    "normalized", x, "display_value", spec.convert().applyAsDouble(x), "unit", spec.unit()));
            }
            var result = new LinkedHashMap<String,Object>();
            result.putAll(Map.of("project_name", address.project(), "track_index", address.track(),
                "device_index", address.device(), "plugin_id", pluginId, "values", entries,
                "unsupported", unsupported, "editable", complete()));
            result.put("edge_available", values.containsKey(EDGE.id()));
            result.putAll(view.describe());
            if (address.includeMacros()) {
                result.put("macros", macros);
                result.put("macros_available", macros.size() == MACROS.size());
                result.putAll(Dens8Bridge.routes(this));
            }
            return result;
        }
    }

    static State snapshot(Address address, SynthParameters scan) {
        var paths = new LinkedHashMap<String,String>();
        var values = new LinkedHashMap<String,Double>();
        boolean edge = scan.labels().containsKey(EDGE.label());
        for (Spec spec : controls(address,edge)) {
            String path = scan.uniquePath(spec.label());
            if (path == null) continue;
            double x = scan.raw().get(path).value();
            if (x >= 0 && x <= 1) {
                paths.put(spec.id(), path);
                values.put(spec.id(), x);
            }
        }
        var sound = new LinkedHashMap<>(scan.raw());
        sound.remove(scan.uniquePath(Dens8Bridge.VIEW));
        sound.remove(scan.uniquePath(Dens8Bridge.EDITOR));
        return new State(address, new Identity(scan.project(), scan.track(), scan.device()),
            Map.copyOf(sound), paths, values, Dens8Bridge.view(scan), edge, scan.pluginId());
    }

    private record LiveHost(BitwigArrangementReader reader, BitwigApiFacade facade) implements SynthEdits.Host<State> {
        private SynthParameters scan(Object project, Class<?> group, Address a, Identity expected)
                throws ReflectiveOperationException {
            var scan = SynthParameters.read(project, group, a.project(), a.track(), a.device(),
                "dens8", SynthPlugin.DENS8);
            if (expected != null) expected.check(scan.project(), scan.track(), scan.device(), "dens8");
            return scan;
        }
        public State read(Address a, Identity expected) {
            return reader.readProject("dens8_inspect", (project, note, group) ->
                snapshot(a, scan(project, group, a, expected)));
        }
        public void write(State expected, Map<String,Double> edits, List<String> sent) {
            reader.readProject("dens8_edit", (project, note, group) -> modifyProject(project, () -> {
                var scan = scan(project, group, expected.address, expected.identity);
                require(facade.isAudioEngineActive(), "Activate the audio engine first");
                State now = snapshot(expected.address, scan);
                expected.check(now);
                if (edits.containsKey(Dens8Bridge.VIEW)) {
                    require(now.view.equals(expected.view) && now.view.available() && !now.view.busy(),
                        "View changed or busy. Check dens8_get_view.");
                    scan.write("dens8", facade, List.of(now.view.path()), edits, sent, key -> now.view.path());
                    return true;
                }
                var paths = edits.keySet().stream().map(expected.paths::get).toList();
                scan.write("dens8", facade, paths, edits, sent, expected.paths::get);
                return true;
            }));
        }
        public Map<String,Object> audition(State expected, int note, int velocity, int durationMs) {
            var names = reader.readProject("dens8_audition", (project, noteType, group) -> {
                expected.check(snapshot(expected.address, scan(project, group, expected.address, expected.identity)));
                return SynthParameters.trackNames(project, group, expected.address);
            });
            return facade.auditionSynth("DENS8", expected.address, names, note, velocity, durationMs);
        }
    }

    public Map<String,Object> inspect(String project, int track, int device) {
        return inspect(project, track, device, false);
    }

    public synchronized Map<String,Object> inspect(String project, int track, int device, boolean includeMacros) {
        return inspect(project,track,device,includeMacros,false);
    }

    public synchronized Map<String,Object> inspect(String project,int track,int device,boolean includeMacros,boolean all) {
        require(project != null && !project.isBlank() && track >= 0 && device >= 0, "Invalid target");
        State state = host.read(new Address(project, track, device, includeMacros, all), null);
        var result = new LinkedHashMap<>(state.response());
        String target = SynthEdits.id();
        if (all) result.put("step_intervals", SynthFactory.DENS.steps());
        result.put("target_id", target);
        result.put("revision", session.remember(target, state));
        return result;
    }

    public synchronized Map<String,Object> getRoutes(String target) {
        State s = session.latest(target);
        Address a = s.address;
        State current = host.read(new Address(a.project(), a.track(), a.device(), true), s.identity);
        var out = new LinkedHashMap<>(Dens8Bridge.routes(current));
        var levels = new LinkedHashMap<String,Double>();
        for (Spec spec : MACROS)
            if (current.values.containsKey(spec.id())) levels.put(spec.id(), current.values.get(spec.id()));
        out.put("macro_levels", levels);
        out.put("target_id", target);
        return out;
    }

    public synchronized Map<String,Object> getView(String target) {
        var out = session.reread(session.latest(target)).view.describe();
        out.put("target_id", target);
        return out;
    }

    public synchronized Map<String,Object> setView(String target, String mode) {
        int index = Dens8Bridge.MODES.indexOf(mode);
        require(index >= 0, "Expected expert, analog_lab or macros");
        State before = session.reread(session.latest(target));
        require(before.view.available(), "DENS8 v0.6.3 view parameters unavailable");
        require(!before.view.busy(), "Finish preview or editing first");
        boolean changed = before.view.mode() != index;
        if (changed)
            host.write(before, Map.of(Dens8Bridge.VIEW, index / 2.), new ArrayList<>());
        State after = SynthEdits.awaitView("dens8", () -> session.reread(before), current -> {
            before.check(current);
            require(!current.view.busy(), "Finish preview or editing first");
            return current.view.mode() == index && (current.view.state() == index + 1 || current.view.state() == 0);
        });
        var out = after.view.describe();
        out.putAll(Map.of("target_id", target, "previous_view", Dens8Bridge.MODES.get(before.view.mode()),
            "changed", changed, "status", after.view.state() == 0 ? "selected_while_closed" : "verified"));
        return out;
    }

    private static double normalized(Object value) {
        require(value instanceof Number, "Expected a normalized number");
        double x = ((Number)value).doubleValue();
        require(x >= 0 && x <= 1, "Expected a value in [0,1]");
        return x;
    }

    public synchronized Map<String,Object> preset(String target,String revision,String id) {
        State state = session.target(target,revision);
        require(state.address.allParameters(),"Inspect with all_parameters=true first");
        var patch = SynthFactory.patch(id);
        require(patch != null,"Unknown DENS8 preset_id");
        var values = new LinkedHashMap<>(patch);
        values.putIfAbsent("VoiceReassign",0.);
        values.putIfAbsent("Osc2Keytrack",1.);
        var changes = new ArrayList<Map<String,Object>>();
        values.forEach((key,to)-> {
            Double from = state.values.get(key);
            require(from!=null,"Missing "+key);
            double value = quantize(key,to);
            if (Math.abs(from-value)>2*EPSILON)
                changes.add(Map.of("key",key,"from",from,"to",value));
        });
        if (changes.isEmpty()) {
            state.check(session.reread(state));
            return Map.of("status","unchanged","changes",changes);
        }
        return plan(target,revision,changes);
    }

    private static double quantize(String key,double x) {
        Integer steps = SynthFactory.DENS.steps().get(key);
        return steps == null ? x : Math.round(x*steps)/(double)steps;
    }

    public synchronized Map<String,Object> plan(String target, String revision, List<?> rows) {
        State state = session.target(target, revision);
        require(state.complete(), "Incomplete DENS8 mapping");
        require(!rows.isEmpty() && rows.size() <= state.specs().size(), "Supply 1 to " + state.specs().size() + " changes");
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
            if (state.address.allParameters()) to = quantize(key,to);
            require(state.matches(key, from) && Math.abs(state.values.get(key) - to) > 2 * EPSILON,
                "Incorrect from or unchanged to: " + key);
            edits.put(key, to);
            Spec spec = state.specs().stream().filter(s -> s.id().equals(key)).findFirst().orElseThrow();
            preview.add(Map.of("key", key, "from", state.values.get(key), "to", to, "unit", spec.unit(),
                "from_display", spec.convert().applyAsDouble(state.values.get(key)),
                "to_display", spec.convert().applyAsDouble(to)));
        }
        state.check(session.reread(state));
        return Map.of("plan_id", session.plan(target, revision, state, edits),
            "changes", preview, "expires_in_seconds", 300);
    }

    public synchronized Map<String,Object> apply(String plan) { return session.apply(plan); }
    public synchronized Map<String,Object> revert(String change) { return session.revert(change); }

    public synchronized Map<String,Object> audition(String target, String revision,
                                                   int note, int velocity, int durationMs) {
        SynthEdits.checkNote("dens8", note, velocity, durationMs);
        State state = session.target(target, revision);
        require(state.complete(), "Incomplete DENS8 mapping");
        return host.audition(state, note, velocity, durationMs);
    }
}
