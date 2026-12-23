package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetWavMeasurementsTest {
    @TempDir Path directory;
    private static final int RATE = 44100;

    @Test
    void measuresTwentyFourBitStereoWithoutCancellingOppositePhase() throws IOException {
        Path file = writeWave(true);
        var result = PresetWavMeasurements.read(file, 0.5);
        assertEquals(RATE, result.sampleRate());
        assertEquals(24, result.bitDepth());
        assertEquals(-6.02, result.peakDbfs(), 0.01);
        assertEquals(0.1, result.onsetSeconds(), 0.01);
        assertEquals(0.2, result.releaseSeconds(), 0.01);
        assertFalse(result.releaseReachesEnd());
        assertTrue(result.sideMidDb() > 30);
        assertTrue(result.bandEnergyRatios().get(1) > 0.99); // 440 Hz belongs to 180–800 Hz
    }

    @Test
    void rejectsSilentAndTruncatedFiles() throws IOException {
        assertThrows(IOException.class, () -> PresetWavMeasurements.read(writeWave(false), 0.5));
        Path file = writeWave(true);
        byte[] data = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(data, data.length - 6));
        assertThrows(IOException.class, () -> PresetWavMeasurements.read(file, 0.5));
    }

    private Path writeWave(boolean audible) throws IOException {
        int dataLength = RATE * 6;
        var buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + dataLength);
        buffer.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
        buffer.putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(RATE * 6)
            .putShort((short) 6).putShort((short) 24);
        buffer.put(new byte[]{'d', 'a', 't', 'a'}).putInt(dataLength);
        for (int frame = 0; frame < RATE; frame++) {
            int value = audible && frame >= RATE / 10 && frame < RATE * 7 / 10
                ? (int) ((1 << 22) * Math.sin(2 * Math.PI * 440 * frame / RATE)) : 0;
            sample(buffer, value);
            sample(buffer, -value);
        }
        return Files.write(directory.resolve("test.wav"), buffer.array());
    }

    private static void sample(ByteBuffer buffer, int value) {
        buffer.put((byte) value).put((byte) (value >> 8)).put((byte) (value >> 16));
    }
}
