package io.github.march7.bitwigmcp.bitwig;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        if (paths.isEmpty()) return Map.of();
        var task = new FutureTask<>(() -> onEventThread(loader, paths, apply));
        var ui = loader.loadClass("nf");
        if (Boolean.TRUE.equals(ui.getMethod("gDu").invoke(null))) task.run();
        else ui.getMethod("DkT", Runnable.class).invoke(null, task);
        try {
            return task.get(10, TimeUnit.SECONDS);
        } finally {
            task.cancel(false);
        }
    }

    private static Map<Path, String> onEventThread(ClassLoader loader, List<Path> paths, boolean apply) throws Exception {
        var manager = loader.loadClass("mw");
        Object favorites = manager.getMethod("zXc").invoke(manager.getMethod("Daj").invoke(null));
        if (favorites == null) throw new IllegalStateException("Bitwig Favorites is unavailable");
        var referenceType = loader.loadClass("com.bitwig.base.io.rkz");
        var reference = referenceType.getConstructor(File.class);
        var contains = favorites.getClass().getMethod("DkT", referenceType);
        var add = favorites.getClass().getMethod("EsT", referenceType);
        var remove = favorites.getClass().getMethod("pjD", referenceType);
        var pending = new LinkedHashMap<Path, Object>();
        var results = new LinkedHashMap<Path, String>();
        for (Path path : paths) {
            Object item = reference.newInstance(path.toFile());
            if (Boolean.TRUE.equals(contains.invoke(favorites, item))) results.put(path, "already_favorite");
            else pending.put(path, item);
        }
        var touched = new ArrayList<Object>();
        try {
            for (var candidate : pending.entrySet()) {
                if (apply) {
                    touched.add(candidate.getValue());
                    add.invoke(favorites, candidate.getValue());
                    if (!Boolean.TRUE.equals(contains.invoke(favorites, candidate.getValue()))) {
                        throw new IllegalStateException("Bitwig did not add the preset: " + candidate.getKey());
                    }
                }
                results.put(candidate.getKey(), apply ? "added" : "ready");
            }
        } catch (Exception failure) {
            for (Object item : touched.reversed()) {
                try {
                    if (Boolean.TRUE.equals(contains.invoke(favorites, item))) remove.invoke(favorites, item);
                } catch (Exception rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        return results;
    }
}
