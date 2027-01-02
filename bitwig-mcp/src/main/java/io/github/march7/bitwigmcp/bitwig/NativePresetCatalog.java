package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;

public final class NativePresetCatalog {
    static final String SEARCH = "native_preset_search";
    private static final String INSERT = "device_nested_insert";
    private static final String EXT = ".bwpreset";
    private final Map<String,Path> roots;
    private final Metadata metadata;

    interface Metadata {
        UUID device(Path file) throws ReflectiveOperationException, IOException;
    }

    record Entry(Path file,String name,String key,UUID uuid) {
        Map<String,String> describe() {
            return Map.of("name",name,"preset",key,"device_uuid",uuid.toString());
        }
    }

    NativePresetCatalog(Map<String,Path> roots,Metadata metadata) {
        this.roots=roots;
        this.metadata=metadata;
    }

    public static Path packages() {
        return Path.of(System.getProperty("user.home"),"Library/Application Support/Bitwig/Bitwig Studio/installed-packages");
    }

    public static Map<String,PresetMetadata> polymer(ClassLoader loader) throws IOException {
        var entries=new LinkedHashMap<String,PresetMetadata>();
        try {
            var format=new BitwigPresetDescription.Format(loader);
            for (var item:local(loader).find("",UUID.fromString(Polymer.ID),false)) {
                Map<?,?> data=format.read(item.file());
                entries.put(item.key(),new PresetMetadata(Objects.toString(data.get("preset_category"),""),
                    Objects.toString(data.get("tags"),""),Objects.toString(data.get("comment"),""),Polymer.ID,""));
            }
        } catch (ReflectiveOperationException | BitwigApiException error) {
            throw new IOException("Could not read Polymer metadata",error);
        }
        return entries;
    }

    static NativePresetCatalog local(ClassLoader loader) {
        Path home=Path.of(System.getProperty("user.home"));
        try {
            var format=new BitwigPresetDescription.Format(loader);
            var uuid=loader.loadClass("com.bitwig.flt.file.format.Eu1").getMethod("acJ",Map.class);
            return new NativePresetCatalog(Map.of(
                "packages",packages(),
                "library",home.resolve("Documents/Bitwig Studio/Library/Presets")),
                file -> (UUID)uuid.invoke(null,format.read(file)));
        } catch (ReflectiveOperationException error) {
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR,SEARCH,"Bitwig preset metadata reader unavailable");
        }
    }

    private static String fold(String value) {
        return Normalizer.normalize(value,Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    static boolean same(String a,String b) {
        return fold(a).equals(fold(b));
    }

    // Compare keys against enumerated files only. Never resolve a client-supplied path.
    private List<Entry> find(String query,UUID device,boolean exact) {
        String needle=fold(query.strip());
        if (needle.endsWith(EXT)) needle=needle.substring(0,needle.length()-EXT.length());
        if (needle.isBlank() && (exact || device==null))
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,exact?INSERT:SEARCH,"Specify a preset name or device UUID");
        var found=new ArrayList<Entry>();
        for (var root:roots.entrySet()) {
            Path dir=root.getValue();
            if (!Files.isDirectory(dir)) continue;
            try (var files=Files.find(dir,Integer.MAX_VALUE,(path,attrs)->attrs.isRegularFile()
                    && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXT))) {
                var iterator=files.iterator();
                while (iterator.hasNext()) {
                    Path file=iterator.next();
                    String leaf=file.getFileName().toString();
                    String name=leaf.substring(0,leaf.length()-EXT.length());
                    String key=root.getKey()+"/"+dir.relativize(file);
                    if (exact ? !fold(name).equals(needle) && !fold(key.substring(0,key.length()-EXT.length())).equals(needle)
                              : !fold(name).contains(needle)) continue;
                    try {
                        UUID id=metadata.device(file);
                        if (id!=null && (device==null || device.equals(id))) found.add(new Entry(file,name,key,id));
                    } catch (IOException | InvocationTargetException unsupported) {
                        // Third-party and older files can lack a native device UUID.
                    }
                }
            } catch (IOException | UncheckedIOException | ReflectiveOperationException error) {
                throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR,exact?INSERT:SEARCH,
                    "Could not inspect preset location: "+root.getKey());
            }
        }
        found.sort(Comparator.comparing((Entry e)->!same(e.name(),query)).thenComparing(Entry::key));
        return found;
    }

    Map<String,Object> search(String query,UUID device,int offset,int limit) {
        var matches=find(query,device,false);
        return Map.of("total",matches.size(),"offset",offset,"presets",
            matches.stream().skip(offset).limit(limit).map(Entry::describe).toList());
    }

    Entry resolve(String name,UUID uuid) {
        var matches=find(name,uuid,true);
        if (matches.isEmpty()) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,INSERT,
            "No matching native preset for this device. Check native_preset_search");
        if (matches.size()>1) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,INSERT,
            "Ambiguous preset. Supply a preset key from native_preset_search: "+matches.stream().limit(5).map(Entry::key).toList());
        return matches.getFirst();
    }
}
