package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.mcp.tool.SynthVTool.Note;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class SynthVRhythmTest {
    private static Note n(long tick, long duration, int pitch) {
        return new Note(tick, duration, pitch, "あ", 480, "g\t1");
    }

    @Test void allowsEquivalentSplitsButRejectsAmbiguousPitchAndDeletion() {
        var src = List.of(n(0,230,60), n(230,245,60), n(475,245,62));
        var dest = List.of(n(0,460,67), n(460,260,67));
        var plan = SynthVRhythm.plan(src,dest);
        assertEquals(List.of(0,0,1), plan.stream().map(SynthVRhythm::index).toList());
        assertEquals(List.of(67,67,67), plan.stream().map(SynthVRhythm::pitch).toList());
        assertThrows(IllegalArgumentException.class, () -> SynthVRhythm.plan(src,List.of(dest.getFirst(),n(460,260,68))));
        assertThrows(IllegalArgumentException.class, () -> SynthVRhythm.plan(dest,src));
        assertThrows(IllegalArgumentException.class, () -> SynthVRhythm.plan(List.of(n(720,240,60)),dest.subList(0,1)));
        assertThrows(IllegalArgumentException.class, () -> SynthVRhythm.plan(List.of(n(0,240,60),n(200,240,60)),dest));
    }

    @Test void synchronizesThroughMailbox(@TempDir Path root) throws Exception {
        String src="a".repeat(32), dest="b".repeat(32);
        var ids=List.of(src,dest);
        for (String id:ids) Files.writeString(root.resolve(id+".ready"),id+" v2\n");
        String before="1 480\ng\t1\t0\t480\t67\t\tla\nEND";
        String source="2 480\ns\t1\t0\t360\t60\t\tな\ns\t2\t360\t180\t61\t\tい\nEND";
        String after="2 480\ng\t1\t0\t360\t67\t\tな\ng\t2\t360\t180\t67\t\tい\nEND";
        var tool=new SynthVTool(root, project -> List.of());
        var args=new HashMap<String,Object>(Map.of("session",dest,"source_session",src,
            "start_beat",0,"end_beat",2,"sync_rhythm",true));
        String name="synthv_copy_lyrics";
        try (var pool=Executors.newSingleThreadExecutor()) {
            var reader=pool.submit(() -> {
                String last="";
                boolean applied=false;
                long until=System.nanoTime()+15_000_000_000L;
                while (System.nanoTime()<until && !Thread.interrupted()) {
                    Thread.sleep(5);
                    for (String id:ids) {
                        String data;
                        try { data=Files.readString(root.resolve(id+".request")); }
                        catch (java.nio.file.NoSuchFileException e) { continue; }
                        var header=data.split(" ",3);
                        if (last.equals(header[0])) continue;
                        last=header[0];
                        String reply;
                        if (header[1].equals("notes")) reply=id.equals(src)?source:applied?after:before;
                        else {
                            assertEquals(dest,id);
                            assertTrue(data.endsWith("1\ng\t1\t0\t480\t67\t\tla\n1\t0\t360\tな\n1\t360\t180\tい\n"));
                            assertTrue(List.of("checkrhythm","rhythm").contains(header[1]));
                            applied=header[1].equals("rhythm");
                            reply=applied?"verified=2":"ready=2";
                        }
                        Files.writeString(root.resolve(id+".reply"),last+" OK "+reply+"\n");
                        if (reply.equals(after)) return true;
                    }
                }
                return false;
            });
            args.put("merge_extra",true);
            assertThrows(IllegalArgumentException.class,()->tool.execute(name,args));
            args.remove("merge_extra");
            var preview=(Map<?,?>)tool.execute(name,args);
            assertEquals(1,preview.get("added"));
            assertEquals(false,preview.get("verified"));
            args.put("dry_run",false);
            args.put("preview_token","stale");
            assertThrows(IllegalArgumentException.class,()->tool.execute(name,args));
            args.put("preview_token",preview.get("preview_token"));
            var result=(Map<?,?>)tool.execute(name,args);
            assertEquals(true,result.get("verified"));
            assertEquals(List.of("な","い"),result.get("lyrics"));
            assertTrue(reader.get());
        }
    }
}
