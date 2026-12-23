package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PresetRenderDigestTest {
    @TempDir Path directory;

    @Test
    void metadataRegrowthDoesNotChangeDeviceOrResourceFingerprint() throws IOException {
        var before = preset("before", "original", 1, 2);
        var edited = preset("edited", "longer description", 1, 2);
        assertNotEquals(before.fileSha256(), edited.fileSha256());
        assertEquals(before.renderKey(), edited.renderKey());
        assertNotEquals(before.renderKey(), preset("device", "original", 3, 2).renderKey());
        assertNotEquals(before.renderKey(), preset("resource", "original", 1, 3).renderKey());
    }

    @Test
    void unknownOrTruncatedFormatsUseTheFullFileHash() throws IOException {
        Path file = Files.writeString(directory.resolve("unknown"), "BtWg00030002");
        var first = PresetRenderDigest.read(file);
        assertNull(first.audioSha256());
        var second = PresetRenderDigest.read(Files.writeString(file, "other format"));
        assertNotEquals(first.renderKey(), second.renderKey());
    }

    private PresetRenderDigest preset(String name, String metadata, int device, int resource) throws IOException {
        byte[] bytes = metadata.getBytes(StandardCharsets.US_ASCII);
        int deviceOffset = BitwigPresetFile.HEADER_SIZE + bytes.length;
        int resourcesOffset = deviceOffset + Integer.BYTES;
        byte[] header = String.format(Locale.ROOT, "BtWg0003000200c9%08x%016x00", deviceOffset, resourcesOffset)
            .getBytes(StandardCharsets.US_ASCII);
        byte[] file = ByteBuffer.allocate(resourcesOffset + Integer.BYTES).put(header).put(bytes)
            .putInt(device).putInt(resource).array();
        return PresetRenderDigest.read(Files.write(directory.resolve(name), file));
    }
}
