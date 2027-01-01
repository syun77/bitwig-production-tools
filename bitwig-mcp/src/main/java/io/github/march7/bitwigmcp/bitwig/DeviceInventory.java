package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Read local metadata only. Never load third party binaries to discover their names. */
public final class DeviceInventory {
    private static final JsonMapper JSON = JsonMapper.builder().enable(JsonReadFeature.ALLOW_TRAILING_COMMA).build();
    private static final Map<String,String> EXTENSIONS = Map.of("VST3", ".vst3", "VST", ".vst", "CLAP", ".clap");
    public record Entry(String name, String format, String id, boolean indexed, Path path) {
        public boolean insertable() { return !id.isBlank(); }
    }
    private final List<Entry> entries = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    public static DeviceInventory local() {
        Path home = Path.of(System.getProperty("user.home"));
        return new DeviceInventory(Path.of("/Applications/Bitwig Studio.app/Contents/Resources/Library/devices"),
            home.resolve("Library/Application Support/Bitwig/Bitwig Studio/index"),
            List.of(home.resolve("Library/Audio/Plug-Ins"), Path.of("/Library/Audio/Plug-Ins")));
    }

    DeviceInventory(Path nativeRoot, Path index, List<Path> roots) {
        Map<String, String> ids = new HashMap<>();
        Map<String, Set<String>> indexed = new HashMap<>();
        try (var files = Files.list(index)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                try {
                    if (name.endsWith("-bitwig-devices.index")) {
                        ids.putAll(nativeIds(read(file)));
                    } else if (name.matches(".*-(vst3|vst2|clap)-[a-zA-Z0-9_]+\\.index")) {
                        String format = name.split("-")[1];
                        var names = indexed.computeIfAbsent(format, k -> new HashSet<>());
                        // The plug-in index stores little-endian length-prefixed UTF-8 bundle names.
                        byte[] bytes = read(file);
                        String suffix = format.equals("vst2") ? ".vst" : "." + format;
                        String data = new String(bytes, StandardCharsets.ISO_8859_1);
                        for (int pos = data.indexOf(suffix); pos >= 0; pos = data.indexOf(suffix, pos + 1)) {
                            int end = pos + suffix.length();
                            for (int start = Math.max(2, end - 255); start < pos; start++) {
                                if (bytes[start-1] == 0 && (bytes[start-2] & 255) == end - start)
                                    names.add(new String(bytes, start, end - start, StandardCharsets.UTF_8));
                            }
                        }
                    }
                } catch (IOException | IllegalArgumentException e) {
                    warnings.add("Cannot read " + name);
                }
            }
        } catch (IOException e) { warnings.add("Bitwig index unavailable"); }
        if (ids.isEmpty()) warnings.add("No compatible native device index");
        if (!Files.isDirectory(nativeRoot)) warnings.add("Factory device folder unavailable");
        for (Path path : bundles(nativeRoot, ".bwdevice", 1)) {
            String file = path.getFileName().toString();
            entries.add(new Entry(stem(file), "bitwig", ids.getOrDefault(file, ""), ids.containsKey(file), path));
        }
        for (Path root : roots) EXTENSIONS.forEach((folder, suffix) -> {
            String format = folder.equals("VST") ? "vst2" : folder.toLowerCase(Locale.ROOT);
            for (Path path : bundles(root.resolve(folder), suffix, 8)) {
                String file = path.getFileName().toString();
                boolean found = indexed.getOrDefault(format, Set.of()).contains(file);
                if (format.equals("vst3") && modules(path, found)) continue;
                String id = switch (file) {
                    case "DENS8.vst3" -> SynthPlugin.DENS8.vst3.substring(5);
                    case "DENS8.clap" -> SynthPlugin.DENS8.clapId;
                    case "Prism XT.clap" -> SynthPlugin.PRISM.clapId;
                    case "MORPH.clap" -> SynthPlugin.MORPH.clapId;
                    case "PHAZ6.clap" -> SynthPlugin.PHAZ6.clapId;
                    default -> "";
                };
                entries.add(new Entry(stem(file), format, id, found, path));
            }
        });
        entries.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::format));
    }

    private static byte[] read(Path file) throws IOException {
        if (Files.size(file) > 32L * 1024 * 1024) throw new IOException("Index too large");
        return Files.readAllBytes(file);
    }

    private static String stem(String name) { return name.substring(0, name.lastIndexOf('.')); }

    private List<Path> bundles(Path root, String suffix, int depth) {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> paths = Files.walk(root, depth)) {
            return paths.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                .filter(Files::exists).toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            warnings.add("Cannot scan " + root.getFileName());
            return List.of();
        }
    }

    private boolean modules(Path bundle, boolean found) {
        Path info = bundle.resolve("Contents/Resources/moduleinfo.json");
        if (!Files.isRegularFile(info)) return false;
        int before = entries.size();
        try {
            for (var item : JSON.readTree(read(info)).path("Classes")) {
                if (!"Audio Module Class".equals(item.path("Category").asString(""))) continue;
                String id = item.path("CID").asString("");
                String name = item.path("Name").asString("");
                if (!name.isBlank() && id.matches("(?i)[a-f0-9]{32}"))
                    entries.add(new Entry(name, "vst3", id, found, bundle));
            }
        } catch (IOException | tools.jackson.core.JacksonException e) {
            warnings.add("Invalid moduleinfo: " + bundle.getFileName());
        }
        return entries.size() > before;
    }

    // Bitwig device index v25. Only accept records whose UUID also occurs in the header table.
    static Map<String, String> nativeIds(byte[] bytes) {
        var data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 21 || data.getInt(0) != 0x62776476 || data.getInt(4) != 25) return Map.of();
        int count = data.getInt(10);
        if (count < 1 || count > (bytes.length - 21) / 16) return Map.of();
        Set<UUID> known = new HashSet<>();
        for (int i = 14; i < 14 + 16 * count; i += 16) known.add(new UUID(data.getLong(i), data.getLong(i+8)));
        Map<String,String> ids = new HashMap<>();
        for (int pos = 21 + 16 * count; pos <= bytes.length - 10;) {
            int length = data.getInt(pos) & 0xffffff;
            if (length < 6 || length > bytes.length - pos - 4) break;
            int end = pos + 4 + length;
            int size = Short.toUnsignedInt(data.getShort(pos + 8));
            int tags = pos + 10 + size;
            if (data.get(pos + 3) == 3 && tags <= end - 38) {
                int n = data.getInt(tags);
                if (n >= 0 && n <= (end - tags - 38) / 4) {
                    int offset = tags + 22 + 4 * n;
                    UUID id = new UUID(data.getLong(offset + 8), data.getLong(offset));
                    if (known.contains(id)) ids.put(new String(bytes, pos+10, size, StandardCharsets.UTF_8), id.toString());
                }
            }
            pos = end;
        }
        return ids;
    }

    // A bundle identifier and a CLAP descriptor ID need not be the same.
    static Map<String,Object> bundleInfo(Path bundle) {
        var out=new LinkedHashMap<String,Object>();
        out.put("path",bundle.toString());
        Path info=bundle.resolve("Contents/Info.plist");
        if(!Files.isRegularFile(info) || !Files.isExecutable(Path.of("/usr/bin/plutil"))) return out;
        try {
            if(Files.size(info)>1024*1024) return out;
            Process proc=new ProcessBuilder("/usr/bin/plutil","-convert","json","-o","-","--",info.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try(var input=proc.getInputStream()) {
                byte[] data=input.readNBytes(2097152);
                if(proc.waitFor(2,java.util.concurrent.TimeUnit.SECONDS) && proc.exitValue()==0) {
                    var dict=JSON.readTree(data);
                    for(String key:List.of("CFBundleIdentifier","CFBundleName","CFBundleShortVersionString","CFBundleExecutable"))
                        if(dict.has(key)) out.put(key,dict.path(key).asString(""));
                }
            } finally { if(proc.isAlive()) proc.destroyForcibly(); }
        } catch(IOException e) { out.put("error",e.getMessage()); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); }
        return out;
    }

    boolean installed(String name) { return entries.stream().anyMatch(e->e.name().equalsIgnoreCase(name)); }
    public Entry resolve(String name, String format) {
        var matches = entries.stream().filter(e -> e.name().equalsIgnoreCase(name)
            && (format == null || e.format().equals(format))).toList();
        if (matches.size() != 1 || !matches.getFirst().insertable())
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "device_insert",
                "Expected one installed device with a known ID for " + name + ". Check plugin_inventory or supply an explicit ID.");
        return matches.getFirst();
    }

    public Map<String,Object> search(String query, String format, int offset, int limit, PresetIndex presets) {
        Map<?,?> counts = Map.of();
        try { counts = (Map<?,?>) presets.status().get("by_plugin"); }
        catch (java.sql.SQLException e) { warnings.add("Preset index unavailable"); }
        var matches = entries.stream().filter(e -> format == null || format.equals(e.format()))
            .filter(e -> e.name().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))).toList();
        var rows = new ArrayList<Map<String,Object>>();
        for (Entry e : matches.stream().skip(offset).limit(limit).toList()) {
            List<String> search = new ArrayList<>();
            if (PresetIndex.PLUGINS.contains(e.name())) search.add("preset_search");
            if (e.name().equals("Prism XT")) search.add("prism_preset_select");
            if (e.name().equals("PHAZ6")) search.add("phaz6_preset_search");
            if (e.name().equals("DENS8") || e.name().equals("PHAZ6")) search.add("preset_recommend");
            rows.add(Map.of("name", e.name(), "format", e.format(), "id", e.id(), "path", e.path().toString(),
                "installed", true, "bitwig_indexed", e.indexed(), "direct_insert", e.insertable(),
                "preset_tools", search, "indexed_presets", counts.containsKey(e.name()) ? counts.get(e.name()) : 0));
        }
        return Map.of("total", matches.size(), "offset", offset, "devices", rows, "warnings", warnings);
    }
}
