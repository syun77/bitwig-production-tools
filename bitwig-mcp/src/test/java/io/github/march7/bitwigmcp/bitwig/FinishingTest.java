package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import io.github.march7.bitwigmcp.mcp.tool.FinishingTool;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import static org.junit.jupiter.api.Assertions.*;

class FinishingTest {
    @TempDir Path dir;
    @Test void schemas() {
        var tools=FinishingTool.all(null,null);
        assertEquals(28,tools.size());
        assertEquals(28,tools.stream().map(t->t.tool().name()).distinct().count());
    }
    @Test void namesAndValidation() throws Exception {
        assertThrows(BitwigApiException.class,()->MasterAudio.fresh("relative.wav"));
        assertThrows(BitwigApiException.class,()->MasterAudio.fresh(dir.toString()));
        assertThrows(BitwigApiException.class,()->MasterAudio.loudness(Map.of("true_peak",5)));
        assertThrows(BitwigApiException.class,()->Production.indices(Map.of("tracks",List.of(1,1)),"tracks"));
        assertThrows(BitwigApiException.class,()->new ProjectAssets(null,"Demo").range(Map.of("end_beat",4)));
        assertEquals(List.of("silence"),Production.warnings(Map.of()));
        assertEquals(3,Production.warnings(Map.of("phase_correlation",-.4,"peak_dbfs",0,"side_energy_ratio",.9)).size());
    }
    @Test void collectionDoesNotOverwrite() throws Exception {
        Path a=Files.writeString(dir.resolve("same.wav"),"one");
        Path b=Files.writeString(Files.createDirectory(dir.resolve("other")).resolve("same.wav"),"two");
        var files=List.of(a.toString(),b.toString());
        Path out=dir.resolve("Samples");
        var preview=ProjectAssets.collect(files,out,true);
        assertFalse(Files.exists(out));
        assertEquals(preview,ProjectAssets.collect(files,out,false));
        assertEquals("two",Files.readString(out.resolve(preview.get(b.toString()))));
        assertThrows(FileAlreadyExistsException.class,()->ProjectAssets.collect(files,out,false));
    }
    @Test void cancel() {
        var j=new Production.Job();
        j.cancel=true;
        assertThrows(java.util.concurrent.CancellationException.class,j::check);
    }
    @Test void audio() throws Exception {
        String exe=List.of("/opt/homebrew/bin/ffmpeg","/usr/bin/ffmpeg","/usr/local/bin/ffmpeg").stream()
            .filter(x->Files.isExecutable(Path.of(x))).findFirst().orElse(null);
        Assumptions.assumeTrue(exe!=null);
        Path source=dir.resolve("signal.wav");
        assertEquals(0,new ProcessBuilder(exe,"-v","error","-f","lavfi","-i","sine=frequency=440:duration=6","-ac","2",source.toString()).start().waitFor());
        Path mastered=dir.resolve("test.wav");
        var result=MasterAudio.normalize(source,mastered,Map.of("highpass_hz",26,"width",1.1));
        assertEquals(true,result.get("within_tolerance"),result.toString());
        MasterAudio.compare(source,mastered,dir.resolve("ab"));
        assertTrue(Files.size(dir.resolve("ab/B.wav"))>1000);
        assertEquals(3,MasterAudio.export(source,dir,Map.of(),new Production.Job()).size());
        var ranked=Production.rank(Map.of("role","lead","reference_path",source.toString(),
            "candidates",List.of(Map.of("preset_id","synthetic","wav_path",source.toString()))),new Production.Job());
        assertEquals(1,((List<?>)ranked.get("ranked")).size());
    }
}
