package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.MidiCopy;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class MidiCopyTool {
    private static final String NAME = "midi_copy_to_clipboard";

    private MidiCopyTool() {}

    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade facade, StructuredLogger logger) {
        return specification(facade, logger, MidiCopyTool::writeClipboard);
    }

    interface Clipboard {
        void write(byte[] data) throws IOException, InterruptedException;
    }

    static McpServerFeatures.SyncToolSpecification specification(
            BitwigApiFacade facade, StructuredLogger logger, Clipboard clipboard) {
        var tool = McpSchema.Tool.builder()
            .name(NAME)
            .description("Overwrite the macOS clipboard with the selected Arranger MIDI clip for Synthesizer V (bitwig-synthv-midi v1). Select one clip with play stop within 16384/240 beats. Does not expand loops.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","properties":{},"additionalProperties":false}
                """)
            .build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(NAME, logger, () -> {
                var host = facade.getHost();
                host.scheduleTask(() -> host.showPopupNotification("MDIクリップのコピー開始"), 0);
                var payload = copy(facade, clipboard);
                return Map.of("note_count", payload.notes().size(), "length_beats", payload.lengthBeats(),
                    "format", payload.format(), "version", payload.version());
            })).build();
    }

    public static int copySelected(BitwigApiFacade facade) throws IOException, InterruptedException {
        return copy(facade, MidiCopyTool::writeClipboard).notes().size();
    }

    private static MidiCopy.Payload copy(
            BitwigApiFacade facade, Clipboard clipboard) throws IOException, InterruptedException {
        var payload = facade.selectedMidiForClipboard();
        clipboard.write(JsonMapper.shared().writeValueAsBytes(payload));
        return payload;
    }

    private static void writeClipboard(byte[] json) throws IOException, InterruptedException {
        var process = new ProcessBuilder("/usr/bin/pbcopy").start();
        // Bound both the pipe write and the wait, even for large clips.
        var timeout = CompletableFuture.runAsync(process::destroyForcibly,
            CompletableFuture.delayedExecutor(5, TimeUnit.SECONDS));
        try {
            try (var input = process.getOutputStream()) {
                input.write(json);
            }
            if (process.waitFor() != 0) throw new IOException("macOSクリップボードに書き込めませんでした。");
        } finally {
            timeout.cancel(false);
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
