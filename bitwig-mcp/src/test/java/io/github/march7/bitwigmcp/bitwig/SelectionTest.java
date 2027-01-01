package io.github.march7.bitwigmcp.bitwig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SelectionTest {
    public record Project(Group getTrackGroup) {}
    public record Group(List<Track> mainTracks) {}
    public record Track(Timeline clipTimeline) {
        public Object getTarget() { return this; }
        public Track asTrack() { return this; }
        public String getTitle() { return "Keys"; }
        public boolean isActive() { return true; }
    }
    public record Timeline(List<?> getEvents) {
        public Object getTarget() { return this; }
    }
    public record Audio(Object getTarget) {}
    public record Content(Timeline getEventTimeline) {}
    public record Midi(Object getTarget, Content getContent, double getTime,
                       boolean isLoopEnabled, double getPlayStartOffset, double getLoopStart, double getLoopDuration) {
        Midi(Object target, Content content, double time) { this(target, content, time, false, 0, 0, 4); }
        public String getTitle() { return "Same"; }
        public double getDuration() { return 4; }
        public boolean isMuted() { return false; }
    }

    @Test void editorExposesOnlyAlignedLoopSource() throws Exception {
        var content = new Content(new Timeline(List.of()));
        Object id = new Object();
        for (double offset : List.of(0.0, 1.0)) {
            var clip = new Midi(id, content, 0, true, offset, 1, 2);
            var project = new Project(new Group(List.of(new Track(new Timeline(List.of(clip))))));
            var state = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
                List.of(id), "doc", false, true);
            assertEquals(offset == 1, state.containsKey("edit_revision"));
            if (offset == 1) {
                assertEquals(1.0, state.get("edit_loop_start"));
                assertEquals(2.0, state.get("edit_loop_length"));
            }
        }
    }

    @Test void editorBindsEmptyClipToSelectionContentAndOriginalSlot() throws Exception {
        var shared = new Content(new Timeline(List.of()));
        var first = new Midi(new Object(), shared, 0);
        var second = new Midi(new Object(), shared, 4);
        var events = new java.util.ArrayList<Midi>();
        events.add(first);
        var project = new Project(new Group(List.of(new Track(new Timeline(events)))));
        var selected = List.of(first.getTarget());
        var state = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class, selected, "doc", false, true);
        String token = (String) state.get("edit_revision");
        org.junit.jupiter.api.Assertions.assertNotNull(token);
        var request = new io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit(0, 0,
            new io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.Delete(0), token);
        BitwigArrangementMidi.requireRevision(request, state);
        state.put("edit_clip", 1);
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
            () -> BitwigArrangementMidi.requireRevision(request, state));
        events.set(0, new Midi(first.getTarget(), shared, 2));
        var moved = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class, selected, "doc", false, true);
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
            () -> BitwigArrangementMidi.requireRevision(request, moved));
        events.add(second);
        var linked = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class, selected, "doc", false, true);
        org.junit.jupiter.api.Assertions.assertNull(linked.get("edit_revision"));
    }

    @Test void resolvesOnlyTheRequestedSelectedClip() throws Exception {
        var a = new Midi(new Object(), new Content(new Timeline(List.of())), 0);
        var b = new Midi(new Object(), new Content(new Timeline(List.of())), 8);
        var project = new Project(new Group(List.of(
            new Track(new Timeline(List.of(a))), new Track(new Timeline(List.of(b))))));
        var state = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
            List.of(b.getTarget(), a.getTarget()), "doc", false, true);
        var options = (List<?>) state.get("edit_options");
        assertEquals(2, options.size());
        var second = (java.util.Map<?, ?>) options.get(1);
        var target = BitwigArrangementReader.editorTarget(state, (String) second.get("edit_revision"));
        assertEquals(1, target.get("edit_track"));
        assertEquals(true, target.get("edit_expression"));
        assertEquals(true, BitwigArrangementReader.editorTarget(state, "expired").isEmpty());
    }

    @Test void matchesByIdentityAcrossTracksAndPreservesMidiIndices() throws Exception {
        var shared = new Content(new Timeline(List.of()));
        var first = new Midi(new String("same"), shared, 0);
        var skipped = new Midi(new String("same"), shared, 4);
        var last = new Midi(new Object(), shared, 8);
        var other = new Midi(new Object(), shared, 0);
        var audio = new Audio(new Object());
        var project = new Project(new Group(List.of(
            new Track(new Timeline(List.of(first, audio, skipped, last))),
            new Track(new Timeline(List.of(other))))));
        var snapshot = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
            List.of(other.getTarget(), last.getTarget(), first.getTarget(), audio.getTarget()), "test", false);
        assertEquals(3, snapshot.get("clip_count"));
        assertEquals(2, snapshot.get("track_count"));
        assertEquals(1, snapshot.get("unique_content_count"));
        assertEquals(1, snapshot.get("excluded"));
        assertEquals(0, snapshot.get("unmatched"));
        var tracks = (List<?>) snapshot.get("tracks");
        var clips = (List<?>) ((java.util.Map<?, ?>) tracks.getFirst()).get("clips");
        assertEquals(2, ((java.util.Map<?, ?>) clips.getLast()).get("index"));
        assertEquals(0, BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
            List.of(), "test", false).get("clip_count"));
        assertEquals(1, BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
            List.of(new Object()), "test", false).get("unmatched"));
    }

    @Test void selectedTracksIncludeAllTheirClipsAndKeepEmptyTracks() throws Exception {
        var content = new Content(new Timeline(List.of()));
        var track = new Track(new Timeline(List.of(
            new Midi(new Object(), content, 0), new Midi(new Object(), content, 16))));
        var empty = new Track(new Timeline(List.of()));
        var project = new Project(new Group(List.of(new Track(track.clipTimeline()), track, empty)));
        for (var selected : List.of(List.of(track), List.of(empty, track))) {
            var data = BitwigArrangementReader.mapSelection(project, Midi.class, Group.class,
                selected, "test", true);
            assertEquals(selected.size(), data.get("track_count"));
            assertEquals(2, data.get("clip_count"));
            assertEquals(0, data.get("unmatched"));
            assertEquals("tracks", data.get("scope"));
            var first = (java.util.Map<?, ?>) ((List<?>) data.get("tracks")).getFirst();
            assertEquals(1, first.get("index"));
        }
    }
}
