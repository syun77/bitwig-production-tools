package io.github.march7.bitwigmcp.bitwig;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class BitwigPresetFavorites {
    private BitwigPresetFavorites() {}

    public static boolean isSpireClap(ClassLoader loader, Path path) throws Exception {
        Object id = new BitwigPresetDescription.Format(loader).read(path).get("device_id");
        return id instanceof String name && (name.equals("clap:org.reveal-sound.spire")
            || name.startsWith("clap:org.reveal-sound.spire:"));
    }

    public static Map<Path, String> sync(ClassLoader loader, List<Path> paths, boolean apply) throws Exception {
        return update(loader, paths, apply, null, null);
    }

    public static void reconcile(ClassLoader loader, Map<Path, Boolean> expected, Map<Path, Boolean> desired) throws Exception {
        if (!expected.keySet().equals(desired.keySet())) throw new IllegalArgumentException("Different favorite scope");
        update(loader, List.copyOf(expected.keySet()), true, expected, desired);
    }

    private static Map<Path, String> update(ClassLoader loader, List<Path> paths, boolean apply,
            Map<Path, Boolean> expected, Map<Path, Boolean> desired) throws Exception {
        if (paths.isEmpty()) return Map.of();
        return onUi(loader, () -> {
            var manager = loader.loadClass("mw");
            Object favorites = manager.getMethod("zXc").invoke(manager.getMethod("Daj").invoke(null));
            if (favorites == null) throw new IllegalStateException("Bitwig Favorites is unavailable");
            return edit(loader, favorites, paths, apply, expected, desired);
        });
    }

    static <T> T onUi(ClassLoader loader, Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        var ui = loader.loadClass("nf");
        if (Boolean.TRUE.equals(ui.getMethod("gDu").invoke(null))) task.run();
        else ui.getMethod("DkT", Runnable.class).invoke(null, task);
        try {
            return task.get(10, TimeUnit.SECONDS);
        } finally {
            task.cancel(false);
        }
    }

    static Map<Path, String> edit(ClassLoader loader, Object favorites, List<Path> paths, boolean apply,
            Map<Path, Boolean> expected, Map<Path, Boolean> desired) throws Exception {
        var referenceType = loader.loadClass("com.bitwig.base.io.rkz");
        var reference = referenceType.getConstructor(File.class);
        var contains = favorites.getClass().getMethod("DkT", referenceType);
        var add = favorites.getClass().getMethod("EsT", referenceType);
        var remove = favorites.getClass().getMethod("pjD", referenceType);
        var pending = new LinkedHashMap<Path, Object>();
        var results = new LinkedHashMap<Path, String>();
        for (Path path : paths) {
            Object item = reference.newInstance(path.toFile());
            boolean present = (Boolean) contains.invoke(favorites, item);
            if (expected != null && present != expected.get(path))
                throw new IllegalStateException("Favorites changed during preview");
            if (present != (desired == null || desired.get(path))) pending.put(path, item);
            else results.put(path, present ? "already_favorite" : "absent");
        }
        var touched = new ArrayList<Path>();
        try {
            for (var candidate : pending.entrySet()) {
                Path path = candidate.getKey();
                boolean enable = desired == null || desired.get(path);
                if (apply) {
                    touched.add(path);
                    (enable ? add : remove).invoke(favorites, candidate.getValue());
                    if ((Boolean) contains.invoke(favorites, candidate.getValue()) != enable)
                        throw new IllegalStateException("Bitwig favorite update failed");
                }
                results.put(path, !apply ? "ready" : enable ? "added" : "removed");
            }
        } catch (Exception failure) {
            for (Path path : touched.reversed()) {
                try {
                    Object item = pending.get(path);
                    boolean original = expected != null && expected.get(path);
                    if ((Boolean) contains.invoke(favorites, item) != original)
                        (original ? add : remove).invoke(favorites, item);
                } catch (Exception rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        return results;
    }
}
