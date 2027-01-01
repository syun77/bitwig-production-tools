package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class PolymerTest {
    @Test
    void rejectsCrossFamilyAndUnknownSlots() {
        String union = "df0a08cc-68b4-4fb2-a662-05cb09745e37";
        String mg = "a72eb152-884e-4bf0-bd22-d21e49fd3466";
        assertEquals("19749bf6-0974-4356-9bce-6ab3b5a1af04",Polymer.replacement(union,"Wavetable").toString());
        assertEquals("6cccc56b-cd93-435d-bae0-4d10c35c387a",Polymer.replacement(mg,"XP").toString());
        assertThrows(BitwigApiException.class,()->Polymer.replacement(union,"XP"));
        assertThrows(BitwigApiException.class,()->Polymer.replacement("unknown","Union"));
    }

    @Test
    void preventsCyclesEvenThroughRemoteAliases() {
        List<Map<String,Object>> modules = List.of(
            Map.of("module","MOD/2/Macro","controls",Map.of("VALUE","value")),
            Map.of("module","MOD/3/Random","controls",Map.of("AMOUNT","REMOTE/7/7/Amount")));
        List<Map<String,Object>> routes = List.of(Map.of("source","MOD/2/Macro/SOURCE","target","REMOTE/7/7/Amount"));
        String random = "MOD/3/Random/RANDOM";
        Polymer.checkRoute(modules,routes,random,"REMOTE/2/3/PhaseMod");
        assertThrows(BitwigApiException.class,()->Polymer.checkRoute(modules,routes,random,"REMOTE/7/7/Amount"));
        assertThrows(BitwigApiException.class,()->Polymer.checkRoute(modules,routes,random,"value"));
    }

    @Test
    void wavePathValidation(@TempDir Path dir) throws Exception {
        assertThrows(BitwigApiException.class,()->Polymer.waveFile("../wave.wt"));
        Path path = Files.createFile(dir.resolve("wave.wt"));
        assertThrows(BitwigApiException.class,()->Polymer.waveFile(path.toString()));
        Files.write(path,new byte[]{1});
        assertEquals(path.toFile(),Polymer.waveFile(path.toString()));
        Path text = Files.writeString(dir.resolve("wave.txt"),"test");
        assertThrows(BitwigApiException.class,()->Polymer.waveFile(text.toString()));
    }

    @Test
    void tutorialSwapsPreserveModuleFamily() {
        String pulse="10c3be1f-ceb4-4bbc-bf35-af11285e58e0";
        String filter="9747205f-2450-42da-89be-200b149b967b";
        assertEquals("9c1aa872-f271-4bd6-9f0d-37157399569c", Polymer.replacement(pulse,"Scrawl").toString());
        assertEquals(pulse, Polymer.replacement("df0a08cc-68b4-4fb2-a662-05cb09745e37","Pulse").toString());
        assertEquals(filter, Polymer.replacement("85ca7753-049a-419a-bb37-d8c358b10932","Low-pass").toString());
        assertThrows(BitwigApiException.class,()->Polymer.replacement(filter,"Pulse"));
    }

    @Test
    void separatesWaveModeChoices() {
        assertEquals("prime",Polymer.WaveMode.UNISON.validate("Prime"));
        assertEquals("aligned",Polymer.WaveMode.PHASE.validate("Aligned"));
        assertThrows(BitwigApiException.class,()->Polymer.WaveMode.PHASE.validate("prime"));
        assertThrows(BitwigApiException.class,()->Polymer.WaveMode.UNISON.validate("aligned"));
    }

    @Test
    void indexedLabelsMustBeUnambiguous() {
        assertEquals(3,NativeDeviceParameters.choice(Map.of(2,"12",3,"18",4,"24"),"18"));
        assertThrows(BitwigApiException.class,()->NativeDeviceParameters.choice(Map.of(1,"A",2,"a"),"a"));
        assertThrows(BitwigApiException.class,()->NativeDeviceParameters.choice(Map.of(1,"Off"),"3"));
    }

    @Test
    void scrawlAcceptsVerticalEdgesAndRejectsInvalidNodes() {
        var p=ScrawlCurve.validate(List.of(List.of(0,0),List.of(.5,1),List.of(.5,-1),List.of(1,0,.4)));
        assertEquals(List.of(.5,-1.,0.),p.get(2));
        assertEquals(.4,p.getLast().getLast());
        for (var bad : List.of(List.of(0,2),List.of(-1,0),List.of(.9,Double.NaN),
                List.of(.25,0,1.1),List.of(1),List.of(.2,"x")))
            assertThrows(BitwigApiException.class,()->ScrawlCurve.validate(List.of(List.of(0,0),bad)));
        assertThrows(BitwigApiException.class,()->ScrawlCurve.validate(List.of(List.of(0,0),List.of(.9,0),List.of(.7,1))));
    }

    @Test
    void matchesPackagePresetsToNativeDevices() {
        var reverb=java.util.UUID.fromString("5a1cb339-1c4a-4cc7-9cae-bd7a2058153d");
        assertEquals("Smooth Verb.bwpreset",BitwigNestedDevices.packagePreset(reverb,"Smooth Verb").getName());
        assertThrows(BitwigApiException.class,()->BitwigNestedDevices.packagePreset(reverb,"Hi Distortion"));
        assertThrows(BitwigApiException.class,()->BitwigNestedDevices.packagePreset(reverb,"../Smooth Verb"));
    }
}
