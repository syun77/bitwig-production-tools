package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.nio.file.InvalidPathException;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static io.github.march7.bitwigmcp.bitwig.Phaz6Model.*;

public final class Phaz6Session {
    static final String FACTORY = "PHAZ6 Factory Request";
    record Address(String project, int track, int device) {}
    record Identity(WeakReference<Object> project, WeakReference<Object> track, WeakReference<Object> device) {
        Identity(Object project, Object track, Object device) {
            this(new WeakReference<>(project), new WeakReference<>(track), new WeakReference<>(device));
        }
        void check(Object p, Object t, Object d) {
            require(project.refersTo(p) && track.refersTo(t) && device.refersTo(d), "PHAZ6 instance changed");
        }
    }
    record Raw(String name, double value) {}
    record State(Address address, Identity identity, Map<String, Raw> raw, Map<String, String> paths,
                 Map<String, Integer> values) {
        void check(State current) {
            require(paths.equals(current.paths) && raw.equals(current.raw), "Stale revision. Inspect again.");
        }
    }
    interface Host {
        State read(Address address, Identity expected);
        Map<String, Object> audition(State expected, int note, int velocity, int durationMs);
        Map<String, Object> save(State expected, Path path);
        // Revalidate the full state before writing. Record only successfully sent keys.
        void write(State expected, Map<String, Double> edits, List<String> sent);
    }

    private record Selection(State before, State after, String restoreId, Phaz6Catalog.Voice voice) {}
    private final Map<Address, Selection> selections = history();
    private record Target(State state, String revision) {}
    private record Plan(String target, State before, Map<String, Integer> edits, long created) {}
    private record Change(Plan plan, List<String> sent) {}
    private final Host host;
    private final Map<String, Target> targets = history();
    private final Map<String, Plan> plans = history();
    private final Map<String, Map<String, Object>> receipts = history();
    private final Map<String, Change> changes = history();

    private static <K, T> Map<K, T> history() {
        return new LinkedHashMap<>() {
            protected boolean removeEldestEntry(Map.Entry<K, T> eldest) { return size() > 128; }
        };
    }
    public Phaz6Session(Host host) { this.host = host; }
    private static String id() { return UUID.randomUUID().toString(); }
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
        String target = id(), revision = id();
        targets.put(target, new Target(s, revision));
        var missing = new LinkedHashSet<>(PARAMETERS.keySet());
        missing.removeAll(s.values.keySet());
        var result = new LinkedHashMap<String, Object>();
        result.put("factory_available", s.raw.values().stream().anyMatch(r -> FACTORY.equals(r.name)));
        Selection selected = selections.get(s.address);
        if (selected != null && selected.after.identity.device.get() == s.identity.device.get()
                && selected.after.raw.equals(s.raw)) {
            result.put("preset", selected.voice.info());
            result.put("restore_id", selected.restoreId);
        }
        result.putAll(Map.of("target_id", target, "revision", revision, "values", s.values,
            "paths", s.paths, "unsupported", missing, "editable", missing.isEmpty(),
            "routing", s.values.containsKey("algorithm") ? routing(s.values.get("algorithm")) : List.of()));
        return result;
    }

    private State current(String target, String revision) {
        Target t = known(targets.get(target));
        require(t.revision.equals(revision), "Wrong revision");
        State s = t.state;
        require(s.values.keySet().equals(PARAMETERS.keySet()), "Incomplete PHAZ6 mapping");
        s.check(reread(s));
        return s;
    }

    public static Map<String, Object> search(String query, String bank, String category, int offset, int limit) {
        return Phaz6Catalog.search(query, bank, category, offset, limit);
    }

    // Bitwig delivers VST parameter notifications asynchronously. Never wait on its document thread.
    private State request(State before, int command, Map<String, Integer> expected) {
        var controls = before.raw.entrySet().stream().filter(e -> FACTORY.equals(e.getValue().name)).toList();
        require(controls.size() == 1, "Install PHAZ6 VST3 0.8.0 and rescan plug-ins");
        var control = controls.getFirst();
        require(control.getValue().value == 0, "Pending PHAZ6 factory request");
        host.write(before, Map.of(FACTORY, (double) command / Phaz6Catalog.RESTORE), new ArrayList<>());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        do {
            try {
                Thread.sleep(60);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, "phaz6", "Interrupted. Inspect before retrying.");
            }
            State observed = reread(before);
            require(before.paths.equals(observed.paths), "Parameter mapping changed");
            if (observed.raw.get(control.getKey()).value == 0 && observed.values.equals(expected)) return observed;
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, "phaz6", "Factory request not verified. Inspect before retrying.");
    }

    public synchronized Map<String, Object> select(String target, String revision, String presetId) {
        var voice = Phaz6Catalog.VOICES.get(presetId);
        require(voice != null, "Unknown factory preset_id. Search again.");
        State before = current(target, revision);
        State after = request(before, voice.request(), voice.values());
        String next = id(), restore = id();
        targets.put(target, new Target(after, next));
        selections.put(before.address, new Selection(before, after, restore, voice));
        return Map.of("status", "verified", "target_id", target, "revision", next, "preset", voice.info(),
            "restore_id", restore, "values", after.values);
    }

    public synchronized Map<String, Object> restore(String target, String revision, String restoreId) {
        State now = current(target, revision);
        Selection selection = known(selections.get(now.address));
        require(selection.restoreId.equals(restoreId)
            && selection.after.identity.device.get() == now.identity.device.get(), "Expired factory restore_id");
        selection.after.check(now);
        State restored = request(now, Phaz6Catalog.RESTORE, selection.before.values);
        selections.remove(now.address);
        String next = id();
        targets.put(target, new Target(restored, next));
        return Map.of("status", "verified", "target_id", target, "revision", next, "values", restored.values);
    }

    public synchronized Map<String, Object> audition(String target, String revision, int note, int velocity, int durationMs) {
        require(note >= 0 && note <= 127 && velocity >= 1 && velocity <= 127
            && durationMs >= 50 && durationMs <= 5000, "Expected MIDI note 0..127, velocity 1..127 and duration 50..5000 ms");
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
        Target t = known(targets.get(target));
        require(t.revision.equals(revision), "Wrong revision");
        State s = t.state;
        require(s.values.keySet().equals(PARAMETERS.keySet()), "Incomplete PHAZ6 mapping");
        require(!rows.isEmpty() && rows.size() <= PARAMETERS.size(), "Supply 1 to 86 edits");
        var edits = new LinkedHashMap<String, Integer>();
        for (Object item : rows) {
            require(item instanceof Map<?, ?>, "Expected a change object");
            var row = (Map<?, ?>) item;
            require(row.keySet().equals(Set.of("key", "from", "to")) && row.get("key") instanceof String,
                "Expected key, from and to");
            String key = (String) row.get("key");
            Parameter p = PARAMETERS.get(key);
            require(p != null && !edits.containsKey(key), "Unknown or duplicate key: " + key);
            require(s.values.get(key).equals(row.get("from")), "Incorrect integer from: " + key);
            require(row.get("to") instanceof Integer v && v >= p.min() && v <= p.max()
                && !v.equals(row.get("from")), "Invalid or unchanged integer to: " + key);
            edits.put(key, (Integer) row.get("to"));
        }
        s.check(reread(s));
        String plan = id();
        plans.put(plan, new Plan(target, s, edits, System.nanoTime()));
        return Map.of("plan_id", plan, "changes", rows, "expires_in_seconds", 300,
            "routing", routing(edits.getOrDefault("algorithm", s.values.get("algorithm"))),
            "warnings", edits.containsKey("algorithm") ? List.of("Operator roles may change") : List.of());
    }

    public synchronized Map<String, Object> apply(String planId) {
        if (receipts.containsKey(planId)) return receipts.get(planId);
        Plan p = known(plans.remove(planId));
        require(System.nanoTime() - p.created < TimeUnit.MINUTES.toNanos(5), "Expired plan");
        var sent = new ArrayList<String>();
        String change = id();
        Map<String, Object> result;
        try {
            var normalized = new LinkedHashMap<String, Double>();
            p.edits.forEach((key, value) -> normalized.put(key, PARAMETERS.get(key).normalized(value)));
            host.write(p.before, normalized, sent);
            State after = reread(p.before);
            require(p.edits.entrySet().stream().allMatch(e -> e.getValue().equals(after.values.get(e.getKey()))),
                "Readback mismatch");
            String revision = id();
            targets.put(p.target, new Target(after, revision));
            changes.put(change, new Change(p, List.copyOf(sent)));
            result = Map.of("status", "verified", "change_id", change, "target_id", p.target,
                "revision", revision, "values", after.values);
        } catch (RuntimeException failure) {
            if (sent.isEmpty()) throw failure;
            changes.put(change, new Change(p, List.copyOf(sent)));
            result = new LinkedHashMap<>(revert(change));
            result.put("status", changes.containsKey(change) ? "rollback_incomplete" : "rolled_back");
            result.put("error", failure.toString());
        }
        receipts.put(planId, result);
        return result;
    }

    public synchronized Map<String, Object> revert(String changeId) {
        Change c = known(changes.get(changeId));
        Plan p = c.plan;
        var restore = new LinkedHashMap<String, Double>();
        var conflicts = new ArrayList<String>();
        var restored = new ArrayList<String>();
        var remaining = new ArrayList<>(c.sent);
        var result = new LinkedHashMap<String, Object>();
        result.put("change_id", changeId);
        try {
            State now = reread(p.before);
            require(now.paths.equals(p.before.paths), "Mapping changed");
            for (String key : c.sent.reversed()) {
                Integer value = now.values.get(key), old = p.before.values.get(key);
                if (old.equals(value)) continue;
                // Preserve the exact host value, including float-to-double expansion on load.
                if (p.edits.get(key).equals(value)) restore.put(key, p.before.raw.get(p.before.paths.get(key)).value());
                else conflicts.add(key);
            }
            if (!restore.isEmpty()) host.write(now, restore, new ArrayList<>());
            State after = reread(now);
            result.put("values", after.values);
            for (String key : c.sent) {
                if (p.before.values.get(key).equals(after.values.get(key))) restored.add(key);
            }
            remaining.removeAll(restored);
        } catch (RuntimeException e) {
            result.put("error", e.toString());
        }
        if (remaining.isEmpty()) changes.remove(changeId);
        else changes.put(changeId, new Change(p, List.copyOf(remaining)));
        result.put("status", remaining.isEmpty() ? "verified" : "incomplete");
        result.put("restored", restored);
        result.put("conflicts", conflicts);
        result.put("unrestored", remaining);
        return result;
    }
}
