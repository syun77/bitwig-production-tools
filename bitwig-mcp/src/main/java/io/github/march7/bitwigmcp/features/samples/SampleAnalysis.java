package io.github.march7.bitwigmcp.features.samples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Incremental analysis of registered assets. Never hold a write lock while decoding. */
final class SampleAnalysis {
    static final int VERSION = 2;

    static void schema(Connection db) throws SQLException {
        try (var stmt = db.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS sample_analysis(
                    path TEXT PRIMARY KEY REFERENCES assets(path) ON DELETE CASCADE,
                    version INTEGER NOT NULL, size INTEGER NOT NULL, modified TEXT NOT NULL, status TEXT NOT NULL,
                    centroid_hz REAL, low_ratio REAL, high_ratio REAL, width REAL, attack_ms REAL,
                    crest_db REAL, rms_dbfs REAL, activity REAL, analyzed_seconds REAL,
                    estimated_bpm REAL, estimated_key TEXT, audio_tags TEXT)
                """);
        }
    }

    private record Asset(String name, long size, String modified) {
        boolean current() throws IOException {
            var a = Files.readAttributes(Path.of(name), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() && a.size() == size && a.lastModifiedTime().toString().equals(modified);
        }
    }

    private static final String FROM = """
        FROM memberships m JOIN assets a ON a.path=m.path
        LEFT JOIN sample_analysis f ON f.path=a.path AND f.size=a.size AND f.modified=a.modified AND f.version=?
        WHERE m.root=?
        """;

    static Map<String, Object> run(Connection db, Path root, int limit, boolean retry) throws SQLException {
        var work = new ArrayList<Asset>();
        String pending = retry ? "(f.path IS NULL OR f.status='unavailable')" : "f.path IS NULL";
        try (var q = db.prepareStatement("SELECT a.path,a.size,a.modified " + FROM +
                " AND " + pending + " ORDER BY f.path IS NOT NULL, a.path LIMIT ?")) {
            q.setInt(1, VERSION);
            q.setString(2, root.toString());
            q.setInt(3, limit);
            try (var rs = q.executeQuery()) {
                while (rs.next()) work.add(new Asset(rs.getString(1), rs.getLong(2), rs.getString(3)));
            }
        }
        List<String> warnings = new ArrayList<>();
        try (var save = db.prepareStatement("""
                INSERT OR REPLACE INTO sample_analysis
                SELECT path,?,size,modified,?,?,?,?,?,?,?,?,?,?,?,?,?
                FROM assets WHERE path=? AND size=? AND modified=?
                """)) {
            for (var asset : work) {
                SampleSpectrum.Features v = null;
                String status;
                try {
                    Path source = Path.of(asset.name);
                    if (!asset.current() || !source.toRealPath().startsWith(root)) throw new IOException("Re-register changed asset");
                    var spectrum = new SampleSpectrum();
                    decode(source, spectrum);
                    v = spectrum.finish();
                    status = v == null ? "silent_or_short" : "ok";
                } catch (IOException e) {
                    status = "unavailable";
                    if (warnings.size() < 5) warnings.add(asset.name + ": " + e.getMessage());
                }
                save.setInt(1, VERSION);
                save.setString(2, status);
                save.setObject(3, v == null ? null : v.centroid());
                save.setObject(4, v == null ? null : v.low());
                save.setObject(5, v == null ? null : v.high());
                save.setObject(6, v == null ? null : v.width());
                save.setObject(7, v == null ? null : v.attack());
                save.setObject(8, v == null ? null : v.crest());
                save.setObject(9, v == null ? null : v.rms());
                save.setObject(10, v == null ? null : v.activity());
                save.setObject(11, v == null ? null : v.seconds());
                save.setObject(12, v == null ? null : v.tempo());
                save.setObject(13, v == null ? null : v.key());
                save.setString(14, v == null ? null : " " + String.join(" ", v.tags()) + " ");
                save.setString(15, asset.name);
                save.setLong(16, asset.size);
                save.setString(17, asset.modified);
                save.addBatch();
            }
            if (!work.isEmpty()) {
                db.setAutoCommit(false);
                save.executeBatch();
                SampleMetadata.refresh(db);
                SampleTags.refresh(db);
                db.commit();
            }
        }
        var counts = new java.util.LinkedHashMap<String, Integer>();
        try (var q = db.prepareStatement("SELECT coalesce(f.status,'pending'),count(*) " + FROM + " GROUP BY 1")) {
            q.setInt(1, VERSION);
            q.setString(2, root.toString());
            try (var rs = q.executeQuery()) {
                while (rs.next()) counts.put(rs.getString(1), rs.getInt(2));
            }
        }
        return Map.of("processed", work.size(), "remaining", counts.getOrDefault("pending", 0),
            "counts", counts, "warnings", warnings, "version", VERSION);
    }

    private static void decode(Path path, SampleSpectrum spectrum) throws IOException {
        String format = format(path);
        if (format.equals("wav")) {
            try {
                SampleAudio.readWav(path, spectrum);
                return;
            } catch (IOException unsupported) {
                // Try FFmpeg for WAV codecs unsupported by the built-in reader.
            }
        }
        Path temp = Files.createTempFile("sample-analysis-", ".wav");
        try {
            convert(path, temp, 12, 44100, "wav");
            SampleAudio.readWav(temp, spectrum);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String format(Path path) throws IOException {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        String format = name.substring(name.lastIndexOf('.') + 1);
        if (format.equals("wav") || format.equals("wave")) {
            try (var header = new java.io.DataInputStream(Files.newInputStream(path))) {
                return header.readInt() == 0x4f676753 ? "ogg" : "wav";
            }
        }
        if (format.equals("aif")) format = "aiff";
        if (!List.of("mp3", "ogg", "flac", "aiff").contains(format)) throw new IOException("Unknown format");
        return format;
    }

    static void convert(Path path, Path temp, int seconds, int rate, String outputFormat) throws IOException {
        // Fixed demuxer and local files only. No shell or playlist/network input.
        String ffmpeg = Files.isExecutable(Path.of("/opt/homebrew/bin/ffmpeg")) ? "/opt/homebrew/bin/ffmpeg" : "ffmpeg";
        var process = new ProcessBuilder(ffmpeg, "-nostdin", "-v", "error", "-y", "-protocol_whitelist", "file",
            "-f", format(path), "-i", path.toString(), "-t", Integer.toString(seconds), "-vn", "-ac", "2",
            "-ar", Integer.toString(rate), "-c:a", "pcm_f32le", "-f", outputFormat, temp.toString())
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new IOException("FFmpeg could not decode audio: " + path);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
