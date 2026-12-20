package io.github.march7.bitwigmcp.common.data;

import java.nio.file.Path;

public record AudioExportRequest(String projectName, boolean stems, Path output, double startBeat, double endBeat) {
    public static final String OPERATION = "arrangement_export_audio";
}
