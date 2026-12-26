package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.TimeSignatureInfo;
import io.github.march7.bitwigmcp.common.data.TranscriptionRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

import static io.github.march7.bitwigmcp.bitwig.BitwigTranscription.*;
import static org.junit.jupiter.api.Assertions.*;

class BitwigTranscriptionTest {
    @TempDir Path directory;
    final TranscriptionRequest request = new TranscriptionRequest("Test", "Synth", "Inst 6", 5, 12, "synth_lead", "Hook");
    final TimeSignatureInfo meter = new TimeSignatureInfo(4,4);
    final Object doc = new Object(), source = new Object(), destination = new Object();

    record Clip(double getTime, double getDuration) {}

    @Test void inclusiveBarsAndTouchingNeighbors() throws Exception {
        var p = plan(request,doc,source,destination,43,meter,179,List.of(new Clip(8,8),new Clip(48,4)));
        assertEquals(16,p.start());
        assertEquals(48,p.end());
        assertEquals(32,p.length());
        assertEquals(24,plan(request,doc,source,destination,43,new TimeSignatureInfo(6,8),120,List.of()).length());
        assertThrows(BitwigApiException.class, () ->
            plan(request,doc,source,destination,43,meter,179,List.of(new Clip(15,2))));
    }

    @Test void checksIdentityAndTempoAgain() throws Exception {
        var p = plan(request,doc,source,destination,43,meter,179,List.of());
        p.check(plan(request,doc,source,destination,43,meter,179,List.of()));
        assertThrows(BitwigApiException.class, () -> p.check(plan(request,new Object(),source,destination,43,meter,179,List.of())));
        assertThrows(BitwigApiException.class, () -> p.check(plan(request,doc,source,new Object(),43,meter,179,List.of())));
        assertThrows(BitwigApiException.class, () -> p.check(plan(request,doc,source,destination,43,meter,180,List.of())));
    }

    @Test void requiresUniqueNames() {
        assertEquals(1,resolve(List.of("A","B"),"B"));
        assertThrows(BitwigApiException.class, () -> resolve(List.of("A","A"),"A"));
        assertThrows(BitwigApiException.class, () -> resolve(List.of("A"),"B"));
    }

    private Path wav() throws IOException {
        var wave = ByteBuffer.allocate(32044).order(ByteOrder.LITTLE_ENDIAN);
        wave.put("RIFF".getBytes()).putInt(32036).put("WAVEfmt ".getBytes()).putInt(16)
            .putShort((short)1).putShort((short)2).putInt(8000).putInt(32000)
            .putShort((short)4).putShort((short)16).put("data".getBytes()).putInt(32000);
        return Files.write(directory.resolve("test audio.wav"),wave.array());
    }

    private Path cli(String body) throws IOException {
        Path cli = Files.writeString(directory.resolve("fake cli"),"#!/bin/sh\n" + body + "\n");
        assertTrue(cli.toFile().setExecutable(true));
        return cli;
    }

    @Test void passesSeparateArgumentsAndReadsGeneratedMidi() throws Exception {
        // One synthetic quarter note followed by a quarter rest.
        Files.write(directory.resolve("fixture.mid"),HexFormat.of().parseHex(
            "4d546864000000060000000101e04d54726b0000000d00903c648360803c0000ff2f00"));
        var executable = cli("""
            test "$1" = transcribe && test -f "$2" && test "$3" = --bpm && test "$4" = 120.0 &&
            test "$5" = --instrument && test "$6" = synth_lead && test "$7" = --output || exit 1
            cp "$(dirname "$2")/fixture.mid" "$8"
            """);
        var output = directory.resolve("new clip.mid");
        var midi = transcribe(executable,wav(),output,"synth_lead",120,2);
        assertEquals(1,midi.notes().size());
        assertEquals(1,midi.durationBeats());
        var tooLong = directory.resolve("too-long.mid");
        var longCli = cli("cp \"$(dirname \"$2\")/fixture.mid\" \"$8\"");
        var error = assertThrows(BitwigApiException.class, () -> transcribe(longCli,wav(),tooLong,"synth_lead",30,0.5));
        assertTrue(error.getMessage().contains("exceeds"));
    }

    @Test void refusesWrongDurationFailedCliEmptyAndInvalidOutput() throws Exception {
        var mid = directory.resolve("result.mid");
        assertThrows(BitwigApiException.class, () -> transcribe(cli("exit 0"),wav(),mid,"voice",120,3));
        assertFalse(Files.exists(directory.resolve("neuralnote.log")));
        assertThrows(BitwigApiException.class, () -> transcribe(cli("exit 3"),wav(),mid,"voice",120,2));
        assertThrows(BitwigApiException.class, () -> transcribe(cli("exit 0"),wav(),mid,"voice",120,2));
        assertThrows(IOException.class, () -> transcribe(cli("echo invalid > \"$8\""),wav(),mid,"voice",120,2));
    }
}
