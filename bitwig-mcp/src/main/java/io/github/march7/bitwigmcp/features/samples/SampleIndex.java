package io.github.march7.bitwigmcp.features.samples;

import java.io.IOException;
import io.github.march7.bitwigmcp.features.SearchTags;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Local sample library shared by all registered roots. */
public final class SampleIndex {
    private static final Set<String> EXTENSIONS = Set.of("wav", "wave", "aif", "aiff", "flac", "ogg", "mp3");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> STOP_WORDS = Set.of("a", "an", "the", "and", "of", "for", "with", "sample", "samples");
    private static final Set<String> TYPES = Set.of("kick", "snare", "hihat", "clap", "bass", "vocal",
        "percussion", "rimshot", "cymbal", "pad", "fx", "loop");
    private static final Map<String, String> ALIASES = Map.ofEntries(
        Map.entry("claps", "clap"), Map.entry("pads", "pad"), Map.entry("sfx", "fx"),
        Map.entry("cymbals", "cymbal"), Map.entry("rimshots", "rimshot"),
        Map.entry("サイケトランス", "psytrance"), Map.entry("ハウス", "house"),
        Map.entry("ハードスタイル", "hardstyle"), Map.entry("静か", "quiet"),
        Map.entry("シンバル", "cymbal"), Map.entry("パッド", "pad"), Map.entry("効果音", "fx"),
        Map.entry("kicks", "kick"), Map.entry("bd", "kick"), Map.entry("snares", "snare"),
        Map.entry("hats", "hihat"), Map.entry("hat", "hihat"), Map.entry("hihats", "hihat"),
        Map.entry("vox", "vocal"), Map.entry("vocals", "vocal"), Map.entry("voice", "vocal"),
        Map.entry("perc", "percussion"), Map.entry("loops", "loop"),
        Map.entry("キック", "kick"), Map.entry("スネア", "snare"), Map.entry("ハイハット", "hihat"),
        Map.entry("クラップ", "clap"), Map.entry("ベース", "bass"), Map.entry("ボーカル", "vocal"),
        Map.entry("パーカッション", "percussion"), Map.entry("リムショット", "rimshot"),
        Map.entry("ループ", "loop"), Map.entry("短い", "short"), Map.entry("短め", "short"),
        Map.entry("長い", "long"), Map.entry("長め", "long"), Map.entry("明るい", "bright"),
        Map.entry("暗い", "dark"), Map.entry("テクノ", "techno"));
    private final Path database;

    public SampleIndex(Path database) {
        this.database = database.toAbsolutePath().normalize();
    }

    static String instrumentName(String text) {
        String word = text.strip().toLowerCase(Locale.ROOT).replace("hi-hat", "hihat").replace("hi hat", "hihat");
        String tag = ALIASES.getOrDefault(word, word);
        if (!TYPES.contains(tag) || tag.equals("loop")) throw new IllegalArgumentException("Unknown instrument: " + text);
        return tag;
    }

    private Path soundsRoot() throws IOException {
        Path config = database.resolveSibling("sounds-root.txt");
        Path root = Files.exists(config) ? Path.of(Files.readString(config).strip())
            : Path.of(System.getProperty("user.home"), "Documents", "Sounds");
        if (!root.isAbsolute() || !Files.isDirectory(root))
            throw new IllegalArgumentException("Set an absolute directory in " + config + " and run sample_index_register");
        return root.toRealPath();
    }

    public static SampleIndex local() {
        return new SampleIndex(Path.of(System.getProperty("user.home"), ".bitwig-mcp", "sample-index.sqlite3"));
    }

    public synchronized Map<String, Object> analyze(Path folder, int limit) throws IOException, SQLException {
        return analyze(folder, limit, false);
    }

    public synchronized Map<String, Object> analyze(Path folder, int limit, boolean retry) throws IOException, SQLException {
        if (limit < 0 || limit > 128) throw new IllegalArgumentException("limit must be 0..128");
        Path root = folder == null ? soundsRoot() : folder.toRealPath();
        try (Connection db = open(); var check = db.prepareStatement("SELECT 1 FROM roots WHERE path=?")) {
            check.setString(1, root.toString());
            try (var result = check.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Run sample_index_register with folder=" + root);
            }
            return SampleAnalysis.run(db, root, limit, retry);
        }
    }

    public synchronized Map<String, Object> audition(List<Path> paths, int gapMs, double seconds, double target)
            throws IOException, SQLException {
        if (paths.isEmpty() || paths.size() > 20) throw new IllegalArgumentException("Expected 1..20 samples");
        if (gapMs < 0 || gapMs > 5000 || !Double.isFinite(seconds) || seconds < 0.1 || seconds > 12
                || !Double.isFinite(target) || target < -36 || target > -14)
            throw new IllegalArgumentException("Invalid audition timing or target");
        checkSources(paths);
        var metadata = new LinkedHashMap<Path, Map<String, Object>>();
        try (var db = open(); var query = db.prepareStatement("""
                SELECT duration, kind, bpm, musical_key FROM assets
                LEFT JOIN sample_metadata USING(path) WHERE path=?
                """)) {
            for (Path path : paths) {
                query.setString(1, path.toString());
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) continue;
                    var fields = new LinkedHashMap<String, Object>();
                    fields.put("duration_seconds", rows.getObject("duration"));
                    fields.put("kind", rows.getString("kind"));
                    fields.put("bpm", rows.getObject("bpm"));
                    fields.put("key", rows.getString("musical_key"));
                    metadata.put(path, fields);
                }
            }
        }
        return SampleAuditionBatch.create(database.resolveSibling("sample-audition-batches"), paths,
            gapMs, seconds, target, metadata);
    }

    public static String sourceStamp(Path path) throws IOException {
        return SampleAuditionBatch.stamp(path);
    }

    /** Resolve a numbered preview to its original file. Never load the comparison mix. */
    public synchronized Path source(Path absolutePath, Path manifest, Integer position) throws IOException, SQLException {
        if ((absolutePath == null) == (manifest == null) || (manifest == null) != (position == null))
            throw new IllegalArgumentException("Use absolute_path or manifest_path with position");
        Path source = absolutePath;
        Object stamp = null;
        if (manifest != null) {
            Path root = database.resolveSibling("sample-audition-batches");
            if (!manifest.isAbsolute() || !manifest.startsWith(root) || root.relativize(manifest).getNameCount() != 2
                    || !manifest.equals(manifest.normalize()) || !manifest.endsWith("manifest.json")
                    || !root.toRealPath().resolve(root.relativize(manifest)).equals(manifest.toRealPath())
                    || !Files.isRegularFile(manifest) || Files.size(manifest) > 1_048_576)
                throw new IllegalArgumentException("Use manifest_path returned by sample_audition_batch");
            var batch = tools.jackson.databind.json.JsonMapper.shared().readValue(manifest.toFile(), Map.class);
            if (batch == null || !manifest.toString().equals(batch.get("manifest_path"))
                    || !(batch.get("segments") instanceof List<?> segments) || segments.size() > 20
                    || position < 1 || position > segments.size()
                    || !(segments.get(position - 1) instanceof Map<?,?> item)
                    || !position.equals(item.get("position")) || !(item.get("absolute_path") instanceof String path))
                throw new IllegalArgumentException("Invalid audition manifest or position");
            source = Path.of(path);
            stamp = item.get("source_stamp");
        }
        checkSources(List.of(source));
        if (stamp != null && !SampleAuditionBatch.stamp(source).equals(stamp))
            throw new IllegalArgumentException("Sample changed since audition. Generate a new batch.");
        return source;
    }

    private void checkSources(List<Path> paths) throws IOException, SQLException {
        try (var db = open(); var check = db.prepareStatement("SELECT size, modified FROM assets WHERE path=?")) {
            for (Path path : paths) {
                if (!path.isAbsolute() || path.startsWith(database.getParent().toRealPath().resolve("sample-audition-batches")))
                    throw new IllegalArgumentException("Use the original absolute_path from sample_index_search");
                check.setString(1, path.toString());
                try (var row = check.executeQuery()) {
                    if (!row.next()) throw new IllegalArgumentException("Not an indexed sample: " + path);
                    var attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attrs.isRegularFile() || !Files.isReadable(path) || !path.equals(path.toRealPath()) || attrs.size() != row.getLong(1)
                            || !attrs.lastModifiedTime().toString().equals(row.getString(2)))
                        throw new IllegalArgumentException("Sample changed. Run sample_index_register: " + path);
                }
            }
        }
    }

    public record BitwigPitch(Path source, Double hz, Integer midiNote) {}
    private record Stamp(long size, String modified) {}
    private record IndexedSample(Path path, String name, String folder, String tags, SampleAudio audio, String warning) {}

    public synchronized Map<String, Object> register(Path folder, BitwigPitch pitch) throws IOException, SQLException {
        Path root = folder.toRealPath();
        if (!Files.isDirectory(root)) throw new IllegalArgumentException("folder must be a directory");
        Path pitchPath = pitch == null ? null : pitch.source().toRealPath();
        if (pitchPath != null && !pitchPath.startsWith(root)) {
            throw new IllegalArgumentException("The Bitwig Sampler source is outside the specified folder");
        }
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            Map<String, Object> result = register(connection, root, pitch, pitchPath);
            SampleMetadata.refresh(connection);
            SampleTags.refresh(connection);
            connection.commit();
            return result;
        }
    }

    private Map<String, Object> register(Connection db, Path root, BitwigPitch pitch, Path pitchPath)
            throws IOException, SQLException {
        String rootName = root.toString();
        try (var statement = db.prepareStatement("INSERT OR IGNORE INTO roots(path) VALUES (?)")) {
            statement.setString(1, rootName);
            statement.executeUpdate();
        }
        try (var statement = db.createStatement()) {
            statement.execute("CREATE TEMP TABLE seen(path TEXT PRIMARY KEY)");
        }
        int added = 0, updated = 0, unchanged = 0, metadataOnly = 0;
        List<String> warnings = new ArrayList<>();
        boolean pitchApplied = false;
        try (var lookup = db.prepareStatement("SELECT size, modified FROM assets WHERE path=?");
             var save = db.prepareStatement("""
                 INSERT INTO assets(path,name,folder,tags,size,modified,duration,channels)
                 VALUES (?,?,?,?,?,?,?,?)
                 ON CONFLICT(path) DO UPDATE SET name=excluded.name,folder=excluded.folder,tags=excluded.tags,
                     size=excluded.size,modified=excluded.modified,duration=excluded.duration,channels=excluded.channels,
                     bitwig_tags='', bitwig_pitch_hz=NULL, bitwig_midi_note=NULL
                 """);
             var seen = db.prepareStatement("INSERT INTO seen(path) VALUES (?)");
             var enrich = db.prepareStatement("""
                 UPDATE assets SET bitwig_tags=?,bitwig_pitch_hz=?,bitwig_midi_note=? WHERE path=?
                 """);
             var files = Files.walk(root)) {
            var entries = files.iterator();
            while (entries.hasNext()) {
                Path path = entries.next();
                String extension = extension(path);
                if (!EXTENSIONS.contains(extension)) continue;
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attributes.isRegularFile()) continue;
                String absolute = path.toString();
                Stamp stamp = new Stamp(attributes.size(), attributes.lastModifiedTime().toString());
                lookup.setString(1, absolute);
                boolean exists;
                boolean changed;
                try (var row = lookup.executeQuery()) {
                    exists = row.next();
                    changed = !exists || stamp.size() != row.getLong(1) || !stamp.modified().equals(row.getString(2));
                }
                if (changed) {
                    IndexedSample sample = inspect(path, extension);
                    saveSample(save, sample, stamp);
                    if (exists) updated++; else added++;
                    if (sample.audio() == null) metadataOnly++;
                    if (sample.warning() != null && warnings.size() < 12) warnings.add(absolute + ": " + sample.warning());
                } else {
                    unchanged++;
                }
                if (path.equals(pitchPath)) {
                    enrich.setString(1, pitch.midiNote() == null ? "" : pitchTags(pitch.midiNote()));
                    enrich.setObject(2, pitch.hz(), Types.REAL);
                    enrich.setObject(3, pitch.midiNote(), Types.INTEGER);
                    enrich.setString(4, absolute);
                    enrich.executeUpdate();
                    pitchApplied = true;
                }
                seen.setString(1, absolute);
                seen.executeUpdate();
            }
        } catch (java.io.UncheckedIOException error) {
            throw error.getCause();
        }
        if (pitchPath != null && !pitchApplied) {
            throw new IllegalArgumentException("The Bitwig Sampler source was not an indexed audio file in this scan");
        }
        int removed;
        try (var unlink = db.prepareStatement("DELETE FROM memberships WHERE root=? AND path NOT IN (SELECT path FROM seen)");
             var link = db.prepareStatement("INSERT OR IGNORE INTO memberships(root,path) SELECT ?,path FROM seen");
             var delete = db.createStatement()) {
            unlink.setString(1, rootName);
            removed = unlink.executeUpdate();
            link.setString(1, rootName);
            link.executeUpdate();
            delete.executeUpdate("DELETE FROM assets WHERE path NOT IN (SELECT path FROM memberships)");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("folder", rootName);
        result.put("database_path", database.toString());
        result.put("added", added);
        result.put("updated", updated);
        result.put("unchanged", unchanged);
        result.put("removed_from_folder", removed);
        result.put("metadata_only_processed", metadataOnly);
        result.put("bitwig_pitch_applied", pitchApplied && pitch.midiNote() != null);
        result.put("analysis_warnings", warnings);
        return result;
    }

    private static void saveSample(java.sql.PreparedStatement save, IndexedSample sample, Stamp stamp) throws SQLException {
        save.setString(1, sample.path().toString());
        save.setString(2, sample.name());
        save.setString(3, sample.folder());
        save.setString(4, sample.tags());
        save.setLong(5, stamp.size());
        save.setString(6, stamp.modified());
        save.setObject(7, sample.audio() == null ? null : sample.audio().duration(), Types.REAL);
        save.setObject(8, sample.audio() == null ? null : sample.audio().channels(), Types.INTEGER);
        save.executeUpdate();
    }

    private static IndexedSample inspect(Path path, String extension) {
        SampleAudio audio = null;
        String warning = null;
        if (extension.equals("wav") || extension.equals("wave")) {
            try {
                audio = SampleAudio.readWav(path);
            } catch (IOException error) {
                warning = error.getMessage();
            }
        }
        String name = path.getFileName().toString();
        Set<String> tags = new LinkedHashSet<>();
        for (String word : tokens(name + " " + path.getParent().getFileName())) {
            String tag = ALIASES.getOrDefault(word, word);
            if (TYPES.contains(tag)) tags.add(tag);
        }
        if (audio != null) tags.addAll(audio.tags());
        return new IndexedSample(path, name, path.getParent().toString(), String.join(" ", tags), audio, warning);
    }

    public Map<String, Object> search(String purpose, Path folder, List<String> requiredTerms, int limit) throws IOException, SQLException {
        return search(purpose, folder, requiredTerms, limit, Map.of());
    }

    public synchronized Map<String, Object> search(String purpose, Path folder, List<String> requiredTerms,
            int limit, Map<String, Object> options) throws IOException, SQLException {
        var filters = SampleFilters.parse(options);
        boolean extended = !options.isEmpty();
        if (filters.sounds()) {
            if (folder != null) throw new IllegalArgumentException("library and folder cannot be combined");
            folder = soundsRoot();
        }
        String root = folder == null ? null : folder.toRealPath().toString();
        var requested = SearchTags.query(purpose);
        boolean tagged = requested.active();
        List<String> keywords = searchTerms(purpose).stream().limit(32).toList();
        if (keywords.isEmpty() && !extended && !tagged) throw new IllegalArgumentException("purpose must contain searchable keywords");
        String expression = String.join(" OR ", keywords.stream().map(SampleIndex::ftsTerm).toList());
        var instruments = (tagged ? searchTerms(requested.rest()).stream() : keywords.stream()).filter(TYPES::contains).map(SampleIndex::ftsTerm).toList();
        if (tagged && !extended && !instruments.isEmpty()) {
            expression = "tags:(" + String.join(" OR ", instruments) + ")";
        } else if (!extended && !instruments.isEmpty()) {
            expression = "(" + expression + ") AND tags:(" + String.join(" OR ", instruments) + ")";
        }
        List<List<String>> requiredPhrases = requiredTerms.stream().map(SampleIndex::tokens).distinct().toList();
        var required = new ArrayList<String>();
        for (List<String> phrase : requiredPhrases) {
            if (phrase.isEmpty()) throw new IllegalArgumentException("required_terms must contain letters or numbers");
            required.add("{name folder} : \"" + String.join(" ", phrase) + "\"");
        }
        if (!extended && !tagged && !required.isEmpty()) {
            expression = "(" + expression + ") AND " + String.join(" AND ", required);
            required.clear();
        }
        // With structured filters a missing preference must not discard a candidate.
        var params = new ArrayList<Object>();
        String join = " JOIN search_tags st ON st.source=a.path ";
        if (tagged) {
            params.add(JsonMapper.shared().writeValueAsString(requested.concepts()));
            params.add(requested.concepts().size());
            join += " LEFT JOIN scores sc ON sc.source=a.path ";
        }
        String weight = "0.0";
        if (!expression.isEmpty()) {
            join += (extended || (tagged && instruments.isEmpty()) ? " LEFT JOIN " : " JOIN ") +
                "asset_search(?, 'bm25(4.0,0.35,6.0,6.0)') AS hits ON hits.rowid=a.id";
            weight = "coalesce(hits.rank,0.0)";
            params.add(expression);
        }
        String reference = (String) options.get("similar_to");
        List<String> preferences = extended ? SampleTone.preferences(purpose) : List.of();
        String distance = "";
        if (extended) join += SampleTone.JOIN;
        if (reference != null) {
            join += " JOIN sample_analysis r ON r.path=? AND f.status='ok' AND f.path<>r.path ";
            params.add(reference);
            distance = ", " + SampleTone.DISTANCE + " AS distance";
        }
        // Tag names come exclusively from the fixed vocabulary.
        String order = reference == null ? "" : "distance, ";
        if (tagged && reference == null) order += "tag_score DESC, ";
        if (!preferences.isEmpty()) {
            var scores = preferences.stream().map(tag ->
                "coalesce(instr(f.audio_tags,' " + tag + " ')>0,0)").toList();
            order += "(" + String.join(" + ", scores) + ") DESC, ";
        }
        String where = filters.conditions(params);
        if (!extended && tagged && instruments.isEmpty())
            where += expression.isEmpty() ? " AND sc.score>0" : " AND (sc.score>0 OR hits.rowid IS NOT NULL)";
        if (root != null) {
            where += " AND EXISTS (SELECT 1 FROM memberships m WHERE m.path=a.path AND m.root=?)";
            params.add(root);
        }
        if (!required.isEmpty()) {
            where += " AND a.id IN (SELECT rowid FROM asset_search(?))";
            params.add(String.join(" AND ", required));
        }
        String sql = (tagged ? SampleTags.SCORES : "") + "SELECT a.*, st.tags AS assigned, "
            + (tagged ? "coalesce(sc.score,0) AS tag_score, " : "") + weight + " AS weight" + distance +
            (extended ? SampleTone.COLUMNS + ", s.* FROM assets a JOIN sample_metadata s ON s.path=a.path" : " FROM assets a") +
            join + " WHERE 1=1" + where + " ORDER BY " + order + "weight, a.path";
        var matches = new ArrayList<Map<String, Object>>();
        int total = 0;
        int tagMatches = 0;
        try (Connection db = open()) {
            if (extended) {
                if (filters.sounds()) {
                    try (var check = db.prepareStatement("SELECT 1 FROM roots WHERE path=?")) {
                        check.setString(1, root);
                        try (var result = check.executeQuery()) {
                            if (!result.next()) throw new IllegalArgumentException("Run sample_index_register with folder=" + root);
                        }
                    }
                }
                db.setAutoCommit(false);
                if (reference != null) SampleTone.checkReference(db, reference);
                SampleMetadata.refresh(db);
                db.commit();
            }
            SampleTags.ensure(db);
            try (var query = db.prepareStatement(sql)) {
                for (int i = 0; i < params.size(); i++) query.setObject(i + 1, params.get(i));
                try (var rows = query.executeQuery()) {
                    while ((extended || matches.size() < limit) && rows.next()) {
                        if (!Files.isRegularFile(Path.of(rows.getString("path")), LinkOption.NOFOLLOW_LINKS)) continue;
                        total++;
                        if (tagged && rows.getInt("tag_score") > 0) tagMatches++;
                        if (matches.size() >= limit) continue;
                        Map<String, Object> match = new LinkedHashMap<>();
                        String tags = rows.getString("tags");
                        String bitwigTags = rows.getString("bitwig_tags");
                        match.put("rank", matches.size() + 1);
                        match.put("name", rows.getString("name"));
                        match.put("absolute_path", rows.getString("path"));
                        match.put("duration_seconds", rows.getObject("duration"));
                        match.put("tags", tokens(tags));
                        match.put("search_tags", JsonMapper.shared().readValue(rows.getString("assigned"), List.class));
                        if (tagged) match.put("tag_score", rows.getInt("tag_score"));
                        match.put("bitwig_tags", tokens(bitwigTags));
                        match.put("bitwig_pitch_hz", rows.getObject("bitwig_pitch_hz"));
                        match.put("bitwig_midi_note", rows.getObject("bitwig_midi_note"));
                        List<String> reasons = new ArrayList<>();
                        for (List<String> phrase : requiredPhrases) {
                            explainRequired(reasons, "required_filename", rows.getString("name"), phrase);
                            explainRequired(reasons, "required_folder", rows.getString("folder"), phrase);
                        }
                        explain(reasons, "auto_tag", tags, keywords);
                        explain(reasons, "bitwig_pitch", bitwigTags, keywords);
                        explain(reasons, "filename", rows.getString("name"), keywords);
                        explain(reasons, "folder", rows.getString("folder"), keywords);
                        if (extended) {
                            var sources = new LinkedHashMap<String, String>();
                            for (String field : List.of("kind", "instrument", "bpm", "key")) {
                                Object value = rows.getObject(field.equals("key") ? "musical_key" : field);
                                match.put(field, value);
                                String source = rows.getString(field + "_source");
                                if (source != null) sources.put(field, source);
                                if (value != null && options.containsKey(field)) reasons.add(field + ": " + value);
                            }
                            SampleTone.describe(rows, match, sources, reasons, filters, preferences);
                            match.put("sources", sources);
                            if (root != null) match.put("relative_path", Path.of(root).relativize(Path.of(rows.getString("path"))).toString());
                        }
                        match.put("reasons", reasons);
                        matches.add(match);
                    }
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>(Map.of("purpose", purpose, "search_terms", keywords,
            "required_terms", requiredTerms, "match_count", matches.size(), "matches", matches));
        if (tagged) {
            result.put("tag_terms", requested.labels());
            if (extended) result.put("tag_match_count", tagMatches);
        }
        if (extended) {
            result.put("filters", filters.values());
            if (root != null) result.put("folder", root);
            result.put("total_count", total);
            if (total == 0) {
                String suggestion = options.containsKey("bpm") ? "Try increasing bpm_tolerance or removing bpm."
                    : "Try removing one required term or filter.";
                if (options.containsKey("audio_tags") || reference != null || filters.estimates())
                    suggestion = "Check sample_index_analyze with limit=0 for pending samples. " + suggestion;
                result.put("suggestion", suggestion);
            }
        }
        return result;
    }

    private static String pitchTags(int midiNote) {
        String[] names = {"c", "csharp", "d", "dsharp", "e", "f", "fsharp", "g", "gsharp", "a", "asharp", "b"};
        return names[Math.floorMod(midiNote, 12)] + (midiNote / 12 - 1) + " midi" + midiNote;
    }

    private static void explain(List<String> reasons, String kind, String text, List<String> keywords) {
        List<String> words = tokens(text);
        for (String keyword : keywords) {
            if (words.stream().anyMatch(word -> word.startsWith(keyword))) reasons.add(kind + ": " + keyword);
        }
    }

    private static void explainRequired(List<String> reasons, String kind, String text, List<String> phrase) {
        if (java.util.Collections.indexOfSubList(tokens(text), phrase) >= 0) {
            reasons.add(kind + ": " + String.join(" ", phrase));
        }
    }

    private static String ftsTerm(String keyword) {
        return "\"" + keyword + "\"*";
    }

    private static Set<String> searchTerms(String purpose) {
        String normalized = purpose.toLowerCase(Locale.ROOT).replace("hi-hat", "hihat").replace("hi hat", "hihat");
        for (var entry : ALIASES.entrySet()) {
            if (entry.getKey().codePointAt(0) > 127) {
                normalized = normalized.replace(entry.getKey(), " " + entry.getValue() + " ");
            }
        }
        Set<String> terms = new LinkedHashSet<>();
        for (String token : tokens(normalized)) {
            if (!STOP_WORDS.contains(token) && token.length() > 1) terms.add(ALIASES.getOrDefault(token, token));
        }
        return terms;
    }

    private static List<String> tokens(String text) {
        return WORD.matcher(text.toLowerCase(Locale.ROOT)).results().map(java.util.regex.MatchResult::group).toList();
    }

    private static String extension(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private Connection open() throws IOException, SQLException {
        Files.createDirectories(database.getParent());
        Connection connection = new org.sqlite.JDBC().connect("jdbc:sqlite:" + database, new java.util.Properties());
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=10000");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("CREATE TABLE IF NOT EXISTS roots(path TEXT PRIMARY KEY)");
            statement.execute("""
                CREATE TABLE IF NOT EXISTS assets(
                    id INTEGER PRIMARY KEY, path TEXT NOT NULL UNIQUE, name TEXT NOT NULL, folder TEXT NOT NULL,
                    tags TEXT NOT NULL, size INTEGER NOT NULL, modified TEXT NOT NULL, duration REAL, channels INTEGER,
                    bitwig_tags TEXT NOT NULL DEFAULT '', bitwig_pitch_hz REAL, bitwig_midi_note INTEGER)
                """);
            statement.execute("""
                CREATE TABLE IF NOT EXISTS memberships(
                    root TEXT NOT NULL REFERENCES roots(path) ON DELETE CASCADE,
                    path TEXT NOT NULL REFERENCES assets(path) ON DELETE CASCADE,
                    PRIMARY KEY(root,path))
                """);
            statement.execute("""
                CREATE TABLE IF NOT EXISTS sample_metadata(
                    path TEXT PRIMARY KEY REFERENCES assets(path) ON DELETE CASCADE, version INTEGER NOT NULL,
                    kind TEXT NOT NULL, instrument TEXT, bpm REAL, musical_key TEXT,
                    kind_source TEXT, instrument_source TEXT, bpm_source TEXT, key_source TEXT)
                """);
            statement.execute("CREATE INDEX IF NOT EXISTS memberships_path ON memberships(path)");
            statement.execute("CREATE VIRTUAL TABLE IF NOT EXISTS asset_search USING fts5(name,folder,tags,bitwig_tags)");
            statement.execute("""
                CREATE TRIGGER IF NOT EXISTS search_insert AFTER INSERT ON assets BEGIN
                    INSERT INTO asset_search(rowid,name,folder,tags,bitwig_tags)
                    VALUES(new.id,new.name,new.folder,new.tags,new.bitwig_tags);
                END
                """);
            statement.execute("""
                CREATE TRIGGER IF NOT EXISTS search_delete AFTER DELETE ON assets BEGIN
                    DELETE FROM asset_search WHERE rowid=old.id;
                END
                """);
            statement.execute("""
                CREATE TRIGGER IF NOT EXISTS search_update AFTER UPDATE ON assets BEGIN
                    DELETE FROM asset_search WHERE rowid=old.id;
                    INSERT INTO asset_search(rowid,name,folder,tags,bitwig_tags)
                    VALUES(new.id,new.name,new.folder,new.tags,new.bitwig_tags);
                END
                """);
            SampleAnalysis.schema(connection);
            return connection;
        } catch (SQLException error) {
            try {
                connection.close();
            } catch (SQLException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
    }
}
