package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.Collection;
import java.util.Map;
import java.util.regex.Pattern;

public record PresetSimilarity(String id, boolean otherPluginsOnly, boolean sameRecipe) {
    // Category batch v1 appends load delay and extra tail length after the MIDI fingerprint.
    private static final Pattern CATEGORY = Pattern.compile("(cat140-[a-z]+-g[0-9]+-[a-f0-9]{8}-v1)(?:-xp1000)?(?:-tail30)?");

    private static String recipe(PresetPreview p) {
        var matcher = CATEGORY.matcher(p.revision());
        return matcher.matches() ? matcher.group(1) : p.revision();
    }

    record Reference(String plugin, PresetPreview preview) {
        boolean compatible(PresetPreview candidate) {
            return recipe(preview).equals(recipe(candidate)) && preview.noteOffSeconds() == candidate.noteOffSeconds();
        }
    }

    Reference resolve(Collection<PresetIndex.Entry> entries, Map<String, PresetPreview> previews) {
        for (var entry : entries) {
            if (!previews.containsKey(entry.relative()) || !entry.id().equals(id)) continue;
            var preview = previews.get(entry.relative());
            if (usable(preview)) return new Reference(entry.plugin(), preview);
            break;
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, "preset_search",
            "similar_to requires a current measured preset ID with complete bands and release. Check preset_preview.");
    }

    static boolean usable(PresetPreview preview) {
        if (preview == null || preview.measurements() == null) return false;
        var m = preview.measurements();
        var bands = m.bandEnergyRatios();
        return !m.releaseReachesEnd() && Double.isFinite(m.sideMidDb())
            && m.attackSeconds() >= 0 && Double.isFinite(m.attackSeconds())
            && m.releaseSeconds() >= 0 && Double.isFinite(m.releaseSeconds())
            && bands != null && bands.size() == 4 && bands.stream().allMatch(v -> v != null && v >= 0 && v <= 1)
            && Math.abs(bands.stream().mapToDouble(Double::doubleValue).sum() - 1) < .001;
    }

    record Match(double score, Map<String, Double> distances, boolean sameRecipe) {}

    // Log time differences with floors for the 10 ms envelope and short tails.
    private static double timing(double a, double b, double floor) {
        return Math.min(1, Math.abs(Math.log((a + floor) / (b + floor))) / Math.log(16));
    }

    private static double width(PresetWavMeasurements m) {
        return Math.clamp(m.sideMidDb(), -36, 6);
    }

    static Match compare(Reference reference, PresetPreview candidate, boolean compatible) {
        var a = reference.preview().measurements();
        var b = candidate.measurements();
        // Hellinger distance between the four normalized band energies.
        double sum = 0;
        for (int i = 0; i < 4; i++) {
            double delta = Math.sqrt(a.bandEnergyRatios().get(i)) - Math.sqrt(b.bandEnergyRatios().get(i));
            sum += delta * delta;
        }
        double spectrum = Math.min(1, Math.sqrt(sum / 2));
        double attack = timing(a.attackSeconds(), b.attackSeconds(), .01);
        double release = timing(a.releaseSeconds(), b.releaseSeconds(), .05);
        double stereo = Math.abs(width(a) - width(b)) / 42;
        double distance = .5 * spectrum + .2 * attack + .15 * release + .15 * stereo;
        return new Match(1 - distance, Map.of("spectrum", spectrum, "attack", attack,
            "release", release, "stereo", stereo), compatible);
    }
}
