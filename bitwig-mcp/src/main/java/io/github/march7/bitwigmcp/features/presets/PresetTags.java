package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.features.SearchTagStore;
import io.github.march7.bitwigmcp.features.SearchTags;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

final class PresetTags {
    static PresetPreview measured(PresetPreview preview) {
        return preview == null || preview.measurements() == null ? null : preview;
    }

    private static String stamp(PresetIndex.Entry e, PresetPreview preview) {
        return e.version() + (preview == null ? "" :
            "/" + preview.wavSha256() + "/" + preview.revision() + "/" + preview.noteOffSeconds());
    }

    static List<SearchTags.Tag> get(PresetIndex.Entry e, PresetPreview preview, List<String> audio,
                                    SearchTagStore.Cached cached) {
        if (cached != null && cached.stamp().equals(stamp(e, preview))) return cached.tags();
        var builder = new SearchTags.Builder();
        if (e.info() == null) {
            Path path = Path.of(e.relative());
            String file = path.getFileName().toString();
            builder.text("name", file.substring(0, file.lastIndexOf('.')), 90);
            for (int i = 1; i < path.getNameCount()-1; i++) builder.text("folder", path.getName(i).toString(), 45);
        } else {
            var info = e.info();
            builder.text("name", info.name(), 90).text("embedded_name", info.embeddedName(), 90)
                .text("bank", info.bank(), 55).text("folder", info.folder(), 45);
        }
        var meta = e.meta();
        boolean melodic = !PresetSearch.fold(meta.category()).matches(".*(drum|percussion|kick|snare|hat|cymbal|clap|fx).*");
        return builder.text("metadata", meta.tags(), 95).text("category", meta.category(), 75)
            .text("description", meta.comment(), 65).audio(audio, melodic).build();
    }

    static void update(Connection db, Collection<PresetIndex.Entry> entries,
                       java.util.function.Function<PresetIndex.Entry, PresetPreview> previews,
                       boolean fullSnapshot) throws SQLException {
        try (var store = new SearchTagStore(db, fullSnapshot)) {
            for (var e : entries) {
                var preview = measured(previews.apply(e));
                store.update(e.relative(), stamp(e, preview), () ->
                    get(e, preview, preview == null ? List.of() : preview.describe().tags(), null));
            }
            store.finish();
        }
    }
}
