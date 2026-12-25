package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.CursorTrack;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class SelectedPresetTargetTest {
    @Test void guardsSameNamedTracksAndPreservesEffects() {
        var track = mock(CursorTrack.class, RETURNS_DEEP_STUBS);
        var bank = track.createDeviceBank(128);
        when(track.exists().get()).thenReturn(true);
        when(track.name().get()).thenReturn("Same");
        when(track.channelId().get()).thenReturn("track1");
        when(track.trackType().get()).thenReturn("Instrument");
        when(bank.getSizeOfBank()).thenReturn(3);
        var selected = new SelectedPresetTarget(track);
        var empty = selected.read("project");
        selected.load(empty,"one");
        verify(track.endOfDeviceChainInsertionPoint()).insertFile("one");
        when(track.channelId().get()).thenReturn("track2");
        assertThrows(IllegalStateException.class, () -> selected.load(empty,"two"));
        when(bank.itemCount().get()).thenReturn(2);
        var note = bank.getItemAt(0);
        var fx = bank.getItemAt(1);
        when(note.exists().get()).thenReturn(true);
        when(fx.exists().get()).thenReturn(true);
        when(note.deviceType().get()).thenReturn("Note FX");
        when(fx.deviceType().get()).thenReturn("Audio FX");
        var chain = selected.read("project");
        selected.load(chain,"two");
        verify(fx.beforeDeviceInsertionPoint()).insertFile("two");
        when(note.deviceType().get()).thenReturn("Instrument");
        assertThrows(IllegalStateException.class, () -> selected.load(chain,"three"));
        selected.load(selected.read("project"),"three");
        verify(note.replaceDeviceInsertionPoint()).insertFile("three");
        when(track.trackType().get()).thenReturn("Master");
        assertThrows(IllegalStateException.class, () -> selected.read("project"));
    }
}
