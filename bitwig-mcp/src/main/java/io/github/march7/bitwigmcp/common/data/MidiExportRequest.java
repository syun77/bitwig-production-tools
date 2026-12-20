package io.github.march7.bitwigmcp.common.data;

import java.nio.file.Path;

public record MidiExportRequest(Path outputPath, Integer trackIndex, Integer clipIndex) {
    public static final String OPERATION = "arrangement_export_midi";
}
