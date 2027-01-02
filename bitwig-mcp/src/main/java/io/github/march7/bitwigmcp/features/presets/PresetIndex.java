package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;
import io.github.march7.bitwigmcp.bitwig.NativePresetCatalog;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

import java.sql.Connection;
import io.github.march7.bitwigmcp.features.SearchTagStore;
import java.sql.SQLException;
import java.util.*;

public final class PresetIndex {
    public static final List<String> PLUGINS = List.of("Serum", "Serum 2", "Spire", "VPS Avenger", "Hive", "ZENOLOGY", "Xpand!2", "Sylenth1", "Polymer");
    private final Path library;
    private final Path database;
    private final NativeIndex nativeIndex;
    interface PolymerSource { Map<String,PresetMetadata> read() throws IOException; }
    private final PolymerSource polymer;

    public PresetIndex(Path library, Path database) {
        this(library, database, null);
    }

    PresetIndex(Path library, Path database, NativeIndex nativeIndex) {
        this(library,database,nativeIndex,null);
    }

    PresetIndex(Path library,Path database,NativeIndex nativeIndex,PolymerSource polymer) {
        this.polymer=polymer;
        this.nativeIndex = nativeIndex;
        this.library = library.toAbsolutePath();
        this.database = database.toAbsolutePath();
    }

    public static PresetIndex local() {
        return local(null);
    }

    public static PresetIndex local(ClassLoader loader) {
        Path home = Path.of(System.getProperty("user.home"));
        return new PresetIndex(home.resolve("Documents/Bitwig Studio/Library/Presets"),
            home.resolve(".bitwig-mcp/preset-index.sqlite3"),
            new NativeIndex(NativePresets.SERUM, Path.of("/Library/Audio/Presets/u-he/Hive"),
                home.resolve("Library/Audio/Presets/u-he/Hive"), SpireWorkspace.SETTINGS,
                home.resolve("Library/Application Support/LennarDigital/Sylenth1/SoundBanks"),
                home.resolve(".bitwig-mcp").resolve(ZenologyCatalog.FILE),
                home.resolve(".bitwig-mcp").resolve(AvengerCatalog.FILE), M1Catalog.RESOURCES),
            loader==null ? null : () -> NativePresetCatalog.polymer(loader));
    }

    record Entry(String plugin, String relative, String stamp, PresetMetadata meta,
                 NativeIndex.Source source, String locator, NativePresets.Info info) {
        Entry(String plugin, String relative, String stamp, PresetMetadata meta) {
            this(plugin, relative, stamp, meta, null, relative, null);
        }

        String id() { return UUID.nameUUIDFromBytes(relative.getBytes(StandardCharsets.UTF_8)).toString(); }
        String version() {
            return format().equals("spire") ? String.join("\0", info.library(), info.folder(), info.name(), info.filename()) : stamp;
        }
        Path nativePath() {
            if (source.catalog()) return source.path();
            return source.path().resolve(format().equals("fxb") ? info.filename() : locator);
        }
        // Companion IDs use stable logical keys even when the source lives in a package.
        Path file(Path library) {
            Path root = library;
            Path key = Path.of(relative);
            if (plugin.equals("Polymer") && key.getNameCount() > 2) {
                if (key.startsWith("Polymer/packages")) {
                    root = NativePresetCatalog.packages();
                    key = key.subpath(2, key.getNameCount());
                } else if (key.startsWith("Polymer/library")) {
                    key = key.subpath(2, key.getNameCount());
                }
            }
            key = key.normalize();
            if (key.isAbsolute() || key.startsWith("..")) throw new IllegalArgumentException("Invalid preset path");
            return root.resolve(key);
        }
        void checkFile(Path library) throws IOException {
            if (format().equals("spire")) return;
            Path file = source == null ? file(library) : nativePath();
            if (!stamp.equals(PresetPreview.stamp(file))) throw new IOException("Source changed. Refresh preset_index");
        }
        String format() { return source == null ? "bwpreset" : source.format(); }
        String root() { return source == null ? plugin : source.key(); }
    }
    record Snapshot(Map<String, Entry> entries, Set<String> offline, Map<String, PresetPreview> previews,
                    Map<String, SearchTagStore.Cached> tags) {
        Snapshot(Map<String,Entry> entries, Set<String> offline, Map<String,PresetPreview> previews) {
            this(entries, offline, previews, Map.of());
        }
        Snapshot(Map<String, Entry> entries, Set<String> offline) { this(entries, offline, Map.of()); }
    }

    private Connection open() throws SQLException {
        return new org.sqlite.JDBC().connect("jdbc:sqlite:" + database, new Properties());
    }

    // Cache decoded rows only. Roots, source files and preview WAVs can change independently.
    private record CacheKey(Object file, long size, java.nio.file.attribute.FileTime modified, Set<String> missing) {}
    private CacheKey cacheKey;
    private Snapshot cached;

    private CacheKey key(Set<String> missing) {
        try {
            if (!Files.notExists(database.resolveSibling(database.getFileName() + "-wal"))) return null;
            var attrs = Files.readAttributes(database, BasicFileAttributes.class);
            return new CacheKey(attrs.fileKey(), attrs.size(), attrs.lastModifiedTime(), missing);
        } catch (IOException ignored) {
            return null;
        }
    }

    private Set<String> missingRoots(Connection db) throws SQLException {
        Set<String> missing = nativeIndex == null ? new TreeSet<>() : nativeIndex.offline(db);
        for (String plugin : PLUGINS) if (!plugin.equals("Polymer") && !Files.isDirectory(library.resolve(plugin))) missing.add(plugin);
        return missing;
    }

    synchronized Snapshot indexed() throws SQLException {
        if (!Files.exists(database)) return new Snapshot(Map.of(), Set.copyOf(PLUGINS));
        try (Connection db = open()) {
            db.setAutoCommit(false);
            var missing = missingRoots(db);
            var current = key(missing);
            if (current != null && current.equals(cacheKey)) return cached;
            var data = read(db, missing);
            cached = data;
            cacheKey = current;
            return data;
        }
    }

    public void warmUp() {
        try {
            indexed();
        } catch (SQLException ignored) {
            // Startup must not depend on the index. The first request retries and reports errors.
        }
    }

    synchronized Snapshot snapshot() throws SQLException {
        return available(indexed());
    }

    private PresetPreview currentPreview(Snapshot data, Entry entry) {
        var preview = data.previews().get(entry.relative());
        if (preview == null) return null;
        try {
            entry.checkFile(library);
            return preview.available(false) ? preview : null;
        } catch (IOException ignored) {
            return null;
        }
    }

    private Snapshot available(Snapshot data) {
        var previews = new HashMap<String, PresetPreview>();
        for (String key : data.previews().keySet()) {
            var preview = currentPreview(data, data.entries().get(key));
            if (preview != null) previews.put(key, preview);
        }
        return new Snapshot(data.entries(), data.offline(), previews, data.tags());
    }

    private Snapshot read(Connection db, Set<String> missing) throws SQLException {
        var snapshot = saved(db);
        snapshot.offline().addAll(missing);
        if (nativeIndex != null) nativeIndex.read(db, snapshot.entries(), snapshot.offline());
        snapshot.entries().values().removeIf(entry -> snapshot.offline().contains(entry.root()));
        return new Snapshot(Collections.unmodifiableMap(snapshot.entries()), Collections.unmodifiableSet(snapshot.offline()),
            Collections.unmodifiableMap(PreviewStore.read(db, snapshot.entries())), SearchTagStore.read(db));
    }

    private Snapshot saved(Connection db) throws SQLException {
        Map<String, Entry> entries = new HashMap<>();
        Set<String> offline = new TreeSet<>(PLUGINS);
        try (var statement = db.createStatement();
             var rows = statement.executeQuery("SELECT * FROM roots LEFT JOIN presets USING(plugin)")) {
            while (rows.next()) {
                String plugin = rows.getString("plugin");
                if (rows.getBoolean("online")) offline.remove(plugin);
                String relative = rows.getString("relative");
                if (relative != null) entries.put(relative, new Entry(plugin, relative, rows.getString("stamp"),
                    new PresetMetadata(rows.getString("category"), rows.getString("tags"), rows.getString("comment"),
                        rows.getString("device"), rows.getString("warning"))));
            }
        }
        return new Snapshot(entries, offline);
    }

    private void scan(String plugin, Map<String, Entry> previous, Map<String, Entry> current) throws IOException {
        if (plugin.equals("Polymer") && polymer!=null) {
            for (var item:polymer.read().entrySet()) {
                String relative=plugin+"/"+item.getKey();
                var entry=new Entry(plugin,relative,"",item.getValue());
                String stamp=PresetPreview.stamp(entry.file(library));
                Entry old=previous.get(relative);
                current.put(relative,old!=null && stamp.equals(old.stamp()) && item.getValue().equals(old.meta())
                    ? old : new Entry(plugin,relative,stamp,item.getValue()));
            }
            return;
        }
        Path directory = library.resolve(plugin).toRealPath();
        if (!Files.isDirectory(directory)) throw new IOException("Missing preset directory");
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                if (attributes.isRegularFile() && path.toString().toLowerCase(Locale.ROOT).endsWith(".bwpreset")) {
                    String relative = Path.of(plugin).resolve(directory.relativize(path)).toString();
                    String stamp = attributes.size() + "/" + attributes.lastModifiedTime();
                    Entry old = previous.get(relative);
                    current.put(relative, old != null && stamp.equals(old.stamp()) && old.meta().warning().isEmpty()
                        ? old : new Entry(plugin, relative, stamp, PresetMetadata.read(path)));
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public synchronized Map<String, Object> refresh() throws SQLException, IOException {
        Files.createDirectories(database.getParent());
        try (Connection db = open(); var statement = db.createStatement()) {
            db.setAutoCommit(false);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS roots(plugin TEXT PRIMARY KEY, online INTEGER)");
            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS presets(relative TEXT PRIMARY KEY, plugin TEXT, stamp TEXT,
                    category TEXT, tags TEXT, comment TEXT, device TEXT, warning TEXT)
                """);
            var previous = saved(db).entries();
            int changed = 0, reused = 0, deleted = 0;
            Map<String, String> errors = new TreeMap<>();
            try (var root = db.prepareStatement("INSERT OR REPLACE INTO roots VALUES(?,?)");
                 var put = db.prepareStatement("INSERT OR REPLACE INTO presets VALUES(?,?,?,?,?,?,?,?)");
                 var remove = db.prepareStatement("DELETE FROM presets WHERE relative=?")) {
                for (String plugin : PLUGINS) {
                    Map<String, Entry> current = new HashMap<>();
                    try {
                        scan(plugin, previous, current);
                    } catch (IOException | SecurityException e) {
                        errors.put(plugin, e.toString());
                    }
                    root.setString(1, plugin);
                    root.setBoolean(2, !errors.containsKey(plugin));
                    root.executeUpdate();
                    if (errors.containsKey(plugin)) continue;
                    for (Entry entry : current.values()) {
                        if (previous.get(entry.relative()) == entry) {
                            reused++;
                            continue;
                        }
                        var meta = entry.meta();
                        int i = 1;
                        for (String value : List.of(entry.relative(), plugin, entry.stamp(), meta.category(),
                                meta.tags(), meta.comment(), meta.deviceId(), meta.warning())) put.setString(i++, value);
                        put.executeUpdate();
                        changed++;
                    }
                    for (Entry old : previous.values()) {
                        if (old.plugin().equals(plugin) && !current.containsKey(old.relative())) {
                            remove.setString(1, old.relative());
                            deleted += remove.executeUpdate();
                        }
                    }
                }
            }
            if (nativeIndex != null) {
                var nativeCounts = nativeIndex.refresh(db, errors);
                changed += nativeCounts.changed();
                reused += nativeCounts.reused();
                deleted += nativeCounts.deleted();
            }
            var data = available(read(db, missingRoots(db)));
            PresetTags.update(db, data.entries().values(), e -> data.previews().get(e.relative()), true);
            var result = summary(data);
            result.put("changed", changed);
            result.put("reused", reused);
            result.put("deleted", deleted);
            result.put("errors", errors);
            db.commit();
            cacheKey = null;
            return result;
        }
    }

    public synchronized Map<String, Object> status() throws SQLException {
        return summary(snapshot());
    }

    private Map<String, Object> summary(Snapshot snapshot) {
        var result = new LinkedHashMap<String, Object>();
        Map<String, Integer> counts = new TreeMap<>(), warnings = new TreeMap<>();
        for (String plugin : PLUGINS) if (!snapshot.offline().contains(plugin)) counts.put(plugin, 0);
        Map<String, Integer> formats = new TreeMap<>();
        for (Entry entry : snapshot.entries().values()) {
            if (snapshot.offline().contains(entry.root())) continue;
            formats.merge(entry.format(), 1, Integer::sum);
            counts.merge(entry.plugin(), 1, Integer::sum);
            if (!entry.meta().warning().isEmpty()) warnings.merge(entry.meta().warning(), 1, Integer::sum);
        }
        result.put("total", counts.values().stream().mapToInt(Integer::intValue).sum());
        result.put("by_plugin", counts);
        result.put("by_format", formats);
        result.put("unavailable", snapshot.offline());
        result.put("warnings", warnings);
        result.put("preview_count", snapshot.previews().size());
        result.put("indexed", Files.exists(database));
        return result;
    }

    Path library() { return library; }
    Path cache() { return database.resolveSibling("preset-previews"); }

    synchronized void store(Map<Entry, PresetPreview> previews) throws SQLException, IOException {
        if (previews.isEmpty()) return;
        for (var entry : previews.keySet()) entry.checkFile(library);
        try (var db = open()) {
            db.setAutoCommit(false);
            PreviewStore.put(db, previews);
            PresetTags.update(db, previews.keySet(), previews::get, false);
            db.commit();
            cacheKey = null;
        }
    }

    public record AuditionFile(String plugin, Path path, String stamp) {}

    public String auditionLabel(AuditionFile file) {
        Path root=file.path().startsWith(NativePresetCatalog.packages()) ? NativePresetCatalog.packages() : library;
        return root.relativize(file.path()).toString();
    }

    public AuditionFile auditionFile(String id, String wavHash) throws SQLException, IOException {
        var file = auditionFiles(Map.of(id, wavHash)).get(id);
        if (file == null) throw new IOException("Stale audition");
        return file;
    }

    public synchronized AuditionFile loadFile(String id) throws SQLException, IOException {
        var snapshot = snapshot();
        for (var entry : snapshot.entries().values()) {
            if (!entry.id().equals(id)) continue;
            var preview = snapshot.previews().get(entry.relative());
            return resolve(entry, preview, new M1Loads(library));
        }
        throw new IOException("Unknown or offline preset");
    }

    private AuditionFile resolve(Entry entry, PresetPreview preview, M1Loads loads) throws IOException {
        if (entry.info() != null) {
            Path file = loads.resolve(entry, preview);
            if (file == null) throw new IOException("No matching Bitwig export for this preset");
            return new AuditionFile(entry.plugin(), file, PresetPreview.stamp(file));
        }
        Path file = entry.file(library);
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bwpreset"))
            throw new IOException("Invalid preset path");
        entry.checkFile(library);
        return new AuditionFile(entry.plugin(), file, entry.stamp());
    }

    public synchronized Map<String, AuditionFile> auditionFiles(Map<String, String> hashes) throws SQLException, IOException {
        var data = snapshot();
        var files = new TreeMap<String, AuditionFile>();
        var loads = new M1Loads(library);
        for (var entry : data.entries().values()) {
            if (entry.info() != null && !entry.format().equals("m1")) continue;
            var take = data.previews().get(entry.relative());
            if (take == null || !take.wavSha256().equals(hashes.get(entry.id()))) continue;
            files.put(entry.id(), resolve(entry, take, loads));
        }
        return files;
    }

    Map<String,PresetVoicing> voicings() throws SQLException {
        if (!Files.exists(database)) return Map.of();
        try (var db = open()) { return PresetVoicing.read(db); }
    }

    public synchronized Map<String, Object> search(PresetSearch query) throws SQLException {
        var snapshot = indexed();
        var result = query.search(library, snapshot.entries().values(), entry -> currentPreview(snapshot, entry), voicings(), snapshot.tags());
        result.put("unavailable", snapshot.offline());
        result.put("indexed", Files.exists(database));
        return result;
    }
}
