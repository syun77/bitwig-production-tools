package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads note events from beat-based Standard MIDI Files without java.desktop. */
record MidiNoteFile(List<Note> notes, double durationBeats) {
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;

    record Note(int channel, int key, double start, double duration, int velocity, int releaseVelocity) {}
    private record NoteOn(long tick, int velocity) {}

    static MidiNoteFile read(Path path) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_FILE_BYTES + 1);
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw invalid("MIDI file exceeds 16 MiB");
        }

        ByteBuffer file = ByteBuffer.wrap(bytes);
        ByteBuffer header = chunk(file, 0x4d546864);
        require(header, 6);
        int format = unsignedShort(header);
        int trackCount = unsignedShort(header);
        int ppq = unsignedShort(header);
        if ((format != 0 && format != 1) || trackCount == 0 || (format == 0 && trackCount != 1)) {
            throw invalid("Expected a synchronous SMF format 0 or 1 file");
        }
        if (ppq == 0 || (ppq & 0x8000) != 0) {
            throw invalid("MIDI file must use ticks per quarter note, not SMPTE time");
        }

        var notes = new ArrayList<Note>();
        for (int index = 0; index < trackCount; index++) {
            readTrack(chunk(file, 0x4d54726b), ppq, notes);
        }
        if (notes.isEmpty()) {
            throw invalid("MIDI file contains no completed notes with positive duration");
        }
        notes.sort(Comparator.comparingDouble(Note::start));
        double duration = notes.stream().mapToDouble(note -> note.start() + note.duration()).max().orElseThrow();
        return new MidiNoteFile(List.copyOf(notes), duration);
    }

    private static void readTrack(ByteBuffer track, int ppq, List<Note> notes) throws IOException {
        Map<Integer, ArrayDeque<NoteOn>> held = new HashMap<>();
        int runningStatus = 0;
        long tick = 0;
        while (track.hasRemaining()) {
            tick += variableLength(track);
            int first = unsignedByte(track);
            if (first == 0xff) {
                int type = unsignedByte(track);
                skip(track, variableLength(track));
                if (type == 0x2f) {
                    return;
                }
                continue;
            }
            if (first == 0xf0 || first == 0xf7) {
                skip(track, variableLength(track));
                continue;
            }
            if (first >= 0xf0 || (first < 0x80 && runningStatus == 0)) {
                throw invalid("Invalid MIDI channel event");
            }
            int data1;
            if (first >= 0x80) {
                runningStatus = first;
                data1 = dataByte(track);
            } else {
                data1 = first;
            }
            int command = runningStatus >> 4;
            if (command == 0xc || command == 0xd) {
                continue;
            }
            int data2 = dataByte(track);
            int channel = runningStatus & 0xf;
            int address = channel * 128 + data1;
            if (command == 9 && data2 != 0) {
                held.computeIfAbsent(address, ignored -> new ArrayDeque<>()).addLast(new NoteOn(tick, data2));
            } else if (command == 8 || command == 9) {
                ArrayDeque<NoteOn> pending = held.get(address);
                if (pending != null && !pending.isEmpty()) {
                    NoteOn on = pending.removeFirst();
                    if (tick > on.tick()) {
                        notes.add(new Note(channel, data1, (double) on.tick() / ppq,
                            (double) (tick - on.tick()) / ppq, on.velocity(), data2));
                    }
                }
            }
        }
        throw invalid("Missing MIDI end-of-track event");
    }

    private static ByteBuffer chunk(ByteBuffer source, int expectedTag) throws IOException {
        require(source, 8);
        if (source.getInt() != expectedTag) {
            throw invalid("Unexpected MIDI chunk");
        }
        long length = Integer.toUnsignedLong(source.getInt());
        if (length > source.remaining()) {
            throw invalid("Truncated MIDI chunk");
        }
        ByteBuffer result = source.slice(source.position(), (int) length);
        skip(source, (int) length);
        return result;
    }

    private static int variableLength(ByteBuffer source) throws IOException {
        int value = 0;
        for (int index = 0; index < 4; index++) {
            int next = unsignedByte(source);
            value = (value << 7) | (next & 0x7f);
            if (next < 0x80) {
                return value;
            }
        }
        throw invalid("Invalid MIDI variable-length quantity");
    }

    private static int dataByte(ByteBuffer source) throws IOException {
        int value = unsignedByte(source);
        if (value >= 0x80) {
            throw invalid("Invalid MIDI data byte");
        }
        return value;
    }

    private static int unsignedByte(ByteBuffer source) throws IOException {
        require(source, 1);
        return Byte.toUnsignedInt(source.get());
    }

    private static int unsignedShort(ByteBuffer source) {
        return Short.toUnsignedInt(source.getShort());
    }

    private static void skip(ByteBuffer source, int count) throws IOException {
        require(source, count);
        source.position(source.position() + count);
    }

    private static void require(ByteBuffer source, int count) throws IOException {
        if (source.remaining() < count) {
            throw invalid("Truncated MIDI file");
        }
    }

    private static IOException invalid(String message) {
        return new IOException(message);
    }
}
