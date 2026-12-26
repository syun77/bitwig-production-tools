package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Optional local exports. The catalog ID stays the same when a Bitwig preset is added. */
final class M1Loads {
    private final Path root;
    private JsonNode files;

    M1Loads(Path library) {
        root = library.resolve("KORG M1");
    }

    Path resolve(PresetIndex.Entry entry, PresetPreview preview) throws IOException {
        if (!entry.format().equals("m1") || preview == null) return null;
        if (files == null) {
            var manifest = root.resolve(".loads.json");
            var mapper = JsonMapper.shared();
            files = mapper.createObjectNode();
            if (Files.isRegularFile(manifest)) {
                try {
                    files = mapper.readTree(Files.readString(manifest));
                } catch (tools.jackson.core.JacksonException e) {
                    throw new IOException("Invalid M1 export catalog", e);
                }
            }
        }
        var row = files.path(entry.id());
        if (!row.isArray() || row.size() != 3 || !preview.wavSha256().equals(row.get(2).asString("")))
            return null;
        String relative = row.get(0).asString("");
        if (!relative.endsWith(".bwpreset") || relative.indexOf(0) >= 0) return null;
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path) || !path.toRealPath().startsWith(root.toRealPath()))
            return null;
        entry.checkFile(root);
        return BitwigPresetAudition.digest(path).equals(row.get(1).asString("")) ? path : null;
    }
}
