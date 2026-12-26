package io.github.march7.bitwigmcp.mcp;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetFavorites;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetCollections;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetCollections.Selection;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.presets.PresetIndex.AuditionFile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetCollections.Change;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Accessed only after the audition servlet checks loopback, Host and POST Origin. */
final class FavoriteSync {
    private final PresetIndex index;
    private final ClassLoader loader;
    record Input(String token, Map<String,String> hashes, Set<String> local, Set<String> base,
                         String collection, Boolean create, Boolean list, Change change, String revision) {}
    private record Plan(String token, long created, Map<String,String> hashes, Map<String,AuditionFile> files,
                        Map<Path,Boolean> before, Map<Path,Boolean> after, Set<String> merged, Selection selection) {}
    private Plan pending;
    private record ChangePlan(String token, long created, Change change) {}
    private ChangePlan changePlan;

    private Object manage(Change change) throws Exception {
        BitwigPresetCollections.change(loader, change, false);
        pending = null;
        changePlan = new ChangePlan(UUID.randomUUID().toString(), System.nanoTime(), change);
        return Map.of("token", changePlan.token());
    }

    FavoriteSync(PresetIndex index, ClassLoader loader) {
        this.index = index;
        this.loader = loader;
    }

    static boolean merge(boolean local, boolean remote, boolean base) {
        // An unseen preset starts with a false baseline, preserving either side's existing star.
        return local == base ? remote : local;
    }

    private Object preview(Input in, Selection selection) throws Exception {
        var files = index.auditionFiles(in.hashes());
        if (files.isEmpty()) throw new IllegalStateException();
        var paths = files.values().stream().map(AuditionFile::path).toList();
        var states = selection == null ? BitwigPresetFavorites.sync(loader, paths, false)
            : BitwigPresetCollections.edit(loader, selection, paths, null, null);
        var before = new LinkedHashMap<Path,Boolean>();
        var after = new LinkedHashMap<Path,Boolean>();
        var merged = new TreeSet<String>();
        var changes = new ArrayList<Map<String,String>>();
        files.forEach((id,file) -> {
            boolean local = in.local().contains(id);
            boolean remote = switch (states.get(file.path())) {
                case "already_favorite" -> true;
                case "ready" -> false;
                default -> throw new IllegalStateException();
            };
            boolean value = merge(local, remote, (selection == null || !selection.create()) && in.base().contains(id));
            before.put(file.path(), remote);
            after.put(file.path(), value);
            if (value) merged.add(id);
            if (local != remote) changes.add(Map.of("side", local == value ? "Bitwig" : "HTML",
                "action", value ? "追加" : "解除", "name", index.auditionLabel(file)));
        });
        changePlan = null;
        pending = new Plan(UUID.randomUUID().toString(), System.nanoTime(), in.hashes(), files, before, after, merged, selection);
        // Batch review spans multiple single-use tokens. Compare exact scopes and membership on re-preview.
        return Map.of("token", pending.token(), "count", files.size(), "changes", changes,
                "matched", new TreeSet<>(files.keySet()), "merged", merged);
    }

    private Object apply(String token, boolean collections) throws Exception {
        if (collections && changePlan != null && changePlan.token().equals(token)) {
            var plan = changePlan;
            changePlan = null;
            if (System.nanoTime() - plan.created() > TimeUnit.MINUTES.toNanos(5)) throw new IllegalStateException();
            String identity = BitwigPresetCollections.change(loader, plan.change(), true);
            return Map.of("change", plan.change(), "identity", identity);
        }
        var plan = pending;
        if (plan == null || collections != (plan.selection() != null) || !plan.token().equals(token)
                || System.nanoTime() - plan.created() > TimeUnit.MINUTES.toNanos(5)) throw new IllegalStateException();
        pending = null;
        if (!plan.files().equals(index.auditionFiles(plan.hashes()))) throw new IllegalStateException();
        if (plan.selection() == null) BitwigPresetFavorites.reconcile(loader, plan.before(), plan.after());
        else {
            BitwigPresetCollections.edit(loader, plan.selection(), List.copyOf(plan.before().keySet()), plan.before(), plan.after());
            var state = BitwigPresetCollections.inventory(loader).get(plan.selection().name());
            return Map.of("scope", plan.files().keySet(), "merged", plan.merged(), "identity", state.identity());
        }
        return Map.of("scope", plan.files().keySet(), "merged", plan.merged());
    }

    void handle(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if ("GET".equals(req.getMethod())) {
            res.setHeader("Cross-Origin-Opener-Policy", "unsafe-none");
            res.setHeader("Content-Security-Policy", "default-src 'none'; connect-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'");
            try (var page = FavoriteSync.class.getResourceAsStream("/favorite-sync.html")) {
                Objects.requireNonNull(page).transferTo(res.getOutputStream());
            }
            return;
        }
        if (!"application/json".equals(req.getContentType()) || req.getContentLengthLong() < 1
                || req.getContentLengthLong() > 2_000_000) {
            res.sendError(400);
            return;
        }
        res.setContentType("application/json;charset=UTF-8");
        var json = JsonMapper.shared();
        try {
            var in = json.readValue(req.getInputStream(), Input.class);
            boolean collections = "/collections".equals(req.getPathInfo());
            Object result;
            if (in.token() != null) result = apply(in.token(), collections);
            else if (collections && Boolean.TRUE.equals(in.list())) {
                var states = BitwigPresetCollections.inventory(loader);
                result = Map.of("names", states.keySet(), "states", states);
            } else if (collections && in.change() != null) result = manage(in.change());
            else result = preview(in, collections ? new Selection(in.collection(), Boolean.TRUE.equals(in.create()), in.revision()) : null);
            res.getWriter().write(json.writeValueAsString(result));
        } catch (Exception e) {
            res.setStatus(409);
            res.getWriter().write("{\"error\":\"同期できません。索引と登録状態を確認し、もう一度プレビューしてください。\"}");
        }
    }
}
