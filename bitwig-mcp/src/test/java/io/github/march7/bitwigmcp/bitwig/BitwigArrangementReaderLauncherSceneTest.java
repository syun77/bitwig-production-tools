package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollQuery;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollSnapshot;
import io.github.march7.bitwigmcp.features.ArrangementPianoRollRenderer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BitwigArrangementReaderLauncherSceneTest {
    @Test
    void mapsCompleteSceneAndRepeatsShorterClipToLongestCycle() throws Exception {
        FakeNoteClip shortClip = new FakeNoteClip(
            "Short Chords",
            4.0,
            List.of(new FakeNote(0.0, 1.0, 60, false))
        );
        FakeNoteClip longClip = new FakeNoteClip(
            "Long Bass",
            8.0,
            List.of(new FakeNote(2.0, 2.0, 40, false))
        );
        FakeProject project = new FakeProject(List.of(
            new FakeTrackNode("Chords", shortClip),
            new FakeTrackNode("Bass", longClip)
        ));
        LauncherScenePianoRollQuery query = new LauncherScenePianoRollQuery(
            0,
            List.of(0, 1),
            0
        );

        LauncherScenePianoRollSnapshot snapshot =
            BitwigArrangementReader.mapLauncherSceneProject(
                project,
                FakeNoteClip.class,
                FakeGroupNode.class,
                query
            );

        assertEquals(0, snapshot.sceneIndex());
        assertEquals("Verse", snapshot.sceneName());
        assertEquals(8.0, snapshot.longestClipCycleBeats());
        assertEquals(2, snapshot.pianoRoll().endBar());
        assertEquals(8.0, snapshot.pianoRoll().endBeat());
        assertEquals(3, snapshot.pianoRoll().noteOccurrenceCount());

        ArrangementPianoRollSnapshot.TrackLane chords = snapshot.pianoRoll().tracks().get(0);
        assertEquals(List.of(0.0, 4.0), chords.notes().stream()
            .map(ArrangementPianoRollSnapshot.NoteOccurrence::startBeat)
            .toList());
        assertEquals(List.of(60, 60), chords.notes().stream()
            .map(ArrangementPianoRollSnapshot.NoteOccurrence::midiNote)
            .toList());
        assertEquals(8.0, snapshot.clips().get(1).cycleLengthBeats());
    }

    @Test
    void rendersLauncherSceneMetadataAndPng() throws Exception {
        FakeProject project = new FakeProject(List.of(
            new FakeTrackNode(
                "Harmony",
                new FakeNoteClip("Harmony Clip", 4.0, List.of(new FakeNote(0.0, 2.0, 64, false)))
            )
        ));
        LauncherScenePianoRollSnapshot snapshot =
            BitwigArrangementReader.mapLauncherSceneProject(
                project,
                FakeNoteClip.class,
                FakeGroupNode.class,
                new LauncherScenePianoRollQuery(0, List.of(0), 0)
            );

        ArrangementPianoRollImage image = new ArrangementPianoRollRenderer().render(snapshot);

        assertArrayEquals(
            new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47},
            java.util.Arrays.copyOf(image.png(), 4)
        );
        assertEquals("launcher_scene", image.metadata().get("source"));
        assertEquals(0, image.metadata().get("scene_index"));
        assertEquals("Verse", image.metadata().get("scene_name"));
        assertEquals(true, image.metadata().get("shorter_clip_loops_expanded"));
        assertTrue(image.width() > 0);
        assertTrue(image.height() > 0);
    }

    public static final class FakeProject {
        private final FakeRootGroup trackGroup;

        public FakeProject(List<FakeTrackNode> tracks) {
            this.trackGroup = new FakeRootGroup(tracks);
        }

        public FakeScene getScene(int index) {
            return index == 0 ? new FakeScene("Verse") : null;
        }

        public FakeRootGroup getTrackGroup() {
            return trackGroup;
        }

        public FakeTransport getTransport() {
            return new FakeTransport();
        }
    }

    public static final class FakeScene {
        private final String title;

        public FakeScene(String title) {
            this.title = title;
        }

        public String getTitle() {
            return title;
        }
    }

    public static final class FakeRootGroup {
        private final List<FakeTrackNode> tracks;

        public FakeRootGroup(List<FakeTrackNode> tracks) {
            this.tracks = tracks;
        }

        public List<FakeTrackNode> mainTracks() {
            return tracks;
        }
    }

    public static final class FakeGroupNode {}

    public static final class FakeTrackNode {
        private final String title;
        private final FakeTrack track;

        public FakeTrackNode(String title, FakeNoteClip clip) {
            this.title = title;
            this.track = new FakeTrack(clip);
        }

        public String getTitle() {
            return title;
        }

        public FakeTrack asTrack() {
            return track;
        }
    }

    public static final class FakeTrack {
        private final FakeClipSlot slot;

        public FakeTrack(FakeNoteClip clip) {
            this.slot = new FakeClipSlot(clip);
        }

        public FakeClipSlot clipSlot(int sceneIndex) {
            return sceneIndex == 0 ? slot : new FakeClipSlot(null);
        }
    }

    public static final class FakeClipSlot {
        private final FakeNoteClip clip;

        public FakeClipSlot(FakeNoteClip clip) {
            this.clip = clip;
        }

        public FakeNoteClip getClip() {
            return clip;
        }
    }

    public static final class FakeNoteClip {
        private final String title;
        private final double loopDuration;
        private final FakeContent content;

        public FakeNoteClip(String title, double loopDuration, List<FakeNote> notes) {
            this.title = title;
            this.loopDuration = loopDuration;
            this.content = new FakeContent(notes);
        }

        public String getTitle() {
            return title;
        }

        public boolean isMuted() {
            return false;
        }

        public boolean isLoopEnabled() {
            return true;
        }

        public double getPlayStartOffset() {
            return 0.0;
        }

        public double getLoopStart() {
            return 0.0;
        }

        public double getLoopDuration() {
            return loopDuration;
        }

        public FakeContent getContent() {
            return content;
        }
    }

    public static final class FakeContent {
        private final FakeTimeline timeline;

        public FakeContent(List<FakeNote> notes) {
            this.timeline = new FakeTimeline(notes);
        }

        public FakeTimeline getEventTimeline() {
            return timeline;
        }
    }

    public static final class FakeTimeline {
        private final List<FakeNote> notes;

        public FakeTimeline(List<FakeNote> notes) {
            this.notes = notes;
        }

        public List<FakeNote> getEvents() {
            return notes;
        }
    }

    public static final class FakeNote {
        private final double time;
        private final double duration;
        private final int key;
        private final boolean muted;

        public FakeNote(double time, double duration, int key, boolean muted) {
            this.time = time;
            this.duration = duration;
            this.key = key;
            this.muted = muted;
        }

        public double getTime() {
            return time;
        }

        public double getDuration() {
            return duration;
        }

        public int getKey() {
            return key;
        }

        public boolean isMuted() {
            return muted;
        }
    }

    public static final class FakeTransport {
        public FakeTimeSignature getTimeSignature() {
            return new FakeTimeSignature();
        }
    }

    public static final class FakeTimeSignature {
        public int getNumerator() {
            return 4;
        }

        public int getDenominator() {
            return 4;
        }
    }
}
