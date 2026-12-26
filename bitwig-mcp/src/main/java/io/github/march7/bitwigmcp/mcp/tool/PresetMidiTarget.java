package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.TrackLane;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import io.github.march7.bitwigmcp.features.presets.PresetMidi;
import java.util.Map;

public record PresetMidiTarget(IntSupplier selected, IntFunction<TrackLane> read) {
    static final String PROPERTIES = """
        "track_index":{"type":"integer","minimum":0,"description":"Target arranger track. Defaults to selected instrument/hybrid. Chords prioritize confirmed sufficient polyphony without glide; melody keeps mono/legato eligible."},
        "match_midi":{"type":"boolean","default":true,"description":"Read target arranger MIDI to prioritize candidates. False preserves library ranking."},
        """;

    static PresetMidi resolve(PresetMidiTarget target, Map<String,Object> args, String op) {
        if (!(args.getOrDefault("match_midi",true) instanceof Boolean enabled))
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,"Expected boolean match_midi");
        Integer index = null;
        if (args.containsKey("track_index")) {
            if (!(args.get("track_index") instanceof Number n) || n.doubleValue()!=n.intValue() || n.intValue()<0)
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,"Expected non-negative integer track_index");
            index = n.intValue();
        }
        if (!enabled || args.containsKey("preset_id")) return PresetMidi.NONE;
        if (target == null) {
            if (index != null) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,"A live arranger is required for track_index");
            return PresetMidi.NONE;
        }
        int track = -1;
        try {
            track = index == null ? target.selected.getAsInt() : index;
            if (track < 0) return PresetMidi.unknown(track);
            var lane = target.read.apply(track);
            if (lane.index()!=track || (index == null && target.selected.getAsInt()!=track))
                return PresetMidi.unknown(track);
            return PresetMidi.analyze(lane);
        } catch (RuntimeException unavailable) {
            // A missing arranger or a projection exceeding the note limit must not block library use.
            return PresetMidi.unknown(track);
        }
    }
}
