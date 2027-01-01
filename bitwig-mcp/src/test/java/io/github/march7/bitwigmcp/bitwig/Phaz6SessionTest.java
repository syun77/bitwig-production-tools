package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.tool.Phaz6Tool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Address;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.Identity;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Session.*;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Model.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class Phaz6SessionTest {
    private static final class Fake implements Host {
        Object device = new Object();
        Map<String, Integer> values = new LinkedHashMap<>();
        List<String> writes = new ArrayList<>();
        int failAt = -1;
        Map<String, Integer> previous;
        boolean factory = true;
        View view = new View("v", false);
        int revertAfterReads = -1;
        boolean bounceRestore;
        Map<String, Integer> lateValues;
        double lastWrite;
        Fake() { PARAMETERS.forEach((k, p) -> values.put(k, p.min())); }
        public State read(Address a, Identity expected) {
            if (expected != null) expected.check(this, this, device, "phaz6");
            if (revertAfterReads > 0 && --revertAfterReads == 0) values = lateValues;
            var raw = new HashMap<String, Raw>();
            var paths = new HashMap<String, String>();
            if (factory) raw.put("factory", new Raw(FACTORY, 0));
            values.forEach((k, v) -> {
                paths.put(k, "path/" + k);
                raw.put("path/" + k, new Raw(k, (float) Phaz6Macros.ALL.get(k).normalized(v)));
            });
            return new State(a, new Identity(this, this, device), raw, paths, Map.copyOf(values), view, PLUGIN_ID);
        }
        public Map<String, Object> audition(State s, int note, int velocity, int durationMs) {
            return Map.of("note", note, "velocity", velocity, "duration_ms", durationMs);
        }
        public Map<String, Object> save(State s, java.nio.file.Path path) {
            return Map.of("path", path.toString(), "values", s.values());
        }
        public void write(State s, Map<String, Double> edits, List<String> sent) {
            s.check(read(s.address(), s.identity()));
            edits.forEach((k, v) -> {
                if (writes.size() == failAt) {
                    failAt = -1;
                    throw new IllegalStateException("disconnected");
                }
                writes.add(k);
                lastWrite = v;
                if (VIEW.equals(k)) view = new View("v", v == 1);
                else if (FACTORY.equals(k)) {
                    int number = (int) Math.round(v * Phaz6Catalog.RESTORE);
                    if (number == Phaz6Catalog.RESTORE) {
                        if (bounceRestore) {
                            lateValues = values;
                            revertAfterReads = 2;
                            bounceRestore = false;
                        }
                        values = previous;
                    }
                    else {
                        previous = values;
                        values = Phaz6Macros.factory(List.copyOf(Phaz6Catalog.VOICES.values()).get(number - 1).values(), previous);
                        if (previous.containsKey("pluck")) values.put("pluck",72);
                    }
                } else values.put(k, Phaz6Macros.ALL.get(k).decode(v));
                sent.add(k);
            });
        }
    }
    private final Fake host = new Fake();
    private final Phaz6Session session = new Phaz6Session(host);
    private final Map<String, Object> initial = session.inspect("test", 0, 0);
    private String plan(Object... edits) {
        return (String) session.plan((String) initial.get("target_id"), (String) initial.get("revision"),
            List.of(edits)).get("plan_id");
    }
    private Map<String, Object> edit(String key, Object to) {
        return Map.of("key", key, "from", host.values.get(key), "to", to);
    }

    @Test void viewIsIndependentOfVoiceAndIdentityChecked() {
        String t = (String) initial.get("target_id");
        var planId = plan(edit("op1.level", 20));
        var original = Map.copyOf(host.values);
        assertEquals("fm_lab", session.getView(t).get("view"));
        assertEquals(true, session.setView(t, "expert").get("changed"));
        assertEquals(false, session.setView(t, "expert").get("changed"));
        assertEquals(List.of(VIEW), host.writes);
        assertEquals(original, host.values);
        var change = session.apply(planId);
        assertEquals("expert", session.getView(t).get("view"));
        session.setView(t, "fm_lab");
        session.revert((String) change.get("change_id"));
        assertEquals(original, host.values);
        assertThrows(BitwigApiException.class, () -> session.setView(t, "bad"));
        host.view = null;
        assertThrows(BitwigApiException.class, () -> session.setView(t, "expert"));
        host.device = new Object();
        assertThrows(BitwigApiException.class, () -> session.getView(t));
    }

    @Test void selectAndRestoreWithConflicts() {
        String t = (String) initial.get("target_id"), r = (String) initial.get("revision");
        assertThrows(BitwigApiException.class, () -> session.select(t, r, "unknown"));
        var selected = session.select(t, r, "SynprezFM_32.syx#31");
        String rev = (String) selected.get("revision"), restore = (String) selected.get("restore_id");
        assertEquals("verified", selected.get("status"));
        assertEquals(selected.get("preset"), session.inspect("test", 0, 0).get("preset"));
        assertThrows(BitwigApiException.class, () -> session.restore(t, rev, "wrong"));
        int level = host.values.put("op1.level", -1);
        assertThrows(BitwigApiException.class, () -> session.restore(t, rev, restore));
        host.values.put("op1.level", level);
        session.setView(t, "expert");
        var undone = session.restore(t, rev, restore);
        assertEquals("expert", session.getView(t).get("view"));
        assertEquals(initial.get("values"), undone.get("values"));
        assertThrows(BitwigApiException.class, () -> session.restore(t, (String) undone.get("revision"), restore));
    }

    @Test void duplicateSelectionAndTransientRestore() {
        String t = (String) initial.get("target_id");
        String voice = "SynprezFM_24.syx#14";
        var selected = session.select(t, (String) initial.get("revision"), voice);
        var revision = (String) selected.get("revision");
        assertEquals(selected, session.select(t, revision, voice));
        assertEquals(1, host.writes.size());
        host.bounceRestore = true;
        var restored = session.restore(t, revision, (String) selected.get("restore_id"));
        assertEquals(3, host.writes.size());
        assertEquals(initial.get("values"), restored.get("values"));
        assertEquals(initial.get("values"), host.values);
    }

    @Test void oldPluginHasNoFactoryRequest() {
        host.factory = false;
        var state = session.inspect("test", 0, 0);
        assertEquals(false, state.get("factory_available"));
        assertThrows(BitwigApiException.class, () -> session.select((String) state.get("target_id"),
            (String) state.get("revision"), "Dexed_01.syx#0"));
        assertTrue(host.writes.isEmpty());
    }

    @Test void searchThroughMcp() {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "phaz6");
        var search = Phaz6Tool.search(logger);
        var result = search.callHandler().apply(null, new McpSchema.CallToolRequest("phaz6_preset_search",
            Map.of("query", "chime", "limit", 2), null));
        assertFalse(Boolean.TRUE.equals(result.isError()));
    }

    @Test void identifiesPluginByClassEvenWithPresetTitle() {
        String id = "vst3:ABCDEF019182FAEB5068417A50687A36";
        assertNotNull(SynthPlugin.PHAZ6.identify(id + ":0.4.1"));
        assertNotNull(SynthPlugin.PHAZ6.identify(id));
        assertNull(SynthPlugin.PHAZ6.identify(id + "F:0.4.1"));
        assertNull(SynthPlugin.PHAZ6.identify("PHAZ6"));
        assertNull(SynthPlugin.PHAZ6.identify("vst3:00000000000000000000000000000000:0.4.1"));
    }

    @Test void matchesLab() {
        assertEquals(86, PARAMETERS.size());
        for (var p : PARAMETERS.values())
            for (int x = p.min(); x <= p.max(); x++) assertEquals(x, p.decode(p.normalized(x)));
        for (int a = 1; a <= 32; a++) {
            var rows = routing(a);
            assertEquals(6, rows.size());
            assertTrue(rows.stream().anyMatch(r -> "carrier".equals(r.get("role"))));
            for (var row : rows) assertEquals("carrier".equals(row.get("role")), List.of().equals(row.get("targets")));
        }
        assertEquals(List.of(1), routing(5).get(1).get("targets"));
        assertEquals(List.of(3), routing(5).get(3).get("targets"));
        assertEquals(List.of(5), routing(5).get(5).get("targets"));
        assertTrue(routing(32).stream().allMatch(r -> "carrier".equals(r.get("role"))));
    }

    @Test void verifiesOnceAndPreservesLaterEdits() {
        String id = plan(edit("op2.enabled", 1), edit("op2.detune", -3), edit("op2.level", 99));
        assertTrue(host.writes.isEmpty());
        var result = session.apply(id);
        assertEquals("verified", result.get("status"));
        assertEquals(result, session.apply(id));
        assertEquals(3, host.writes.size());
        host.values.put("op2.level", 45);
        host.values.put("feedback", 7);
        var reverted = session.revert((String) result.get("change_id"));
        assertEquals(List.of("op2.level"), reverted.get("conflicts"));
        assertEquals(45, host.values.get("op2.level"));
        assertEquals(7, host.values.get("feedback"));
        assertEquals(-7, host.values.get("op2.detune"));
        assertEquals(0, host.values.get("op2.enabled"));
    }

    @Test void restoresExactHostFloat() {
        host.values.put("op6.rate2", 64);
        var start = session.inspect("test", 0, 0);
        var preview = session.plan((String) start.get("target_id"), (String) start.get("revision"),
            List.of(edit("op6.rate2", 99)));
        var applied = session.apply((String) preview.get("plan_id"));
        assertEquals("verified", session.revert((String) applied.get("change_id")).get("status"));
        assertEquals((double) (float) (64.0 / 99), host.lastWrite);
    }

    @Test void staleOrReplaced() {
        String id = plan(edit("feedback", 1));
        host.values.put("op6.level", 9);
        assertThrows(BitwigApiException.class, () -> session.apply(id));
        host.values.put("op6.level", 0);
        String second = plan(edit("feedback", 2));
        host.device = new Object();
        assertThrows(BitwigApiException.class, () -> session.apply(second));
        assertTrue(host.writes.isEmpty());
    }

    @Test void abortsBeforeAnyWrite() {
        var valid = edit("algorithm", 5);
        for (Object invalid : List.of(valid, edit("feedback", 8), edit("feedback", 2.1),
            Map.of("key","bogus","from",0,"to",1), Map.of("key","feedback","from",2,"to",1))) {
            assertThrows(BitwigApiException.class, () -> plan(valid, invalid));
        }
        assertTrue(host.writes.isEmpty());
    }

    @Test void partialFailureRestoresInReverseOrder() {
        host.failAt = 2;
        var result = session.apply(plan(edit("algorithm", 5), edit("feedback", 7), edit("op1.level", 99)));
        assertEquals("rolled_back", result.get("status"));
        assertEquals(List.of("algorithm","feedback","feedback","algorithm"), host.writes);
        assertEquals(initial.get("values"), host.values);
    }

    @Test void auditionAndSaveUseCurrentEdit() {
        String target = (String) initial.get("target_id"), old = (String) initial.get("revision");
        var applied = session.apply(plan(edit("feedback", 7)));
        String revision = (String) applied.get("revision");
        String path = java.nio.file.Path.of("test.bwpreset").toAbsolutePath().toString();
        assertThrows(BitwigApiException.class, () -> session.audition(target, old, 60, 80, 600));
        assertThrows(BitwigApiException.class, () -> session.save(target, old, path));
        assertEquals(600, session.audition(target, revision, 60, 80, 600).get("duration_ms"));
        assertEquals(host.values, session.save(target, revision, path).get("values"));
        host.values.put("feedback", 3);
        assertThrows(BitwigApiException.class, () -> session.save(target, revision, path));
        assertThrows(BitwigApiException.class, () -> session.audition(target, revision, 60, 80, 600));
    }

    @Test void rejectsInvalidPreviewAndPreset() {
        String t = (String) initial.get("target_id"), r = (String) initial.get("revision");
        assertThrows(BitwigApiException.class, () -> session.save(t, r, "relative.bwpreset"));
        assertThrows(BitwigApiException.class, () -> session.save(t, r, "/tmp/wrong.wav"));
        for (int[] n : List.of(new int[]{128,1,500}, new int[]{60,0,500}, new int[]{60,80,5001},
                new int[]{60,128,500}, new int[]{60,80,49}, new int[]{-1,80,500}))
            assertThrows(BitwigApiException.class, () -> session.audition(t, r, n[0], n[1], n[2]));
        assertTrue(host.writes.isEmpty());
    }

    @Test void previewAndSaveThroughMcp() {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "phaz6");
        var play = Phaz6Tool.audition(session, logger);
        var save = Phaz6Tool.save(session, logger);
        var args = new HashMap<String, Object>();
        args.put("target_id", initial.get("target_id"));
        args.put("revision", initial.get("revision"));
        args.put("output_path", java.nio.file.Path.of("test.bwpreset").toAbsolutePath().toString());
        var saved = save.callHandler().apply(null, new McpSchema.CallToolRequest("phaz6_save_preset", args, null));
        assertFalse(Boolean.TRUE.equals(saved.isError()));
        args.remove("output_path");
        args.put("note", 60);
        args.put("velocity", 80);
        args.put("duration_ms", 650);
        var result = play.callHandler().apply(null, new McpSchema.CallToolRequest("phaz6_audition", args, null));
        assertFalse(Boolean.TRUE.equals(result.isError()));
        args.put("velocity", 80.5);
        assertTrue(play.callHandler().apply(null, new McpSchema.CallToolRequest("phaz6_audition", args, null)).isError());
        assertTrue(host.writes.isEmpty());
    }

    @Test void schemasAndHandlers() {
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "phaz6");
        var tools = List.of(Phaz6Tool.inspect(session, logger), Phaz6Tool.plan(session, logger),
            Phaz6Tool.apply(session, logger), Phaz6Tool.revert(session, logger),
            Phaz6Tool.audition(session, logger), Phaz6Tool.save(session, logger),
            Phaz6Tool.select(session, logger), Phaz6Tool.restore(session, logger), Phaz6Tool.search(logger),
            Phaz6Tool.getView(session, logger), Phaz6Tool.setView(session, logger));
        for (var tool : tools) {
            var req = new McpSchema.CallToolRequest(tool.tool().name(), Map.of("extra", 1), null);
            assertTrue(tool.callHandler().apply(null, req).isError());
        }
        var changeView = new McpSchema.CallToolRequest("phaz6_set_view",
            Map.of("target_id", initial.get("target_id"), "view", "expert"), null);
        assertFalse(Boolean.TRUE.equals(tools.getLast().callHandler().apply(null, changeView).isError()));
        assertTrue(host.view.expert());
        var req = new McpSchema.CallToolRequest("phaz6_inspect",
            Map.of("project_name", "test", "track_index", 0, "device_index", 0), null);
        assertFalse(Boolean.TRUE.equals(tools.getFirst().callHandler().apply(null, req).isError()));
    }

    private Map<String,Object> route(int slot, String target, int depth) {
        var row = new HashMap<String,Object>();
        row.put("key", "macro1.route"+slot);
        row.put("from", null);
        row.put("to", Map.of("target", target, "depth", depth));
        return row;
    }

    @Test void everyRouteRoundTrips() {
        var p = Phaz6Macros.ALL.get("macro4.route8");
        for (int i=1; i<=10692; i++) {
            assertEquals(i,p.decode((float)p.normalized(i)));
            assertEquals(i,Phaz6Macros.encode("macro4.route8",
                Map.of("target",Phaz6Macros.target(i),"depth",Phaz6Macros.depth(i))));
        }
    }

    @Test void macroContractAndRevert() {
        assertEquals(false,initial.get("macros_available"));
        Phaz6Macros.ALL.keySet().forEach(k -> host.values.putIfAbsent(k,0));
        host.values.put("op2.level",52);
        var state = session.inspect("test",0,0);
        assertEquals(true,state.get("macros_available"));
        assertEquals(87,((Map<?,?>)state.get("values")).size());
        assertEquals(0,((Map<?,?>)state.get("values")).get("pluck"));
        String target=(String)state.get("target_id"), rev=(String)state.get("revision");
        for (var invalid : List.of(List.of(route(1,"algorithm",10)), List.of(route(1,"op2.level",0)),
             List.of(route(1,"op2.level",100)), List.of(route(1,"op2.level",2),route(2,"op2.level",3))))
            assertThrows(BitwigApiException.class, () -> session.plan(target,rev,invalid));
        var rows=List.of(edit("pluck",35),edit("macro1.value",50),route(1,"op2.level",18),route(2,"op3.rate1",-7),
            Map.of("key","macro1.name","from","M1","to","Glass"));
        var logger = new StructuredLogger(new Logger(mock(ControllerHost.class)), "phaz6");
        var req = new McpSchema.CallToolRequest("phaz6_plan",
            Map.of("target_id",target,"revision",rev,"changes",rows),null);
        assertFalse(Boolean.TRUE.equals(Phaz6Tool.plan(session,logger).callHandler().apply(null,req).isError()));
        var plan=session.plan(target,rev,rows);
        var applied=session.apply((String)plan.get("plan_id"));
        assertEquals("verified",applied.get("status"));
        assertEquals(35,host.values.get("pluck"));
        assertEquals("macro1.value",host.writes.getLast());
        var macro = (Map<?,?>)((Map<?,?>)applied.get("macros")).get("macro1");
        assertEquals("Glass",macro.get("name"));
        assertEquals(Map.of("base",52,"effective",61),((Map<?,?>)macro.get("levels")).get("op2.level"));
        String nextRev=(String)applied.get("revision");
        assertEquals(70,session.audition(target,nextRev,70,60,300).get("note"));
        var selected=session.select(target,nextRev,"SynprezFM_24.syx#14");
        assertEquals(0,host.values.get("macro1.value"));
        assertEquals(72,host.values.get("pluck"));
        session.restore(target,(String)selected.get("revision"),(String)selected.get("restore_id"));
        assertEquals(50,host.values.get("macro1.value"));
        assertEquals(35,host.values.get("pluck"));
        var reverted=session.revert((String)applied.get("change_id"));
        assertEquals("verified",reverted.get("status"));
        assertEquals(state.get("macros"),reverted.get("macros"));
        assertEquals(0,host.values.get("pluck"));
    }
}
