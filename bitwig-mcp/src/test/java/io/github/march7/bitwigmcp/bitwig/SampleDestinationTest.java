package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.DrumPad;
import com.bitwig.extension.controller.api.DrumPadBank;
import com.bitwig.extension.controller.api.PinnableCursorDevice;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SampleDestinationTest {
    @Test void padDryRunAndOccupiedPadDoNotInsert() {
        var cursor = mock(PinnableCursorDevice.class, RETURNS_DEEP_STUBS);
        var bank = mock(DrumPadBank.class, RETURNS_DEEP_STUBS);
        var pad = mock(DrumPad.class, RETURNS_DEEP_STUBS);
        when(cursor.createDrumPadBank(128)).thenReturn(bank);
        when(bank.getItemAt(anyInt())).thenReturn(pad);
        var pads = new BitwigDrumPads(cursor);
        var load = new DrumMachineRequest("Test", 0, 0, new DrumMachineRequest.LoadSample(36, "/a.wav", "Kit", false));
        var dry = new DrumMachineRequest("Test", 0, 0, new DrumMachineRequest.LoadSample(36, "/a.wav", "Kit", true));
        assertEquals(false, pads.execute(dry).get("requested"));
        when(pad.volume().exists().get()).thenReturn(true);
        assertThrows(BitwigApiException.class, () -> pads.execute(load));
        verify(pad, never()).insertionPoint();
        when(pad.volume().exists().get()).thenReturn(false);
        assertEquals(true, pads.execute(load).get("requested"));
        verify(pad.insertionPoint()).insertFile("/a.wav");
    }

    @Test void padSendRequiresAnExposedDestination() {
        var cursor = mock(PinnableCursorDevice.class, RETURNS_DEEP_STUBS);
        var pad = mock(DrumPad.class, RETURNS_DEEP_STUBS);
        when(cursor.createDrumPadBank(128).getItemAt(anyInt())).thenReturn(pad);
        when(pad.volume().exists().get()).thenReturn(true);
        when(pad.sendBank().getSizeOfBank()).thenReturn(1);
        var send = pad.sendBank().getItemAt(0);
        var bank = new BitwigDrumPads(cursor);
        var set = new DrumMachineRequest("Test", 0, 0, new DrumMachineRequest.SetPad(36, "send/0", .25));
        assertThrows(BitwigApiException.class, () -> bank.execute(set));
        when(send.exists().get()).thenReturn(true);
        bank.execute(set);
        verify(send.value()).setImmediately(.25);
        assertThrows(BitwigApiException.class, () -> bank.execute(new DrumMachineRequest("Test", 0, 0,
            new DrumMachineRequest.SetPad(36, "send/1", .25))));
    }

    public static class Fixture {
        public Fixture getTarget() { return this; }
        public String wAo() { return "Test"; }
        public Fixture getTrackGroup() { return this; }
        public List<Fixture> mainTracks() { return List.of(this); }
        public String getTitle() { return "Kit"; }
        public Fixture deviceChain() { throw new AssertionError("Must reject before accessing the device chain"); }
    }

    @Test void samplerRejectsWrongDocumentAndTrack(@TempDir Path dir) throws Exception {
        var reader = mock(BitwigArrangementReader.class);
        when(reader.readProject(anyString(), any())).thenAnswer(call -> {
            BitwigArrangementReader.ProjectMapper<?> mapper = call.getArgument(1);
            return mapper.map(new Fixture(), String.class, String.class);
        });
        Path source = Files.createFile(dir.resolve("a.wav"));
        for (var req : List.of(
                new BitwigDrumPadSample.Request(0, 0, null, 0, "Wrong", source, "Kit", true, false),
                new BitwigDrumPadSample.Request(0, 0, 36, 0, "Test", source, "Wrong", true, false))) {
            assertThrows(BitwigApiException.class, () -> BitwigDrumPadSample.execute(reader, req));
        }
    }
}
