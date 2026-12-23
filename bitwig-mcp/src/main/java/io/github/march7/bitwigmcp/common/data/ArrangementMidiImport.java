package io.github.march7.bitwigmcp.common.data;

import java.nio.file.Path;

public record ArrangementMidiImport(Path midiPath, int trackIndex, double startBeat, String replaceClipName,
                                    Double clipLengthBeats) {
    public ArrangementMidiImport(Path midiPath, int trackIndex, double startBeat, String replaceClipName) {
        this(midiPath, trackIndex, startBeat, replaceClipName, null);
    }

    public ArrangementMidiImport(Path midiPath, int trackIndex, double startBeat) {
        this(midiPath, trackIndex, startBeat, null, null);
    }
}
