package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

// Each instrument owns its own history. Call only under the session lock.
final class SynthEdits<V, S extends SynthEdits.Snapshot<V>> {
    record Address(String project, int track, int device, boolean includeMacros, boolean allParameters) {
        Address(String project, int track, int device, boolean macros) { this(project, track, device, macros, false); }
        Address(String project, int track, int device) { this(project, track, device, false); }
    }
    record Identity(WeakReference<Object> project, WeakReference<Object> track, WeakReference<Object> device) {
        Identity(Object project, Object track, Object device) {
            this(new WeakReference<>(project), new WeakReference<>(track), new WeakReference<>(device));
        }
        void check(Object p, Object t, Object d, String op) {
            require(op, project.refersTo(p) && track.refersTo(t) && device.refersTo(d), "Synth instance changed");
        }
    }

    interface Snapshot<V> {
        Address address();
        Identity identity();
        Map<String, SynthParameters.Raw> raw();
        Map<String, String> paths();
        Map<String, V> values();
        double normalized(String key, V value);
        default boolean matches(String key, V expected) { return expected.equals(values().get(key)); }
        default void checkRouting(Snapshot<V> other) {}
        default void validateRestore(Map<String, V> proposed) {}
        Map<String, Object> response();
    }

    interface Host<S> {
        S read(Address address, Identity expected);
        // Recheck identity, revision and automation inside the host transaction.
        void write(S expected, Map<String, Double> edits, List<String> sent);
        Map<String, Object> audition(S expected, int note, int velocity, int durationMs);
    }

    record Target<S>(S state, String revision) {}
    private record Plan<V,S>(String target, String revision, S before, Map<String,V> edits, long created) {}
    private record Change<V,S>(Plan<V,S> plan, List<String> sent) {}
    private final String op;
    private final Host<S> host;
    private final LongSupplier clock;
    private final Map<String, Target<S>> targets = history();
    private final Map<String, Plan<V,S>> plans = history();
    private final Map<String, Map<String, Object>> receipts = history();
    private final Map<String, Change<V,S>> changes = history();

    SynthEdits(String op, Host<S> host, LongSupplier clock) {
        this.op = op;
        this.host = host;
        this.clock = clock;
    }

    static <K,T> Map<K,T> history() {
        return new LinkedHashMap<>() {
            protected boolean removeEldestEntry(Map.Entry<K,T> eldest) { return size() > 128; }
        };
    }
    static String id() { return UUID.randomUUID().toString(); }
    static void require(String op, boolean ok, String message) {
        if (!ok) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, message);
    }
    private <T> T known(T value) {
        require(op, value != null, "Unknown or expired handle. Inspect again.");
        return value;
    }
    String remember(String target, S state) {
        String revision = id();
        targets.put(target, new Target<>(state, revision));
        return revision;
    }
    static <T> T awaitView(String op, java.util.function.Supplier<T> read,
                           java.util.function.Predicate<T> confirmed) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (true) {
            T observed = read.get();
            if (confirmed.test(observed)) return observed;
            require(op, System.nanoTime() < deadline, "View change unconfirmed. Read " + op + "_get_view again.");
            try {
                Thread.sleep(30);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while verifying view", e);
            }
        }
    }

    S latest(String target) { return known(targets.get(target)).state; }
    S target(String target, String revision) {
        var entry = known(targets.get(target));
        require(op, entry.revision.equals(revision), "Wrong revision");
        return entry.state;
    }
    S reread(S s) { return host.read(s.address(), s.identity()); }

    String plan(String target, String revision, S before, Map<String,V> edits) {
        String plan = id();
        plans.put(plan, new Plan<>(target, revision, before, new LinkedHashMap<>(edits), clock.getAsLong()));
        return plan;
    }

    Map<String,Object> apply(String planId) {
        if (receipts.containsKey(planId)) return receipts.get(planId);
        var p = known(plans.remove(planId));
        require(op, clock.getAsLong() - p.created < TimeUnit.MINUTES.toNanos(5), "Expired plan");
        target(p.target, p.revision);
        var sent = new ArrayList<String>();
        String change = id();
        Map<String,Object> result;
        try {
            var normalized = new LinkedHashMap<String,Double>();
            p.edits.forEach((key, value) -> normalized.put(key, p.before.normalized(key, value)));
            host.write(p.before, normalized, sent);
            S after = reread(p.before);
            p.before.checkRouting(after);
            require(op, after.paths().equals(p.before.paths()) && p.edits.entrySet().stream()
                .allMatch(e -> after.matches(e.getKey(), e.getValue())), "Readback mismatch");
            result = new LinkedHashMap<>(after.response());
            result.putAll(Map.of("status", "verified", "change_id", change, "target_id", p.target,
                "revision", remember(p.target, after)));
            changes.put(change, new Change<>(p, List.copyOf(sent)));
        } catch (RuntimeException failure) {
            if (sent.isEmpty()) throw failure;
            changes.put(change, new Change<>(p, List.copyOf(sent)));
            result = revert(change);
            result.put("status", changes.containsKey(change) ? "rollback_incomplete" : "rolled_back");
            result.put("error", failure.toString());
        }
        receipts.put(planId, result);
        return result;
    }

    Map<String,Object> revert(String changeId) {
        var c = known(changes.get(changeId));
        var p = c.plan;
        var restore = new LinkedHashMap<String,Double>();
        var conflicts = new ArrayList<String>();
        var restored = new ArrayList<String>();
        var remaining = new ArrayList<>(c.sent);
        var result = new LinkedHashMap<String,Object>();
        result.put("change_id", changeId);
        try {
            S now = reread(p.before);
            require(op, now.paths().equals(p.before.paths()), "Mapping changed");
            p.before.checkRouting(now);
            var proposed = new LinkedHashMap<>(now.values());
            for (String key : c.sent.reversed()) {
                V old = p.before.values().get(key);
                if (now.matches(key, old)) continue;
                if (now.matches(key, p.edits.get(key))) {
                    restore.put(key, p.before.raw().get(p.before.paths().get(key)).value());
                    proposed.put(key, old);
                } else conflicts.add(key);
            }
            if (!restore.isEmpty()) {
                now.validateRestore(proposed);
                host.write(now, restore, new ArrayList<>());
            }
            S after = reread(now);
            require(op, after.paths().equals(p.before.paths()), "Mapping changed");
            result.putAll(after.response());
            for (String key : c.sent)
                if (after.matches(key, p.before.values().get(key))) restored.add(key);
            remaining.removeAll(restored);
        } catch (RuntimeException e) {
            result.put("error", e.toString());
        }
        if (remaining.isEmpty()) changes.remove(changeId);
        else changes.put(changeId, new Change<>(p, List.copyOf(remaining)));
        result.put("status", remaining.isEmpty() ? "verified" : "incomplete");
        result.put("restored", restored);
        result.put("conflicts", conflicts);
        result.put("unrestored", remaining);
        return result;
    }

    static void checkNote(String op, int note, int velocity, int durationMs) {
        require(op, note >= 0 && note <= 127 && velocity >= 1 && velocity <= 127
            && durationMs >= 50 && durationMs <= 5000, "Expected MIDI note 0..127, velocity 1..127 and duration 50..5000 ms");
    }
}
