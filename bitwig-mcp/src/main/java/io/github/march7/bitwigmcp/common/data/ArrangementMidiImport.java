package io.github.march7.bitwigmcp.common.data;

import java.nio.file.Path;

public record ArrangementMidiImport(Path midiPath, int trackIndex, double startBeat) {}
