package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class AvengerCatalog {
    static final String FILE = "avenger-browser-2.5.3.csv";
    // Browser export, one tone per line. Only the name can contain commas or quotes.
    private static final Pattern ROW = Pattern.compile(
        "([^,\"]+),([^,\"]+),(\"(?:[^\"\\r\\n]|\"\")*\"|[^,\"]+)");

    static Map<String, NativePresets.Info> read(Path file) throws IOException {
        var tones = new HashMap<String, NativePresets.Info>();
        try (var reader = Files.newBufferedReader(file)) {
            String header = reader.readLine();
            if (!"bank,category,name".equals(header) && !"\uFEFFbank,category,name".equals(header))
                throw new IOException("Invalid Avenger browser CSV header");
            int line = 1;
            for (String row; (row = reader.readLine()) != null;) {
                line++;
                var fields = ROW.matcher(row);
                if (!fields.matches()) throw new IOException("Invalid Avenger record at line " + line);
                String bank = fields.group(1).strip();
                String category = fields.group(2).strip();
                String name = fields.group(3);
                if (name.startsWith("\"")) name = name.substring(1, name.length() - 1).replace("\"\"", "\"");
                if (bank.isEmpty() || category.isEmpty() || name.isBlank())
                    throw new IOException("Missing Avenger metadata at line " + line);
                String library = bank.equals("Factory") || bank.equals("Factory 2") ? "factory" : "packs";
                var info = new NativePresets.Info(name, "", "", bank, "", library, "metadata", "", false,
                    new PresetMetadata(category, "", "", "", ""));
                // Stable across reordering. A browser entry has no file or program number.
                String key = bank.length() + ":" + bank + category.length() + ":" + category + name;
                if (tones.put(key, info) != null) throw new IOException("Duplicate Avenger tone at line " + line);
            }
        }
        if (tones.isEmpty()) throw new IOException("Empty Avenger catalog");
        return tones;
    }

    static String family(String category) {
        return switch (category) {
            case "Plucked" -> "pluck";
            case "Bells" -> "bell";
            case "Voice" -> "vocal";
            case "Effects" -> "fx";
            default -> null;
        };
    }
}
