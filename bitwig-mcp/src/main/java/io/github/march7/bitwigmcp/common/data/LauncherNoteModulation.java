package io.github.march7.bitwigmcp.common.data;

public record LauncherNoteModulation(NoteClipTarget target, int step, int pitch, int channel,
        double stepSize, String parameter, Integer deviceIndex, Integer remoteIndex, Double amount, String projectName) {}
