package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;

final class BitwigPresetFile {
    static final int HEADER_SIZE = 42;

    private BitwigPresetFile() {}

    record Layout(int deviceOffset, long resourcesOffset) {
        byte[] renderHeader(byte[] header) {
            // Keep the format and resource boundary, independent of the metadata region size.
            return ByteBuffer.allocate(26).put(header, 0, 16).put(header, 40, 2)
                .putLong(resourcesOffset == 0 ? 0 : resourcesOffset - deviceOffset).array();
        }
    }

    static Layout layout(byte[] header, long size) {
        if (header.length != HEADER_SIZE) return null;
        String text = new String(header, StandardCharsets.US_ASCII);
        if (!text.startsWith("BtWg00030002")) return null;
        try {
            if (Integer.parseUnsignedInt(text.substring(12, 16), 16) == 0) return null;
            int device = Integer.parseUnsignedInt(text.substring(16, 24), 16);
            long resources = Long.parseLong(text.substring(24, 40), 16);
            Integer.parseUnsignedInt(text.substring(40, 42), 16);
            if (device <= HEADER_SIZE || device >= size
                    || (resources != 0 && (resources <= device || resources >= size))) return null;
            return new Layout(device, resources);
        } catch (NumberFormatException error) {
            return null;
        }
    }

    static byte[] metadataRegion(Path file) throws IOException {
        try (var input = Files.newInputStream(file)) {
            byte[] header = BitwigPresetFile.readHeader(input);
            var layout = BitwigPresetFile.layout(header, Files.size(file));
            if (layout == null || layout.deviceOffset() > 1_048_576) {
                throw new IOException("Unsupported Bitwig metadata region");
            }
            int offset = layout.deviceOffset();
            byte[] region = Arrays.copyOf(header, offset);
            int read = input.readNBytes(region, header.length, region.length - header.length);
            if (read != region.length - header.length) throw new IOException("Incomplete preset header");
            return region;
        }
    }

    static byte[] readHeader(InputStream input) throws IOException {
        return input.readNBytes(HEADER_SIZE);
    }
}
