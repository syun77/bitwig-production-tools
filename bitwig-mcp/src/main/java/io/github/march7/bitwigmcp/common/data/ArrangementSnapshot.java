package io.github.march7.bitwigmcp.common.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compact read-only view of MIDI clips in Bitwig's arranger timeline.
 */
public record ArrangementSnapshot(
    ArrangementNoteQuery.Detail detail,
    List<TrackInfo> tracks,
    int clipCount,
    int contentCount,
    int returnedNoteCount,
    boolean truncated
) {
    private static final String[] NOTE_NAMES = {
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };

    public ArrangementSnapshot {
        tracks = List.copyOf(tracks);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("detail", detail.name().toLowerCase(Locale.ROOT));
        map.put("track_count", tracks.size());
        map.put("clip_count", clipCount);
        map.put("unique_content_count", contentCount);
        if (detail == ArrangementNoteQuery.Detail.NOTES) {
            map.put("returned_note_count", returnedNoteCount);
            map.put("truncated", truncated);
        }

        List<Map<String, Object>> trackMaps = new ArrayList<>(tracks.size());
        for (TrackInfo track : tracks) {
            trackMaps.add(track.toMap(detail));
        }
        map.put("tracks", trackMaps);
        return map;
    }

    public record TrackInfo(
        int index,
        String name,
        Integer colorRgb,
        List<String> path,
        boolean active,
        boolean group,
        List<ClipInfo> clips
    ) {
        public TrackInfo {
            path = List.copyOf(path);
            clips = List.copyOf(clips);
        }

        private Map<String, Object> toMap(ArrangementNoteQuery.Detail detail) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("index", index);
            if (colorRgb != null) map.put("color_rgb", colorRgb);
            map.put("name", name);
            if (path.size() > 1) {
                map.put("path", path);
            }
            if (!active) {
                map.put("active", false);
            }
            if (group) {
                map.put("is_group", true);
            }
            map.put("clip_count", clips.size());

            List<Map<String, Object>> clipMaps = new ArrayList<>(clips.size());
            for (ClipInfo clip : clips) {
                clipMaps.add(clip.toMap(detail));
            }
            map.put("clips", clipMaps);
            return map;
        }
    }

    public record ClipInfo(
        int index,
        String name,
        Integer colorRgb,
        double startBeats,
        double durationBeats,
        double playStartBeats,
        boolean loopEnabled,
        double loopStartBeats,
        double loopDurationBeats,
        boolean muted,
        String contentRef,
        int contentNoteCount,
        Integer lowestMidiNote,
        Integer highestMidiNote,
        List<NoteInfo> notes
    ) {
        public ClipInfo {
            notes = List.copyOf(notes);
        }

        private Map<String, Object> toMap(ArrangementNoteQuery.Detail detail) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("index", index);
            if (colorRgb != null) map.put("color_rgb", colorRgb);
            if (!name.isBlank()) {
                map.put("name", name);
            }
            map.put("start_beat", cleanBeat(startBeats));
            map.put("end_beat", cleanBeat(startBeats + durationBeats));
            map.put("duration_beats", cleanBeat(durationBeats));
            if (playStartBeats != 0.0d) {
                map.put("content_start_beat", cleanBeat(playStartBeats));
            }
            if (loopEnabled) {
                map.put("loop", Map.of(
                    "start_beat", cleanBeat(loopStartBeats),
                    "duration_beats", cleanBeat(loopDurationBeats)
                ));
            }
            if (muted) {
                map.put("muted", true);
            }
            map.put("content_ref", contentRef);
            map.put("content_note_count", contentNoteCount);
            if (lowestMidiNote != null && highestMidiNote != null) {
                map.put("content_pitch_range", noteName(lowestMidiNote) + "-" + noteName(highestMidiNote));
            }

            if (detail == ArrangementNoteQuery.Detail.NOTES) {
                List<Map<String, Object>> noteMaps = new ArrayList<>(notes.size());
                for (NoteInfo note : notes) {
                    noteMaps.add(note.toMap());
                }
                map.put("notes", noteMaps);
            }
            return map;
        }
    }

    public record NoteInfo(
        double contentTimeBeats,
        double durationBeats,
        int midiNote,
        boolean muted,
        int noteIndex,
        int channel,
        double velocity,
        double releaseVelocity
    ) {
        private Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("content_beat", contentTimeBeats);
            map.put("duration_beats", cleanBeat(durationBeats));
            map.put("midi_note", midiNote);
            map.put("pitch", noteName(midiNote));
            map.put("note_index", noteIndex);
            map.put("channel", channel);
            map.put("velocity", velocity);
            map.put("release_velocity", releaseVelocity);
            if (muted) {
                map.put("muted", true);
            }
            return map;
        }
    }

    private static String noteName(int midiNote) {
        return NOTE_NAMES[Math.floorMod(midiNote, 12)] + ((midiNote / 12) - 1);
    }

    private static double cleanBeat(double value) {
        return Math.round(value * 1_000_000.0d) / 1_000_000.0d;
    }
}
