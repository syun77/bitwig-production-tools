package io.github.march7.bitwigmcp.mcp.tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/** SV2 tuning snapshots use the receiver's exact wire precision, including blick positions. */
final class SynthVTuning {
    static final String SCHEMA = """
        ,"action":{"type":"string","enum":["get","backup","edit","restore"]},
        "preview_token":{"type":"string"},
        "vocal_modes":{"type":"array","maxItems":16,"items":{"type":"string","minLength":1,"maxLength":80},
          "description":"Optional singer-specific mode names without vocalMode_ prefix. Repeat for restore."},
        "backup_id":{"type":"string","description":"Required for restore"},
        "changes":{"type":"array","minItems":1,"maxItems":2000,"items":{
          "type":"object","additionalProperties":false,"required":["parameter"],
          "properties":{
            "note_index":{"type":"integer","minimum":0},
            "group_id":{"type":"string"},"beat":{"type":"number","minimum":0},
            "parameter":{"type":"string","description":"Exact attribute key or automation lane from get"},
            "value":{"type":"number"},"delete":{"type":"boolean","description":"Remove an existing curve point"}
          }}}
        """;
    interface Receiver { String request(String action, String body) throws Exception; }
    private final Path directory;
    private final Receiver receiver;

    SynthVTuning(Path directory, Receiver receiver) {
        this.directory = directory;
        this.receiver = receiver;
    }

    private static final Map<String, double[]> LIMITS = Map.ofEntries(
        Map.entry("pitchDelta", new double[]{-1200,1200}), Map.entry("vibratoEnv", new double[]{0,2}),
        Map.entry("loudness", new double[]{-48,12}), Map.entry("tension", new double[]{-1,1}),
        Map.entry("breathiness", new double[]{-1,1}), Map.entry("voicing", new double[]{0,1}),
        Map.entry("gender", new double[]{-1,1}), Map.entry("detune", new double[]{-100,100}),
        Map.entry("expValueX", new double[]{-1,1}), Map.entry("expValueY", new double[]{-1,1}),
        Map.entry("dF0VbrMod", new double[]{-1,1}), Map.entry("leftOffset", new double[]{-0.5,0.5}),
        Map.entry("position", new double[]{0,1}), Map.entry("activity", new double[]{0,1}),
        Map.entry("strength", new double[]{0,1}));
    private static final Pattern PHONE = Pattern.compile("phoneme[.][0-9]+[.](strength|activity|position|leftOffset)");
    private static final String VERSION = "SV2-TUNING-1\n";

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    private static String digest(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    private static int rowSize(String key) {
        return key.getBytes(StandardCharsets.UTF_8).length+28;
    }

    private static double number(Object value) {
        check(value instanceof Number n && Double.isFinite(n.doubleValue()), "Expected a finite number");
        return ((Number)value).doubleValue();
    }

    private static final class Snapshot {
        final long quarter, start, end;
        final List<String> guards = new ArrayList<>();
        final List<Map<String,Object>> notes = new ArrayList<>();
        final List<Map<String,Double>> attributes = new ArrayList<>();
        final Map<String,Long> offsets = new HashMap<>();
        final Map<String,List<Map<String,Object>>> curves = new LinkedHashMap<>();
        final Map<String,Double> values = new LinkedHashMap<>();

        Snapshot(String wire) {
            String[] rows = wire.split("\n",-1);
            check(rows.length>=2 && rows[rows.length-1].equals("END"), "Incomplete tuning snapshot");
            String[] header = rows[0].split("\t");
            check(header.length==6 && header[0].equals("H"), "Expected SV2 receiver v6");
            guards.add(rows[0]);
            quarter = Long.parseLong(header[3]);
            start = Long.parseLong(header[4]);
            end = Long.parseLong(header[5]);
            check(quarter>0 && start>=0 && end>start, "Invalid tuning range");
            for (int i=1; i<rows.length-1; i++) {
                String row=rows[i];
                String[] f=row.split("\t",-1);
                switch (f[0]) {
                    case "N" -> {
                        check(f.length==9, "Invalid tuning note");
                        guards.add(row);
                        offsets.put(f[1],Long.parseLong(f[8]));
                        var attr = new LinkedHashMap<String,Double>();
                        attributes.add(attr);
                        notes.add(Map.of("note_index",notes.size(),"group_id",f[1],"start_beat",beat(f[3]),
                            "duration_beats",beat(f[4]),"pitch",Integer.parseInt(f[5]),"phonemes",f[6],
                            "lyrics",f[7],"attributes",attr));
                    }
                    case "G" -> {
                        check(f.length==3 && offsets.containsKey(f[1]), "Invalid group");
                        guards.add(row);
                        check(curves.put(f[1]+"\t"+f[2],new ArrayList<>())==null,"Duplicate curve");
                    }
                    case "A","C" -> {
                        double v=Double.parseDouble(f[f.length-1]);
                        String key=row.substring(0,row.lastIndexOf('\t'));
                        check(Double.isFinite(v) && values.put(key,v)==null,"Invalid tuning value");
                        if (f[0].equals("A")) {
                            check(f.length==4,"Invalid attribute");
                            attributes.get(Integer.parseInt(f[1])).put(f[2],v);
                        } else {
                            check(f.length==5 && curves.containsKey(f[1]+"\t"+f[2]),"Invalid point");
                            curves.get(f[1]+"\t"+f[2]).add(Map.of("beat",beat(f[3]),"value",v));
                        }
                    }
                    default -> throw new IllegalArgumentException("Invalid tuning row");
                }
            }
            check(!notes.isEmpty(),"No note onsets in range");
        }

        double beat(String blick) { return (double)Long.parseLong(blick)/quarter; }

        List<Map<String,Object>> lanes() {
            return curves.entrySet().stream().map(entry -> {
                var key=entry.getKey().split("\t");
                return Map.<String,Object>of("group_id",key[0],"parameter",key[1],"points",entry.getValue());
            }).toList();
        }

        Map<String,Double> edit(Object input) {
            check(input instanceof List<?> l && !l.isEmpty() && l.size()<=2000,"Supply 1–2000 changes");
            var target = new LinkedHashMap<>(values);
            var seen = new HashSet<String>();
            for (Object item : (List<?>)input) {
                check(item instanceof Map<?,?>,"Invalid change");
                var change=(Map<?,?>)item;
                check(Set.of("note_index","parameter","group_id","beat","value","delete").containsAll(change.keySet()),
                    "Unknown change field");
                String name=Objects.toString(change.get("parameter"),"");
                var phone=PHONE.matcher(name);
                double[] limits=name.startsWith("vocalMode_") ? new double[]{0,150}
                    : LIMITS.get(phone.matches() ? phone.group(1) : name);
                check(limits!=null,"Unknown parameter");
                boolean remove=Boolean.TRUE.equals(change.get("delete"));
                check(!change.containsKey("delete") || change.get("delete") instanceof Boolean,"Invalid delete");
                String key;
                if (change.containsKey("note_index")) {
                    double index=number(change.get("note_index"));
                    check(index==(int)index && index>=0 && index<notes.size() && !remove
                        && !change.containsKey("beat") && !change.containsKey("group_id"),"Invalid note target");
                    key="A\t"+(int)index+"\t"+name;
                    check(values.containsKey(key),"Attribute unavailable on this note");
                } else {
                    String group=Objects.toString(change.get("group_id"),"");
                    check(offsets.containsKey(group) && curves.containsKey(group+"\t"+name),"Unknown group or curve");
                    long tick=Math.round(number(change.get("beat"))*quarter);
                    check(tick>=start && tick<end && tick>=offsets.get(group),"Point outside group or range");
                    key="C\t"+group+"\t"+name+"\t"+tick;
                }
                check(seen.add(key),"Duplicate change");
                if (remove) {
                    check(!change.containsKey("value") && target.remove(key)!=null,"Expected existing point without value");
                } else {
                    double v=number(change.get("value"));
                    check(v>=limits[0] && v<=limits[1],name+" outside "+Arrays.toString(limits));
                    target.put(key,v);
                }
            }
            return target;
        }
    }

    private Path save(String data, String id) throws IOException {
        Files.createDirectories(directory);
        Path path=directory.resolve(id+".tsv");
        if (!Files.exists(path,LinkOption.NOFOLLOW_LINKS)) {
            Path temp=Files.createTempFile(directory,"sv2-", ".tmp");
            try {
                Files.writeString(temp,data);
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temp); }
        }
        check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) && Files.readString(path).equals(data),
            "Backup verification failed");
        return path;
    }

    private Snapshot load(String id, String prefix) throws Exception {
        check(id.matches("[a-f0-9]{64}"),"Invalid backup_id");
        Path path=directory.resolve(id+".tsv");
        check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS),"Unknown backup");
        String data=Files.readString(path);
        check(digest(data).equals(id) && data.startsWith(prefix),"Damaged backup or different range/vocal_modes");
        return new Snapshot(data.substring(prefix.length()));
    }

    Map<String,Object> execute(Map<String,Object> args, String session, String range) throws Exception {
        String action=Objects.toString(args.get("action"),"");
        check(Set.of("get","backup","edit","restore").contains(action),"Unknown tuning action");
        check(action.equals("edit")==args.containsKey("changes") && action.equals("restore")==args.containsKey("backup_id"),
            "Use changes for edit or backup_id for restore");
        Object modes=args.getOrDefault("vocal_modes",List.of());
        check(modes instanceof List<?> list && list.size()<=16,"Invalid vocal_modes");
        var names=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Object entry:(List<?>)modes) {
            check(entry instanceof String name && !name.isBlank() && name.length()<=80
                && name.chars().noneMatch(Character::isISOControl) && !name.startsWith("vocalMode_")
                && names.add(name),"Supply unique vocal mode names without prefix");
        }
        String selection=range+"modes"+(names.isEmpty() ? "" : "\t"+String.join("\t",names))+"\n";
        String wire;
        try {
            wire=receiver.request("tuning",selection);
        } catch (IOException e) {
            if (e.getMessage()!=null && e.getMessage().contains("Unknown request"))
                throw new IOException("Reload Bitwig MIDI Receiver v6 in SV2",e);
            throw e;
        }
        var current=new Snapshot(wire);
        var result=new LinkedHashMap<String,Object>();
        result.put("session",session);
        result.put("note_count",current.notes.size());
        if (action.equals("get")) {
            result.put("notes",current.notes);
            result.put("curves",current.lanes());
            return result;
        }
        String prefix=VERSION+selection;
        String data=prefix+wire;
        String id=digest(data);
        // Keep room for the precondition and the reverse patch in the shared 128 KiB mailbox.
        int headerBytes=(prefix+String.join("\n",current.guards)+"\nEND\n").getBytes(StandardCharsets.UTF_8).length;
        check(headerBytes+current.values.keySet().stream().mapToInt(SynthVTuning::rowSize).sum()<=131000,
            "Narrow the beat range to keep backups restorable");
        if (action.equals("backup")) {
            result.put("backup_path",save(data,id).toString());
            result.put("backup_id",id);
            return result;
        }
        Map<String,Double> target;
        if (action.equals("restore")) {
            var saved=load(String.valueOf(args.get("backup_id")),prefix);
            check(current.guards.equals(saved.guards),"Backup is for a different project, binding, group or note");
            check(current.values.keySet().stream().filter(k->k.startsWith("A\t")).allMatch(saved.values::containsKey)
                && saved.values.keySet().stream().filter(k->k.startsWith("A\t")).allMatch(current.values::containsKey),
                "Available attributes changed");
            target=saved.values;
        } else target=current.edit(args.get("changes"));

        var keys=new TreeSet<>(current.values.keySet());
        keys.addAll(target.keySet());
        var changes=new ArrayList<Map<String,Object>>();
        var body=new StringBuilder(selection).append(wire).append('\n');
        // Use the same bound in both directions, including newly inserted and deleted points.
        int maxBytes=headerBytes;
        for (String key: keys) {
            Double old=current.values.get(key), value=target.get(key);
            int rowBytes=rowSize(key);
            maxBytes+=rowBytes;
            if (Objects.equals(old,value)) continue;
            maxBytes+=rowBytes;
            var f=key.split("\t");
            var change=new LinkedHashMap<String,Object>();
            if (f[0].equals("A")) change.put("note_index",Integer.parseInt(f[1]));
            else {
                change.put("group_id",f[1]);
                change.put("beat",current.beat(f[3]));
            }
            change.put("parameter",f[2]);
            change.put("before",old);
            change.put("after",value);
            changes.add(change);
            body.append(key).append('\t').append(value==null ? "-" : value.toString()).append('\n');
        }
        check(maxBytes<=131000,"Narrow the beat range before writing");
        boolean preview=!Boolean.FALSE.equals(args.get("dry_run"));
        String token=digest(session+"\n"+action+"\n"+args.get("backup_id")+"\n"+body);
        result.put("changes",changes);
        result.put("dry_run",preview);
        if (preview) {
            result.put("preview_token",token);
        } else {
            check(token.equals(args.get("preview_token")),"Missing or stale preview_token. Preview again.");
            if (!changes.isEmpty()) {
                result.put("backup_path",save(data,id).toString());
                result.put("backup_id",id);
                try {
                    String reply=receiver.request("tune",body.toString());
                    if (!reply.equals("verified="+changes.size())) throw new IOException("Unexpected verification reply");
                } catch (Exception e) {
                    throw new IOException("Check SV2 before retrying. Pre-write backup_id="+id+". "+e.getMessage(),e);
                }
            }
            result.put("verified",true);
        }
        return result;
    }
}
