package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Normal user collections only. All lookup and modification happens on Bitwig's UI thread. */
public final class BitwigPresetCollections {
    private BitwigPresetCollections() {}

    public record Selection(String name, boolean create, String revision) {
        public Selection(String name, boolean create) { this(name, create, null); }

        public Selection {
            if (name == null || name.isBlank() || !name.equals(name.strip()) || name.equals(".") || name.equals("..")
                    || name.matches("(?s).*[\\p{Cntrl}/\\\\:].*") || name.equalsIgnoreCase("favorites")
                    || name.getBytes(StandardCharsets.UTF_8).length > 240)
                throw new IllegalArgumentException("Invalid collection name");
        }
    }

    private static Object manager(ClassLoader loader) throws Exception {
        return loader.loadClass("mw").getMethod("Daj").invoke(null);
    }

    private static boolean ordinary(ClassLoader loader, Object item) throws Exception {
        return loader.loadClass("oh").isInstance(item) && Boolean.FALSE.equals(item.getClass().getMethod("Daj").invoke(item));
    }

    public static List<String> names(ClassLoader loader) throws Exception {
        return BitwigPresetFavorites.onUi(loader, () -> {
            var manager = manager(loader);
            var names = new ArrayList<String>();
            for (Object item : (List<?>) manager.getClass().getMethod("eKB").invoke(manager)) {
                if (ordinary(loader, item)) names.add((String) item.getClass().getMethod("gfE").invoke(item));
            }
            return names;
        });
    }

    public record State(String identity, String revision) {}
    public record Change(String action, String from, String to, String revision) {}
    private static final Map<Object,UUID> sessions = new WeakHashMap<>();

    private static Path file(Object item) throws Exception {
        Object ref = item.getClass().getMethod("VbI").invoke(item);
        return (Path) ref.getClass().getMethod("VbI").invoke(ref);
    }

    private static String digest(byte[] data) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data));
    }

    // File identity is only a hint for finding a renamed collection. Never authorize an edit with it.
    private static State state(Object item) throws Exception {
        Path path = file(item);
        var attrs = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile()) throw new IllegalStateException();
        String key = attrs.fileKey() + "/" + attrs.creationTime();
        String id = attrs.fileKey() == null ? "" : digest(key.getBytes(StandardCharsets.UTF_8));
        return new State(id, sessions.computeIfAbsent(item, ignored -> UUID.randomUUID()) + "/" + id + "/" + digest(Files.readAllBytes(path)));
    }

    public static Map<String,State> inventory(ClassLoader loader) throws Exception {
        return BitwigPresetFavorites.onUi(loader, () -> {
            var result = new TreeMap<String,State>();
            var manager = manager(loader);
            for (Object item : (List<?>) manager.getClass().getMethod("eKB").invoke(manager))
                if (ordinary(loader,item)) result.put((String)item.getClass().getMethod("gfE").invoke(item), state(item));
            return result;
        });
    }

    private static Object lookup(Object manager, String name) throws Exception {
        return manager.getClass().getMethod("gfE", String.class).invoke(manager, name);
    }

    public static String change(ClassLoader loader, Change change, boolean apply) throws Exception {
        new Selection(change.from(), false);
        return BitwigPresetFavorites.onUi(loader, () -> {
            var manager = manager(loader);
            var item = lookup(manager,change.from());
            if ("forget".equals(change.action()) && item == null) return "";
            if (!ordinary(loader,item) || !change.from().equals(item.getClass().getMethod("gfE").invoke(item)))
                throw new IllegalStateException();
            State before = state(item);
            if (!before.revision().equals(change.revision())) throw new IllegalStateException();
            boolean rename = "rename".equals(change.action());
            if ("accept".equals(change.action())) return before.identity();
            if (rename) {
                new Selection(change.to(), false);
                if (lookup(manager,change.to()) != null ||
                    Files.exists(file(item).resolveSibling(change.to()+".collection"),LinkOption.NOFOLLOW_LINKS))
                    throw new IllegalStateException();
            } else if (!"delete".equals(change.action())) throw new IllegalArgumentException();
            if (!apply) return before.identity();

            Path original = file(item);
            Path directory = Path.of(System.getProperty("user.home"),".bitwig-mcp","collection-backups",UUID.randomUUID().toString());
            Files.createDirectories(directory);
            Path backup = Files.copy(original,directory.resolve(original.getFileName()));
            if (!before.revision().endsWith("/"+digest(Files.readAllBytes(backup)))) throw new IllegalStateException();
            if (rename) item.getClass().getMethod("DkT",String.class).invoke(item,change.to());
            else manager.getClass().getMethod("EsT",loader.loadClass("on")).invoke(manager,item);
            if (lookup(manager,change.from()) != null || Files.exists(original)) throw new IllegalStateException();
            if (!rename) return "";
            if (lookup(manager,change.to()) != item || !change.to().equals(item.getClass().getMethod("gfE").invoke(item)))
                throw new IllegalStateException();
            return state(item).identity();
        });
    }

    public static Map<Path,String> edit(ClassLoader loader, Selection selection, List<Path> paths,
            Map<Path,Boolean> expected, Map<Path,Boolean> desired) throws Exception {
        boolean apply = expected != null;
        return BitwigPresetFavorites.onUi(loader, () -> {
            var manager = manager(loader);
            var type = manager.getClass();
            Object item = type.getMethod("gfE", String.class).invoke(manager, selection.name());
            if (selection.create()) {
                // The native creator also recolors an existing collection. Never call it on a match.
                if (item != null) throw new IllegalStateException("Collection already exists");
                if (!apply) {
                    var empty = new HashMap<Path,String>();
                    paths.forEach(path -> empty.put(path, "ready"));
                    return empty;
                }
                item = type.getMethod("DkT", String.class, int.class).invoke(manager, selection.name(), 7);
            }
            if (!ordinary(loader, item) || !selection.name().equals(item.getClass().getMethod("gfE").invoke(item)))
                throw new IllegalStateException("Collection missing, reserved or renamed");
            if (selection.revision() != null && !selection.revision().equals(state(item).revision()))
                throw new IllegalStateException("Collection changed since inventory");
            return BitwigPresetFavorites.edit(loader, item, paths, apply, expected, desired);
        });
    }
}
