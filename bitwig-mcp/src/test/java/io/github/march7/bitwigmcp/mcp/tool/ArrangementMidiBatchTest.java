package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArrangementMidiBatchTest {
    private ArrangementMidiEdit parse(List<?> edits) {
        return ArrangementMidiEditTool.validate(Map.of("track_index", 0, "clip_index", 1, "action", "batch",
            "expected_revision", "v1", "edits", edits), ArrangementMidiEdit.OPERATION);
    }

    @Test void usesOriginalIndicesAndValidatesEachPatch() {
        var copy = Map.of("action", "copy", "note_index", 1, "note", Map.of("content_beat", 3));
        var edit = parse(List.of(copy, Map.of("action", "update", "note_index", 0, "note", Map.of("velocity", 0.3))));
        var batch = assertInstanceOf(ArrangementMidiEdit.Batch.class, edit.action());
        assertEquals(2, batch.edits().size());
        assertEquals(1, assertInstanceOf(ArrangementMidiEdit.Copy.class, batch.edits().getFirst()).noteIndex());
        assertThrows(BitwigApiException.class, () -> parse(List.of(copy,
            Map.of("action", "update", "note_index", 2, "note", Map.of("velocity", 1.2)))));
        assertThrows(BitwigApiException.class, () -> parse(List.of()));
        assertThrows(BitwigApiException.class, () -> parse(List.of(Map.of("action","batch","edits",List.of(copy)))));
        assertThrows(BitwigApiException.class, () -> ArrangementMidiEditTool.validate(Map.of(
            "track_index",0,"clip_index",1,"action","batch","edits",List.of(copy)), ArrangementMidiEdit.OPERATION));
    }
}
