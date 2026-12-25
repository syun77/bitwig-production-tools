package io.github.march7.bitwigmcp.features.presets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;

/** Read only the program names in observed Sylenth1 FBCh banks. Slot numbers are one-based. */
final class SylenthBank {
    private static final int MAX_SIZE = 1_048_576;
    private static final int PROGRAMS = 512;

    static Map<Integer, String> read(Path bank) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(bank)) {
            bytes = input.readNBytes(MAX_SIZE + 1);
        }
        ByteBuffer header = ByteBuffer.wrap(bytes);
        if (bytes.length < 180 || bytes.length > MAX_SIZE || header.getInt(0) != 0x43636e4b // CcnK
                || header.getInt(4) != bytes.length - 8 || header.getInt(8) != 0x46424368 // FBCh
                || header.getInt(16) != 0x73796c31 || header.getInt(24) != PROGRAMS
                || header.getInt(156) != bytes.length - 160)
            throw new IOException("Unsupported Sylenth1 FXB header");
        int version = header.order(ByteOrder.LITTLE_ENDIAN).getInt(164);
        if (version == 3045) {
            try (var stream = new InflaterInputStream(new ByteArrayInputStream(bytes, 168, bytes.length - 168))) {
                bytes = stream.readNBytes(MAX_SIZE + 1);
            }
        } else if (version == 3031) {
            bytes = Arrays.copyOfRange(bytes, 160, bytes.length);
        } else throw new IOException("Unknown Sylenth1 version " + version);
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int parameters = version == 3045 ? 244 : 243;
        int stride = parameters * 4 + 36;
        if (bytes.length != 20 + PROGRAMS * stride || data.getInt(0) != 0x73796c31 ||
                data.getInt(4) != version || data.getInt(8) != PROGRAMS || data.getInt(12) != parameters)
            throw new IOException("Invalid Sylenth1 program layout");

        Map<Integer, String> names = new LinkedHashMap<>();
        Set<ByteBuffer> init = new HashSet<>();
        for (int i = 0; i < PROGRAMS; i++) {
            int start = 20 + i * stride;
            int offset = start + parameters * 4;
            int end = offset;
            while (end < offset + 36 && bytes[end] != 0) end++;
            String name = new String(bytes, offset, end - offset, StandardCharsets.UTF_8).strip();
            if (name.isEmpty() || name.equalsIgnoreCase("Init")) {
                init.add(data.slice(start, parameters * 4));
            } else if (!name.startsWith("=/") && !name.startsWith("///") && !name.startsWith("ATTENTION WITH ")) {
                names.put(i + 1, name);
            }
        }
        // Some banks use renamed Init slots for contact details and credits.
        names.keySet().removeIf(slot -> init.contains(data.slice(20 + (slot - 1) * stride, parameters * 4)));
        return names;
    }
}
