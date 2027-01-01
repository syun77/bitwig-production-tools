package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.mcp.tool.MixTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SynthWorkflowTest {
    @TempDir Path dir;

    @Test void profilesUseNormalizedValuesAndValidLabels() {
        assertEquals("synth_initialize",MixTool.spec("synth_initialize",null,null).tool().name());
        for(String name:SynthProfile.ROLES) for(var plugin:SynthPlugin.values()) {
            var settings=SynthProfile.parse(Map.of("profile",name)).controls(plugin);
            assertFalse(settings.isEmpty());
            settings.forEach((label,v)->{
                assertNotNull(label);
                assertTrue(v>=0 && v<=1,label);
                if(plugin==SynthPlugin.PRISM) assertTrue(PrismSession.CONTROLS.containsKey(label),label);
            });
        }
        assertThrows(BitwigApiException.class,()->SynthProfile.parse(Map.of("profile","typo")));
    }

    @Test void bassFixesOctavePanAndGlideButRespectsOptOut() {
        var bass=SynthProfile.parse(Map.of("profile","bass_mono")).controls(SynthPlugin.DENS8);
        var labels=SynthFactory.DENS.labels();
        for(String key:List.of("Transpose","Tune","Osc1Pitch","Osc2Pitch","PanVoice1","PanVoice8"))
            assertEquals(.5,bass.get(labels.get(key)));
        for(String key:List.of("Unison","Portamento","EnvToPitchAmount")) assertEquals(0.,bass.get(labels.get(key)));
        var custom=SynthProfile.parse(Map.of("profile","lead","reset_pitch",false,"reset_pan",false,
            "reset_modulation",false,"reset_fx",false));
        assertFalse(custom.controls(SynthPlugin.DENS8).containsKey(labels.get("Transpose")));
        assertFalse(custom.controls(SynthPlugin.PHAZ6).containsKey("PHAZ6 FX Bypass"));
        assertFalse(custom.controls(SynthPlugin.MORPH).containsKey("OSC1 Pan"));
        assertFalse(custom.controls(SynthPlugin.PRISM).containsKey("PX Easy Motion"));
    }

    static Map<String,Object> tone(double hz,double right,int expected) {
        var sound=new SynthSound();
        sound.start(48000,2);
        for(int i=0;i<48000;i++) {
            double x=.5*Math.min(1,i/960.)*Math.sin(2*Math.PI*i*hz/48000)*(i<28800?1:0);
            sound.accept(x,x*right);
        }
        return sound.result(expected,25,true,.5);
    }
    @Test void lowBassAndEnvelope() {
        var m=tone(46.249,1,30);
        assertEquals("passed",m.get("status"));
        assertEquals(46.249,(double)m.get("detected_hz"),.03);
        assertEquals(100.,(double)m.get("release_ms"),5);
        assertEquals(15.,(double)m.get("attack_ms"),10);
        assertEquals(true,m.get("mono_compatible"));
    }
    @Test void octaveAndStereoProblems() {
        var m=tone(92.499,-1,54);
        assertEquals(-1,m.get("octave_shift"));
        assertEquals(false,m.get("mono_compatible"));
        assertTrue(((List<?>)m.get("warnings")).contains("mono_loss"));
        assertTrue(((List<?>)tone(440,.2,69).get("warnings")).contains("channel_imbalance"));
        assertEquals("failed",tone(0,1,42).get("status"));
        assertTrue(((List<?>)tone(455,1,69).get("warnings")).contains("pitch_mismatch"));
    }
    @Test void noPitchForNoise() {
        var m=new SynthSound();
        m.start(44100,2);
        var rng=new Random(11);
        for(int i=0;i<44100;i++) m.accept(rng.nextDouble()-.5,rng.nextDouble()-.5);
        assertNull(m.estimate());
    }
    @Test void bankPreflightRequiresCompleteMatchingChains() throws Exception {
        var sub=Files.createDirectory(dir.resolve("000"));
        var payload=new LiveSynthBank.Manifest(1,"Test","Trance",List.of(new LiveSynthBank.Slot("Saw","Lead",SynthPlugin.PRISM,1)));
        Files.writeString(dir.resolve("bank.json"),JsonMapper.shared().writeValueAsString(payload));
        Files.writeString(sub.resolve("chain.json"),"[{\"name\":\"Prism XT\",\"enabled\":true}]");
        assertThrows(BitwigApiException.class,()->LiveSynthBank.load(dir,1));
        Files.write(sub.resolve("000.bwpreset"),new byte[]{1,2});
        assertEquals(payload,LiveSynthBank.load(dir,1));
        assertThrows(BitwigApiException.class,()->LiveSynthBank.load(dir,2));
    }
    @Test void capturePreviewDoesNotWriteOrChangeTarget() {
        var api=mock(BitwigApiFacade.class);
        when(api.isAudioEngineActive()).thenReturn(true);
        when(api.getProjectName()).thenReturn("Demo");
        var exporter=mock(BitwigPresetExport.class);
        var host=new Production(mock(BitwigArrangementReader.class),api,null,exporter);
        assertThrows(BitwigApiException.class,()->host.run("synth_bank_capture",Map.of("project_name","Demo",
            "tracks",List.of(0,0),"name","Bass","output_dir",dir.resolve("test").toString())));
        verifyNoInteractions(exporter);
        assertFalse(Files.exists(dir.resolve("test")));
    }
}
