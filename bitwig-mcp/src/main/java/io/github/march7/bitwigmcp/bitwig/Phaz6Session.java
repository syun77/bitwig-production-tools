package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import static io.github.march7.bitwigmcp.bitwig.SynthEdits.id;
import java.nio.file.Path;
import java.nio.file.InvalidPathException;
import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import java.util.concurrent.TimeUnit;

import static io.github.march7.bitwigmcp.bitwig.Phaz6Model.*;

public final class Phaz6Session {
    static final String FACTORY = "PHAZ6 Factory Request";
    static final String VIEW = "PHAZ6 Expert View";
    record View(String path, boolean expert) {}
    record State(Address address, Identity identity, Map<String, Raw> raw, Map<String, String> paths,
                 Map<String, Integer> values, View view, String pluginId) implements SynthEdits.Snapshot<Integer> {
        public double normalized(String key, Integer value) { return Phaz6Macros.ALL.get(key).normalized(value); }
        public void validateRestore(Map<String,Integer> proposed) { Phaz6Macros.validate(proposed); }
        public Map<String,Object> response() {
            var result = new LinkedHashMap<String,Object>();
            result.put("values", Phaz6Macros.base(values));
            if (Phaz6Macros.available(values)) result.put("macros", Phaz6Macros.describe(values));
            return result;
        }

        void check(State current) {
            require(paths.equals(current.paths) && raw.equals(current.raw), "Stale revision. Inspect again.");
        }
    }
    interface Host extends SynthEdits.Host<State> {
        Map<String, Object> save(State expected, Path path);
    }

    private record Selection(State before, State after, String restoreId, Phaz6Catalog.Voice voice) {}
    private final Map<Address, Selection> selections = SynthEdits.history();
    private final Host host;
    private final SynthEdits<Integer,State> session;

    public Phaz6Session(Host host) {
        this.host = host;
        session = new SynthEdits<>("phaz6", host, System::nanoTime);
    }
    static void require(boolean ok, String reason) {
        if (!ok) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "phaz6", reason);
    }
    private static <T> T known(T value) {
        require(value != null, "Unknown or expired handle. Inspect again.");
        return value;
    }
    private State reread(State s) { return host.read(s.address, s.identity); }

    public synchronized Map<String, Object> inspect(String project, int track, int device) {
        require(project != null && !project.isBlank() && track >= 0 && device >= 0, "Invalid target");
        State s = host.read(new Address(project, track, device), null);
        String target = id(), revision = session.remember(target, s);
        var missing = new LinkedHashSet<>(PARAMETERS.keySet());
        missing.removeAll(s.values.keySet());
        var result = new LinkedHashMap<String, Object>();
        boolean available = Phaz6Macros.available(s.values);
        result.put("plugin_id", s.pluginId());
        result.put("macros_available", available);
        if (available) {
            result.put("macros", Phaz6Macros.describe(s.values));
            result.put("macro_names", Phaz6Macros.NAMES.subList(1,Phaz6Macros.NAMES.size()));
            result.put("macro_targets", Phaz6Macros.TARGETS);
        }
        result.put("view_available", s.view != null);
        if (s.view != null) result.put("view", mode(s));
        result.put("factory_available", s.raw.values().stream().anyMatch(r -> FACTORY.equals(r.name())));
        Selection selected = selections.get(s.address);
        if (selected != null && selected.after.identity.device().get() == s.identity.device().get()
                && selected.after.raw.equals(s.raw)) {
            result.put("preset", selected.voice.info());
            result.put("restore_id", selected.restoreId);
        }
        result.putAll(Map.of("target_id", target, "revision", revision, "values", Phaz6Macros.base(s.values),
            "paths", s.paths, "unsupported", missing, "editable", missing.isEmpty(),
            "routing", s.values.containsKey("algorithm") ? routing(s.values.get("algorithm")) : List.of()));
        return result;
    }

    private static String mode(State state) {
        require(state.view != null, "PHAZ6 0.9.4 or later required. Check that the device has loaded.");
        return state.view.expert ? "expert" : "fm_lab";
    }

    public synchronized Map<String, Object> getView(String target) {
        State now = reread(session.latest(target));
        return Map.of("target_id", target, "view", mode(now));
    }

    public synchronized Map<String, Object> setView(String target, String view) {
        require("fm_lab".equals(view) || "expert".equals(view), "Expected fm_lab or expert");
        State before = reread(session.latest(target));
        String previous = mode(before);
        if (!previous.equals(view)) {
            host.write(before, Map.of(VIEW, view.equals("expert") ? 1.0 : 0.0), new ArrayList<>());
            SynthEdits.awaitView("phaz6", () -> reread(before), observed -> mode(observed).equals(view));
        }
        return Map.of("target_id", target, "view", view, "previous_view", previous,
            "changed", !previous.equals(view), "status", "verified");
    }

    private State current(String target, String revision) {
        State s = session.target(target, revision);
        require(s.values.keySet().containsAll(PARAMETERS.keySet()), "Incomplete PHAZ6 mapping");
        s.check(reread(s));
        return s;
    }

    public static Map<String, Object> search(String query, String bank, String category, int offset, int limit) {
        return Phaz6Catalog.search(query, bank, category, offset, limit);
    }

    // Bitwig delivers VST parameter notifications asynchronously. Never wait on its document thread.
    private State request(State before, int command, Map<String, Integer> expected, State restoreTarget) {
        var controls = before.raw.entrySet().stream().filter(e -> FACTORY.equals(e.getValue().name())).toList();
        require(controls.size() == 1, "Install PHAZ6 CLAP or VST3 0.8.0 or later and rescan plug-ins");
        var control = controls.getFirst();
        require(control.getValue().value() == 0, "Pending PHAZ6 factory request");
        var commandValue = Map.of(FACTORY, (double) command / Phaz6Catalog.RESTORE);
        host.write(before, commandValue, new ArrayList<>());
        long started = System.nanoTime();
        long deadline = started + TimeUnit.SECONDS.toNanos(4);
        long stableSince = 0;
        State last = null;
        boolean retried = false;
        String detail = "waiting for the plug-in";
        do {
            try {
                Thread.sleep(60);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, "phaz6", "Interrupted. Inspect before retrying.");
            }
            State observed = reread(before);
            require(before.paths.equals(observed.paths), "Parameter mapping changed");
            long now = System.nanoTime();
            boolean idle = observed.raw.get(control.getKey()).value() == 0;
            // The DX7 bank does not store the factory FX table. The plug-in supplies Pluck.
            var comparison = expected;
            if (restoreTarget == null && observed.values.containsKey("pluck")) {
                comparison = new LinkedHashMap<>(expected);
                comparison.put("pluck", observed.values.get("pluck"));
            }
            boolean match = idle && observed.values.equals(comparison)
                && (restoreTarget == null || sameHostValues(restoreTarget, observed));
            // A single read can reflect a transient host update. Wait for the entire
            // snapshot to settle, including the non-FM-LAB parameters.
            if (last == null || !observed.raw.equals(last.raw)) stableSince = now;
            last = observed;
            if (match && now - stableSince >= TimeUnit.MILLISECONDS.toNanos(360)) return observed;
            boolean unchanged = before.raw.equals(observed.raw);
            detail = !idle ? "request still pending" : unchanged ? "original state still active"
                : match ? "values not stable" : "unexpected parameter values";
            // Retry once only when every public value has returned to the exact
            // pre-command snapshot. host.write rechecks identity and automation.
            if (!retried && !match && idle && unchanged
                    && now - started >= TimeUnit.MILLISECONDS.toNanos(950)
                    && now - stableSince >= TimeUnit.MILLISECONDS.toNanos(360)) {
                host.write(before, commandValue, new ArrayList<>());
                retried = true;
                last = null;
            }
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, "phaz6",
            "Factory request not verified (" + detail + ", retried=" + retried + "). Inspect before retrying.");
    }

    private static boolean sameHostValues(State expected, State actual) {
        if (!expected.raw.keySet().equals(actual.raw.keySet())) return false;
        for (var entry : expected.raw.entrySet()) {
            Raw value = actual.raw.get(entry.getKey()), old = entry.getValue();
            if (!value.name().equals(old.name()) || !(Math.abs(value.value() - old.value()) < 1e-6)) return false;
        }
        return true;
    }

    public synchronized Map<String, Object> select(String target, String revision, String presetId) {
        var voice = Phaz6Catalog.VOICES.get(presetId);
        require(voice != null, "Unknown factory preset_id. Search again.");
        State before = current(target, revision);
        Selection active = selections.get(before.address);
        if (active != null && active.voice == voice && active.after.identity.device().get() == before.identity.device().get()
                && active.after.raw.equals(before.raw)) {
            return Map.of("status", "verified", "target_id", target, "revision", revision, "preset", voice.info(),
                "restore_id", active.restoreId, "values", Phaz6Macros.base(before.values));
        }
        State after = request(before, voice.request(), Phaz6Macros.factory(voice.values(), before.values), null);
        String next = session.remember(target, after), restore = id();
        selections.put(before.address, new Selection(before, after, restore, voice));
        return Map.of("status", "verified", "target_id", target, "revision", next, "preset", voice.info(),
            "restore_id", restore, "values", Phaz6Macros.base(after.values));
    }

    public synchronized Map<String, Object> restore(String target, String revision, String restoreId) {
        State now = current(target, revision);
        Selection selection = known(selections.get(now.address));
        require(selection.restoreId.equals(restoreId)
            && selection.after.identity.device().get() == now.identity.device().get(), "Expired factory restore_id");
        selection.after.check(now);
        State restored = request(now, Phaz6Catalog.RESTORE, selection.before.values, selection.before);
        selections.remove(now.address);
        String next = session.remember(target, restored);
        return Map.of("status", "verified", "target_id", target, "revision", next, "values", Phaz6Macros.base(restored.values));
    }

    public synchronized Map<String, Object> audition(String target, String revision, int note, int velocity, int durationMs) {
        SynthEdits.checkNote("phaz6", note, velocity, durationMs);
        return host.audition(current(target, revision), note, velocity, durationMs);
    }

    public synchronized Map<String, Object> save(String target, String revision, String output) {
        try {
            Path path = Path.of(output);
            require(path.isAbsolute() && path.getFileName() != null
                && path.getFileName().toString().matches("(?i).+\\.bwpreset"), "Expected an absolute .bwpreset path");
            return host.save(current(target, revision), path);
        } catch (InvalidPathException e) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "phaz6_save_preset", "Invalid output_path");
        }
    }

    public synchronized Map<String, Object> plan(String target, String revision, List<?> rows) {
        State s = session.target(target, revision);
        require(s.values.keySet().containsAll(PARAMETERS.keySet()), "Incomplete PHAZ6 mapping");
        require(!rows.isEmpty() && rows.size() <= Phaz6Macros.ALL.size(), "Supply 1 to 127 edits");
        var edits = new LinkedHashMap<String, Integer>();
        for (Object item : rows) {
            require(item instanceof Map<?, ?>, "Expected a change object");
            var row = (Map<?, ?>) item;
            require(row.keySet().equals(Set.of("key", "from", "to")) && row.get("key") instanceof String,
                "Expected key, from and to");
            String key = (String) row.get("key");
            require(s.values.containsKey(key) && Phaz6Macros.ALL.containsKey(key) && !edits.containsKey(key),
                "Unknown or duplicate key: " + key);
            require(PARAMETERS.containsKey(key) || key.equals("pluck") || Phaz6Macros.available(s.values), "Requires PHAZ6 0.9.0");
            int from = Phaz6Macros.encode(key, row.get("from"));
            int to = Phaz6Macros.encode(key, row.get("to"));
            require(s.values.get(key) == from && from != to, "Incorrect from or unchanged to: " + key);
            edits.put(key, to);
        }
        var proposed = new LinkedHashMap<>(s.values);
        proposed.putAll(edits);
        Phaz6Macros.validate(proposed);
        // Apply assignment changes before raising amounts. Revert uses reverse order.
        var amounts = edits.keySet().stream().filter(k -> k.endsWith(".value")).toList();
        for (String key : amounts) edits.put(key, edits.remove(key));
        s.check(reread(s));
        String plan = session.plan(target, revision, s, edits);
        return Map.of("plan_id", plan, "changes", rows, "expires_in_seconds", 300,
            "routing", routing(edits.getOrDefault("algorithm", s.values.get("algorithm"))),
            "warnings", edits.containsKey("algorithm") ? List.of("Operator roles may change") : List.of());
    }

    public synchronized Map<String, Object> apply(String planId) {
        return session.apply(planId);
    }

    public synchronized Map<String, Object> revert(String changeId) {
        return session.revert(changeId);
    }
}
