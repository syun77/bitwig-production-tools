package io.github.march7.bitwigmcp.mcp.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SynthVTuningTest {
    private static final String WIRE="H\tmain\t-\t480\t480\t1440\nN\tg\t1\t480\t240\t60\t\tあ\t480\n"
        +"A\t0\tdetune\t0\nG\tg\tloudness\nC\tg\tloudness\t480\t-1\nEND";

    @Test void rejectsInvalidRequestsBeforeWrites(@TempDir Path root) throws Exception {
        var wire=new AtomicReference<>(WIRE);
        var api=new SynthVTuning(root,(action,body)->{
            assertEquals("tuning",action);
            return wire.get();
        });
        String range="1\n3\n";
        var note=Map.of("note_index",0,"parameter","detune","value",4);
        for (var changes:List.of(List.of(note,note),
                List.of(Map.of("group_id","g","parameter","loudness","beat",3,"value",1)),
                List.of(Map.of("group_id","g","parameter","loudness","beat",2,"delete",true)),
                List.of(Map.of("note_index",1,"parameter","detune","value",1)),
                List.of(Map.of("note_index",0,"parameter","detune","value",999)),
                List.of(Map.of("note_index",0,"parameter","detune","value",Double.NaN)))) {
            assertThrows(IllegalArgumentException.class,()->api.execute(Map.of("action","edit","changes",changes),"s",range));
        }
        var args=new HashMap<String,Object>(Map.of("action","edit","changes",List.of(note)));
        var token=api.execute(args,"s",range).get("preview_token");
        args.put("dry_run",false);
        assertThrows(IllegalArgumentException.class,()->api.execute(args,"s",range));
        args.put("preview_token",token);
        assertThrows(IllegalArgumentException.class,()->api.execute(args,"other",range));
        var backup=api.execute(Map.of("action","backup"),"s",range);
        var restore=Map.<String,Object>of("action","restore","backup_id",backup.get("backup_id"));
        wire.set(WIRE.replace("detune\t0","detune\t5"));
        assertThrows(IllegalArgumentException.class,()->api.execute(args,"s",range));
        assertThrows(IllegalArgumentException.class,()->api.execute(restore,"s","0\n3\n"));
        wire.set(WIRE.replace("main","other"));
        assertThrows(IllegalArgumentException.class,()->api.execute(restore,"s",range));
        wire.set(WIRE);
        Files.writeString(Path.of((String)backup.get("backup_path")),"truncated");
        assertThrows(IllegalArgumentException.class,()->api.execute(restore,"s",range));
    }

    private static Map<?,?> call(SynthVTool tool, Map<String,Object> args) throws Exception {
        return (Map<?,?>)tool.execute("synthv_tuning",args);
    }

    @Test void realLuaMailboxRoundTrip(@TempDir Path root) throws Exception {
        Path midi=Path.of("../midi-copy").toAbsolutePath().normalize();
        assumeTrue(Files.exists(midi.resolve("tests/tuning.lua")));
        String lua=Arrays.stream(System.getenv("PATH").split(java.io.File.pathSeparator))
            .map(d->Path.of(d,"lua")).filter(Files::isExecutable).map(Path::toString).findFirst().orElse(null);
        assumeTrue(lua!=null,"Lua not installed");
        var process=new ProcessBuilder(lua,"tests/tuning.lua",root.toString()).directory(midi.toFile())
            .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var pool=Executors.newSingleThreadExecutor()) {
            var poller=pool.submit(()->{
                var reader=process.inputReader();
                var writer=process.outputWriter();
                assertEquals("ready",reader.readLine());
                while (process.isAlive()) {
                    writer.newLine();
                    writer.flush();
                    if (reader.readLine()==null) break;
                    Thread.sleep(10);
                }
                return true;
            });
            try {
                var tool=new SynthVTool(root,project->List.of());
                String session="b".repeat(32);
                for (int i=0;i<150 && !Files.exists(root.resolve(session+".ready"));i++) Thread.sleep(10);
                var get=Map.<String,Object>of("action","get","session",session,"start_beat",1,"end_beat",3,"vocal_modes",List.of("Soft A"));
                var original=call(tool,get);
                var args=new HashMap<>(get);
                args.put("action","backup");
                var saved=call(tool,args);
                args.put("action","edit");
                var changes=new ArrayList<Map<String,Object>>();
                changes.add(Map.of("note_index",0,"parameter","detune","value",12));
                changes.add(Map.of("note_index",1,"parameter","phoneme.0.strength","value",0.8));
                changes.add(Map.of("group_id","a".repeat(32),"parameter","loudness","beat",1,"delete",true));
                changes.add(Map.of("group_id","a".repeat(32),"parameter","tension","beat",2,"value",0.2));
                changes.add(Map.of("group_id","a".repeat(32),"parameter","vocalMode_Soft A","beat",1,"value",60));
                args.put("changes",changes);
                var preview=call(tool,args);
                assertEquals(5,((List<?>)preview.get("changes")).size());
                assertEquals(original,call(tool,get));
                args.put("preview_token",preview.get("preview_token"));
                args.put("dry_run",false);
                var applied=call(tool,args);
                assertEquals(true,applied.get("verified"));
                assertEquals(saved.get("backup_id"),applied.get("backup_id"));
                assertNotEquals(original,call(tool,get));
                var restore=new HashMap<>(get);
                restore.put("action","restore");
                restore.put("backup_id",saved.get("backup_id"));
                tool=new SynthVTool(root,project->List.of());
                restore.put("preview_token",call(tool,restore).get("preview_token"));
                restore.put("dry_run",false);
                var restored=call(tool,restore);
                assertNotEquals(saved.get("backup_id"),restored.get("backup_id"));
                assertEquals(original,call(tool,get));
                changes.add(Map.of("note_index",1,"parameter","expValueY","value",0.875));
                args.put("dry_run",true);
                args.put("preview_token",call(tool,args).get("preview_token"));
                args.put("dry_run",false);
                var finalTool=tool;
                var failure=assertThrows(IOException.class,()->call(finalTool,args));
                assertTrue(failure.getMessage().contains("Rolled back"));
                assertTrue(failure.getMessage().contains(saved.get("backup_id").toString()));
                assertEquals(original,call(tool,get));
            } finally {
                poller.cancel(true);
                process.destroy();
                if (!process.waitFor(1,TimeUnit.SECONDS)) process.destroyForcibly();
            }
        }
    }
}
