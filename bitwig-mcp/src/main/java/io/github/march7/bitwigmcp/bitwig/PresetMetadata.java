package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Bounded read of the metadata block only. Unknown layouts fall back to filename search. */
public record PresetMetadata(String category, String tags, String comment, String deviceId, String warning) {
    public static PresetMetadata read(Path path) {
        try {
            ByteBuffer data = ByteBuffer.wrap(BitwigPresetFile.metadataRegion(path));
            data.position(BitwigPresetFile.HEADER_SIZE);
            if (data.getInt() != 4 || !string(data).equals("meta")) throw new IOException("Missing meta block");
            Map<String, String> fields = new HashMap<>();
            for (int marker = data.getInt(); marker != 0; marker = data.getInt()) {
                if (marker != 1) throw new IOException("Unknown field marker");
                String key = string(data);
                switch (data.get()) {
                    case 8 -> fields.put(key, string(data));
                    case 3 -> data.getInt();
                    case 25 -> {
                        int count = data.getInt();
                        if (count < 0 || count > data.remaining() / 4) throw new IOException("Invalid list");
                        for (int i = 0; i < count; i++) string(data);
                    }
                    default -> throw new IOException("Unsupported metadata type");
                }
            }
            return new PresetMetadata(fields.getOrDefault("preset_category", ""), fields.getOrDefault("tags", ""),
                fields.getOrDefault("comment", ""), fields.getOrDefault("device_id", ""), "");
        } catch (IOException | BufferUnderflowException e) {
            return new PresetMetadata("", "", "", "", e.getMessage() == null ? "Incomplete metadata" : e.getMessage());
        }
    }

    private static String string(ByteBuffer data) throws IOException {
        int size = data.getInt();
        long bytes = size < 0 ? (size & 0x7fffffffL) * 2 : size;
        if (bytes > data.remaining()) throw new IOException("Invalid string length");
        byte[] content = new byte[(int) bytes];
        data.get(content);
        return new String(content, size < 0 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8);
    }
}
