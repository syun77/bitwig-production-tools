package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

enum M1Catalog {
    PROGRAM("Program", "preset_prog.bin", 178, 100, 1869, 2200),
    COMBINATION("Combination", "preset_combi.bin", 206, 50, 15158, 1100);

    static final Path RESOURCES = Path.of("/Library/Audio/Plug-Ins/VST/M1.vst/Contents/Resources");
    private static final int FIRST_COUNT = 1350;
    private final String bank;
    final String file;
    private final int stride, extendedCount, extendedStride, lastCount;

    M1Catalog(String bank, String file, int stride, int extendedCount, int extendedStride, int lastCount) {
        this.bank = bank;
        this.file = file;
        this.stride = stride;
        this.extendedCount = extendedCount;
        this.extendedStride = extendedStride;
        this.lastCount = lastCount;
    }

    Map<String, NativePresets.Info> read(Path path) throws IOException {
        // M1 2.4.1 embeds extra programs/kits in the middle section. Only index top-level names.
        int expected = (FIRST_COUNT + lastCount) * stride + extendedCount * extendedStride;
        byte[] data;
        try (var in = Files.newInputStream(path)) {
            data = in.readNBytes(expected + 1);
        }
        if (data.length != expected) throw new IOException("Unsupported M1 layout: " + file);
        var tones = new HashMap<String, NativePresets.Info>();
        var meta = new PresetMetadata("", "", "", "", "");
        int offset = 0;
        for (int i = 0; i < FIRST_COUNT + extendedCount + lastCount; i++) {
            String field = new String(data, offset, 12, StandardCharsets.US_ASCII);
            int end = field.length();
            while (end > 0 && (field.charAt(end - 1) == 0 || field.charAt(end - 1) == ' ')) end--;
            String name = field.substring(0, end);
            if (name.isEmpty() || name.chars().anyMatch(c -> c < 32 || c > 127))
                throw new IOException("Invalid M1 name in " + file + " at " + offset);
            tones.put(Integer.toString(offset), new NativePresets.Info(name.replace('\u007f', '�'),
                "", "", bank, "", "factory", "", "", false, meta));
            offset += i >= FIRST_COUNT && i < FIRST_COUNT + extendedCount ? extendedStride : stride;
        }
        return tones;
    }
}
