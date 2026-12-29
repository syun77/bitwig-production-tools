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
    public record Timeline(List<?> getEvents) {}
    public record Audio(Object getTarget) {}
    public record Content(Timeline getEventTimeline) {}
    public record Midi(Object getTarget, Content getContent, double getTime) {
        public String getTitle() { return "Same"; }
        public double getDuration() { return 4; }
        public double getPlayStartOffset() { return 0; }
        public boolean isLoopEnabled() { return false; }
        public double getLoopStart() { return 0; }
        public double getLoopDuration() { return 4; }
        public boolean isMuted() { return false; }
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
