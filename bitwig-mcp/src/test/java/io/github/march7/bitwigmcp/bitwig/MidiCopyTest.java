package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.callback.NoteStepChangedCallback;
import com.bitwig.extension.controller.api.Clip;
import com.bitwig.extension.controller.api.ControllerHost;
import com.bitwig.extension.controller.api.NoteStep;
import io.github.march7.bitwigmcp.bitwig.MidiCopy.Note;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MidiCopyTest {
    @Test void trimsToPlayRangeAndSortsWithoutRepeatingLoops() {
        var data = MidiCopy.payload(2, 6, true, 3, 2, List.of(
            new Note(60, 1, 2, 90, 0), new Note(62, 6, 1, 90, 0),
            new Note(64, 2, 1, 90, 0), new Note(60, 2, 1, 80, 2),
            new Note(60, 2, 1, 70, 1), new Note(50, 5.75, 2, 90, 0)));
        assertEquals(1, data.loopStartBeat());
        assertEquals(4, data.lengthBeats());
        assertEquals(List.of(new Note(60, 0, 1, 70, 1), new Note(60, 0, 1, 80, 2),
            new Note(64, 0, 1, 90, 0), new Note(50, 3.75, .25, 90, 0)), data.notes());
    }

    @Test void rejectsInvalidOrIncompleteClips() {
        var notes = List.of(new Note(60, 0, 1, 100, 0));
        assertThrows(BitwigApiException.class, () -> MidiCopy.payload(0, 69, false, 0, 1, notes));
        assertThrows(BitwigApiException.class, () -> MidiCopy.payload(1, 2, false, 0, 1, notes));
        assertThrows(BitwigApiException.class, () -> MidiCopy.payload(0, 2, false, 0, 1,
            List.of(new Note(60, 0, Double.NaN, 100, 0))));
    }

    @Test void observesEditsAndNegativeOffsetAtLastBoundary() {
        var host = mock(ControllerHost.class);
        var clip = mock(Clip.class, RETURNS_DEEP_STUBS);
        when(host.createArrangerCursorClip(16385, 128)).thenReturn(clip);
        var copy = new MidiCopy(host);
        assertThrows(BitwigApiException.class, copy::snapshot);
        when(clip.exists().get()).thenReturn(true);
        when(clip.getPlayStop().get()).thenReturn(16384.0 / 240);
        var callback = ArgumentCaptor.forClass(NoteStepChangedCallback.class);
        verify(clip).addNoteStepObserver(callback.capture());
        var step = mock(NoteStep.class);
        when(step.x()).thenReturn(16384);
        when(step.y()).thenReturn(64);
        when(step.offset()).thenReturn(-.25);
        when(step.duration()).thenReturn(1.0);
        when(step.velocity()).thenReturn(.5);
        when(step.state()).thenReturn(NoteStep.State.NoteOn);
        callback.getValue().noteStepChanged(step);
        var note = copy.snapshot().notes().getFirst();
        assertEquals(16383.75 / 240, note.start(), 1e-10);
        assertEquals(64, note.velocity());
        when(step.state()).thenReturn(NoteStep.State.Empty);
        callback.getValue().noteStepChanged(step);
        assertThrows(BitwigApiException.class, copy::snapshot);
    }
}
