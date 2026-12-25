package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

public final class NativePresets {
    public static final Path SERUM = Path.of("/Library/Audio/Presets/Xfer Records/Serum 2 Presets/Presets");
    private static final Pattern HIVE_FIELD = Pattern.compile("(?m)^([A-Za-z]+):\\s*'([^\\r\\n]*)'[ \\t]*$");

    record Info(String name, String embeddedName, String folder, String bank, String author, String library,
                String categorySource, String filename, boolean favorite, PresetMetadata meta) {}

    static Info file(Path path, Path relative, String format, String library) {
        String filename = path.getFileName().toString();
        String name = filename.substring(0, filename.lastIndexOf('.'));
        String folder = relative.getParent() == null ? "" : relative.getParent().toString();
        String embeddedName = "";
        String category = "";
        String source = "";
        String bank = folder;
        String author = "";
        String tags = "";
        String description = "";
        String warning = "";
        boolean serum = format.equals("serumpreset");
        if (serum) library = relative.startsWith("Factory") ? "factory" : relative.startsWith("Packs") ? "packs" : "user";
        if (serum && relative.getNameCount() >= 3 && relative.startsWith("Factory")) {
            category = relative.getName(1).toString();
            source = "folder";
        }
        try (var input = Files.newInputStream(path)) {
            if (serum) {
                byte[] header = input.readNBytes(17);
                if (header.length != 17 || !new String(header, 0, 9, StandardCharsets.US_ASCII).equals("XferJson\0"))
                    throw new IOException("Unsupported Serum header");
                long length = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getLong(9);
                if (length <= 0 || length > 1_048_576) throw new IOException("Invalid Serum metadata length");
                byte[] bytes = input.readNBytes((int) length);
                if (bytes.length != length) throw new IOException("Truncated Serum metadata");
                var json = JsonMapper.shared().readTree(bytes);
                if (!json.isObject()) throw new IOException("Invalid Serum metadata");
                embeddedName = json.path("presetName").asString("");
                author = json.path("presetAuthor").asString("");
                description = (json.path("presetDescription").asString("") + " " +
                    json.path("presetComment").asString("")).strip();
                var values = new StringJoiner(", ");
                for (var tag : json.path("tags")) if (tag.isString()) values.add(tag.asString());
                tags = values.toString();
            } else {
                String header = new String(input.readNBytes(16384), StandardCharsets.UTF_8);
                int end = header.indexOf("*/");
                if (!header.startsWith("/*@Meta") || end < 0) throw new IOException("Unsupported Hive header");
                var matcher = HIVE_FIELD.matcher(header.substring(0, end).replace("\r", ""));
                Map<String, String> fields = new HashMap<>();
                while (matcher.find()) fields.put(matcher.group(1), matcher.group(2).replace("\\r\\n", " ").strip());
                bank = fields.getOrDefault("Bank", folder);
                author = fields.getOrDefault("Author", "");
                category = fields.getOrDefault("Categories", "");
                if (!category.isBlank()) source = "metadata";
                tags = String.join(", ", List.of("Features", "Character").stream()
                    .map(fields::get).filter(Objects::nonNull).toList());
                description = (fields.getOrDefault("Description", "") + " " + fields.getOrDefault("Usage", "")).strip();
            }
        } catch (IOException | tools.jackson.core.JacksonException e) {
            warning = "Unreadable " + format + " metadata";
        }
        if (category.isBlank()) {
            category = serum ? prefix(name) : hiveFolder(folder);
            if (!category.isBlank()) source = serum ? "prefix" : "folder";
        }
        return new Info(name, embeddedName, folder, bank, author, library, source, filename, false,
            new PresetMetadata(category, tags, description, "", warning));
    }

    private static String hiveFolder(String folder) {
        return switch (PresetSearch.fold(Path.of(folder).getFileName().toString()).replaceFirst("^\\d+ +", "")) {
            case "pads", "pads & strings" -> "Pad";
            case "basses", "bass" -> "Bass";
            case "mono leads", "poly leads", "leads" -> "Lead";
            case "plucks & stabs", "plucks" -> "Pluck";
            default -> "";
        };
    }

    static Info spire(String name, String folder, String filename, boolean factory, boolean favorite) {
        String category = factory ? folder : prefix(name);
        return new Info(name, "", folder, folder, "", factory ? "factory" : "user",
            category.isBlank() ? "" : factory ? "folder" : "prefix", filename, favorite,
            new PresetMetadata(category, "", "", "", ""));
    }

    static Info sylenth(Path relative, String name) {
        String file = relative.getFileName().toString();
        String bank = file.substring(0, file.length() - 4);
        String category = switch (name.split("[ _-]+", 2)[0].toUpperCase(Locale.ROOT)) {
            case "BASS", "BAS" -> "Bass";
            case "LEAD" -> "Lead";
            case "PLK", "PLUCK" -> "Pluck";
            case "CHD", "CH" -> "Chord";
            case "SFX", "EFX" -> "FX";
            case "BRS" -> "Brass";
            case "ORG" -> "Organ";
            default -> prefix(name);
        };
        return new Info(name, "", relative.getParent() == null ? "" : relative.getParent().toString(), bank,
            "", bank.toLowerCase(Locale.ROOT).startsWith("factorybank") ? "factory" : "user",
            category.isEmpty() ? "" : "prefix", relative.toString(), false,
            new PresetMetadata(category, "", "", "", ""));
    }

    private static String prefix(String name) {
        return switch (name.split("[ _-]+", 2)[0].toUpperCase(Locale.ROOT)) {
            case "LD" -> "Lead";
            case "BA", "BS" -> "Bass";
            case "PL" -> "Pluck";
            case "PD", "PAD" -> "Pad";
            case "ARP" -> "Arp";
            case "SQ", "SEQ" -> "Seq";
            case "SYN", "SY" -> "Synth";
            case "DR" -> "Drums";
            case "KEY" -> "Keys";
            case "FX" -> "FX";
            default -> "";
        };
    }
}
