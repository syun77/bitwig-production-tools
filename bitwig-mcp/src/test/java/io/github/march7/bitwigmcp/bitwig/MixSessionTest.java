package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.mcp.tool.MixTool;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MixSessionTest {
    @Test void overlappingAndSeparateBands() {
        var a=Map.<String,Object>of("band_energy_ratios",List.of(.9,.1,0.,0.));
        var b=Map.<String,Object>of("band_energy_ratios",List.of(.7,.2,0.,.1));
        var c=Map.<String,Object>of("band_energy_ratios",List.of(0.,0.,.4,.6));
        var rows=MixSession.conflicts(Map.of(1,a,2,b,3,c));
        assertEquals(1,rows.size());
        assertEquals(List.of(1,2),rows.getFirst().get("tracks"));
        assertEquals(.8,(Double)rows.getFirst().get("overlap"),1e-8);
    }

    @Test void conservativeGainAndPeakCeiling() {
        assertEquals(-9,MixSession.gain(-20,-11,-7,0));
        assertEquals(1,MixSession.gain(-20,-35,-2,0));
        assertEquals(6,MixSession.gain(-20,-40,-20,0));
        assertEquals(-12,MixSession.gain(-20,-4,-1,0));
    }

    @Test void normalizedChangesAndConflicts() {
        var before=Map.of("volume_db",-8.,"pan",0.,"solo",0.);
        var changes=Map.of("volume_db",-5.,"pan",.1,"solo",1.);
        var actual=Map.of("volume_db",-5.,"pan",.3,"solo",0.);
        var conflicts=new ArrayList<String>();
        assertEquals(Map.of("volume_db",-8.),MixSession.reverse(before,changes,actual,conflicts,2));
        assertEquals(List.of("2/pan"),conflicts);
        var row=Map.of("track_index",2,"values",changes);
        assertThrows(BitwigApiException.class,()->MixSession.parse(List.of(row,row)));
        assertThrows(BitwigApiException.class,()->MixSession.parse(List.of(Map.of("track_index",0,
            "values",Map.of("pan",Double.NaN)))));
        assertEquals(Map.of(2,changes),MixSession.parse(List.of(row)));
    }

    @Test void toneAndSilence() {
        for(int hz:List.of(0,65,110,440)) {
            var meter=new TrackMeter();
            meter.start(44100,2);
            for(int i=0;i<44100;i++) {
                double sample=Math.sin(2*Math.PI*hz*i/44100);
                meter.accept(sample,sample);
            }
            var pitch=(Double)meter.result().get("estimated_fundamental_hz");
            if(hz==0) assertNull(pitch);
            else assertEquals(hz,pitch,1);
        }
    }

    @Test void toolSchemas() {
        for(String tool:List.of("spectrum_analyze","stereo_analyze","sidechain_configure","mix_analyze","mix_balance",
                "batch_plan","batch_apply","batch_revert","batch_ab","track_snapshot","track_restore",
                "device_chain_save","device_chain_restore"))
            assertEquals(tool,MixTool.spec(tool,null,null).tool().name());
    }

    @Test void applyRollbackAndABOnRenderError(@TempDir Path dir) {
        var api=mock(BitwigApiFacade.class);
        var reader=mock(BitwigArrangementReader.class);
        when(api.getProjectName()).thenReturn("Test");
        when(api.isAudioEngineActive()).thenReturn(true);
        when(api.getTransportStatus()).thenReturn(Map.of("current_beat",0.));
        var levels=new double[]{0.,0.};
        try(var ignored=mockConstruction(MixModel.class,(model,ctx)->{
            when(model.access(anyString(),anyInt(),any(),anyMap(),anyBoolean())).thenAnswer(call->{
                int index=call.getArgument(1);
                Map<String,Double> edits=call.getArgument(3);
                if((boolean)call.getArgument(4)) {
                    if(index==1) throw new IllegalStateException("Injected write failure");
                    levels[index]=edits.get("volume_db");
                }
                return new MixModel.State("T"+index,List.of(),List.of(),Map.of("volume_db",levels[index]));
            });
        })) {
            var session=new MixSession(reader,api,null);
            var first=Map.of("track_index",0,"values",Map.of("volume_db",-5));
            var second=Map.of("track_index",1,"values",Map.of("volume_db",-8));
            var plan=session.run("batch_plan",Map.of("project_name","Test","changes",List.of(first,second)));
            var status=session.run("batch_apply",Map.of("plan_id",plan.get("plan_id")));
            assertEquals("rolled_back",status.get("status"));
            assertEquals(0,levels[0]);
            plan=session.run("batch_plan",Map.of("project_name","Test","changes",List.of(first)));
            when(reader.exportAudio(any())).thenReturn(Map.of()).thenThrow(new IllegalStateException("Injected render failure"));
            var ab=session.run("batch_ab",Map.of("plan_id",plan.get("plan_id"),"start_beat",0,"end_beat",4,
                "output_directory",dir.toString()));
            assertEquals("restored",ab.get("status"));
            assertTrue(ab.containsKey("render_error"));
            assertEquals(0,levels[0]);
            plan=session.run("batch_plan",Map.of("project_name","Test","changes",List.of(first)));
            var stale=Map.<String,Object>of("plan_id",plan.get("plan_id"));
            levels[0]=-1;
            assertThrows(BitwigApiException.class,()->session.run("batch_apply",stale));
            assertEquals(-1,levels[0]);
        }
    }
}
