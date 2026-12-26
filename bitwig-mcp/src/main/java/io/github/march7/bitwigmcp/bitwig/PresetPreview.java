package io.github.march7.bitwigmcp.bitwig;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** One observed take, including the recipe needed to interpret timing and spectral balance. */
public record PresetPreview(String wav, String wavStamp, String wavSha256, String revision,
                            double noteOffSeconds, String origin, PresetWavMeasurements measurements) {
    public static String stamp(Path file) throws IOException {
        var attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile()) throw new IOException("Expected regular file: " + file);
        return attrs.size() + "/" + attrs.lastModifiedTime();
    }

    public boolean available(boolean verifyDigest) {
        try {
            Path file = Path.of(wav);
            return wavStamp.equals(stamp(file)) && (!verifyDigest || wavSha256.equals(BitwigPresetAudition.digest(file)));
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    public static PresetPreview analyze(Path file, String revision, double off) throws IOException {
        String before = stamp(file);
        if (!Double.isFinite(off) || off < 0 || revision.isBlank()) throw new IOException("Invalid preview recipe");
        var m = PresetWavMeasurements.read(file, off);
        if (m.peakDbfs() < -70 || m.peakDbfs() > -0.1) throw new IOException("Unusable preview peak");
        String digest = BitwigPresetAudition.digest(file);
        if (!before.equals(stamp(file))) throw new IOException("WAV changed during analysis");
        return new PresetPreview(file.toString(), before, digest, revision, off, "manual", m);
    }

    public static Path source(Path record) throws IOException {
        return Path.of(read(record).source()).normalize();
    }

    private static BitwigPresetAudition.Entry read(Path record) throws IOException {
        if (!Files.isRegularFile(record, LinkOption.NOFOLLOW_LINKS) || Files.size(record) > 1_048_576)
            throw new IOException("Invalid preview record");
        return JsonMapper.shared().readValue(Files.readString(record), BitwigPresetAudition.Entry.class);
    }

    public static PresetPreview verified(Path record, Path preset) throws IOException {
        var entry = read(record);
        Path file = Path.of(entry.wav());
        if (!preset.equals(Path.of(entry.source()).normalize()) || !file.getParent().equals(record.getParent())
                || !file.getFileName().toString().matches("[a-f0-9]{64}-[a-f0-9]{64}\\.wav"))
            throw new IOException("Preview source or cache directory mismatch");
        var current = PresetRenderDigest.read(preset);
        if (!current.fileSha256().equals(entry.presetSha256()) &&
                (current.audioSha256() == null || !current.audioSha256().equals(entry.presetAudioSha256())))
            throw new IOException("Preset sound changed");
        // Recompute from audio when importing old caches, never trust arbitrary measurements in a JSON file.
        var result = analyze(file, entry.renderRevision(), entry.noteOffSeconds());
        if (!result.wavSha256.equals(entry.wavSha256())) throw new IOException("WAV checksum mismatch");
        return new PresetPreview(result.wav, result.wavStamp, result.wavSha256, result.revision,
            result.noteOffSeconds, "audition", result.measurements);
    }

    public record Description(String text, List<String> tags) {}

    public Description describe() {
        var m = measurements;
        var tags = new ArrayList<String>();
        String attack;
        if (m.attackSeconds() <= .04) {
            attack = "立ち上がりが速い";
            tags.add("fast_attack");
        } else if (m.attackSeconds() >= .18) {
            attack = "立ち上がりが遅い";
            tags.add("slow_attack");
        } else {
            attack = "立ち上がりは中程度";
            tags.add("medium_attack");
        }
        var bands = m.bandEnergyRatios();
        int strongest = bands.indexOf(Collections.max(bands));
        String balance = "帯域比は判定不可";
        if (bands.get(strongest) > 0) {
            String band = List.of("低域", "中低域", "中高域", "高域").get(strongest);
            tags.add(List.of("low", "low_mid", "high_mid", "high").get(strongest));
            balance = String.format(Locale.ROOT, "%sの比率が最大（%.0f%%）", band, 100 * bands.get(strongest));
        }
        String stereo;
        if (m.sideMidDb() > 0) {
            stereo = "左右の差成分が和成分を上回る";
            tags.add("side_dominant");
        } else if (m.sideMidDb() >= -6) {
            stereo = "左右の広がりが大きい";
            tags.add("wide");
        } else if (m.sideMidDb() < -18) {
            stereo = "左右差が小さい";
            tags.add("narrow");
        } else {
            stereo = "左右差は中程度";
            tags.add("moderate_width");
        }
        String tail;
        if (m.releaseReachesEnd()) {
            tail = "余韻は試聴末尾まで続く";
            tags.add("release_truncated");
        } else if (m.releaseSeconds() >= 1) {
            tail = "余韻が長い";
            tags.add("long_release");
        } else if (m.releaseSeconds() <= .25) {
            tail = "余韻が短い";
            tags.add("short_release");
        } else {
            tail = "余韻は中程度";
            tags.add("medium_release");
        }
        String rise = m.attackSeconds() == 0 ? "10 ms未満" :
            String.format(Locale.ROOT, "約%.0f ms", m.attackSeconds() * 1000);
        String duration = m.releaseSeconds() == 0 ? "ノートオフ後は測定しきい値未満" :
            String.format(Locale.ROOT, "ノートオフ後%.2f秒%s", m.releaseSeconds(), m.releaseReachesEnd() ? "以上" : "");
        String text = attack + "（" + rise + "）。" + balance + "。" + stereo + "。" + tail + "（" + duration + "）。";
        tags.addAll(PresetTone.from(m).tags());
        return new Description(text, List.copyOf(tags));
    }
}
