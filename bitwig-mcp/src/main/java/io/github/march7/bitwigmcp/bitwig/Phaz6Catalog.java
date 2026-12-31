package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.util.*;
import java.util.zip.ZipInputStream;

import static io.github.march7.bitwigmcp.bitwig.Phaz6Session.require;

/** Factory order is part of the VST request protocol, independent of ZIP entry order. */
final class Phaz6Catalog {
    static final int SIZE = 33 * 32;
    static final int RESTORE = SIZE + 1;
    private static final String[][] CATEGORIES = {
        {"Bass","BASS|BAS |SYNBA"}, {"Bell","BELL|CHIME|GLOCK"}, {"Brass","BRASS|HORN|TRUMP|TROMB"},
        {"Keys","PIAN|KEY|EP |ORGAN|RHOD|CLAV|PIANO|HARPSI"}, {"Lead","LEAD|SOLO"}, {"Pad","PAD|CHOIR|VOX"},
        {"Pluck","PLUCK|GUIT|HARP|KOTO|BANJO"}, {"Strings","STR|VIOL|CELLO"}, {"FX","FX|NOISE|WIND|RAIN"},
        {"Percussion","DRUM|KICK|SNARE|TOM|PERC|HAT|CYMB"}
    };

    record Voice(int request, String id, String bank, int slot, String name, String category, byte[] data) {
        Map<String, Object> info() {
            return Map.of("preset_id", id, "bank", bank, "slot", slot, "name", name, "category", category,
                "algorithm", 1 + (data[110] & 31), "feedback", data[111] & 7);
        }

        // Mirror Cartridge::unpackProgram, including OP6-first packing and APVTS range limits.
        Map<String, Integer> values() {
            var result = new TreeMap<String, Integer>();
            result.put("algorithm", 1 + (data[110] & 31));
            result.put("feedback", data[111] & 7);
            for (int op = 1; op <= 6; op++) {
                int base = (6 - op) * 17;
                String key = "op" + op + ".";
                result.put(key + "enabled", 1);
                result.put(key + "level", data[base + 14] & 127);
                result.put(key + "mode", data[base + 15] & 1);
                result.put(key + "coarse", (data[base + 15] >> 1) & 31);
                result.put(key + "fine", Math.min(99, data[base + 16] & 127));
                result.put(key + "detune", ((data[base + 12] >> 3) & 15) - 7);
                for (int i = 1; i <= 4; i++) {
                    result.put(key + "rate" + i, data[base + i - 1] & 127);
                    result.put(key + "eg_level" + i, data[base + i + 3] & 127);
                }
            }
            return result;
        }
    }

    static final Map<String, Voice> VOICES = load();

    private static Map<String, Voice> load() {
        var banks = new HashMap<String, byte[]>();
        try (var zip = new ZipInputStream(Phaz6Catalog.class.getResourceAsStream("/phaz6/builtin_pgm.zip"))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                byte[] bytes = zip.readNBytes(4105);
                if (bytes.length != 4104 || bytes[0] != (byte) 0xf0 || bytes[1] != 0x43 ||
                    bytes[3] != 9 || bytes[4] != 32 || bytes[5] != 0 || bytes[4103] != (byte) 0xf7)
                    throw new IOException("Invalid DX7 bank " + entry.getName());
                int sum = 0;
                for (int i = 6; i <= 4102; i++) sum += bytes[i] & 127;
                if ((sum & 127) != 0 || banks.put(entry.getName(), bytes) != null)
                    throw new IOException("Invalid checksum or duplicate bank " + entry.getName());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read PHAZ6 factory library", e);
        }
        var voices = new LinkedHashMap<String, Voice>();
        for (int i = 0; i < SIZE; i++) {
            String bank = i < 32 ? "Dexed_01" : String.format(Locale.ROOT, "SynprezFM_%02d", i / 32);
            int slot = i % 32;
            int pos = 6 + slot * 128;
            byte[] data = Arrays.copyOfRange(banks.get(bank + ".syx"), pos, pos + 128);
            String id = bank + ".syx#" + slot;
            var text = new StringBuilder();
            for (int j = 118; j < 128; j++) {
                int c = data[j] & 127;
                text.append((char) switch (c) { case 92 -> 'Y'; case 126 -> '>'; case 127 -> '<'; default -> Math.max(32, c); });
            }
            String name = text.toString().trim();
            voices.put(id, new Voice(i + 1, id, bank, slot + 1, name, category(name), data));
        }
        return Collections.unmodifiableMap(voices);
    }

    private static String category(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        for (var row : CATEGORIES)
            for (var pattern : row[1].split("[|]")) if (upper.contains(pattern)) return row[0];
        return "Other";
    }

    static Map<String, Object> search(String query, String bank, String category, int offset, int limit) {
        require(offset >= 0 && limit > 0 && limit <= 100, "Expected offset >= 0 and limit 1..100");
        var terms = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
        var matches = VOICES.values().stream()
            .filter(v -> bank.isBlank() || v.bank.equalsIgnoreCase(bank))
            .filter(v -> category.isBlank() || v.category.equalsIgnoreCase(category))
            .filter(v -> {
                String text = (v.name + " " + v.bank + " " + v.category).toLowerCase(Locale.ROOT);
                return Arrays.stream(terms).allMatch(text::contains);
            }).toList();
        var page = matches.stream().skip(offset).limit(limit).map(Voice::info).toList();
        return Map.of("library_size", SIZE, "total", matches.size(), "offset", offset, "results", page,
            "has_more", offset + page.size() < matches.size());
    }
}
