package io.github.march7.bitwigmcp.features;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SearchTagsTest {
    @Test void longestPhraseAndAliasesKeepIndependentSources() {
        var tags = new SearchTags.Builder().text("name", "ＫＦＢ_DnB_Sparkle", 90)
            .text("folder", "Kawaii Future Bass", 45).build();
        assertEquals(3, tags.size());
        var genre = tags.stream().filter(t -> t.tag().equals("Kawaii Future Bass")).findFirst().orElseThrow();
        assertEquals(Set.of("name","folder"), genre.sources().keySet());
        assertEquals(90, SearchTags.query("かわいいフューチャーベース").score(tags));
        assertEquals(90, SearchTags.query("D&B キラキラ").score(tags));
        assertEquals(0, SearchTags.query("Future Bass").score(tags));
        assertTrue(new SearchTags.Builder().text("name", "Household Popcorn", 90).build().isEmpty());
    }

    @Test void associationsOnlyExpandQueriesAndNeverMultiplyVotes() {
        var tags = new SearchTags.Builder().text("name", "Dreamy Pastel Cute", 90).build();
        assertEquals(72, SearchTags.query("ゆめかわいい").score(tags));
        assertTrue(new SearchTags.Builder().text("name", "ゆめかわいい", 90).build().stream()
            .noneMatch(t -> t.tag().equals("Pastel")));
        assertEquals(45, SearchTags.query("Dreamy 夜").score(tags));
    }

    @Test void compositeRulesRequireEvidenceAndRespectInstrument() {
        var features = List.of("bright","wide","fast_attack","short_release","tonal","clean");
        var melodic = new SearchTags.Builder().audio(features, true).build();
        assertEquals(60, SearchTags.query("かわいい キラキラ ガラスのような").score(melodic));
        assertEquals(95, SearchTags.query("明るい 広い").score(melodic));
        assertEquals(0, SearchTags.query("かわいい").score(new SearchTags.Builder().audio(features, false).build()));
        assertEquals(0, SearchTags.query("かわいい").score(new SearchTags.Builder().audio(List.of("bright"), true).build()));
        assertTrue(melodic.stream().noneMatch(t -> t.group().equals("mood") && t.tag().equals("Bright")));
    }
}
