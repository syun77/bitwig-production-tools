package io.github.march7.bitwigmcp.features.samples;

import io.github.march7.bitwigmcp.bitwig.*;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest.*;
import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.features.ArrangementController;
import java.io.*;
import java.nio.file.*;
import java.sql.SQLException;
import java.util.*;

public final class DrumKit {
    record Pad(String role,int note,double volume,String aliases) {}
    static final List<Pad> PADS = List.of(new Pad("kick",36,.57,"kick|bd|bass drum"),
        new Pad("snare",38,.54,"snare|sd"),new Pad("clap",39,.52,"clap|handclap"),
        new Pad("closed_hat",42,.49,"ch|chh|closed ?(hi ?)?hat|hat closed"),
        new Pad("open_hat",46,.48,"oh|ohh|open ?(hi ?)?hat|hat open"),
        new Pad("crash",49,.51,"crash"),new Pad("ride",51,.46,"ride"));
    private static final String OP = "drum_kit_build";

    private static void check(boolean ok,String message) {
        if (!ok) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }

    static boolean matches(Pad pad,String name) {
        String text = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ");
        return text.matches(".*(?<![a-z])("+pad.aliases+")(?![a-z]).*") && !text.contains("loop");
    }

    private static int score(Map<?,?> item,Map<String,Object> args) {
        int score = 0;
        if (args.get("key") instanceof String key && key.equalsIgnoreCase((String)item.get("key"))) score+=5;
        if (args.get("bpm") instanceof Number bpm && item.get("bpm") instanceof Number found)
            score+=Math.max(0,4-(int)Math.abs(bpm.doubleValue()-found.doubleValue()));
        if (args.get("genre") instanceof String genre && ((String)item.get("absolute_path"))
                .toLowerCase(Locale.ROOT).contains(genre.toLowerCase(Locale.ROOT))) score+=4;
        return score;
    }

    static Path choose(SampleIndex index,Pad pad,Map<String,Object> args) throws IOException,SQLException {
        String style = (String)args.getOrDefault("style","");
        Path root = args.get("folder") instanceof String s ? Path.of(s) : null;
        String query = pad.role.replace('_',' ')+" "+pad.aliases.replace('|',' ')+" "+style+" "+args.getOrDefault("genre","");
        var results = index.search(query,root,style.isBlank()?List.of():List.of(style),100,
            Map.of("exclude_kinds",List.of("loop","wavetable")));
        Path best = null;
        int high = -1;
        for (Object row : (List<?>)results.get("matches")) {
            var item = (Map<?,?>)row;
            String name = (String)item.get("name");
            if (!matches(pad,name) || !name.toLowerCase(Locale.ROOT).endsWith(".wav")) continue;
            int score = score(item,args);
            if (score>high) {
                best = Path.of((String)item.get("absolute_path"));
                high = score;
            }
        }
        check(best!=null,"No matching WAV for "+pad.role+"; specify sample_paths");
        return best;
    }

    // Some WAV packs contain an Ogg stream inside the RIFF data chunk.
    static Path pcm(Path source,boolean dry) throws IOException {
        check(source.isAbsolute() && Files.isRegularFile(source) && source.toString().toLowerCase(Locale.ROOT).endsWith(".wav"),
            "Expected a local WAV: "+source);
        try {
            SampleAudio.readWav(source);
            return source;
        } catch (IOException unsupported) {
            check(Files.size(source)<=32*1024*1024,"Compressed one-shot too large");
            try (var in = new RandomAccessFile(source.toFile(),"r")) {
                if (in.readInt()==0x52494646) {
                    in.seek(12);
                    while (in.getFilePointer()+8<=in.length()) {
                        int type = in.readInt();
                        long size = Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()));
                        if (type==0x64617461) break;
                        in.seek(in.getFilePointer()+size+(size&1));
                    }
                } else in.seek(0);
                long start = in.getFilePointer();
                if (in.readInt()!=0x4f676753) throw unsupported;
                if (dry) return null;
                Path dir = Files.createDirectories(Path.of(System.getProperty("user.home"),".bitwig-mcp","kit-samples"));
                Path ogg = Files.createTempFile(dir,"source-",".ogg");
                try {
                    in.seek(start);
                    byte[] bytes = new byte[Math.toIntExact(in.length()-start)];
                    in.readFully(bytes);
                    Files.write(ogg,bytes);
                    Path out = Files.createTempFile(dir,source.getFileName()+"-",".wav");
                    try {
                        SampleAnalysis.convert(ogg,out,31,44100,"wav");
                        if (SampleAudio.readWav(out).duration()>=31) throw new IOException("Compressed sample exceeds 30 seconds");
                        return out;
                    } catch (IOException e) {
                        Files.deleteIfExists(out);
                        throw e;
                    }
                } finally { Files.deleteIfExists(ogg); }
            }
        }
    }

    public static synchronized Map<String,Object> build(SampleIndex index,BitwigApiFacade api,ArrangementController controller,
                                                        Map<String,Object> args) {
        var loaded = new ArrayList<Integer>();
        try {
            check(Set.of("dry_run","roles","sample_paths","project_name","track_index","device_index","track_name",
                "folder","genre","style","key","bpm").containsAll(args.keySet()),"Unknown argument");
            for (String key:List.of("folder","style","genre","key","project_name","track_name"))
                check(!args.containsKey(key) || args.get(key) instanceof String s && !s.isBlank(),"Invalid "+key);
            check(!args.containsKey("bpm") || args.get("bpm") instanceof Number b && b.doubleValue()>=20 && b.doubleValue()<=400,"Invalid bpm");
            check(args.getOrDefault("dry_run",true) instanceof Boolean,"Expected boolean dry_run");
            boolean dry = !Boolean.FALSE.equals(args.get("dry_run"));
            var all = PADS.stream().map(Pad::role).toList();
            check(args.getOrDefault("roles",all) instanceof List<?>,"Expected roles array");
            var roles = (List<?>)args.getOrDefault("roles",all);
            check(!roles.isEmpty() && all.containsAll(roles) && new HashSet<>(roles).size()==roles.size(),"Invalid roles");
            check(args.getOrDefault("sample_paths",Map.of()) instanceof Map<?,?>,"Expected sample_paths object");
            var paths = (Map<?,?>)args.getOrDefault("sample_paths",Map.of());
            check(roles.containsAll(paths.keySet()) && paths.values().stream().allMatch(String.class::isInstance),"Invalid sample_paths");
            var rows = new LinkedHashMap<Pad,Map<String,Object>>();
            for (var p:PADS) if (roles.contains(p.role)) {
                Path source = paths.get(p.role) instanceof String path ? Path.of(path) : choose(index,p,args);
                rows.put(p,new LinkedHashMap<>(Map.of("role",p.role,"note",p.note,"volume",p.volume,
                    "source",source.toString(),"conversion_required",pcm(source,true)==null)));
            }
            if (dry) return Map.of("dry_run",true,"pads",rows.values());
            check(args.get("project_name") instanceof String && args.get("track_index") instanceof Integer i && i>=0
                && args.getOrDefault("device_index",0) instanceof Integer d && d>=0,"Expected project_name and valid track/device indices");
            int track = (int)args.get("track_index"), device = (int)args.getOrDefault("device_index",0);
            String project = (String)args.get("project_name");
            var chain = controller.deviceChains(track);
            String name = (String)chain.get("track_name");
            check(name.equals(args.getOrDefault("track_name",name)),"track_name mismatch");
            boolean insert = ((List<?>)chain.get("devices")).isEmpty();
            check(!insert || device==0,"Empty track requires device_index 0");
            var transport = api.getTransportStatus();
            check(Boolean.FALSE.equals(transport.get("playing")) && Boolean.FALSE.equals(transport.get("recording")),"Stop transport first");
            var target = new Destination(api,project,track,device);
            if (!insert) target.checkEmpty(rows.keySet());
            for (var row:rows.values()) row.put("sample_path",pcm(Path.of((String)row.get("source")),false).toString());
            if (insert) {
                check(controller.deviceChains(track).equals(chain),"Track changed");
                api.drumMachine(new DrumMachineRequest(project,track,null,new Insert()));
                target.awaitInsertion(rows.keySet());
                // Bitwig renames an unnamed instrument track when its first device arrives.
                var current = controller.deviceChains(track);
                String renamed = (String)current.get("track_name");
                check(((List<?>)current.get("devices")).size()==1 &&
                    (name.equals(renamed) || "Drum Machine".equals(renamed)), "Track changed after insertion");
                name = renamed;
            }
            for (var p:rows.keySet()) {
                String path = (String)rows.get(p).get("sample_path");
                target.send(new LoadSample(p.note,path,name,false));
                loaded.add(p.note);
                target.await(p,false);
                var sample = controller.drumPadSample(new BitwigDrumPadSample.Request(track,device,p.note,0,null,null));
                check(sample.get("sample_path") instanceof String s && Files.isSameFile(Path.of(path),Path.of(s)),
                    "Sample mismatch on "+p.note);
                target.send(new SetPad(p.note,"volume",p.volume));
                target.await(p,true);
            }
            return Map.of("dry_run",false,"inserted",insert,"verified",true,"pads",rows.values());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,"Interrupted; requested pads "+loaded);
        } catch (IOException | SQLException | RuntimeException e) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,e.getMessage()+"; requested pads "+loaded);
        }
    }

    private record Destination(BitwigApiFacade api,String project,int track,int device) {
        Map<String,Object> send(Action action) {
            return api.drumMachine(new DrumMachineRequest(project,track,device,action));
        }
        void awaitInsertion(Set<Pad> pads) throws InterruptedException {
            // The document can show the new device before the controller bank does.
            // Retry only the read, never the insert or a pad write.
            for (int attempt=0;;attempt++) {
                try {
                    checkEmpty(pads);
                    return;
                } catch (BitwigApiException e) {
                    if (e.getErrorCode()!=ErrorCode.DEVICE_NOT_FOUND || attempt>=30) throw e;
                    Thread.sleep(100);
                }
            }
        }
        void checkEmpty(Set<Pad> pads) {
            for (Object item:(List<?>)send(new ListPads(null)).get("pads")) {
                var pad = (Map<?,?>)item;
                check(pads.stream().noneMatch(p->Objects.equals(p.note,pad.get("note"))),"Occupied note "+pad.get("note"));
            }
        }
        void await(Pad p,boolean level) throws InterruptedException {
            for (int i=0;i<20;i++) {
                Thread.sleep(100);
                var pad = (Map<?,?>)((List<?>)send(new ListPads(p.note)).get("pads")).getFirst();
                if (pad.get("device_count") instanceof Number n && n.intValue()==1 &&
                        (!level || Math.abs(((Number)pad.get("volume")).doubleValue()-p.volume)<.001)) return;
            }
            throw new IllegalArgumentException("Pad verification timeout: "+p.note);
        }
    }
}
