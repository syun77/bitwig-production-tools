package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresetLanguageTest {
    @Test void understandsJapaneseAndMixedScripts() {
        for (var text:List.of("Kawaii Future Bass向けの柔らかく明るいPluck","キラキラした可愛いプラック",
                "明るくて余韻が短いプラックを探してください")) {
            var query=new PresetLanguage(text,"auto");
            assertTrue(query.terms.isEmpty(),text);
            assertTrue(query.accepts("Plucks"));
            assertFalse(query.accepts("Bass"));
            assertTrue(query.measured);
        }
        assertEquals(List.of("Spire"),new PresetLanguage("Spireの明るいプラック","auto").plugins);
        var piano=new PresetLanguage("ピアノ","auto");
        assertTrue(piano.accepts("Electric Piano"));
        assertTrue(piano.accepts("Piano"));
        assertFalse(piano.measured);
        assertFalse(new PresetLanguage("エレピ","auto").accepts("Piano"));
        assertEquals(List.of("明るいプラック"),new PresetLanguage("明るいプラック","keyword").terms);
    }

    @Test void ranksByMeasuredPreferences() {
        var bright=new PresetWavMeasurements(44100,24,88200,2,-6,-15,-3,0,.1,.05,false,List.of(0.,0.,0.,1.));
        var low=new PresetWavMeasurements(44100,24,88200,2,-6,-15,-30,0,0,1,true,List.of(1.,0.,0.,0.));
        var query=new PresetLanguage("明るくて余韻が短いプラック","auto");
        assertEquals(9500,query.score(bright));
        assertEquals(0,query.score(low));
        assertEquals(-1,query.score(null));
        assertEquals(10000,new PresetLanguage("低音が強すぎないベース","auto").score(bright));
        assertTrue(new PresetLanguage("暗めのパッド","auto").score(low)>query.score(low));
    }

    @Test void phrasesDoNotBecomeLiteralRequirementsOrBassFilters() {
        for (String text : List.of("夏の終わりを感じる、切なくてキラキラした、透明感のあるかわいいプラック",
                "Drum and Bass向けのプラック", "シティポップのプラック", "サイケトランスのプラック")) {
            var language = new PresetLanguage(text,"auto");
            assertTrue(language.tags.active(),text);
            assertTrue(language.terms.isEmpty(),text + language.terms);
            assertTrue(language.accepts("Pluck"));
            assertFalse(language.accepts("Bass"));
        }
    }
}
