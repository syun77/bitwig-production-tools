package io.github.march7.bitwigmcp.features.samples;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/** Derived solely from names, independent of audio analysis and Sampler pitch. */
record SampleMetadata(String kind, String instrument, Double bpm, String key,
                      String kindSource, String instrumentSource, String bpmSource, String keySource) {
    private static final int VERSION = 2;
    private static final Pattern TEMPO = Pattern.compile(
        "(?i)(?<![a-z0-9])(?:(\\d{2,3}(?:\\.\\d+)?)[ _-]*bpm|bpm[ _-]*(\\d{2,3}(?:\\.\\d+)?))(?![a-z0-9])");
    // Confirmed pack naming conventions, not arbitrary three-digit serial numbers.
    private static final Pattern PACK_TEMPO = Pattern.compile(
        "(?i)^(?:SPSH_|ILDB1_|SEU6_|US_CJH_Percussion_)(\\d{3})_");
    private static final Pattern NOTE = Pattern.compile(
        "(?<![a-zA-Z0-9])([A-Ga-g])([#♯b♭]?)(?:[ _-]?((?i:minor|min|major|maj)|m|M))?(?![a-zA-Z0-9])");
    private static final String[] NOTES = "C C# D D# E F F# G G# A A# B".split(" ");
    private static final Pattern LOOP = Pattern.compile("\\b(?:[a-z]*loop)s?\\b");
    private static final Pattern SHOT = Pattern.compile("\\bone *shots?\\b");
    private static final Pattern INSTRUMENT = Pattern.compile(
        "\\b(kicks?|bd|snares?|hi *hats?|hats?|claps?|bass|vox|vocals?|voice|percussion|perc|rimshots?|cymbals?|pads?|fx|sfx)\\b");

    static String normalizeKey(String value) {
        var m = NOTE.matcher(value.strip());
        if (!m.matches()) throw new IllegalArgumentException("key must be a note such as G#, Abm or C major");
        int pitch = "C D EF G A B".indexOf(Character.toUpperCase(m.group(1).charAt(0)));
        pitch += switch (m.group(2)) {
            case "#", "♯" -> 1;
            case "b", "♭" -> -1;
            default -> 0;
        };
        String mode = m.group(3);
        return NOTES[Math.floorMod(pitch, 12)] + (mode == null ? "" :
            mode.equals("M") || mode.toLowerCase(Locale.ROOT).startsWith("maj") ? "maj" : "m");
    }

    static SampleMetadata parse(Path path) {
        String kind = null, instrument = null, key = null;
        Double bpm = null;
        String ks = null, is = null, bs = null, ns = null;
        for (Path p = path; p != null && p.getFileName() != null; p = p.getParent()) {
            String source = p.getFileName().toString();
            boolean file = p.equals(path);
            if (!file && source.equalsIgnoreCase("Sounds")) break;
            String text = file ? source.replaceFirst("\\.[^.]+$", "") : source;
            String words = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ").strip();
            if (!file && words.equals("wavetable")) {
                kind = "wavetable";
                ks = source;
            } else if (kind == null) {
                if (SHOT.matcher(words).find()) kind = "one_shot";
                else if (LOOP.matcher(words.replace("producer loops", "")).find()) kind = "loop";
                else if (words.equals("sfx")) kind = "sfx";
                if (kind != null) ks = source;
            }
            if (instrument == null && !words.contains("drum bass") && !words.contains("drum and bass")
                    && !words.contains("future bass") && !words.contains("bass design")) {
                var tag = INSTRUMENT.matcher(words);
                if (tag.find()) {
                    instrument = SampleIndex.instrumentName(tag.group().replace(" ", ""));
                    is = source;
                }
            }
            if (bpm == null) {
                var tempo = TEMPO.matcher(text);
                var pack = PACK_TEMPO.matcher(text);
                if (tempo.find()) bpm = Double.valueOf(tempo.group(1) == null ? tempo.group(2) : tempo.group(1));
                else if (file && pack.find()) bpm = Double.valueOf(pack.group(1));
                if (bpm != null) bs = source;
            }
            if (key == null) {
                var note = NOTE.matcher(text);
                while (note.find()) {
                    // FM, AM etc. are common synthesis labels. Require Maj for major in filenames.
                    if ("M".equals(note.group(3))) continue;
                    if (note.group(2).isEmpty() && note.group(3) == null &&
                            !(bs != null && bs.equals(source) && note.group(1).matches("[A-G]")
                                && text.substring(0, note.start()).matches("(?i).*\\d(?:bpm)?[ _-]+"))) continue;
                    key = normalizeKey(note.group());
                    ns = source;
                    break;
                }
            }
        }
        return new SampleMetadata(kind == null ? "unknown" : kind, instrument, bpm, key, ks, is, bs, ns);
    }

    static void refresh(Connection db) throws SQLException {
        var pending = new ArrayList<String>();
        try (var select = db.prepareStatement("""
                SELECT a.path FROM assets a LEFT JOIN sample_metadata s ON a.path=s.path
                WHERE s.version IS NULL OR s.version < ?
                """)) {
            select.setInt(1, VERSION);
            try (var rows = select.executeQuery()) {
                while (rows.next()) pending.add(rows.getString(1));
            }
        }
        if (pending.isEmpty()) return;
        try (var save = db.prepareStatement("""
                INSERT OR REPLACE INTO sample_metadata
                (path,version,kind,instrument,bpm,musical_key,kind_source,instrument_source,bpm_source,key_source)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """)) {
            for (String path : pending) {
                var m = parse(Path.of(path));
                save.setString(1, path);
                save.setInt(2, VERSION);
                save.setString(3, m.kind);
                save.setString(4, m.instrument);
                save.setObject(5, m.bpm);
                save.setString(6, m.key);
                save.setString(7, m.kindSource);
                save.setString(8, m.instrumentSource);
                save.setString(9, m.bpmSource);
                save.setString(10, m.keySource);
                save.addBatch();
            }
            save.executeBatch();
        }
    }
}
