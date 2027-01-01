package io.github.march7.bitwigmcp.bitwig;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhasePatchTest {
    @Test void gridFeedbackIncludesIndirectAndSelfConnections() {
        var edges = Map.of("3", Set.of("4","5"), "4", Set.of("5"), "5", Set.of("1"));
        assertTrue(PhasePatch.reaches(edges, "3", "1", new HashSet<>()));
        assertTrue(PhasePatch.reaches(edges, "3", "3", new HashSet<>()));
        assertFalse(PhasePatch.reaches(edges, "1", "3", new HashSet<>()));
    }

    @Test void integerControlsRespectNativeLimits() {
        var ratio = new BitwigNativeParameter(null,false,1,16,null,true);
        assertTrue(ratio.accepts(1));
        assertTrue(ratio.accepts(16));
        assertFalse(ratio.accepts(1.5));
        assertFalse(ratio.accepts(0));
        assertFalse(ratio.accepts(Double.NaN));
    }
}
