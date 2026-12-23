package io.github.march7.bitwigmcp.bitwig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

record PresetRenderDigest(String fileSha256, String audioSha256) {
    static PresetRenderDigest read(Path preset) throws IOException {
        MessageDigest whole = sha256();
        try (var input = Files.newInputStream(preset)) {
            long size = Files.size(preset);
            byte[] header = BitwigPresetFile.readHeader(input);
            whole.update(header);
            var layout = BitwigPresetFile.layout(header, size);
            MessageDigest audio = layout == null ? null : sha256();
            if (audio != null) audio.update(layout.renderHeader(header));

            long offset = header.length;
            byte[] buffer = new byte[65_536];
            for (int count; (count = input.read(buffer)) != -1; offset += count) {
                whole.update(buffer, 0, count);
                if (audio != null && offset + count > layout.deviceOffset()) {
                    int start = (int) Math.max(0, layout.deviceOffset() - offset);
                    audio.update(buffer, start, count - start);
                }
            }
            if (offset != size) throw new IOException("Preset size changed while reading: " + preset);
            return new PresetRenderDigest(hex(whole), audio == null ? null : hex(audio));
        }
    }

    static String hex(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    String renderKey() {
        return audioSha256 == null ? "file:" + fileSha256 : "audio:" + audioSha256;
    }
}
