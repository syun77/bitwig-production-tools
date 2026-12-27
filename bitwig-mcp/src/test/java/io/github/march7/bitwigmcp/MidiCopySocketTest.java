package io.github.march7.bitwigmcp;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MidiCopySocketTest {
    private static final String COPY = "@midi_copy_to_clipboard\n";

    @Test void stableExtensionDefinition() {
        var definition = new BitwigMcpExtensionDefinition();
        assertFalse(definition.isUsingBetaAPI());
        assertEquals(26, definition.getRequiredAPIVersion());
    }

    @Test void acceptsOnlyCopyAndFramesResult() throws Exception {
        var calls = new AtomicInteger();
        for (boolean framed : new boolean[]{false, true}) {
            try (var server = new MidiCopySocket(0, () -> { calls.incrementAndGet(); return 70; })) {
                assertEquals("70", send(server, COPY, framed));
            }
        }
        try (var server = new MidiCopySocket(0, calls::incrementAndGet)) {
            assertNull(send(server, "@x", false));
        }
        assertEquals(2, calls.get());
    }

    @Test void reportsErrorsWithoutClipboardContents() throws Exception {
        try (var server = new MidiCopySocket(0, () -> {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "copy", "empty");
        })) {
            assertEquals("CLIP", send(server, COPY, true));
        }
        try (var server = new MidiCopySocket(0, () -> { throw new IOException("clipboard"); })) {
            assertEquals("FAILED", send(server, COPY, false));
        }
    }

    private String send(MidiCopySocket server, String command, boolean framed) throws IOException {
        try (var socket = new Socket("127.0.0.1", server.port())) {
            socket.setSoTimeout(3000);
            var out = new DataOutputStream(socket.getOutputStream());
            if (framed) out.writeInt(command.length());
            out.writeBytes(command);
            var in = new DataInputStream(socket.getInputStream());
            byte[] header = in.readNBytes(4);
            if (header.length == 0) return null;
            int size = java.nio.ByteBuffer.wrap(header).getInt();
            assertTrue(size > 0 && size <= 12);
            return new String(in.readNBytes(size), StandardCharsets.US_ASCII);
        }
    }
}
