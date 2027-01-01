package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import static org.junit.jupiter.api.Assertions.*;

class StabilityTest {
    @Test void requiresStableMappedParameters() {
        var empty = new DeviceReadiness.Probe(null,Set.of(),true);
        var partial = new DeviceReadiness.Probe(null,Set.of("A"),false);
        var full = new DeviceReadiness.Probe(null,Set.of("A","B"),true);
        assertFalse(DeviceReadiness.ready(null,full));
        assertFalse(DeviceReadiness.ready(empty,empty));
        assertFalse(DeviceReadiness.ready(partial,partial));
        assertFalse(DeviceReadiness.ready(partial,full));
        assertTrue(DeviceReadiness.ready(full,full));
    }

    @Test void synthMappingMustActuallyBeComplete() {
        var address = new SynthEdits.Address("Test",0,0);
        var raw = new HashMap<String,SynthParameters.Raw>();
        for (var spec : BitwigDens8.SPECS) raw.put(spec.id(),new SynthParameters.Raw(spec.label(),.5));
        assertTrue(DeviceReadiness.mapped(address,scan(raw)));
        raw.remove(BitwigDens8.SPECS.getFirst().id());
        assertFalse(DeviceReadiness.mapped(address,scan(raw)));
    }

    private SynthParameters scan(Map<String,SynthParameters.Raw> raw) {
        return new SynthParameters(this,this,this,raw,Map.of(),SynthParameters.index(raw),"clap:audio.phaz6.dens8:1");
    }

    private MixModel.State state(double db,double filter,double point) {
        return new MixModel.State("Lead",List.of(),List.of("Synth"),Map.of("volume_db",db,"device/0/filter",filter),
            Map.of("device/0/filter",List.of(Map.of("beat",1.0,"value",point))));
    }

    @Test void comparesLaneInsteadOfPlaybackButDetectsEdits() {
        var before = state(-6,.2,.8);
        before.checkAnalysis(4,state(-6.0000001,.7,.8));
        var failure = assertThrows(BitwigApiException.class,()->before.checkAnalysis(4,state(-6,.2,.5)));
        assertTrue(failure.getMessage().contains("track 4") && failure.getMessage().contains("device/0/filter"));
        assertThrows(BitwigApiException.class,()->before.checkAnalysis(4,state(-5,.7,.8)));
        var missing = new MixModel.State("Lead",List.of(),List.of("Synth"),Map.of("volume_db",-6.));
        assertThrows(BitwigApiException.class,()->before.checkAnalysis(4,missing));
        assertThrows(BitwigApiException.class,()->missing.checkAnalysis(4,before));
    }

    @Test void partialAnalysisKeepsOnlyVerifiedTracks() throws Exception {
        var api=mock(BitwigApiFacade.class);
        var reader=mock(BitwigArrangementReader.class);
        when(api.getProjectName()).thenReturn("Test");
        when(api.isAudioEngineActive()).thenReturn(true);
        when(api.getTransportStatus()).thenReturn(Map.of("current_beat",0.));
        var before=state(-6,.2,.8);
        try (var audio=mockStatic(SampleAudio.class);
             var models=mockConstruction(MixModel.class,(model,ctx)->{
                 when(model.access(anyString(),anyInt(),any(),anyMap(),eq(false),eq(true)))
                     .thenAnswer(call -> call.getArgument(2)!=null && (int)call.getArgument(1)==1
                         ? state(-3,.2,.8) : before);
             })) {
            audio.when(()->SampleAudio.measure(any())).thenReturn(Map.of("band_energy_ratios",List.of(.4,.3,.2,.1)));
            var session=new MixSession(reader,api,null);
            var args=new HashMap<String,Object>(Map.of("project_name","Test","start_beat",0,"end_beat",4,
                "tracks",List.of(0,1,2),"allow_partial",true));
            var result=session.run("mix_analyze",args);
            assertEquals("partial",result.get("status"));
            assertEquals(List.of(1),result.get("retry_tracks"));
            assertEquals(Set.of(0,2),((Map<?,?>)result.get("tracks")).keySet());
            args.remove("allow_partial");
            assertThrows(BitwigApiException.class,()->session.run("mix_analyze",args));
            assertThrows(BitwigApiException.class,()->session.run("mix_balance",args));
        }
    }
}
