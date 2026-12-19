package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.NotePatch;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.OPERATION;

/** Edits instrument events in a live arranger clip, leaving its clip metadata intact. */
final class BitwigArrangementMidi {
    private record Note(double beat, double duration, int key, int channel,
                        double velocity, double releaseVelocity, boolean muted) {
        double end() { return beat + duration; }
        int lane() { return channel * 128 + key; }
    }

    private record Change(Object original, Note before, Note after) {}
    private record Span(Note note, boolean edited) {}
    private record Replacement(Object original, Object sourceLane, Object copy, Note after) {}

    static Map<String, Object> edit(BitwigArrangementReader reader, ArrangementMidiEdit request) {
        return reader.readProject(OPERATION, (project, noteClipClass, groupClass) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
            if (request.trackIndex() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
            }
            Object track = invoke(tracks.get(request.trackIndex()), "asTrack");
            Object clipTimeline = invoke(track, "clipTimeline");
            List<?> clips = asList(invoke(clipTimeline, "getEvents")).stream().filter(noteClipClass::isInstance).toList();
            if (request.clipIndex() >= clips.size()) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "Arranger MIDI clip was not found");
            }
            Object clip = clips.get(request.clipIndex());
            Object timeline = invoke(invoke(clip, "getContent"), "getEventTimeline");
            List<?> events = List.copyOf(asList(invoke(timeline, "getEvents")));
            NativeTimeline nativeTimeline = new NativeTimeline(project, timeline);
            List<Change> changes = plan(request.action(), events, nativeTimeline);
            if (!changes.isEmpty()) {
                BitwigArrangementReader.modifyProject(project, () -> {
                    nativeTimeline.apply(changes);
                    return null;
                });
            }
            return Map.of("track_index", request.trackIndex(), "clip_index", request.clipIndex(),
                "changed_notes", changes.size(), "note_count", asList(invoke(timeline, "getEvents")).size());
        });
    }

    private static List<Change> plan(ArrangementMidiEdit.Action action, List<?> events, NativeTimeline timeline)
            throws ReflectiveOperationException {
        int target = switch (action) {
            case ArrangementMidiEdit.Delete delete -> delete.noteIndex();
            case ArrangementMidiEdit.Update update -> update.noteIndex();
            default -> -1;
        };
        if (target >= events.size()) {
            throw invalid("note_index is outside the clip's note list. Read its current notes again.");
        }
        List<Change> changes = new ArrayList<>();
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            Object event = events.get(i);
            Note before = read(event);
            Note after = switch (action) {
                case ArrangementMidiEdit.Delete ignored -> i == target ? null : before;
                case ArrangementMidiEdit.Update update -> i == target ? patched(before, update.note(), timeline) : before;
                case ArrangementMidiEdit.Quantize quantize -> quantize.range().contains(before.beat())
                    ? patched(before, new NotePatch(Math.round(before.beat() / quantize.gridBeats())
                        * quantize.gridBeats(), null, null, null, null, null, null), timeline) : before;
                case ArrangementMidiEdit.Transpose transpose -> transpose.range().contains(before.beat())
                    ? patched(before, new NotePatch(null, null, before.key() + transpose.semitones(),
                        null, null, null, null), timeline) : before;
                case ArrangementMidiEdit.Add ignored -> before;
            };
            if (!before.equals(after)) {
                changes.add(new Change(event, before, after));
            }
            if (after != null) {
                spans.add(new Span(after, !sameGeometry(before, after)));
            }
        }
        if (action instanceof ArrangementMidiEdit.Add add) {
            Note added = patched(new Note(0, 1, 60, 0, 0.8, 0.5, false), add.note(), timeline);
            changes.add(new Change(null, null, added));
            spans.add(new Span(added, true));
        }
        rejectCollisions(spans);
        return changes;
    }

    private static boolean sameGeometry(Note a, Note b) {
        return a.lane() == b.lane() && a.beat() == b.beat() && a.duration() == b.duration();
    }

    private static void rejectCollisions(List<Span> spans) {
        spans.sort(Comparator.comparingInt((Span span) -> span.note().lane())
            .thenComparingDouble(span -> span.note().beat()));
        int lane = -1;
        double latestEnd = Double.NEGATIVE_INFINITY;
        double latestEditedEnd = Double.NEGATIVE_INFINITY;
        for (Span span : spans) {
            Note note = span.note();
            if (note.lane() != lane) {
                lane = note.lane();
                latestEnd = Double.NEGATIVE_INFINITY;
                latestEditedEnd = Double.NEGATIVE_INFINITY;
            }
            if (note.beat() < (span.edited() ? latestEnd : latestEditedEnd)) {
                throw invalid("Edit would overlap notes with the same MIDI key and channel");
            }
            latestEnd = Math.max(latestEnd, note.end());
            if (span.edited()) {
                latestEditedEnd = Math.max(latestEditedEnd, note.end());
            }
        }
    }

    private static Note read(Object note) throws ReflectiveOperationException {
        return new Note(doubleValue(invoke(note, "getTime")), doubleValue(invoke(note, "getDuration")),
            ((Number) invoke(note, "getKey")).intValue(), ((Number) invoke(note, "getChannel")).intValue(),
            doubleValue(invoke(note, "getOnVelocity")), doubleValue(invoke(note, "getOffVelocity")),
            (boolean) invoke(note, "isMuted"));
    }

    private static Note patched(Note before, NotePatch patch, NativeTimeline timeline)
            throws ReflectiveOperationException {
        double beat = patch.beat() == null ? before.beat() : doubleValue(timeline.time.invoke(null, patch.beat()));
        double duration = patch.duration() == null ? before.duration()
            : doubleValue(timeline.duration.invoke(null, patch.duration()));
        int key = patch.key() == null ? before.key() : patch.key();
        if (key < 0 || key > 127) {
            throw invalid("The resulting MIDI key must be between 0 and 127");
        }
        if (!Double.isFinite(beat + duration) || duration <= 0 || beat + duration <= beat) {
            throw invalid("The note time or duration is outside Bitwig's supported beat resolution");
        }
        return new Note(beat, duration, key, patch.channel() == null ? before.channel() : patch.channel(),
            patch.velocity() == null ? before.velocity() : patch.velocity(),
            patch.releaseVelocity() == null ? before.releaseVelocity() : patch.releaseVelocity(),
            patch.muted() == null ? before.muted() : patch.muted());
    }

    private static final class NativeTimeline {
        private final Object timeline;
        private final Object factory;
        private final Method time;
        private final Method duration;
        private final Method findLane;
        private final Method insert;
        private final Method remove;
        private final Class<?> eventType;

        NativeTimeline(Object project, Object apiTimeline) throws ReflectiveOperationException {
            timeline = invoke(apiTimeline, "getTarget");
            factory = invoke(project, "getFactory");
            ClassLoader loader = project.getClass().getClassLoader();
            Class<?> beatMath = loader.loadClass("YO");
            Class<?> lane = loader.loadClass("T1P");
            time = beatMath.getMethod("DkT", double.class);
            duration = beatMath.getMethod("Daj", double.class);
            findLane = timeline.getClass().getMethod("fab", int.class, int.class, boolean.class);
            insert = lane.getMethod("DkT", loader.loadClass("yse"), loader.loadClass("AB1"));
            remove = lane.getMethod("EsT", loader.loadClass("yse"));
            eventType = loader.loadClass("com.bitwig.extension.api.project.timeline.Event");
            this.apiTimeline = apiTimeline;
        }

        private final Object apiTimeline;

        void apply(List<Change> changes) throws ReflectiveOperationException {
            List<Replacement> replacements = new ArrayList<>();
            for (Change change : changes) {
                if (change.original() != null && (change.after() == null || !sameGeometry(change.before(), change.after()))) {
                    Object original = invoke(change.original(), "getTarget");
                    Object lane = invoke(original, "G3y");
                    Object copy = change.after() == null ? null : invoke(original, "clone");
                    if (copy != null) {
                        // Native copies carry note expressions, chance and velocity spread into the new lane.
                        Note after = change.after();
                        setDouble(copy, "CX", after.beat());
                        setDouble(copy, "MFM", after.duration());
                    }
                    replacements.add(new Replacement(original, lane, copy, change.after()));
                }
            }
            for (Replacement replacement : replacements) {
                remove.invoke(replacement.sourceLane(), replacement.original());
            }
            for (Replacement replacement : replacements) {
                if (replacement.copy() != null) {
                    Note after = replacement.after();
                    Object lane = findLane.invoke(timeline, after.channel(), after.key(), true);
                    insert.invoke(lane, replacement.copy(), null);
                    applyValues(wrapCopy(replacement.copy(), apiTimeline.getClass().getClassLoader()), after);
                }
            }
            for (Change change : changes) {
                if (change.original() == null) {
                    add(change.after());
                } else if (change.after() != null && sameGeometry(change.before(), change.after())) {
                    applyValues(change.original(), change.after());
                }
            }
        }

        private Object wrapCopy(Object copy, ClassLoader loader) throws ReflectiveOperationException {
            Class<?> wrapper = loader.loadClass("com.bitwig.flt.document.api.document.ApiInstrumentNoteEvent");
            return wrapper.getConstructor(loader.loadClass("agP")).newInstance(copy);
        }

        private void add(Note note) throws ReflectiveOperationException {
            Object event = invoke(factory, "createInstrumentNote",
                new Class<?>[]{int.class, int.class, double.class, double.class, double.class, double.class},
                note.channel(), note.key(), note.beat(), note.duration(), note.velocity(), note.releaseVelocity());
            if (note.muted()) {
                invoke(event, "setIsMuted", new Class<?>[]{boolean.class}, true);
            }
            invoke(apiTimeline, "addEvent", new Class<?>[]{eventType}, event);
        }

        private static void applyValues(Object api, Note after) throws ReflectiveOperationException {
            Note before = read(api);
            if (after.velocity() != before.velocity()) {
                setDouble(api, "setOnVelocity", after.velocity());
            }
            if (after.releaseVelocity() != before.releaseVelocity()) {
                setDouble(api, "setOffVelocity", after.releaseVelocity());
            }
            if (after.muted() != before.muted()) {
                invoke(api, "setIsMuted", new Class<?>[]{boolean.class}, after.muted());
            }
        }
    }

    private static void setDouble(Object target, String method, double value) throws ReflectiveOperationException {
        invoke(target, method, new Class<?>[]{double.class}, value);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
