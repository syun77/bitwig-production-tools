package io.github.march7.bitwigmcp.common.data;

/** Start and end are required only for a bounce; the split uses startBeat alone. */
public record ArrangementAudioEdit(int trackIndex, double startBeat, Double endBeat) {
    public boolean bounce() {
        return endBeat != null;
    }

    public String operation() {
        return bounce() ? "arrangement_bounce_audio_in_place" : "arrangement_split_audio_clip";
    }
}
