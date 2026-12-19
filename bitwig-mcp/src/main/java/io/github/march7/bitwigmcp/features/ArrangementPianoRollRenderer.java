package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollImage;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot;
import io.github.march7.bitwigmcp.common.data.LauncherScenePianoRollSnapshot;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders a compact arranger overview and aligned multi-track piano roll.
 */
public class ArrangementPianoRollRenderer {
    private static final int IMAGE_WIDTH = 1_800;
    private static final int LABEL_WIDTH = 190;
    private static final int RIGHT_PADDING = 24;
    private static final int RULER_HEIGHT = 44;
    private static final int TRACK_HEIGHT = 42;
    private static final int SECTION_GAP = 28;
    private static final int PITCH_ROW_HEIGHT = 10;
    private static final int BOTTOM_PADDING = 18;
    private static final int MIN_PITCH_ROWS = 24;

    private static final Color BACKGROUND = new Color(20, 22, 25);
    private static final Color RULER_BACKGROUND = new Color(37, 40, 44);
    private static final Color TRACK_BACKGROUND = new Color(30, 33, 37);
    private static final Color TRACK_ALT_BACKGROUND = new Color(34, 37, 41);
    private static final Color WHITE_KEY_ROW = new Color(239, 241, 243);
    private static final Color BLACK_KEY_ROW = new Color(202, 207, 212);
    private static final Color BAR_LINE = new Color(97, 104, 112, 190);
    private static final Color BEAT_LINE = new Color(74, 80, 87, 130);
    private static final Color PIANO_BAR_LINE = new Color(103, 111, 120, 155);
    private static final Color PIANO_BEAT_LINE = new Color(119, 126, 134, 75);
    private static final Color TEXT = new Color(238, 241, 244);
    private static final Color MUTED_TEXT = new Color(155, 161, 168);

    public ArrangementPianoRollImage render(ArrangementPianoRollSnapshot snapshot) {
        String title = snapshot.timeSignatureNumerator() + "/" + snapshot.timeSignatureDenominator()
            + "  bars " + snapshot.startBar() + "-" + snapshot.endBar();
        return render(snapshot, title, Map.of("source", "arranger"));
    }

    public ArrangementPianoRollImage render(LauncherScenePianoRollSnapshot sceneSnapshot) {
        ArrangementPianoRollSnapshot snapshot = sceneSnapshot.pianoRoll();
        String title = "SCENE " + sceneSnapshot.sceneIndex() + "  " + sceneSnapshot.sceneName()
            + "  " + snapshot.timeSignatureNumerator() + "/" + snapshot.timeSignatureDenominator()
            + "  " + (snapshot.endBar() - snapshot.startBar() + 1) + " bars";

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("source", "launcher_scene");
        context.put("scene_index", sceneSnapshot.sceneIndex());
        context.put("scene_name", sceneSnapshot.sceneName());
        context.put("analysis_basis", "longest_selected_clip_cycle");
        context.put("longest_clip_cycle_beats", cleanBeat(sceneSnapshot.longestClipCycleBeats()));
        context.put("shorter_clip_loops_expanded", true);

        List<Map<String, Object>> clips = new ArrayList<>();
        for (LauncherScenePianoRollSnapshot.LauncherClipInfo clip : sceneSnapshot.clips()) {
            Map<String, Object> clipMap = new LinkedHashMap<>();
            clipMap.put("track_index", clip.trackIndex());
            clipMap.put("track_name", clip.trackName());
            clipMap.put("has_clip", clip.hasClip());
            clipMap.put("note_clip", clip.noteClip());
            clipMap.put("clip_name", clip.clipName());
            clipMap.put("muted", clip.muted());
            clipMap.put("loop_enabled", clip.loopEnabled());
            clipMap.put("play_start_offset_beats", cleanBeat(clip.playStartOffsetBeats()));
            clipMap.put("loop_start_beats", cleanBeat(clip.loopStartBeats()));
            clipMap.put("loop_length_beats", cleanBeat(clip.loopLengthBeats()));
            clipMap.put("cycle_length_beats", cleanBeat(clip.cycleLengthBeats()));
            clips.add(clipMap);
        }
        context.put("launcher_clips", clips);
        return render(snapshot, title, context);
    }

    private ArrangementPianoRollImage render(
            ArrangementPianoRollSnapshot snapshot,
            String rulerTitle,
            Map<String, Object> contextMetadata) {
        int[] pitchRange = paddedPitchRange(snapshot);
        int pitchRows = pitchRange[1] - pitchRange[0] + 1;
        int arrangementTop = RULER_HEIGHT;
        int pianoTop = arrangementTop + (snapshot.tracks().size() * TRACK_HEIGHT) + SECTION_GAP;
        int imageHeight = pianoTop + (pitchRows * PITCH_ROW_HEIGHT) + BOTTOM_PADDING;

        BufferedImage image = new BufferedImage(IMAGE_WIDTH, imageHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            configure(graphics);
            paintBackgrounds(graphics, snapshot, arrangementTop, pianoTop, pitchRange, imageHeight);
            paintTimeGrid(graphics, snapshot, arrangementTop, pianoTop, imageHeight);
            paintRuler(graphics, snapshot, rulerTitle);
            paintArrangement(graphics, snapshot, arrangementTop);
            paintPianoRoll(graphics, snapshot, pianoTop, pitchRange);
        } finally {
            graphics.dispose();
        }

        byte[] png = encodePng(image);
        return new ArrangementPianoRollImage(
            png,
            IMAGE_WIDTH,
            imageHeight,
            metadata(snapshot, pitchRange, IMAGE_WIDTH, imageHeight, contextMetadata)
        );
    }

    private static void configure(Graphics2D graphics) {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
    }

    private static void paintBackgrounds(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            int arrangementTop,
            int pianoTop,
            int[] pitchRange,
            int imageHeight) {
        graphics.setColor(BACKGROUND);
        graphics.fillRect(0, 0, IMAGE_WIDTH, imageHeight);
        graphics.setColor(RULER_BACKGROUND);
        graphics.fillRect(0, 0, IMAGE_WIDTH, RULER_HEIGHT);

        for (int index = 0; index < snapshot.tracks().size(); index++) {
            graphics.setColor(index % 2 == 0 ? TRACK_BACKGROUND : TRACK_ALT_BACKGROUND);
            graphics.fillRect(0, arrangementTop + (index * TRACK_HEIGHT), IMAGE_WIDTH, TRACK_HEIGHT - 1);
        }

        graphics.setColor(RULER_BACKGROUND);
        graphics.fillRect(0, pianoTop - SECTION_GAP, IMAGE_WIDTH, SECTION_GAP);

        for (int midiNote = pitchRange[1]; midiNote >= pitchRange[0]; midiNote--) {
            int row = pitchRange[1] - midiNote;
            graphics.setColor(isBlackKey(midiNote) ? BLACK_KEY_ROW : WHITE_KEY_ROW);
            graphics.fillRect(0, pianoTop + (row * PITCH_ROW_HEIGHT), IMAGE_WIDTH, PITCH_ROW_HEIGHT);
        }
    }

    private static void paintTimeGrid(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            int arrangementTop,
            int pianoTop,
            int imageHeight) {
        double meterBeatLength = 4.0d / snapshot.timeSignatureDenominator();
        int totalMeterBeats = snapshot.timeSignatureNumerator() * (snapshot.endBar() - snapshot.startBar() + 1);

        graphics.setStroke(new BasicStroke(1.0f));
        for (int index = 0; index <= totalMeterBeats; index++) {
            double beat = snapshot.startBeat() + (index * meterBeatLength);
            boolean barBoundary = index % snapshot.timeSignatureNumerator() == 0;
            int x = timeX(snapshot, beat);

            graphics.setColor(barBoundary ? BAR_LINE : BEAT_LINE);
            graphics.drawLine(x, arrangementTop, x, pianoTop - SECTION_GAP);
            graphics.setColor(barBoundary ? PIANO_BAR_LINE : PIANO_BEAT_LINE);
            graphics.drawLine(x, pianoTop, x, imageHeight - BOTTOM_PADDING);
        }
    }

    private static void paintRuler(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            String rulerTitle) {
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        graphics.setColor(TEXT);
        graphics.drawString(rulerTitle, 14, 27);

        double pixelsPerBar = timelineWidth() / (double) (snapshot.endBar() - snapshot.startBar() + 1);
        int labelStep = pixelsPerBar >= 42.0d ? 1 : pixelsPerBar >= 22.0d ? 2 : 4;
        for (int bar = snapshot.startBar(); bar <= snapshot.endBar(); bar++) {
            if ((bar - snapshot.startBar()) % labelStep != 0) {
                continue;
            }
            double beat = snapshot.startBeat() + ((bar - snapshot.startBar()) * snapshot.beatsPerBar());
            int x = timeX(snapshot, beat);
            graphics.drawString(Integer.toString(bar), x + 5, 27);
        }
    }

    private static void paintArrangement(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            int arrangementTop) {
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (int laneIndex = 0; laneIndex < snapshot.tracks().size(); laneIndex++) {
            ArrangementPianoRollSnapshot.TrackLane track = snapshot.tracks().get(laneIndex);
            int y = arrangementTop + (laneIndex * TRACK_HEIGHT);
            Color trackColor = new Color(track.colorRgb());

            graphics.setColor(trackColor);
            graphics.fillRect(12, y + 12, 8, 18);
            graphics.setColor(track.primary() ? TEXT : new Color(204, 209, 214));
            graphics.setFont(new Font(Font.SANS_SERIF, track.primary() ? Font.BOLD : Font.PLAIN, 12));
            graphics.drawString(track.index() + "  " + track.name(), 28, y + 26);

            for (ArrangementPianoRollSnapshot.ClipLane clip : track.clips()) {
                int startX = timeX(snapshot, Math.max(snapshot.startBeat(), clip.startBeat()));
                int endX = timeX(snapshot, Math.min(snapshot.endBeat(), clip.endBeat()));
                int width = Math.max(1, endX - startX);
                int alpha = clip.muted() ? 38 : track.primary() ? 150 : 92;
                graphics.setColor(withAlpha(trackColor, alpha));
                graphics.fillRect(startX, y + 3, width, TRACK_HEIGHT - 7);
                graphics.setColor(withAlpha(trackColor.brighter(), clip.muted() ? 70 : 190));
                graphics.drawRect(startX, y + 3, width, TRACK_HEIGHT - 7);

                if (!clip.name().isBlank() && width > 44) {
                    graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
                    graphics.setColor(clip.muted() ? MUTED_TEXT : TEXT);
                    String label = fitText(graphics, clip.name(), width - 8);
                    graphics.drawString(label, startX + 4, y + 15);
                }
            }

            paintTrackPreviewNotes(graphics, snapshot, track, y, trackColor);
        }
    }

    private static void paintTrackPreviewNotes(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            ArrangementPianoRollSnapshot.TrackLane track,
            int laneY,
            Color trackColor) {
        if (track.notes().isEmpty()) {
            return;
        }
        int low = track.notes().stream().mapToInt(ArrangementPianoRollSnapshot.NoteOccurrence::midiNote).min().orElse(60);
        int high = track.notes().stream().mapToInt(ArrangementPianoRollSnapshot.NoteOccurrence::midiNote).max().orElse(60);
        int span = Math.max(1, high - low);
        graphics.setColor(withAlpha(trackColor.brighter(), track.primary() ? 230 : 160));
        for (ArrangementPianoRollSnapshot.NoteOccurrence note : track.notes()) {
            int startX = timeX(snapshot, note.startBeat());
            int endX = timeX(snapshot, note.endBeat());
            int relativeY = (int) Math.round((high - note.midiNote()) * 17.0d / span);
            int noteY = laneY + 19 + relativeY;
            graphics.fillRect(startX, noteY, Math.max(1, endX - startX), 2);
        }
    }

    private static void paintPianoRoll(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            int pianoTop,
            int[] pitchRange) {
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        graphics.setColor(TEXT);
        graphics.drawString(
            "PIANO ROLL  " + noteName(pitchRange[0]) + "-" + noteName(pitchRange[1]),
            14,
            pianoTop - 9
        );

        graphics.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 9));
        for (int midiNote = pitchRange[1]; midiNote >= pitchRange[0]; midiNote--) {
            int row = pitchRange[1] - midiNote;
            int y = pianoTop + (row * PITCH_ROW_HEIGHT);
            graphics.setColor(isBlackKey(midiNote) ? new Color(64, 68, 73) : new Color(103, 108, 114));
            graphics.fillRect(LABEL_WIDTH - 54, y, 54, PITCH_ROW_HEIGHT - 1);
            graphics.setColor(isBlackKey(midiNote) ? TEXT : new Color(30, 33, 36));
            graphics.drawString(noteName(midiNote), LABEL_WIDTH - 48, y + 8);
            if (Math.floorMod(midiNote, 12) == 0) {
                graphics.setColor(new Color(108, 114, 121, 120));
                graphics.drawLine(0, y, IMAGE_WIDTH - RIGHT_PADDING, y);
            }
        }

        for (ArrangementPianoRollSnapshot.TrackLane track : snapshot.tracks()) {
            if (!track.primary()) {
                paintTrackNotes(graphics, snapshot, track, pianoTop, pitchRange, false);
            }
        }
        for (ArrangementPianoRollSnapshot.TrackLane track : snapshot.tracks()) {
            if (track.primary()) {
                paintTrackNotes(graphics, snapshot, track, pianoTop, pitchRange, true);
            }
        }
    }

    private static void paintTrackNotes(
            Graphics2D graphics,
            ArrangementPianoRollSnapshot snapshot,
            ArrangementPianoRollSnapshot.TrackLane track,
            int pianoTop,
            int[] pitchRange,
            boolean primary) {
        Color color = new Color(track.colorRgb());
        int fillAlpha = primary ? 225 : 76;
        int borderAlpha = primary ? 255 : 145;
        graphics.setStroke(new BasicStroke(primary ? 1.1f : 0.8f));

        for (ArrangementPianoRollSnapshot.NoteOccurrence note : track.notes()) {
            if (note.midiNote() < pitchRange[0] || note.midiNote() > pitchRange[1]) {
                continue;
            }
            int startX = timeX(snapshot, note.startBeat());
            int endX = timeX(snapshot, note.endBeat());
            int y = pianoTop + ((pitchRange[1] - note.midiNote()) * PITCH_ROW_HEIGHT) + 1;
            int width = Math.max(2, endX - startX);
            int height = PITCH_ROW_HEIGHT - 2;
            graphics.setColor(withAlpha(color, fillAlpha));
            graphics.fillRect(startX, y, width, height);
            graphics.setColor(withAlpha(color.darker(), borderAlpha));
            graphics.drawRect(startX, y, width, height);
        }
    }

    private static Map<String, Object> metadata(
            ArrangementPianoRollSnapshot snapshot,
            int[] pitchRange,
            int width,
            int height,
            Map<String, Object> contextMetadata) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.putAll(contextMetadata);
        metadata.put("start_bar", snapshot.startBar());
        metadata.put("end_bar", snapshot.endBar());
        metadata.put("time_signature", snapshot.timeSignatureNumerator() + "/" + snapshot.timeSignatureDenominator());
        metadata.put("start_beat", cleanBeat(snapshot.startBeat()));
        metadata.put("end_beat", cleanBeat(snapshot.endBeat()));
        metadata.put("track_count", snapshot.tracks().size());
        metadata.put("note_occurrence_count", snapshot.noteOccurrenceCount());
        metadata.put("pitch_range", noteName(pitchRange[0]) + "-" + noteName(pitchRange[1]));
        metadata.put("image_width", width);
        metadata.put("image_height", height);
        metadata.put("loop_occurrences_expanded", true);

        List<Map<String, Object>> tracks = new ArrayList<>();
        for (ArrangementPianoRollSnapshot.TrackLane track : snapshot.tracks()) {
            Map<String, Object> trackMap = new LinkedHashMap<>();
            trackMap.put("index", track.index());
            trackMap.put("name", track.name());
            trackMap.put("role", track.primary() ? "primary" : "ghost");
            trackMap.put("clip_count", track.clips().size());
            trackMap.put("note_occurrence_count", track.notes().size());
            tracks.add(trackMap);
        }
        metadata.put("tracks", tracks);
        return metadata;
    }

    private static int[] paddedPitchRange(ArrangementPianoRollSnapshot snapshot) {
        int low = snapshot.noteOccurrenceCount() == 0 ? 48 : Math.max(0, snapshot.lowestMidiNote() - 2);
        int high = snapshot.noteOccurrenceCount() == 0 ? 71 : Math.min(127, snapshot.highestMidiNote() + 2);
        int currentRows = high - low + 1;
        if (currentRows < MIN_PITCH_ROWS) {
            int missing = MIN_PITCH_ROWS - currentRows;
            int lowerPadding = missing / 2;
            int upperPadding = missing - lowerPadding;
            low -= lowerPadding;
            high += upperPadding;
            if (low < 0) {
                high = Math.min(127, high - low);
                low = 0;
            }
            if (high > 127) {
                low = Math.max(0, low - (high - 127));
                high = 127;
            }
        }
        return new int[]{low, high};
    }

    private static int timeX(ArrangementPianoRollSnapshot snapshot, double beat) {
        double normalized = (beat - snapshot.startBeat()) / (snapshot.endBeat() - snapshot.startBeat());
        double clamped = Math.max(0.0d, Math.min(1.0d, normalized));
        return LABEL_WIDTH + (int) Math.round(clamped * timelineWidth());
    }

    private static int timelineWidth() {
        return IMAGE_WIDTH - LABEL_WIDTH - RIGHT_PADDING;
    }

    private static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    private static boolean isBlackKey(int midiNote) {
        return switch (Math.floorMod(midiNote, 12)) {
            case 1, 3, 6, 8, 10 -> true;
            default -> false;
        };
    }

    private static String noteName(int midiNote) {
        String[] names = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
        return names[Math.floorMod(midiNote, 12)] + ((midiNote / 12) - 1);
    }

    private static String fitText(Graphics2D graphics, String value, int availableWidth) {
        FontMetrics metrics = graphics.getFontMetrics();
        if (metrics.stringWidth(value) <= availableWidth) {
            return value;
        }
        String suffix = "...";
        int suffixWidth = metrics.stringWidth(suffix);
        int length = value.length();
        while (length > 0 && metrics.stringWidth(value.substring(0, length)) + suffixWidth > availableWidth) {
            length--;
        }
        return length == 0 ? "" : value.substring(0, length) + suffix;
    }

    private static byte[] encodePng(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("No PNG image writer is available");
            }
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode piano-roll PNG", e);
        }
    }

    private static double cleanBeat(double value) {
        return Math.round(value * 1_000_000.0d) / 1_000_000.0d;
    }
}
