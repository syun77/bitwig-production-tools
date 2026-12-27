package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PopupSearchTest {
    @Test void searchesWordsInAnyOrderIgnoringCase() {
        assertTrue(BitwigApiFacade.popupQuery("KICK  909").test("909 Kick"));
        assertFalse(BitwigApiFacade.popupQuery("kick 909").test("808 Kick"));
        assertTrue(BitwigApiFacade.popupQuery("").test("Kick"));
    }
}
