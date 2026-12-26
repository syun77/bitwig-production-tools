package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class ZenologyCatalog {
    static final String FILE = "zenology-browser-2.0.9.csv";
    // The browser export uses one record per line. Only tone names may contain CSV punctuation.
    private static final Pattern ROW = Pattern.compile(
        "(PRST_[A-L] [^,]+),([0-9]{1,4}),(\"(?:[^\"\\r\\n]|\"\")*\"|[^,\"]+),([^,]+)");

    static Map<String, NativePresets.Info> read(Path file) throws IOException {
        var tones = new HashMap<String, NativePresets.Info>();
        try (var reader = Files.newBufferedReader(file)) {
            String header = reader.readLine();
            if (!"Bank,Number,Name,Category".equals(header) && !"\uFEFFBank,Number,Name,Category".equals(header))
                throw new IOException("Invalid ZENOLOGY browser CSV header");
            int line = 1;
            for (String row; (row = reader.readLine()) != null;) {
                line++;
                var fields = ROW.matcher(row);
                if (!fields.matches()) throw new IOException("Invalid ZENOLOGY record at line " + line);
                String bank = fields.group(1);
                int slot = Integer.parseInt(fields.group(2));
                String name = fields.group(3);
                if (name.startsWith("\"")) name = name.substring(1, name.length() - 1).replace("\"\"", "\"");
                String category = fields.group(4);
                if (slot == 0 || name.isBlank() || category.isBlank())
                    throw new IOException("Missing ZENOLOGY metadata at line " + line);
                String key = bank.substring(0, 6) + "#" + slot;
                var info = new NativePresets.Info(name, "", "", bank, "", "factory", "metadata", "", false,
                    new PresetMetadata(category, "", "", "", ""));
                if (tones.put(key, info) != null) throw new IOException("Duplicate ZENOLOGY slot " + key);
            }
        }
        if (tones.isEmpty()) throw new IOException("Empty ZENOLOGY catalog");
        return tones;
    }

    static String family(String category) {
        return switch (category) {
            case "Solo Brass", "Ensemble Brass", "Synth Brass" -> "brass";
            case "Solo Strings", "Ensemble Strings" -> "strings";
            case "Synth Pad/Str", "Synth Bellpad" -> "pad";
            case "Synth Lead" -> "lead";
            case "Synth Pluck" -> "pluck";
            case "Ac.Bass", "E.Bass", "Synth Bass" -> "bass";
            case "Ac.Guitar", "E.Guitar", "Dist.Guitar" -> "guitar";
            case "Ac.Piano", "Pop Piano" -> "piano";
            case "E.Piano1", "E.Piano2", "E.Grand Piano" -> "electric piano";
            case "Pipe Organ", "Reed Organ", "E.Organ" -> "organ";
            case "Vox/Choir" -> "vocal";
            case "Synth FX" -> "fx";
            default -> category;
        };
    }
}
