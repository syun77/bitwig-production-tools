package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.MidiCopy;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MidiCopyToolTest {
    @Test void writesBareSynthVJsonAndReportsClipboardFailure() {
        var facade = mock(BitwigApiFacade.class);
        var host = mock(ControllerHost.class);
        when(facade.getHost()).thenReturn(host);
        var logger = new StructuredLogger(new Logger(host), "copy-test");
        when(facade.selectedMidiForClipboard()).thenReturn(new MidiCopy.Payload(
            "bitwig-synthv-midi", 1, "Bitwig MIDI", 0, 4, 1.0 / 240, false, 0, 4,
            List.of(new MidiCopy.Note(60, 0, .5, 100, 0))));
        var bytes = new AtomicReference<byte[]>();
        var tool = MidiCopyTool.specification(facade, logger, bytes::set);
        var request = new McpSchema.CallToolRequest("midi_copy_to_clipboard", Map.of(), null);
        assertEquals(request.name(), tool.tool().name());
        var result = tool.callHandler().apply(null, request);
        assertFalse(result.isError());
        var notification = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(host).scheduleTask(notification.capture(), eq(0L));
        notification.getValue().run();
        verify(host).showPopupNotification("MDIクリップのコピー開始");
        var json = JsonMapper.shared().readTree(bytes.get());
        assertEquals("bitwig-synthv-midi", json.get("format").asString());
        assertEquals(1, json.get("version").asInt());
        assertEquals(60, json.get("notes").get(0).get("pitch").asInt());
        assertEquals(4, json.get("lengthBeats").asDouble());
        var failed = MidiCopyTool.specification(facade, logger, data -> { throw new IOException("failed"); });
        assertTrue(failed.callHandler().apply(null, request).isError());
    }
}
