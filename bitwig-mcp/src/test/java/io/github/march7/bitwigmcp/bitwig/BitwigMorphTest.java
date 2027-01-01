package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.bitwig.BitwigMorph.State;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BitwigMorphTest implements SynthEdits.Host<State> {
    final Map<String,Raw> raw = new LinkedHashMap<>();
    final BitwigMorph synth = new BitwigMorph(this, System::nanoTime);
    final Map<String,Object> edit = Map.of("key","Osc1Pos","from",0.0,"to",0.75);

    BitwigMorphTest() {
        BitwigMorph.LABELS.forEach((key,name) -> raw.put("p/" + key, new Raw(name,0)));
    }

    public State read(SynthEdits.Address a, SynthEdits.Identity expected) {
        if (expected != null) expected.check(this,this,this,"morph");
        return BitwigMorph.snapshot(a, new SynthParameters(this,this,this,raw,Map.of(),
            SynthParameters.index(raw),"clap:audio.phaz6.morph"));
    }

    public void write(State expected, Map<String,Double> edits, List<String> sent) {
        expected.check(read(expected.address(), expected.identity()));
        edits.forEach((key,value) -> {
            raw.put(expected.paths().get(key),new Raw(BitwigMorph.LABELS.get(key),value));
            sent.add(key);
        });
    }

    public Map<String,Object> audition(State expected, int note, int velocity, int duration) {
        expected.check(read(expected.address(), expected.identity()));
        return Map.of("note",note);
    }

    String plan() {
        var state = synth.inspect("Test",0,0);
        return (String)synth.plan((String)state.get("target_id"),(String)state.get("revision"),
            List.of(edit)).get("plan_id");
    }

    @Test void clapContractMatchesControlLabels() throws java.io.IOException {
        var names = java.nio.file.Files.readAllLines(java.nio.file.Path.of("../vst/morph/controls.txt"));
        assertEquals(List.copyOf(BitwigMorph.LABELS.values()),names);
    }

    @Test void pluckSnapsToKnobAndRestores() {
        var state = synth.inspect("Test",0,0);
        var plan = synth.plan((String)state.get("target_id"),(String)state.get("revision"),
            List.of(Map.of("key","Pluck","from",0.0,"to",.352)));
        var result = synth.apply((String)plan.get("plan_id"));
        assertEquals(.35,raw.get("p/Pluck").value());
        assertEquals("verified",synth.revert((String)result.get("change_id")).get("status"));
        assertEquals(0.,raw.get("p/Pluck").value());
        raw.remove("p/Pluck");
        assertEquals(true,synth.inspect("Test",0,0).get("editable"));
    }

    @Test void brostepControlsRoundTripAndOldVersionsRemainEditable() {
        var keys = List.of("VowelPos", "VowelQ", "VowelMix", "StepGlide");
        var before = Map.copyOf(raw);
        var state = synth.inspect("Test",0,0);
        var edits = keys.stream().map(k -> Map.of("key",k,"from",0.0,"to",.543)).toList();
        var plan = synth.plan((String)state.get("target_id"),(String)state.get("revision"),edits);
        var result = synth.apply((String)plan.get("plan_id"));
        keys.forEach(k -> assertEquals(.543,raw.get("p/"+k).value()));
        assertEquals("verified",synth.revert((String)result.get("change_id")).get("status"));
        assertEquals(before,raw);
        raw.remove("p/VowelQ");
        assertEquals(false,synth.inspect("Test",0,0).get("editable"));
        keys.forEach(k -> raw.remove("p/"+k));
        assertEquals(true,synth.inspect("Test",0,0).get("editable"));
        raw.remove("p/Pluck");
        assertEquals(true,synth.inspect("Test",0,0).get("editable"));
    }

    @Test void applyAuditionAndRevert() {
        var before = Map.copyOf(raw);
        String plan = plan();
        assertEquals(before,raw);
        var result = synth.apply(plan);
        assertEquals("verified",result.get("status"));
        assertEquals(.75,raw.get("p/Osc1Pos").value());
        assertEquals(result,synth.apply(plan));
        String id = (String)result.get("target_id"), revision = (String)result.get("revision");
        assertEquals(60,synth.audition(id,revision,60,80,600).get("note"));
        assertThrows(BitwigApiException.class, () -> synth.audition(id,revision,128,80,600));
        assertEquals("verified",synth.revert((String)result.get("change_id")).get("status"));
        assertEquals(before,raw);
    }

    @Test void stalePlanAndManualChangesAreProtected() {
        String stale = plan();
        raw.put("other", new Raw("Other",.3));
        assertThrows(BitwigApiException.class, () -> synth.apply(stale));
        var result = synth.apply(plan());
        raw.put("p/Osc1Pos",new Raw("OSC1 Pos",.4));
        assertEquals(List.of("Osc1Pos"),synth.revert((String)result.get("change_id")).get("conflicts"));
        assertEquals(.4,raw.get("p/Osc1Pos").value());
    }

    @Test void ambiguousOrMissingControlBlocksEdits() {
        raw.put("extra",new Raw("osc1 pos",.1));
        assertEquals(false,synth.inspect("Test",0,0).get("editable"));
        assertThrows(BitwigApiException.class,this::plan);
        raw.remove("extra");
        raw.remove("p/AmpAttack");
        assertThrows(BitwigApiException.class,this::plan);
    }
}
