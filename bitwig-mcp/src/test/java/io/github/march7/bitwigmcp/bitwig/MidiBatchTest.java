package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MidiBatchTest {
    @Test void rejectsMissingAndRepeatedTargetsBeforeWriting() {
        var patch = new NotePatch(1.0, null, null, null, null, null, null);
        var change = new Update(1, patch);
        var edits = new Batch(List.of(new Delete(0), change, new Copy(0, patch)));
        assertEquals(change, BitwigArrangementMidi.indexedEdits(edits, 2).get(1));
        assertThrows(BitwigApiException.class, () -> BitwigArrangementMidi.indexedEdits(edits, 1));
        assertThrows(BitwigApiException.class, () -> BitwigArrangementMidi.indexedEdits(
            new Batch(List.of(new Delete(1), change)), 2));
        assertThrows(BitwigApiException.class, () -> BitwigArrangementMidi.indexedEdits(new Copy(2, patch), 2));
    }
}
