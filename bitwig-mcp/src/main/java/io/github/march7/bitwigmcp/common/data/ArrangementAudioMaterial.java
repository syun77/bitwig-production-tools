package io.github.march7.bitwigmcp.common.data;

import java.nio.file.Path;

public sealed interface ArrangementAudioMaterial {
    int trackIndex();
    double startBeat();
    String operation();

    record Insert(int trackIndex, double startBeat, Path audioPath) implements ArrangementAudioMaterial {
        public static final String OPERATION = "arrangement_insert_audio_file";
        public String operation() { return OPERATION; }
    }

    record Fades(int trackIndex, double startBeat, Double fadeIn, Double fadeOut)
            implements ArrangementAudioMaterial {
        public static final String OPERATION = "arrangement_set_audio_clip_fades";
        public String operation() { return OPERATION; }
    }

    record Event(int trackIndex, double startBeat, int eventIndex, Double gainDb, String warpMode)
            implements ArrangementAudioMaterial {
        public static final String OPERATION = "arrangement_set_audio_event";
        public String operation() { return OPERATION; }
    }

    record Crossfade(int trackIndex, double startBeat, double duration) implements ArrangementAudioMaterial {
        public static final String OPERATION = "arrangement_crossfade_audio_clips";
        public String operation() { return OPERATION; }
    }
}
