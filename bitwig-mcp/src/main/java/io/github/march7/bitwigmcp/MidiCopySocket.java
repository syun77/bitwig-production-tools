package io.github.march7.bitwigmcp;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;

/** Local, single-purpose RemoteConnection endpoint. No MIDI or clipboard contents cross the socket. */
final class MidiCopySocket implements AutoCloseable {
    private static final byte[] COMMAND = "@midi_copy_to_clipboard\n".getBytes(StandardCharsets.US_ASCII);
    private final ServerSocket server;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final Callable<Integer> copy;

    MidiCopySocket(int port, Callable<Integer> copy) throws IOException {
        this.copy = copy;
        server = new ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"));
        Thread.ofPlatform().daemon().name("MCP MIDI copy").start(this::listen);
    }

    int port() { return server.getLocalPort(); }

    private void listen() {
        while (!server.isClosed()) {
            try {
                Socket peer = server.accept();
                if (!busy.compareAndSet(false, true)) {
                    peer.close();
                    continue;
                }
                Thread.startVirtualThread(() -> {
                    try (peer) {
                        handle(peer);
                    } catch (IOException ignored) {
                        // A disconnected controller must not stop the listener or cause a retry.
                    } finally {
                        busy.set(false);
                    }
                });
            } catch (IOException e) {
                if (!server.isClosed()) close();
            }
        }
    }

    private void handle(Socket peer) throws IOException {
        peer.setSoTimeout(1500);
        var in = new DataInputStream(peer.getInputStream());
        // RemoteConnection may prefix the outgoing packet with its big-endian byte length.
        int first = in.readUnsignedByte();
        if (first == 0) {
            if (in.readUnsignedByte() != 0 || in.readUnsignedShort() != COMMAND.length) return;
            first = in.readUnsignedByte();
        }
        if (first != COMMAND[0]) return;
        for (int i = 1; i < COMMAND.length; ++i) {
            if (in.readUnsignedByte() != COMMAND[i]) return;
        }
        if (server.isClosed()) return;
        String response;
        try {
            response = Integer.toString(copy.call());
        } catch (BitwigApiException e) {
            response = "CLIP";
        } catch (Exception e) {
            response = "FAILED";
        }
        var out = new DataOutputStream(peer.getOutputStream());
        out.writeInt(response.length());
        out.writeBytes(response);
    }

    @Override public void close() {
        try { server.close(); } catch (IOException ignored) {}
    }
}
