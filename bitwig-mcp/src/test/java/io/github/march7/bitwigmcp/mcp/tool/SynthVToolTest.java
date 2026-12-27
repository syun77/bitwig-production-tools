package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.SynthVTrack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SynthVToolTest {
    private static SynthVTool.Note note(long tick, String lyric) {
        return new SynthVTool.Note(tick, 1, 60, lyric, 4, "");
    }

    @Test void requiresExactOnsetsUnlessExplicitlyJoining() {
        var src = List.of(note(0,"あ"),note(1,"い"),note(2,"う"));
        var dest = List.of(note(0,"la"),note(2,"la"));
        assertThrows(IllegalArgumentException.class, () -> SynthVTool.align(src,dest,false));
        assertEquals(List.of("あい","う"), SynthVTool.align(src,dest,true));
        assertThrows(IllegalArgumentException.class, () -> SynthVTool.align(dest,src,true));
        assertThrows(IllegalArgumentException.class, () -> SynthVTool.align(src,List.of(note(1,"la")),true));
    }

    @Test void registersTools() {
        assertEquals(List.of("synthv_list","synthv_bind","synthv_get_notes","synthv_set_lyrics","synthv_copy_lyrics"),
            SynthVTool.specifications(null, project -> List.of()).stream().map(t -> t.tool().name()).toList());
    }

    @Test void resolvesAfterReloadAndRenameButRejectsClones() {
        var track = new SynthVTrack("New", "uuid", 8, 1);
        var live = Map.of("newSession", "uuid");
        var rows = SynthVTool.describe(live, List.of(track));
        Map<String,Object> args = Map.of("track_name", "New");
        assertEquals("newSession", SynthVTool.resolve(args, "session", "track_name", rows));
        for (var bad : List.of(
            SynthVTool.describe(live, List.of()),
            SynthVTool.describe(live, List.of(track,new SynthVTrack("New","other",0,1))),
            SynthVTool.describe(Map.of("A","uuid","B","uuid"),List.of(track)),
            SynthVTool.describe(Map.of("A","-"),List.of(track)))) {
            assertThrows(IllegalArgumentException.class, () -> SynthVTool.resolve(args,"session","track_name",bad));
        }
    }

    @Test void refusesPathAndEmptyRange(@TempDir Path root) {
        var tool = new SynthVTool(root, project -> List.of());
        for (int end : List.of(0,1)) {
            assertThrows(IllegalArgumentException.class, () -> tool.execute("synthv_get_notes",
                Map.of("session","../bad","start_beat",0,"end_beat",end)));
        }
    }

    @Test void guardsWriteAndDefaultsToPreview(@TempDir Path root) throws Exception {
        String id = "a".repeat(32);
        Files.writeString(root.resolve(id+".ready"),id+" v2\n");
        var tool = new SynthVTool(root, project -> List.of());
        var args = new java.util.HashMap<String,Object>(Map.of("session",id,
            "start_beat",0,"end_beat",1,"lyrics",List.of("あ")));
        try (var pool = Executors.newSingleThreadExecutor()) {
            var receiver = pool.submit(() -> {
                Path request = root.resolve(id+".request");
                String last = "";
                String row = "uuid\t1\t0\t240\t60\t\tla";
                long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                int i = 0;
                while (i<3 && System.nanoTime()<deadline) {
                    Thread.sleep(5);
                    String body;
                    try { body = Files.readString(request); }
                    catch (java.nio.file.NoSuchFileException missing) { continue; }
                    String key = body.split(" ")[0];
                    if (last.equals(key)) continue;
                    last = key;
                    String reply = "1 480\n"+row+"\nEND";
                    if (++i==3) {
                        assertTrue(body.contains(" lyrics "));
                        assertTrue(body.endsWith(row+"\tあ\n"));
                        reply = "verified=1 changed=1";
                    } else assertTrue(body.contains(" notes "));
                    Files.writeString(root.resolve(id+".reply"),key+" OK "+reply+"\n");
                }
                return i;
            });
            assertEquals(true, ((Map<?,?>)tool.execute("synthv_set_lyrics",args)).get("dry_run"));
            args.put("dry_run",false);
            assertEquals(true, ((Map<?,?>)tool.execute("synthv_set_lyrics",args)).get("verified"));
            assertEquals(3,receiver.get());
            assertFalse(Files.exists(root.resolve(id+".request")));
            assertFalse(Files.exists(root.resolve(id+".reply")));
        }
    }
}
