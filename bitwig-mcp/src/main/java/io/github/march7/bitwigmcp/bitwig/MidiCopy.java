package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.Clip;
import com.bitwig.extension.controller.api.ControllerHost;
import com.bitwig.extension.controller.api.NoteStep;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Accessed only on the controller thread. Never retain Bitwig's mutable NoteStep objects. */
public final class MidiCopy {
    static final int STEPS = 16384;
    static final double STEP = 1.0 / 240;
    private final Clip clip;
    private final Map<Cell, Note> cells = new HashMap<>();

    private record Cell(int channel, int x, int pitch) {}
    public record Note(int pitch, double start, double duration, int velocity, int channel) {}
    public record Payload(String format, int version, String clipName, double startBeat,
                          double lengthBeats, double sourceResolutionBeats, boolean loopEnabled,
                          double loopStartBeat, double loopLengthBeats, List<Note> notes) {}

    MidiCopy(ControllerHost host) {
        // API 26 rounds to the nearest cell, including the one just beyond the export window.
        clip = host.createArrangerCursorClip(STEPS + 1, 128);
        clip.scrollToKey(0);
        clip.scrollToStep(0);
        clip.setStepSize(STEP);
        clip.exists().markInterested();
        clip.getPlayStart().markInterested();
        clip.getPlayStop().markInterested();
        clip.getLoopStart().markInterested();
        clip.getLoopLength().markInterested();
        clip.isLoopEnabled().markInterested();
        clip.addNoteStepObserver(this::update);
    }

    private void update(NoteStep step) {
        var cell = new Cell(step.channel(), step.x(), step.y());
        if (step.state() != NoteStep.State.NoteOn) {
            cells.remove(cell);
            return;
        }
        cells.put(cell, new Note(step.y(), (step.x() + step.offset()) * STEP, step.duration(),
            (int) Math.clamp(Math.round(step.velocity() * 127), 1, 127), step.channel()));
    }

    Payload snapshot() {
        if (!clip.exists().get()) throw invalid("ArrangerでMIDIクリップを1つ選択してください。");
        return payload(clip.getPlayStart().get(), clip.getPlayStop().get(), clip.isLoopEnabled().get(),
            clip.getLoopStart().get(), clip.getLoopLength().get(), cells.values());
    }

    static Payload payload(double start, double stop, boolean loop, double loopStart, double loopLength,
                           Iterable<Note> source) {
        if (!Double.isFinite(stop - start) || start < 0 || stop <= start
                || !Double.isFinite(loopStart - start) || !Double.isFinite(loopLength)) {
            throw invalid("クリップの再生範囲を読み取れません。");
        }
        if (stop > STEPS * STEP) throw invalid("クリップの再生終了位置が読み取り上限の約68.27拍を超えています。");
        var notes = new ArrayList<Note>();
        for (var n : source) {
            if (n.start < start || n.start >= stop) continue;
            if (!Double.isFinite(n.start) || !Double.isFinite(n.duration) || n.duration <= 0
                    || n.pitch < 0 || n.pitch > 127 || n.channel < 0 || n.channel > 15
                    || n.velocity < 1 || n.velocity > 127) throw invalid("ノートの値が不正です。");
            notes.add(new Note(n.pitch, n.start - start, Math.min(n.duration, stop - n.start), n.velocity, n.channel));
        }
        if (notes.isEmpty()) throw invalid("選択クリップの読み取り範囲にノートがありません。");
        notes.sort(Comparator.comparingDouble(Note::start).thenComparingInt(Note::pitch).thenComparingInt(Note::channel));
        return new Payload("bitwig-synthv-midi", 1, "Bitwig MIDI", 0, stop - start, STEP,
            loop, loopStart - start, loopLength, List.copyOf(notes));
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, "midi_copy_to_clipboard", message);
    }
}
