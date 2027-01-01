package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.SynthTool;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.mockito.Mockito.mock;
import io.github.march7.bitwigmcp.bitwig.BitwigDens8.State;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Dens8EditsTest {
    static final String RELEASE = "AmpEnvRelease";
    static class Fake implements SynthEdits.Host<State> {
        Object device = new Object();
        Map<String,Raw> raw = new LinkedHashMap<>();
        List<String> writes = new ArrayList<>();
        int failAt = -1;
        Fake() {
            for (var spec : BitwigDens8.SPECS) raw.put(spec.id(), new Raw(spec.label(), .5));
            raw.put("other", new Raw("Unison", 0));
        }
        void set(String key, double x) { raw.put(key, new Raw(raw.get(key).name(), x)); }
        public State read(Address a, Identity expected) {
            if (expected != null) expected.check(this, this, device, "dens8");
            return BitwigDens8.snapshot(a, new SynthParameters(this, this, device, raw, Map.of(), SynthParameters.index(raw), BitwigDens8.PLUGIN_ID));
        }
        public void write(State s, Map<String,Double> edits, List<String> sent) {
            s.check(read(s.address(), s.identity()));
            edits.forEach((key,x) -> {
                if (writes.size() == failAt) {
                    failAt = -1;
                    throw new IllegalStateException("interrupted");
                }
                writes.add(key);
                if (key.equals(Dens8Bridge.VIEW)) {
                    set("view", x);
                    if (raw.get("editor").value() != 0) set("editor", (2 * x + 1) / 5);
                } else set(s.paths().get(key), x.floatValue());
                sent.add(key);
            });
        }
        public Map<String,Object> audition(State s, int n, int v, int ms) {
            s.check(read(s.address(), s.identity()));
            return Map.of("note", n, "velocity", v, "duration_ms", ms, "status", "note_off_sent");
        }
    }
    long clock;
    final Fake host = new Fake();
    final BitwigDens8 session = new BitwigDens8(host, () -> clock);
    final Map<String,Object> initial = session.inspect("Test", 0, 0);
    final String target = (String)initial.get("target_id"), rev = (String)initial.get("revision");
    Map<String,Object> edit(String key) { return Map.of("key", key, "from", .5, "to", .31); }
    String plan(String... keys) {
        return (String)session.plan(target, rev, Arrays.stream(keys).map(this::edit).toList()).get("plan_id");
    }

    @Test void releaseRoundTrip() {
        var before = Map.copyOf(host.raw);
        String id = plan(RELEASE);
        assertEquals(before, host.raw);
        var after = session.apply(id);
        assertEquals("verified", after.get("status"));
        assertEquals(after, session.apply(id));
        assertEquals(List.of(RELEASE), host.writes);
        assertEquals(.31, host.raw.get(RELEASE).value(), 1e-6);
        assertThrows(BitwigApiException.class, () -> session.audition(target, rev, 60, 80, 600));
        assertEquals("note_off_sent", session.audition(target, (String)after.get("revision"), 60, 80, 600).get("status"));
        assertEquals("verified", session.revert((String)after.get("change_id")).get("status"));
        assertEquals(before, host.raw);
    }

    @Test void allControlsRestoreInReverseOrder() {
        var before = Map.copyOf(host.raw);
        var keys = BitwigDens8.SPECS.stream().map(BitwigDens8.Spec::id).toList();
        var applied = session.apply(plan(keys.toArray(String[]::new)));
        assertEquals(keys, host.writes);
        assertEquals("verified", session.revert((String)applied.get("change_id")).get("status"));
        assertEquals(keys.reversed(), host.writes.subList(12, 24));
        assertEquals(before, host.raw);
    }

    @Test void expiredAndStalePlansNeverWrite() {
        String expired = plan(RELEASE);
        clock = TimeUnit.MINUTES.toNanos(5);
        assertThrows(BitwigApiException.class, () -> session.apply(expired));
        String stale = plan(RELEASE);
        host.set("other", .2);
        assertThrows(BitwigApiException.class, () -> session.apply(stale));
        assertThrows(BitwigApiException.class, () -> plan(RELEASE));
        assertTrue(host.writes.isEmpty());
    }

    @Test void replacementBlocksEditAuditionAndRestore() {
        String stale = plan(RELEASE);
        Object original = host.device;
        host.device = new Object();
        assertThrows(BitwigApiException.class, () -> session.apply(stale));
        assertThrows(BitwigApiException.class, () -> session.audition(target, rev, 60, 80, 600));
        host.device = original;
        var result = session.apply(plan(RELEASE));
        host.device = new Object();
        var reverted = session.revert((String)result.get("change_id"));
        assertEquals("incomplete", reverted.get("status"));
        assertEquals(List.of(RELEASE), reverted.get("unrestored"));
        assertEquals(List.of(RELEASE), host.writes);
    }

    @Test void rollbackOnlyTouchesSentKeys() {
        var before = Map.copyOf(host.raw);
        host.failAt = 1;
        var result = session.apply(plan(RELEASE, "FilterCutoff"));
        assertEquals("rolled_back", result.get("status"));
        assertEquals(List.of(RELEASE, RELEASE), host.writes);
        assertEquals(before, host.raw);
    }

    @Test void conflictsArePreservedAndRetryDoesNotRewriteRestoredKeys() {
        var result = session.apply(plan(RELEASE, "FilterCutoff"));
        String change = (String)result.get("change_id");
        host.set(RELEASE, .7);
        host.set("other", .3);
        var partial = session.revert(change);
        assertEquals(List.of(RELEASE), partial.get("conflicts"));
        assertEquals(List.of(RELEASE), partial.get("unrestored"));
        assertEquals(.7, host.raw.get(RELEASE).value());
        assertEquals(.5, host.raw.get("FilterCutoff").value());
        host.set("FilterCutoff", .31);
        host.set(RELEASE, .31);
        assertEquals("verified", session.revert(change).get("status"));
        assertEquals(.31, host.raw.get("FilterCutoff").value());
        assertEquals(.3, host.raw.get("other").value());
    }

    @Test void invalidAndIncompleteRequestsFailClosed() {
        assertThrows(BitwigApiException.class, () -> plan(RELEASE, RELEASE));
        assertThrows(BitwigApiException.class, () -> plan("other"));
        assertThrows(BitwigApiException.class, () -> plan());
        for (Object bad : List.of(.5, -.1, 1.1, Double.NaN, "400 ms", true))
            assertThrows(BitwigApiException.class, () -> session.plan(target, rev,
                List.of(Map.of("key", RELEASE, "from", .5, "to", bad))));
        assertThrows(BitwigApiException.class, () -> session.plan(target, rev,
            List.of(Map.of("key", RELEASE, "from", .3, "to", .6))));
        assertThrows(BitwigApiException.class, () -> session.audition(target, rev, 60, 0, 600));
        assertThrows(BitwigApiException.class, () -> session.audition(target, rev, 60, 80, 5001));
        host.raw.remove("FilterResonance");
        var partial = session.inspect("Test", 0, 0);
        assertEquals(false, partial.get("editable"));
        assertThrows(BitwigApiException.class, () -> session.plan((String)partial.get("target_id"),
            (String)partial.get("revision"), List.of(edit(RELEASE))));
        assertTrue(host.writes.isEmpty());
    }

    private JsonNode call(SyncToolSpecification tool, Map<String,Object> args) {
        var request = new McpSchema.CallToolRequest(tool.tool().name(), args, null);
        var reply = tool.callHandler().apply(null, request);
        String text = ((McpSchema.TextContent)reply.content().getFirst()).text();
        assertFalse(Boolean.TRUE.equals(reply.isError()), text);
        return JsonMapper.shared().readTree(text).get("data");
    }

    @Test void mcpRoundTrip() {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "dens8");
        var inspection = call(SynthTool.dens8(session, logger),
            Map.of("project_name", "Test", "track_index", 0, "device_index", 0));
        String id = inspection.get("target_id").asString();
        var plan = call(SynthTool.plan(session, logger), Map.of("target_id", id,
            "revision", inspection.get("revision").asString(), "changes", List.of(edit(RELEASE))));
        assertTrue(host.writes.isEmpty());
        assertEquals("ms", plan.get("changes").get(0).get("unit").asString());
        var applied = call(SynthTool.apply(session, logger), Map.of("plan_id", plan.get("plan_id").asString()));
        assertEquals("verified", applied.get("status").asString());
        var played = call(SynthTool.audition(session, logger), Map.of("target_id", id,
            "revision", applied.get("revision").asString(), "note", 60, "velocity", 80, "duration_ms", 600));
        assertEquals("note_off_sent", played.get("status").asString());
        var restored = call(SynthTool.revert(session, logger), Map.of("change_id", applied.get("change_id").asString()));
        assertEquals("verified", restored.get("status").asString());
        assertEquals(inspection.get("values"), restored.get("values"));
    }

    @Test void macroOnlyMcpRoundTripPreservesAll104BaseValues() {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "dens8");
        for (int i = host.raw.size(); i < 104; i++)
            host.raw.put("base/" + i, new Raw("Control " + i, i / 104.0));
        var base = Map.copyOf(host.raw);
        var names = List.of("DENS8 M1 Brightness", "DENS8 M2 Detune", "DENS8 M3 Attack", "DENS8 M4 Tail");
        for (int i = 0; i < names.size(); i++)
            host.raw.put("CONTENTS/PID" + Integer.toHexString(0x688fb757 + i), new Raw(names.get(i), 0));
        var before = Map.copyOf(host.raw);
        assertEquals(108, before.size());
        var state = call(SynthTool.dens8(session, logger), Map.of("project_name", "Test",
            "track_index", 0, "device_index", 0, "include_macros", true));
        String id = state.get("target_id").asString();
        var rows = new ArrayList<Map<String,Object>>();
        for (int i = 1; i <= 4; i++)
            rows.add(Map.of("key", "M" + i, "from", 0, "to", i / 5.0));
        var plan = call(SynthTool.plan(session, logger), Map.of("target_id", id,
            "revision", state.get("revision").asString(), "changes", rows));
        assertEquals(before, host.raw);
        var request = Map.<String,Object>of("plan_id", plan.get("plan_id").asString());
        var applied = call(SynthTool.apply(session, logger), request);
        assertEquals(applied, call(SynthTool.apply(session, logger), request));
        assertEquals(List.of("M1","M2","M3","M4"), host.writes);
        for (int i = 1; i <= 4; i++) {
            var knob = applied.get("macros").get("M" + i);
            assertEquals(names.get(i - 1), knob.get("name").asString());
            assertEquals(i * 20, knob.get("display_value").asDouble(), 1e-5);
            assertEquals(i / 5.0, host.raw.get(knob.get("path").asString()).value(), 1e-6);
        }
        var note = call(SynthTool.audition(session, logger), Map.of("target_id", id,
            "revision", applied.get("revision").asString(), "note", 60, "velocity", 80, "duration_ms", 600));
        assertEquals("note_off_sent", note.get("status").asString());
        base.forEach((path, value) -> assertEquals(value, host.raw.get(path), path));
        var reverted = call(SynthTool.revert(session, logger),
            Map.of("change_id", applied.get("change_id").asString()));
        assertEquals("verified", reverted.get("status").asString());
        assertEquals(state.get("macros"), reverted.get("macros"));
        assertEquals(before, host.raw);
    }

    @Test void optInMacroRoundTripAndLegacyScope() {
        for (var spec : BitwigDens8.MACROS) host.raw.put(spec.id(), new Raw(spec.label(), .5));
        var before = Map.copyOf(host.raw);
        var legacy = session.inspect("Test", 0, 0);
        assertFalse(legacy.containsKey("macros"));
        assertThrows(BitwigApiException.class, () -> session.plan((String)legacy.get("target_id"),
            (String)legacy.get("revision"), List.of(edit("M1"))));
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "dens8");
        var state = call(SynthTool.dens8(session, logger), Map.of("project_name","Test",
            "track_index",0,"device_index",0,"include_macros",true));
        assertEquals(12, state.get("values").size());
        assertEquals(4, state.get("macros").size());
        assertEquals(50, state.get("macros").get("M1").get("display_value").asDouble());
        assertFalse(state.get("routes_available").asBoolean());
        var changes = new ArrayList<Map<String,Object>>();
        for (var s : BitwigDens8.SPECS) changes.add(edit(s.id()));
        for (int i=1; i<=4; i++) changes.add(Map.of("key","M"+i,"from",.5,"to",i*.2));
        var plan = call(SynthTool.plan(session, logger), Map.of("target_id",state.get("target_id").asString(),
            "revision",state.get("revision").asString(),"changes",changes));
        assertTrue(host.writes.isEmpty());
        var applied = session.apply(plan.get("plan_id").asString());
        assertEquals("verified", applied.get("status"));
        for (int i=1; i<=4; i++) assertEquals(i*.2, host.raw.get("M"+i).value(), 1e-6);
        assertEquals(4, ((Map<?,?>)applied.get("macros")).size());
        assertEquals("verified", session.revert((String)applied.get("change_id")).get("status"));
        assertEquals(before, host.raw);
    }

    @Test void macroMappingFailuresAndManualEdits() {
        for (var s : BitwigDens8.MACROS) host.raw.put(s.id(), new Raw(s.label(), .5));
        host.raw.remove("M2");
        host.raw.put("duplicate", host.raw.get("M3"));
        host.set("M4", Double.NaN);
        var broken = session.inspect("Test", 0, 0, true);
        assertEquals(List.of("M2","M3","M4"), broken.get("unsupported"));
        assertEquals(false, broken.get("editable"));
        assertEquals(true, session.inspect("Test",0,0).get("editable"));
        host.raw.remove("duplicate");
        for (var s : BitwigDens8.MACROS) host.raw.put(s.id(), new Raw(s.label(), .5));
        var state = session.inspect("Test",0,0,true);
        var plan = session.plan((String)state.get("target_id"),(String)state.get("revision"),List.of(edit("M1")));
        var result = session.apply((String)plan.get("plan_id"));
        host.set("M1",.74);
        var reverted = session.revert((String)result.get("change_id"));
        assertEquals(List.of("M1"), reverted.get("conflicts"));
        assertEquals(.74, host.raw.get("M1").value());
    }

    private Map<String,Object> bridge() {
        for (var spec : BitwigDens8.MACROS) host.raw.put(spec.id(), new Raw(spec.label(), .5));
        host.raw.put("view", new Raw(Dens8Bridge.VIEW, 0));
        host.raw.put("editor", new Raw(Dens8Bridge.EDITOR, .2));
        for (int m = 1; m <= 4; m++)
            for (int j = 1; j <= 8; j++)
                host.raw.put(m + "/" + j, new Raw("DENS8 M" + m + " Route " + j, 0));
        return session.inspect("Test", 0, 0);
    }

    @Test void viewToolsPreserveRevisionAndAreIdempotent() {
        var state = bridge();
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "dens8");
        String id = (String)state.get("target_id");
        var args = Map.<String,Object>of("target_id", id);
        assertEquals("expert", call(SynthTool.getView(session, logger), args).get("view").asString());
        assertEquals(32, call(SynthTool.routes(session, logger), args).get("routes").size());
        var plan = session.plan(id, (String)state.get("revision"), List.of(edit(RELEASE)));
        for (String mode : List.of("analog_lab", "macros", "expert")) {
            var result = call(SynthTool.setView(session, logger), Map.of("target_id", id, "view", mode));
            assertEquals("verified", result.get("status").asString());
            assertEquals(mode, result.get("editor_state").asString());
            assertEquals(false, session.setView(id, mode).get("changed"));
        }
        assertEquals(3, host.writes.size());
        host.set("editor", 0);
        assertEquals("selected_while_closed", session.setView(id, "macros").get("status"));
        assertEquals("verified", session.apply((String)plan.get("plan_id")).get("status"));
    }

    @Test void busyUnknownAndReplacedEditorsAreNeverSwitched() {
        assertEquals(false, session.getView(target).get("view_available"));
        assertThrows(BitwigApiException.class, () -> session.setView(target, "expert"));
        bridge();
        for (double x : List.of(.8, 1., .35, Double.NaN)) {
            host.set("editor", x);
            assertThrows(BitwigApiException.class, () -> session.setView(target, "macros"));
        }
        host.set("editor", .2);
        assertThrows(BitwigApiException.class, () -> session.setView(target, "other"));
        host.device = new Object();
        assertThrows(BitwigApiException.class, () -> session.setView(target, "macros"));
        assertThrows(BitwigApiException.class, () -> session.getRoutes(target));
        assertTrue(host.writes.isEmpty());
    }

    @Test void signedRoutesSumBeforeClippingAndRejectAmbiguousData() {
        bridge();
        host.set("FilterCutoff", .9);
        host.set("1/1", (float)(200. / 2400));
        host.set("2/8", 1. / 2400);
        host.set("4/8", 1);
        var data = JsonMapper.shared().valueToTree(session.getRoutes(target));
        var rows = data.get("routes");
        assertEquals(32, rows.size());
        assertEquals(100, rows.get(0).get("depth").asInt());
        assertEquals(-100, rows.get(15).get("depth").asInt());
        assertEquals("AmpEnvSustain", rows.get(31).get("target").asString());
        assertEquals(.9, data.get("effective_values").get("FilterCutoff").get("now").asDouble(), 1e-6);
        assertEquals(1., data.get("effective_values").get("AmpEnvSustain").get("now").asDouble());
        for (double x : List.of(.0001, Double.NaN, 1. / 2400)) {
            host.set("1/2", x);
            assertEquals(false, session.getRoutes(target).get("routes_available"));
        }
        host.set("1/2", 0);
        host.raw.put("duplicate", host.raw.get("2/2"));
        assertEquals(false, session.getRoutes(target).get("routes_available"));
        host.raw.remove("duplicate");
        host.raw.remove("2/2");
        assertEquals(false, session.getRoutes(target).get("routes_available"));
    }

    @Test void routingConflictBlocksBothApplyAndRevert() {
        var state = bridge();
        String id = (String)state.get("target_id"), version = (String)state.get("revision");
        var plan = session.plan(id, version, List.of(edit(RELEASE)));
        host.set("2/3", 1.);
        assertThrows(BitwigApiException.class, () -> session.apply((String)plan.get("plan_id")));
        assertTrue(host.writes.isEmpty());
        host.set("2/3", 0);
        var next = session.plan(id, version, List.of(edit(RELEASE)));
        var result = session.apply((String)next.get("plan_id"));
        host.set("1/1", .5);
        String change = (String)result.get("change_id");
        assertEquals("incomplete", session.revert(change).get("status"));
        assertEquals(1, host.writes.size());
        host.set("1/1", 0);
        assertEquals("verified", session.revert(change).get("status"));
    }

    @Test void edgeRoutingKeepsLegacyIndexesAndSupportsUndo() {
        bridge();
        host.raw.put("edge", new Raw("DENS8 Edge", .5));
        host.set("1/1", 1.);
        host.set("2/1", (float)(200. / 2600));
        var state = session.inspect("Test", 0, 0, true);
        var data = JsonMapper.shared().valueToTree(state);
        assertTrue(data.get("edge_available").asBoolean());
        assertEquals(13, data.get("values").size());
        assertEquals("Dens8Edge", data.get("routes").get(0).get("target").asString());
        assertEquals("FilterCutoff", data.get("routes").get(8).get("target").asString());
        assertEquals(1., data.get("effective_values").get("Dens8Edge").get("now").asDouble());
        var plan = session.plan((String)state.get("target_id"), (String)state.get("revision"), List.of(edit("Dens8Edge")));
        var changed = session.apply((String)plan.get("plan_id"));
        assertEquals(.31, host.raw.get("edge").value(), 1e-6);
        assertEquals("verified", session.revert((String)changed.get("change_id")).get("status"));
        assertEquals(.5, host.raw.get("edge").value());
        host.raw.put("duplicate", host.raw.get("edge"));
        assertEquals(false, session.inspect("Test", 0, 0).get("editable"));
    }
}
