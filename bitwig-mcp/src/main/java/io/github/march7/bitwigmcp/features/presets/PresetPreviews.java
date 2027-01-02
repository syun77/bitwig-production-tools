package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.IOException;
import java.nio.file.*;
import java.sql.SQLException;
import java.util.*;

public final class PresetPreviews {
    private final PresetIndex index;
    private final BitwigPresetAudition audition;

    public PresetPreviews(PresetIndex index, BitwigPresetAudition audition) {
        this.index = index;
        this.audition = audition;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, "preset_preview", message);
    }

    private static PresetIndex.Entry resolve(PresetIndex.Snapshot snapshot, String id) {
        return snapshot.entries().values().stream().filter(e -> e.id().equals(id)).findFirst()
            .orElseThrow(() -> invalid("Unknown or unavailable preset_id. Refresh preset_index"));
    }

    public Map<String, Object> start(List<String> ids, String project, String revision, double from, double to,
                                      double off, int rate, double peak, int settleMs) throws Exception {
        var snapshot = index.snapshot();
        Map<Path, PresetIndex.Entry> targets = new LinkedHashMap<>();
        var requested = Set.copyOf(ids);
        for (var entry : snapshot.entries().values()) {
            if (!requested.contains(entry.id())) continue;
            if (entry.info() != null) throw invalid("Rendering requires bwpreset. Use analyze for a known native WAV");
            entry.checkFile(index.library());
            targets.put(entry.file(index.library()), entry);
        }
        if (targets.size() != ids.size()) throw invalid("Unknown, unavailable or repeated preset_id");
        Map<String, Path> paths = new HashMap<>();
        targets.forEach((path, entry) -> paths.put(entry.id(), path));
        var items = ids.stream().map(id ->
            new BitwigPresetAudition.Item(paths.get(id), from, to, off, null, null, null)).toList();
        var request = new BitwigPresetAudition.Request(project, revision, index.cache(), 3, rate, peak, items, settleMs);
        return audition.start(request, (path, preview) -> index.store(Map.of(targets.get(path), preview)));
    }

    public Map<String, Object> analyze(String id, Path wav, String revision, double off) throws Exception {
        var entry = resolve(index.snapshot(), id);
        entry.checkFile(index.library());
        var preview = PresetPreview.analyze(wav, revision, off);
        index.store(Map.of(entry, preview));
        return details(id, preview);
    }

    public Map<String, Object> get(String id) throws SQLException {
        var snapshot = index.snapshot();
        var preview = snapshot.previews().get(resolve(snapshot, id).relative());
        if (preview == null || !preview.available(true)) throw invalid("Missing or outdated preview");
        return details(id, preview);
    }

    private static Map<String, Object> details(String id, PresetPreview preview) {
        var description = preview.describe();
        return Map.of("preset_id", id, "preview_wav", preview.wav(), "description_ja", description.text(),
            "audio_tags", description.tags(), "measurements", preview.measurements(),
            "render_revision", preview.revision(), "note_off_seconds", preview.noteOffSeconds(),
            "origin", preview.origin(), "tone", PresetTone.from(preview.measurements()).scores());
    }

    public Map<String, Object> importCache(Path directory) throws Exception {
        var snapshot = index.snapshot();
        Map<PresetIndex.Entry, PresetPreview> verified = new LinkedHashMap<>();
        Map<String, String> errors = new TreeMap<>();
        var sources=new HashMap<Path,PresetIndex.Entry>();
        for (var entry:snapshot.entries().values())
            if (entry.info()==null) sources.put(entry.file(index.library()),entry);
        int reused = 0;
        try (var paths = Files.list(directory.toRealPath())) {
            for (var record : paths.filter(p -> p.getFileName().toString().matches("[0-9a-f]{64}\\.json"))
                    .sorted().toList()) {
                try {
                    Path source = PresetPreview.source(record);
                    var entry = sources.get(source);
                    if (entry == null || entry.info() != null) throw new IOException("Source not indexed");
                    entry.checkFile(index.library());
                    var preview = PresetPreview.verified(record, source);
                    if (preview.equals(snapshot.previews().get(entry.relative()))) reused++;
                    else verified.put(entry, preview);
                } catch (IOException | RuntimeException error) {
                    errors.put(record.getFileName().toString(), error.toString());
                }
            }
        }
        index.store(verified);
        return Map.of("imported", verified.size(), "reused", reused, "failed", errors.size(), "errors", errors);
    }
}
