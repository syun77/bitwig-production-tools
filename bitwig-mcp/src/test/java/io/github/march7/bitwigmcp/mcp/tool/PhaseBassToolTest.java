package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhaseBassToolTest {
    @Test void detunePairsDoNotMoveFundamental() {
        var v = PhaseBassTool.values(Map.of("style","reese","offset_hz",1.25,"detune_cents",12));
        assertEquals(-.12,v.get("CONTENTS/PITCH_MOD_2"));
        assertEquals(.12,v.get("CONTENTS/PITCH_MOD_3"));
        assertEquals("-1.25 Hz",v.get("CONTENTS/FREQ_OFFSET_2"));
        assertEquals("1.25 Hz",v.get("CONTENTS/FREQ_OFFSET_3"));
        assertEquals(0.0,v.get("CONTENTS/PITCH_MOD_1"));
        assertEquals(16,v.keySet().stream().filter(k->k.matches("CONTENTS/PM[1-4][1-4]")).count());
    }
    @Test void donkResetsSustainAndKeepsXyIndependent() {
        var v = PhaseBassTool.values(Map.of("style","donk","shape",0,"modulation",1));
        assertEquals(0.0,v.get("CONTENTS/AEG_SUSTAIN"));
        assertEquals(0.0,v.get("CONTENTS/GLOBAL_SHAPE"));
        assertEquals(1.0,v.get("CONTENTS/GLOBAL_MODULATION"));
        assertThrows(BitwigApiException.class,()->PhaseBassTool.values(Map.of("style","donk","shape",Double.NaN)));
        assertThrows(BitwigApiException.class,()->PhaseBassTool.values(Map.of("style","other")));
    }
}
