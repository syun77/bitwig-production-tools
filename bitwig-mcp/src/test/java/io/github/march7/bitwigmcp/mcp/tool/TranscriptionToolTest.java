package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class TranscriptionToolTest {
    @Test void registersSchema() {
        var controller = org.mockito.Mockito.mock(io.github.march7.bitwigmcp.features.ArrangementController.class);
        var tool = TranscriptionTool.specification(controller, () -> true, null).tool();
        assertEquals("arrangement_transcribe_to_midi", tool.name());
        assertTrue(((java.util.List<?>)tool.inputSchema().get("required")).contains("destination_track"));
    }

    @Test void validatesInputAndClipName() {
        var args = new HashMap<String,Object>(Map.of("project_name","Test","source_track","Synth",
            "destination_track","Inst 6","start_bar",5,"end_bar",12,"instrument","synth_lead"));
        assertEquals("Transcription 5-12",TranscriptionTool.parse(args,"").clipName());
        for (var entry : Map.of("clip_name","../other","start_bar",0,"end_bar",4,
                "source_track","Inst 6","instrument","--help","project_name"," ").entrySet()) {
            var invalid = new HashMap<>(args);
            invalid.put(entry.getKey(),entry.getValue());
            assertThrows(BitwigApiException.class, () -> TranscriptionTool.parse(invalid,""));
        }
    }
}
