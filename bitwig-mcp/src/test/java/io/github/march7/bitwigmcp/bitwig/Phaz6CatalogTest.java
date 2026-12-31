package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class Phaz6CatalogTest {
    @Test void completeBanks() {
        var voices = List.copyOf(Phaz6Catalog.VOICES.values());
        assertEquals(1056, voices.size());
        assertEquals(33, voices.stream().map(Phaz6Catalog.Voice::bank).distinct().count());
        assertEquals("Say Again.", voices.getFirst().name());
        assertEquals("TopnTetrgl", voices.getLast().name());
        assertEquals("Dexed_01.syx#31", voices.get(31).id());
        assertEquals("SynprezFM_01.syx#0", voices.get(32).id());
        for (int i = 0; i < voices.size(); i++) {
            var v = voices.get(i);
            assertEquals(i + 1, v.request());
            assertEquals(i % 32 + 1, v.slot());
            assertEquals(Phaz6Model.PARAMETERS.keySet(), v.values().keySet());
            v.values().forEach((key, value) -> {
                var spec = Phaz6Model.PARAMETERS.get(key);
                assertTrue(value >= spec.min() && value <= spec.max(), key);
            });
        }
    }

    @Test void searchAndPage() {
        var page = Phaz6Session.search("", "", "", 1055, 20);
        assertEquals(1056, page.get("total"));
        assertEquals(false, page.get("has_more"));
        assertEquals(1, ((List<?>) page.get("results")).size());
        assertEquals(32, Phaz6Session.search("", "synprezfm_32", "", 0, 5).get("total"));
        assertTrue((int) Phaz6Session.search("bELL", "", "bell", 0, 5).get("total") > 0);
        assertEquals(0, Phaz6Session.search("no such voice!","", "", 0, 1).get("total"));
        assertThrows(BitwigApiException.class, () -> Phaz6Session.search("", "", "", -1, 10));
    }
}
