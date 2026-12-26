package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.NoteOccurrence;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.TrackLane;
import java.util.*;

/** Read-only performance profile of audible arranger notes. Times are quarter-note beats. */
public record PresetMidi(int index, String name, String kind, int required, int attacks,
                         int chordEvents, double chordFraction) {
    public static final PresetMidi NONE = new PresetMidi(-1, "", "off", 0, 0, 0, 0);
    private static final double EPS = 0.00001;
    private static final double ATTACK_WINDOW = 1.0 / 32;
    private static final double OVERLAP = 1.0 / 16;

    public static PresetMidi unknown(int index) {
        return new PresetMidi(index, "", "unknown", 0, 0, 0, 0);
    }

    public static PresetMidi analyze(TrackLane track) {
        var notes = track.notes().stream().filter(n -> n.endBeat() - n.startBeat() > EPS)
            .sorted(Comparator.comparingDouble(NoteOccurrence::startBeat)).toList();
        // Collapse repeated notes of the same pitch. Only the latest release matters.
        var active = new HashMap<Integer,NoteOccurrence>();
        int peak = 0, events = 0, together = 0;
        double sounding = 0, harmony = 0, lastEnd = 0, longest = 0;
        for (int i = 0; i < notes.size();) {
            double start = notes.get(i).startBeat();
            active.values().removeIf(n -> n.endBeat() <= start + EPS);
            while (i < notes.size() && notes.get(i).startBeat() <= start + EPS) {
                var note = notes.get(i++);
                active.merge(note.midiNote(), note, (a,b) -> a.endBeat() > b.endBeat() ? a : b);
            }
            double next = i == notes.size() ? Double.POSITIVE_INFINITY : notes.get(i).startBeat();
            double end = start, second = start;
            int sustained = 0, simultaneous = 0;
            for (var note : active.values()) {
                if (note.endBeat() >= start + OVERLAP - EPS) sustained++;
                // For a short stab, require more than half the earlier note to remain.
                double age = start - note.startBeat();
                if (age <= ATTACK_WINDOW && note.endBeat() - start > age) simultaneous++;
                if (note.endBeat() >= end) {
                    second = end;
                    end = note.endBeat();
                } else second = Math.max(second,note.endBeat());
            }
            sounding += Math.min(end,next) - start;
            int voices = Math.max(simultaneous,sustained);
            peak = Math.max(peak,voices);
            if (voices < 2) continue;
            if (simultaneous >= 2) together++;
            if (start >= lastEnd - EPS) events++;
            lastEnd = Math.max(lastEnd,second);
            harmony += Math.min(second,next) - start;
            longest = Math.max(longest,second - start);
        }
        double fraction = sounding > 0 ? harmony / sounding : 0;
        boolean chords = peak >= 2 && (together > 0 || events >= 2 || fraction >= .10 || longest >= .5);
        return new PresetMidi(track.index(), track.name(), notes.isEmpty() ? "empty"
            : !chords ? "melody" : peak == 2 ? "dyads" : "chords",
            notes.isEmpty() ? 0 : chords ? peak : 1, together, events, fraction);
    }

    boolean chords() { return required >= 2; }

    boolean preferred(PresetVoicing voice) {
        return chords() && voice != null && "poly".equals(voice.mode()) && voice.voices() != null
            && voice.voices() >= required && Boolean.FALSE.equals(voice.glide());
    }

    void describe(Map<String,Object> result) {
        if (kind.equals("off")) return;
        var info = new LinkedHashMap<String,Object>();
        if (index >= 0) info.put("track_index", index);
        if (!name.isEmpty()) info.put("track_name", name);
        info.put("kind", kind);
        info.put("required_voices", required);
        info.put("simultaneous_attacks", attacks);
        info.put("chord_events", chordEvents);
        info.put("chord_fraction", Math.round(chordFraction * 10000) / 10000.0);
        result.put("target_midi", info);
    }
}
