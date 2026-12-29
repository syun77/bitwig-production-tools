package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.SynthVTrack;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;

public final class SynthVTool {
    private static final String RANGE = """
        "session":{"type":"string","description":"Explicit receiver id instead of track_name"},
        "track_name":{"type":"string","description":"Exact bound destination track name"},
        "start_beat":{"type":"number","minimum":0},"end_beat":{"type":"number","minimum":0}
        """;
    private static final String REQUIRED = "\"start_beat\",\"end_beat\"";
    private static final String DRY = """
        ,"dry_run":{"type":"boolean","default":true}
        """;
    private static final String ID = "[0-9a-fA-F]{32}";
    private final Path root;

    private final Function<String,List<SynthVTrack>> tracks;

    SynthVTool(Path root, Function<String,List<SynthVTrack>> tracks) {
        this.root = root;
        this.tracks = tracks;
    }

    public static List<McpServerFeatures.SyncToolSpecification> specifications(StructuredLogger logger, Function<String,List<SynthVTrack>> tracks) {
        var bridge = new SynthVTool(Path.of(System.getProperty("user.home"), ".bitwig-mcp", "sv2"), tracks);
        return List.of(
            bridge.tool(logger, "synthv_list", "List SV2 sessions, stored channel UUIDs, current Bitwig track names and binding status.", "", ""),
            bridge.tool(logger, "synthv_bind", "Bind one visually confirmed session to a unique Bitwig track. Save project after applying. Preview unless dry_run=false.",
                """
                "session":{"type":"string"},"track_name":{"type":"string"},"project_name":{"type":"string"},
                "replace":{"type":"boolean","default":false}
                """ + DRY, "\"session\",\"track_name\",\"project_name\""),
            bridge.tool(logger, "synthv_get_notes", "Read SV2 notes by onset in [start_beat,end_beat), zero-based quarter notes.", RANGE, REQUIRED),
            bridge.tool(logger, "synthv_tuning",
                "SV2 receiver v6. Get note attributes and curve points, backup, edit or restore in [start_beat,end_beat). "
                + "Use note_index or group_id + absolute beat from get. Preview edit/restore first, then repeat with "
                + "dry_run=false and preview_token. Writes automatically back up first. Use identical range for restore.",
                RANGE + DRY + SynthVTuning.SCHEMA, REQUIRED + ",\"action\""),
            bridge.tool(logger, "synthv_retake",
                "Generate and activate SV2 AI takes by onset in [start_beat,end_beat). Default mode all varies timing, pitch and timbre. Preview first. "
                + "single requires one note or a zero-based note_index in this range. range targets every note. "
                + "Apply with dry_run=false and the returned preview_token. Do not retry blindly.",
                RANGE + DRY + """
                ,"scope":{"type":"string","enum":["single","range"]},
                "note_index":{"type":"integer","minimum":0,"maximum":1999},
                "mode":{"type":"string","default":"all","enum":["pitch","timing","timbre","all"]},
                "preview_token":{"type":"string"}
                """, REQUIRED + ",\"scope\""),
            bridge.tool(logger, "synthv_set_lyrics", "Set one lyric per note in onset order. Preview unless dry_run=false.",
                RANGE + DRY + """
                ,"lyrics":{"type":"array","minItems":1,"maxItems":2000,"items":{"type":"string","minLength":1}}
                """, REQUIRED + ",\"lyrics\""),
            bridge.tool(logger, "synthv_copy_lyrics", "Copy lyrics between SV2 receivers by matching absolute onsets. Set merge_extra to append unmatched source lyrics to the preceding matched note. Alternatively sync_rhythm copies timing and splits destination notes while retaining their pitches. Preview first and pass preview_token with dry_run=false for rhythm sync.",
                RANGE + DRY + """
                 ,"source_session":{"type":"string"},"source_track":{"type":"string"},"merge_extra":{"type":"boolean","default":false}
                 ,"sync_rhythm":{"type":"boolean","default":false,"description":"Sync lyrics and note timing without deleting destination notes. Mutually exclusive with merge_extra."}
                 ,"preview_token":{"type":"string","description":"Required for sync_rhythm writes"}
                """, REQUIRED));
    }

    private McpServerFeatures.SyncToolSpecification tool(StructuredLogger logger, String name, String description,
                                                         String props, String required) {
        var schema = """
            {"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
            """.formatted(props, required);
        var tool = McpSchema.Tool.builder().name(name).description(description).inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(name, logger,
                () -> execute(name, request.arguments()))).build();
    }

    synchronized Object execute(String name, Map<String,Object> args) throws Exception {
        if (name.equals("synthv_list")) return describe(sessions(), tracks.apply(null));
        if (name.equals("synthv_bind")) return bind(args);
        boolean named = args.containsKey("track_name") || args.containsKey("source_track");
        var mapping = named ? describe(sessions(), tracks.apply(null)) : List.<Map<String,Object>>of();
        String id = resolve(args, "session", "track_name", mapping);
        var start = beat(args.get("start_beat"));
        var end = beat(args.get("end_beat"));
        if (start.compareTo(end) >= 0) throw new IllegalArgumentException("Empty beat range");
        String range = start.toPlainString() + "\n" + end.toPlainString() + "\n";
        if (name.equals("synthv_tuning"))
            return new SynthVTuning(root.resolve("tuning-backups"), (action, body) -> request(id, action, body))
                .execute(args, id, range);
        var target = notes(id, range);
        if (name.equals("synthv_get_notes")) {
            return Map.of("session", id, "notes", target.stream().map(Note::data).toList());
        }
        if (target.isEmpty()) throw new IllegalArgumentException("No destination notes");
        if (name.equals("synthv_retake")) return retake(args, id, range, target);
        List<String> lyrics;
        int merged = 0;
        if (name.equals("synthv_copy_lyrics")) {
            String source = resolve(args, "source_session", "source_track", mapping);
            if (source.equalsIgnoreCase(id)) throw new IllegalArgumentException("Same receiver");
            boolean merge = Boolean.TRUE.equals(args.get("merge_extra"));
            boolean sync = Boolean.TRUE.equals(args.get("sync_rhythm"));
            if (sync && merge) throw new IllegalArgumentException("sync_rhythm conflicts with merge_extra");
            var original = notes(source, range);
            if (sync) {
                return syncRhythm(args, source, id, range, original, target);
            }
            if (args.containsKey("preview_token")) throw new IllegalArgumentException("Specify sync_rhythm for this preview");
            lyrics = align(original, target, merge);
            merged = original.size() - target.size();
        } else {
            if (!(args.get("lyrics") instanceof List<?> values) || values.size()!=target.size())
                throw new IllegalArgumentException("Provide one lyric per note");
            lyrics = values.stream().map(String.class::cast).toList();
        }
        var body = new StringBuilder(range);
        int changes = 0;
        for (int i=0; i<target.size(); i++) {
            String lyric = lyrics.get(i);
            if (lyric==null || lyric.isBlank() || lyric.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Invalid lyric");
            if (!lyric.equals(target.get(i).lyric())) changes++;
            body.append(target.get(i).row()).append('\t').append(lyric).append('\n');
        }
        boolean preview = !Boolean.FALSE.equals(args.get("dry_run"));
        if (!preview) {
            String status = request(id, "lyrics", body.toString());
            if (!status.equals("verified="+target.size()+" changed="+changes))
                throw new IOException("Unexpected verification response");
        }
        return Map.of("session", id, "dry_run", preview, "note_count", target.size(), "merged", merged,
            "changed", changes, "verified", !preview, "lyrics", lyrics);
    }

    private static String previewToken(Map<String,Object> args, String snapshot) {
        String token = UUID.nameUUIDFromBytes(snapshot.getBytes(StandardCharsets.UTF_8)).toString();
        if (Boolean.FALSE.equals(args.get("dry_run")) && !token.equals(args.get("preview_token")))
            throw new IllegalArgumentException("Missing or stale preview_token. Preview again.");
        return token;
    }

    private Map<String,Object> syncRhythm(Map<String,Object> args, String source, String id, String range,
                                          List<Note> original, List<Note> target) throws Exception {
        var plan = SynthVRhythm.plan(original, target);
        var body = new StringBuilder(range).append(target.size()).append('\n');
        for (var n : target) body.append(n.row()).append('\n');
        for (var n : plan) body.append(n.index()+1).append('\t').append(n.tick()).append('\t')
            .append(n.duration()).append('\t').append(n.lyric()).append('\n');
        String sourceRows = original.stream().map(Note::row).collect(Collectors.joining("\n"));
        String token = previewToken(args, source+"\n"+id+"\n"+body+sourceRows);
        boolean preview = !Boolean.FALSE.equals(args.get("dry_run"));
        String reply = request(id, preview ? "checkrhythm" : "rhythm", body.toString());
        if (!reply.equals((preview ? "ready=" : "verified=")+plan.size()))
            throw new IOException("Unexpected rhythm response. Check SV2 before retrying.");
        if (!preview && !SynthVRhythm.matchesAll(plan, notes(id, range)))
            throw new IOException("Rhythm verification failed. Check SV2 before retrying.");
        var result = new LinkedHashMap<String,Object>();
        result.put("session", id);
        result.put("source_session", source);
        result.put("dry_run", preview);
        result.put("sync_rhythm", true);
        result.put("original_count", target.size());
        result.put("note_count", plan.size());
        result.put("added", plan.size()-target.size());
        result.put("changed", plan.stream().filter(n -> !n.matches(target.get(n.index()))).count());
        result.put("lyrics", plan.stream().map(SynthVRhythm::lyric).toList());
        result.put("notes", plan.stream().map(n -> n.data(target.getFirst().quarter())).toList());
        result.put("verified", !preview);
        if (preview) result.put("preview_token", token);
        return result;
    }

    private Map<String,Object> retake(Map<String,Object> args, String id, String range,
                                      List<Note> notes) throws Exception {
        String mode = args.containsKey("mode") ? required(args, "mode") : "all";
        if (!List.of("pitch","timing","timbre","all").contains(mode))
            throw new IllegalArgumentException("Invalid retake mode");
        int first = 0, count = notes.size();
        switch (required(args, "scope")) {
            case "single" -> {
                if (args.containsKey("note_index")) {
                    if (!(args.get("note_index") instanceof Number n) || n.doubleValue()!=n.intValue()
                        || n.intValue()<0 || n.intValue()>=count)
                        throw new IllegalArgumentException("Invalid note_index");
                    first = n.intValue();
                } else if (count!=1) throw new IllegalArgumentException("Specify note_index or narrow the range");
                count = 1;
            }
            case "range" -> {
                if (args.containsKey("note_index")) throw new IllegalArgumentException("note_index is single only");
            }
            default -> throw new IllegalArgumentException("Invalid scope");
        }
        var selected = notes.subList(first, first+count);
        var body = new StringBuilder(range).append(mode).append(' ').append(first).append(' ').append(count).append('\n');
        for (var note : notes) body.append(note.row()).append('\n');
        String token = previewToken(args, id+"\n"+args.get("scope")+"\n"+body);
        boolean preview = !Boolean.FALSE.equals(args.get("dry_run"));
        String reply = request(id, preview ? "checkretake" : "retake", body.toString());
        var result = new LinkedHashMap<String,Object>();
        result.put("session", id);
        result.put("dry_run", preview);
        result.put("mode", mode);
        result.put("first_note_index", first);
        result.put("note_count", count);
        result.put("notes", selected.stream().map(Note::data).toList());
        if (preview) {
            if (!reply.equals("ready="+count)) throw new IOException("Unexpected retake preview response");
            result.put("preview_token", token);
        } else {
            if (!reply.matches("generated=[0-9]+(,[0-9]+)*"))
                throw new IOException("Unexpected retake result. Check SV2 before retrying.");
            var ids = java.util.Arrays.stream(reply.substring(10).split(",")).map(Long::valueOf).toList();
            if (ids.size()!=count) throw new IOException("Incomplete retake result. Check SV2 before retrying.");
            result.put("take_ids", ids);
            result.put("generation_verified", true);
            result.put("activation_requested", true);
        }
        return result;
    }

    private static BigDecimal beat(Object value) {
        if (!(value instanceof Number n) || !(n.doubleValue()>=0 && n.doubleValue()<1000000))
            throw new IllegalArgumentException("Invalid beat");
        return BigDecimal.valueOf(n.doubleValue());
    }

    record Note(long tick, long duration, int pitch, String lyric, long quarter, String row) {
        Map<String,Object> data() {
            return Map.of("start_beat", (double) tick/quarter, "duration_beats", (double) duration/quarter,
                "pitch", pitch, "lyrics", lyric);
        }
    }

    static List<String> align(List<Note> source, List<Note> target, boolean merge) {
        var result = new ArrayList<String>();
        for (var n : source) {
            int next = result.size();
            if (next<target.size() && n.tick()==target.get(next).tick()) {
                result.add(n.lyric());
            } else if (merge && next>0 && (next==target.size() || n.tick()<target.get(next).tick())) {
                result.set(next-1, result.get(next-1)+n.lyric());
            } else {
                throw new IllegalArgumentException("Onset mismatch at beat "+(double)n.tick()/n.quarter());
            }
        }
        if (result.size()!=target.size()) throw new IllegalArgumentException("Missing source notes");
        return result;
    }

    private List<Note> notes(String id, String range) throws Exception {
        String[] lines = request(id,"notes",range).split("\n");
        String[] header = lines[0].split(" ");
        long quarter = Long.parseLong(header[1]);
        if (lines.length!=Integer.parseInt(header[0])+2 || !lines[lines.length-1].equals("END"))
            throw new IOException("Incomplete SV2 response");
        var result = new ArrayList<Note>();
        for (int i=1;i<lines.length-1;i++) {
            var fields = lines[i].split("\t",-1);
            if (fields.length!=7) throw new IOException("Invalid SV2 note");
            result.add(new Note(Long.parseLong(fields[2]), Long.parseLong(fields[3]),
                Integer.parseInt(fields[4]), fields[6], quarter, lines[i]));
        }
        return result;
    }

    static String resolve(Map<String,Object> args, String idKey, String trackKey, List<Map<String,Object>> mapping) {
        if (args.containsKey(idKey) == args.containsKey(trackKey))
            throw new IllegalArgumentException("Supply exactly one of "+idKey+" or "+trackKey);
        if (args.containsKey(idKey)) return String.valueOf(args.get(idKey));
        String name = required(args, trackKey);
        var hits = mapping.stream().filter(row -> name.equals(row.get("track_name"))
            && "bound".equals(row.get("status"))).toList();
        if (hits.size()!=1) throw new IllegalArgumentException("No unique binding for "+name);
        return (String) hits.getFirst().get("session");
    }

    static List<Map<String,Object>> describe(Map<String,String> sessions, List<SynthVTrack> tracks) {
        List<Map<String,Object>> result = new ArrayList<>();
        sessions.forEach((id, uuid) -> {
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("session", id);
            String status;
            if (uuid.isEmpty()) status = "upgrade_required";
            else if (uuid.equals("-")) status = "unbound";
            else {
                row.put("channel_id", uuid);
                var matches = tracks.stream().filter(t -> uuid.equals(t.uuid())).toList();
                if (java.util.Collections.frequency(sessions.values(), uuid)>1) status = "duplicate";
                else if (matches.isEmpty()) status = "missing";
                else if (matches.size()!=1 || matches.getFirst().devices()!=1) status = "ambiguous";
                else {
                    var t = matches.getFirst();
                    row.put("track_name", t.name());
                    row.put("list_tracks_index", t.index());
                    status = tracks.stream().filter(x -> t.name().equals(x.name())).count()==1 ? "bound" : "ambiguous";
                }
            }
            row.put("status", status);
            result.add(row);
        });
        return result;
    }

    private static String required(Map<String,Object> args, String key) {
        if (!(args.get(key) instanceof String s) || s.isBlank()) throw new IllegalArgumentException("Missing "+key);
        return s;
    }

    private Map<String,Object> bind(Map<String,Object> args) throws Exception {
        String project = required(args,"project_name");
        String name = required(args,"track_name");
        String id = required(args,"session");
        var receivers = sessions();
        String old = receivers.get(id);
        if (old==null || old.isEmpty()) throw new IllegalArgumentException("Start the updated receiver first");
        var matches = tracks.apply(project).stream().filter(t -> name.equals(t.name())).toList();
        if (matches.size()!=1 || matches.getFirst().devices()!=1)
            throw new IllegalArgumentException("Expected a unique track with one SV2 device");
        String uuid = matches.getFirst().uuid();
        if (!UUID.fromString(uuid).toString().equalsIgnoreCase(uuid))
            throw new IllegalArgumentException("Invalid Bitwig channel UUID");
        if (receivers.entrySet().stream().anyMatch(e -> !id.equals(e.getKey()) && uuid.equals(e.getValue())))
            throw new IllegalArgumentException("Another session already claims this channel");
        if (!old.equals("-") && !old.equals(uuid) && !Boolean.TRUE.equals(args.get("replace")))
            throw new IllegalArgumentException("Already bound. Confirm the destination before using replace");
        boolean preview = !Boolean.FALSE.equals(args.get("dry_run"));
        if (!preview && !request(id,"bind",old+"\n"+uuid+"\n").equals(uuid))
            throw new IOException("Unexpected binding response");
        return Map.of("track_name", name, "channel_id", uuid, "session", id, "dry_run", preview,
            "previous", old, "verified", !preview);
    }

    // Closed hosts leave mailbox files. Check distinct sessions concurrently so a
    // project reload doesn't add a full timeout per old instance to each lookup.
    private Map<String,String> sessions() throws Exception {
        Map<String,String> live = new LinkedHashMap<>();
        if (!Files.isDirectory(root)) return live;
        try (var files = Files.list(root); var pool = Executors.newFixedThreadPool(16)) {
            Map<String,Future<String>> pending = new LinkedHashMap<>();
            for (var f : files.filter(p -> p.getFileName().toString().matches(ID+"[.]ready")).toList()) {
                String id = f.getFileName().toString().substring(0,32);
                if (!Files.readString(f).strip().equals(id+" v2")) continue;
                pending.put(id, pool.submit(() -> {
                    try {
                        String result = request(id, "ping", "");
                        if (!result.startsWith("groups=")) return null;
                        int pos = result.indexOf(" channel=");
                        return pos<0 ? "" : result.substring(pos+9);
                    } catch (java.net.SocketTimeoutException expired) { return null; }
                }));
            }
            for (var item : pending.entrySet()) {
                String uuid = item.getValue().get();
                if (uuid!=null) live.put(item.getKey(),uuid);
            }
        }
        return live;
    }

    // Serialize with the Python CLI's POSIX lockf. Do not run on Bitwig's controller thread.
    private String request(String id, String action, String body) throws Exception {
        if (!id.matches(ID) || !Files.readString(root.resolve(id+".ready")).strip().equals(id+" v2"))
            throw new IllegalArgumentException("Expected a live v2 receiver id");
        Path pending = root.resolve(id+".request"), reply = root.resolve(id+".reply");
        try (var file = FileChannel.open(root.resolve(id+".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = file.tryLock()) {
            if (lock==null) throw new IOException("Receiver busy");
            String key = UUID.randomUUID().toString().replace("-","");
            String data = key+" "+action+" "+(Instant.now().getEpochSecond()+3)+"\n"+body;
            if (data.getBytes(StandardCharsets.UTF_8).length>131072) throw new IllegalArgumentException("Range too large");
            Path temp = Files.createTempFile(root, id, ".tmp");
            try {
                Files.writeString(temp, data);
                Files.move(temp, pending, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                long deadline = System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(action.equals("ping") ? 900 : 4000);
                while (System.nanoTime()<deadline) {
                    Thread.sleep(40);
                    if (!Files.exists(reply)) continue;
                    String response = Files.readString(reply);
                    if (!response.startsWith(key+" ") || !response.endsWith("\n")) continue;
                    String[] parts = response.substring(0,response.length()-1).split(" ",3);
                    if (!parts[1].equals("OK")) throw new IOException(parts[2]);
                    if ((!action.equals("notes") && !action.equals("tuning")) || parts[2].endsWith("\nEND")) return parts[2];
                }
                throw new java.net.SocketTimeoutException("No reply. Check SV2 before retrying.");
            } finally {
                Files.deleteIfExists(temp);
                Files.deleteIfExists(pending);
                Files.deleteIfExists(reply);
            }
        }
    }
}
