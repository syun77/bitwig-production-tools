package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresetMidiTest {
    private static PresetMidi analyze(NoteOccurrence... notes) {
        return PresetMidi.analyze(new TrackLane(5,"Keys",0,true,List.of(),List.of(notes)));
    }

    @Test void ignoresSamePitchAndLegatoBoundaries() {
        assertEquals("empty",analyze().kind());
        var melody = analyze(new NoteOccurrence(0,1.03,60), new NoteOccurrence(0,1,60),
                new NoteOccurrence(1,2.02,62),new NoteOccurrence(2,3,64));
        assertEquals("melody",melody.kind());
        assertEquals(1,melody.required());
        assertEquals(0,melody.chordFraction());
        assertFalse(melody.preferred(new PresetVoicing("","","","poly",16,false)));
    }

    @Test void recognizesStabsAndSustainedDyads() {
        var stab = analyze(new NoteOccurrence(0,.03,60),new NoteOccurrence(0,.03,64),
                new NoteOccurrence(0,.03,67),new NoteOccurrence(.028,.8,69));
        assertEquals("chords",stab.kind());
        assertEquals(3,stab.required());
        var dyad = analyze(new NoteOccurrence(0,1,60),new NoteOccurrence(.2,1,64));
        assertEquals("dyads",dyad.kind());
        assertEquals(2,dyad.required());
        assertEquals(.8,dyad.chordFraction(),.0001);
    }

    @Test void isolatedTransitionAndRepeatedHarmony() {
        var one = new NoteOccurrence(0,8,60);
        var shortNote = new NoteOccurrence(1,1.1,64);
        assertEquals("melody",analyze(one,shortNote).kind());
        assertEquals("dyads",analyze(one,shortNote,new NoteOccurrence(2,2.12,67)).kind());
    }

    @Test void voiceCountAndGlideMustBothBeConfirmed() {
        var chord = analyze(new NoteOccurrence(0,1,60), new NoteOccurrence(0,1,64),new NoteOccurrence(0,1,67));
        assertTrue(chord.preferred(new PresetVoicing("","","","poly",3,false)));
        assertFalse(chord.preferred(new PresetVoicing("","","","poly",2,false)));
        assertFalse(chord.preferred(new PresetVoicing("","","","poly",null,false)));
        assertFalse(chord.preferred(new PresetVoicing("","","","poly",8,true)));
        assertFalse(chord.preferred(new PresetVoicing("","","","poly",8,null)));
        assertFalse(chord.preferred(null));
    }
}
