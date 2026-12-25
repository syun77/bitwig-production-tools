package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetMetadata;
import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PresetSimilarityTest {
    private final List<PresetIndex.Entry> entries = new ArrayList<>();
    private final Map<String, PresetPreview> previews = new HashMap<>();
    private static final String PAD = "cat140-pad-g38-1234abcd-v1";

    private String add(String path, String revision, double peak, double low, boolean truncated) {
        var e = new PresetIndex.Entry(path.split("/")[0], path + ".bwpreset", "",
            new PresetMetadata("Pad", "", "", "", ""));
        entries.add(e);
        if (revision != null) {
            var m = new PresetWavMeasurements(44100, 24, 88200, 2, peak, peak - 9, -6, 0, .2, .4,
                truncated, List.of(low, 1 - low, 0., 0.));
            previews.put(e.relative(), new PresetPreview(path, "", "", revision, 1, "manual", m));
        }
        return e.id();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> find(String id, boolean other, boolean same, int offset, String... plugins) {
        var query = new PresetSearch("", "パッド", List.of(plugins), "", "all", "all", List.of("Far"),
            true, 10, offset, null, "", List.of(), new PresetSimilarity(id, other, same));
        return (List<Map<String, Object>>) query.search(Path.of("."), entries, previews).get("presets");
    }

    @Test void comparesMeasuredSoundsAcrossPluginsBeforeTextAndPagination() {
        String ref = add("Hive/Ref", PAD, -6, .9, false);
        add("Hive/Other", PAD, -6, .9, false);
        add("Spire/Far", PAD, -6, .1, false);
        String near = add("Xpand!2/Near", PAD + "-xp1000-tail30", -46, .9, false);
        add("Serum 2/Lead", PAD + "-different", -6, .9, false);
        add("Spire/Short", PAD, -6, .9, true);
        String missing = add("Spire/Missing", null, 0, 0, false);
        var hits = find(ref, true, true, 0);
        assertEquals(2, hits.size());
        assertEquals(near, hits.getFirst().get("id"));
        assertEquals(1., hits.getFirst().get("similarity"));
        assertEquals(true, hits.getFirst().get("same_recipe"));
        assertEquals(1 - .5 * Math.sqrt(.4), (double) hits.getLast().get("similarity"), 1e-10);
        assertEquals(hits.getLast(), find(ref, true, true, 1).getFirst());
        assertEquals(3, find(ref, false, true, 0).size());
        assertEquals(false, find(ref, true, false, 0, "Serum 2").getFirst().get("same_recipe"));
        assertThrows(BitwigApiException.class, () -> find(missing, true, true, 0));
        assertThrows(BitwigApiException.class, () -> find("bad", true, true, 0));
    }

    @Test void envelopeAndStereoDifferencesAreSymmetricAndBounded() {
        add("Spire/A", "custom", -6, .5, false);
        var a = previews.get("Spire/A.bwpreset");
        var m = new PresetWavMeasurements(44100, 24, 88200, 2, -6, -15, -120, 0, 0, 0,
            false, List.of(.5, .5, 0., 0.));
        var b = new PresetPreview("", "", "", "custom", .5, "manual", m);
        var ref = new PresetSimilarity.Reference("Spire", a);
        assertFalse(ref.compatible(b));
        var match = PresetSimilarity.compare(ref, b, false);
        assertEquals(match.score(), PresetSimilarity.compare(new PresetSimilarity.Reference("Hive", b), a, false).score(), 1e-12);
        assertEquals(0., match.distances().get("spectrum"));
        for (String key : List.of("attack", "release", "stereo")) {
            double d = match.distances().get(key);
            assertTrue(d > 0 && d <= 1);
        }
    }
}
