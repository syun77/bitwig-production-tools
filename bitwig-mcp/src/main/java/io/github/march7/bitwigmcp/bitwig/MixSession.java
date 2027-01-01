package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.*;
import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import java.nio.file.*;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixModel.State;

public final class MixSession {
    private final MixModel model;
    private final BitwigApiFacade api;
    private final BitwigArrangementReader reader;
    private final BitwigPresetExport presets;

    public MixSession(BitwigArrangementReader reader,BitwigApiFacade api,BitwigPresetExport presets) {
        this.model=new MixModel(reader,api);
        this.reader=reader;
        this.api=api;
        this.presets=presets;
    }

    static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,"mix",message);
    }
    static void require(boolean ok,String message) { if(!ok) throw invalid(message); }
    static boolean close(double x,double y) { return Math.abs(x-y)<1e-5; }
    static String text(Map<String,Object> args,String key) {
        if(args.get(key) instanceof String s && !s.isBlank()) return s;
        throw invalid("Expected "+key);
    }
    static double number(Object x) {
        if(x instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
        throw invalid("Expected finite number");
    }
    static int index(Object x) {
        if(x instanceof Integer i && i>=0) return i;
        throw invalid("Expected nonnegative integer");
    }
    static boolean flag(Map<String,Object> args,String key,boolean fallback) {
        if(args.getOrDefault(key,fallback) instanceof Boolean b) return b;
        throw invalid("Expected boolean "+key);
    }
    static List<Integer> tracks(Map<String,Object> args) {
        if(!(args.get("tracks") instanceof List<?> list) || list.isEmpty() || list.size()>32)
            throw invalid("Expected 1 to 32 tracks");
        var result=list.stream().map(MixSession::index).toList();
        require(new HashSet<>(result).size()==result.size(),"Duplicate track");
        return result;
    }
    private void guard(String project) {
        require(project.equals(api.getProjectName()) && api.isAudioEngineActive() && !api.synthWriteBlocked(),
            "Check project, activate audio and stop playback, recording and automation writing");
    }
    private record Snapshot(String project,Map<Integer,State> states,double beat) {}
    private record Plan(Snapshot before,Map<Integer,Map<String,Double>> changes,Double beat,long created) {}
    private final Map<String,Snapshot> snapshots=new LinkedHashMap<>();
    private final Map<String,Plan> plans=new LinkedHashMap<>(), receipts=new LinkedHashMap<>();
    private static <T> String save(Map<String,T> entries,T value) {
        if(entries.size()>=64) entries.remove(entries.keySet().iterator().next());
        String id=UUID.randomUUID().toString();
        entries.put(id,value);
        return id;
    }
    private static <T> T known(Map<String,T> entries,String id) {
        T value=entries.get(id);
        require(value!=null,"Unknown or expired handle");
        return value;
    }
    private double position() { return number(api.getTransportStatus().get("current_beat")); }
    private State read(String project,int i,State expected) {
        return read(project,i,expected,false);
    }
    private State read(String project,int i,State expected,boolean analysis) {
        var state=analysis ? model.access(project,i,expected,Map.of(),false,true)
            : model.access(project,i,expected,Map.of(),false);
        var values=new LinkedHashMap<>(state.values());
        values.putAll(api.mixSwitches(project,i,state.name(),Map.of()));
        return new State(state.name(),state.objects(),state.deviceNames(),values,state.automation());
    }
    private Snapshot capture(String project,List<Integer> indices) {
        return capture(project,indices,false);
    }
    private Snapshot capture(String project,List<Integer> indices,boolean analysis) {
        guard(project);
        var map=new LinkedHashMap<Integer,State>();
        for(int i:indices) map.put(i,read(project,i,null,analysis));
        return new Snapshot(project,map,position());
    }
    private Map<String,Object> snapshot(String project,List<Integer> indices) {
        var snap=capture(project,indices);
        var rows=new ArrayList<Map<String,Object>>();
        snap.states.forEach((i,s)->rows.add(Map.of("track_index",i,"name",s.name(),"devices",s.deviceNames(),"values",s.values())));
        return Map.of("snapshot_id",save(snapshots,snap),"tracks",rows,"beat",snap.beat);
    }

    static Map<Integer,Map<String,Double>> parse(Object input) {
        if(!(input instanceof List<?> rows) || rows.isEmpty() || rows.size()>32) throw invalid("Expected 1..32 edits");
        var result=new LinkedHashMap<Integer,Map<String,Double>>();
        for(Object item:rows) {
            if(!(item instanceof Map<?,?> row) || !row.keySet().equals(Set.of("track_index","values"))
                || !(row.get("values") instanceof Map<?,?> values) || values.isEmpty()) throw invalid("Expected track_index and values");
            var edits=result.computeIfAbsent(index(row.get("track_index")),k->new LinkedHashMap<>());
            values.forEach((key,x)->{
                require(key instanceof String && !edits.containsKey(key),"Duplicate or invalid parameter");
                edits.put((String)key,number(x));
            });
        }
        return result;
    }
    private static Map<String,Double> switches(Map<String,Double> edits,boolean include) {
        var copy=new LinkedHashMap<>(edits);
        copy.keySet().removeIf(k->Set.of("arm","solo").contains(k)!=include);
        return copy;
    }
    private void validate(Snapshot snap,Map<Integer,Map<String,Double>> changes) {
        guard(snap.project);
        changes.forEach((i,edits)->{
            var state=snap.states.get(i);
            var current=read(snap.project,i,state);
            for(var key:edits.keySet()) {
                require(current.values().containsKey(key) && state.values().containsKey(key) &&
                    close(current.values().get(key),state.values().get(key)),"Unknown or changed control: "+key);
            }
            for(double value:switches(edits,true).values()) require(value==0 || value==1,"Switch must be 0 or 1");
            model.access(snap.project,i,state,switches(edits,false),false);
        });
    }
    private Map<String,Object> preview(Snapshot before,Map<Integer,Map<String,Double>> changes,Double beat) {
        validate(before,changes);
        var rows=new ArrayList<Map<String,Object>>();
        changes.forEach((i,edits)->edits.forEach((k,v)->rows.add(Map.of("track_index",i,"key",k,
            "from",before.states.get(i).values().get(k),"to",v))));
        var result=new LinkedHashMap<String,Object>();
        result.put("changes",rows);
        if(beat!=null) result.put("restore_beat",beat);
        if(rows.isEmpty() && beat==null) return Map.of("status","unchanged");
        result.put("plan_id",save(plans,new Plan(before,changes,beat,System.nanoTime())));
        return result;
    }
    private Map<String,Object> restore(Snapshot saved) {
        var current=capture(saved.project,new ArrayList<>(saved.states.keySet()));
        var changes=new LinkedHashMap<Integer,Map<String,Double>>();
        saved.states.forEach((i,s)->{
            State now=current.states.get(i);
            s.check(now);
            var edits=new LinkedHashMap<String,Double>();
            s.values().forEach((key,x)->{
                require(now.values().containsKey(key),"Missing control: "+key);
                if(!close(now.values().get(key),x)) edits.put(key,x);
            });
            if(!edits.isEmpty()) changes.put(i,edits);
        });
        return preview(current,changes,close(saved.beat,current.beat)?null:saved.beat);
    }
    private void seek(String project,double beat) {
        api.changeTransport(new TransportChange(project,new TransportChange.Seek(beat)));
        for(int i=0;i<30;i++) {
            if(close(position(),beat)) return;
            pause();
        }
        throw invalid("Seek verification failed");
    }
    private static void pause() {
        try { Thread.sleep(30); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); throw invalid("Interrupted"); }
    }
    private void write(String project,int i,State state,Map<String,Double> edits) {
        guard(project);
        model.access(project,i,state,switches(edits,false),true);
        var flags=switches(edits,true);
        if(!flags.isEmpty()) api.mixSwitches(project,i,state.name(),flags);
        for(int retry=0;retry<20;retry++) {
            var now=read(project,i,state);
            if(edits.entrySet().stream().allMatch(e->close(now.values().getOrDefault(e.getKey(),Double.NaN),e.getValue()))) return;
            pause();
        }
        throw invalid("Track "+i+" readback mismatch");
    }
    static Map<String,Double> reverse(Map<String,Double> before,Map<String,Double> edits,
            Map<String,Double> actual,List<String> conflicts,int track) {
        var restore=new LinkedHashMap<String,Double>();
        edits.forEach((key,value)->{
            double x=actual.getOrDefault(key,Double.NaN);
            if(close(x,before.get(key))) return;
            if(close(x,value)) restore.put(key,before.get(key));
            else conflicts.add(track+"/"+key);
        });
        return restore;
    }
    private Map<String,Object> revert(String id) {
        var plan=known(receipts,id);
        var snap=plan.before;
        guard(snap.project);
        var failures=new ArrayList<String>();
        var indices=new ArrayList<>(plan.changes.keySet());
        Collections.reverse(indices);
        for(int i:indices) try {
            var old=snap.states.get(i);
            var now=read(snap.project,i,old);
            var restore=reverse(old.values(),plan.changes.get(i),now.values(),failures,i);
            if(!restore.isEmpty()) write(snap.project,i,now,restore);
        } catch(RuntimeException e) { failures.add(i+" "+e.getMessage()); }
        if(plan.beat!=null) try {
            if(close(position(),plan.beat)) seek(snap.project,snap.beat);
            else if(!close(position(),snap.beat)) failures.add("beat changed");
        } catch(RuntimeException e) { failures.add("beat "+e.getMessage()); }
        if(failures.isEmpty()) receipts.remove(id);
        return Map.of("status",failures.isEmpty()?"restored":"rollback_incomplete","unrestored",failures,"change_id",id);
    }
    private Map<String,Object> apply(String id) {
        var plan=known(plans,id);
        require(System.nanoTime()-plan.created<300_000_000_000L,"Plan expired");
        var snap=plan.before;
        validate(snap,plan.changes);
        if(plan.beat!=null) require(close(position(),snap.beat),"Playhead changed");
        plans.remove(id);
        var sent=new LinkedHashMap<Integer,Map<String,Double>>();
        String change=save(receipts,new Plan(snap,sent,plan.beat,plan.created));
        try {
            plan.changes.forEach((i,edits)->{
                sent.put(i,edits);
                write(snap.project,i,snap.states.get(i),edits);
            });
            if(plan.beat!=null) seek(snap.project,plan.beat);
            return Map.of("status","verified","change_id",change);
        } catch(RuntimeException e) {
            var out=new LinkedHashMap<String,Object>();
            out.put("change_id",change);
            out.put("error",e.toString());
            try {
                out.putAll(revert(change));
                if("restored".equals(out.get("status"))) out.put("status","rolled_back");
            }
            catch(RuntimeException blocked) { out.put("status","rollback_incomplete"); out.put("reason",blocked.toString()); }
            return out;
        }
    }

    private Map<String,Object> compare(Map<String,Object> args,double start,double end) throws Exception {
        String id=text(args,"plan_id");
        Plan plan=known(plans,id);
        String project=plan.before.project;
        validate(plan.before,plan.changes);
        Path dir=Path.of(text(args,"output_directory"));
        require(dir.isAbsolute() && Files.isDirectory(dir),"Expected existing absolute directory");
        Path a=dir.resolve("A.wav"), b=dir.resolve("B.wav");
        require(Files.notExists(a) && Files.notExists(b),"A.wav and B.wav must be new");
        reader.exportAudio(new AudioExportRequest(project,false,a,start,end));
        var result=apply(id);
        if(!"verified".equals(result.get("status"))) return result;
        var out=new LinkedHashMap<String,Object>(result);
        out.put("a",a.toString());
        try {
            reader.exportAudio(new AudioExportRequest(project,false,b,start,end));
            out.put("b",b.toString());
        } catch(RuntimeException failure) { out.put("render_error",failure.toString()); }
        finally {
            try { out.putAll(revert((String)result.get("change_id"))); }
            catch(RuntimeException failure) { out.put("status","rollback_incomplete"); out.put("reason",failure.toString()); }
        }
        return out;
    }
    static List<Map<String,Object>> conflicts(Map<Integer,Map<String,Object>> audio) {
        var rows=new ArrayList<Map<String,Object>>();
        for(int i:audio.keySet()) for(int j:audio.keySet()) if(i<j) {
            var a=(List<?>)audio.get(i).get("band_energy_ratios");
            var b=(List<?>)audio.get(j).get("band_energy_ratios");
            double overlap=0,highest=0;
            int band=0;
            for(int k=0;k<4;k++) {
                double x=Math.min(number(a.get(k)),number(b.get(k)));
                overlap+=x;
                if(x>highest) { highest=x; band=k; }
            }
            if(overlap>=.55 && highest>=.25)
                rows.add(Map.of("tracks",List.of(i,j),"overlap",overlap,
                    "strongest_band",List.of("20-180 Hz","180-800 Hz","800-3500 Hz","3500 Hz+").get(band)));
        }
        return rows;
    }

    static double gain(double target,double loudness,double peak,double fader) {
        double change=Math.clamp(target-loudness,-12,6);
        return Math.clamp(fader+Math.min(change,-1-peak),-100,6);
    }

    private Map<String,Object> mix(String project,List<Integer> indices,double start,double end,Double commonTarget,Map<Integer,Composition.Role> roles,boolean partial) throws Exception {
        Snapshot snap=capture(project,indices,true);
        var failures=new LinkedHashMap<Integer,String>();
        var audio=new LinkedHashMap<Integer,Map<String,Object>>();
        var edits=new LinkedHashMap<Integer,Map<String,Double>>();
        Path dir=Path.of(System.getProperty("java.io.tmpdir"));
        for(int i:indices) {
            State state=snap.states.get(i);
            Path wav=dir.resolve("bitwig-mix-"+UUID.randomUUID()+".wav");
            boolean rendered=false;
            try {
                guard(project);
                reader.renderTrack(new AudioExportRequest(project,false,wav,start,end),i,state.name());
                rendered=true;
                var metrics=new LinkedHashMap<>(SampleAudio.measure(wav));
                metrics.put("track_name",state.name());
                guard(project);
                state.checkAnalysis(i,read(project,i,state,true));
                audio.put(i,metrics);
                Double target=commonTarget;
                if(roles.containsKey(i)) {
                    target=roles.get(i).target();
                    metrics.put("role",roles.get(i).name());
                    metrics.put("target_lufs",target);
                    metrics.put("balance_status","unmeasurable_or_fader_out_of_range");
                }
                if(target!=null && metrics.get("integrated_lufs") instanceof Number measured &&
                    state.values().containsKey("volume_db")) {
                    double volume=state.values().get("volume_db");
                    if(volume< -100 || volume>6) continue;
                    double to=gain(target,measured.doubleValue(),number(metrics.get("peak_dbfs")),volume);
                    if(!roles.isEmpty()) {
                        double predicted=measured.doubleValue()+to-volume;
                        metrics.put("predicted_lufs",predicted);
                        metrics.put("balance_status",close(predicted,target)?"target":"gain_limited");
                    }
                    if(!close(to,volume)) edits.put(i,Map.of("volume_db",to));
                }
            } catch (BitwigApiException | java.io.IOException failure) {
                if (!partial || Thread.currentThread().isInterrupted()) throw failure;
                guard(project);
                failures.put(i,Objects.toString(failure.getMessage(),failure.getClass().getSimpleName()));
            } finally { if(rendered) Files.deleteIfExists(wav); }
        }

        var out=new LinkedHashMap<String,Object>();
        if (partial) {
            out.put("status",failures.isEmpty() ? "complete" : audio.isEmpty() ? "failed" : "partial");
            out.put("failures",failures);
            out.put("retry_tracks",List.copyOf(failures.keySet()));
        }
        out.put("tracks",audio);
        out.put("possible_masking",conflicts(audio));
        if(commonTarget!=null || !roles.isEmpty()) out.putAll(preview(snap,edits,null));
        return out;
    }

    private Map<String,Object> chain(Map<String,Object> args,boolean restore) throws Exception {
        String project=text(args,"project_name");
        int track=index(args.get("track_index"));
        guard(project);
        Path dir=Path.of(text(args,"directory"));
        require(dir.isAbsolute(),"Absolute directory required");
        if(restore) return presets.restoreChain(project,track,dir,api);
        State state=read(project,track,null);
        int count=state.objects().size()-2;
        require(count>0 && count<=64,"Expected 1..64 devices");
        Files.createDirectory(dir);
        for(int i=0;i<count;i++) {
            guard(project);
            state.check(read(project,track,state));
            presets.saveDevice(project,track,i,dir.resolve("%03d.bwpreset".formatted(i)));
        }
        require(state.values().equals(read(project,track,state).values()),"Settings changed during capture");
        var manifest=new ArrayList<BitwigPresetExport.ChainEntry>();
        for(int i=0;i<count;i++) manifest.add(new BitwigPresetExport.ChainEntry(state.deviceNames().get(i),
            state.values().get("device/"+i+"/enabled")==1));
        Files.writeString(dir.resolve("chain.json"),tools.jackson.databind.json.JsonMapper.shared()
            .writeValueAsString(manifest),StandardOpenOption.CREATE_NEW);
        return Map.of("directory",dir.toString(),"devices",count,"track_name",state.name());
    }

    private Map<String,Object> initialize(Map<String,Object> args) {
        String project=text(args,"project_name");
        int track=index(args.get("track_index")), device=index(args.getOrDefault("device_index",0));
        var profile=SynthProfile.parse(args);
        var snap=capture(project,List.of(track));
        State state=snap.states.get(track);
        var edits=new LinkedHashMap<String,Double>();
        var unavailable=new ArrayList<String>();
        var labels=new LinkedHashMap<String,String>();
        var synth=reader.readProject("synth_initialize",(doc,n,g)->{
            var scan=SynthParameters.readExternal(doc,g,project,track,device,"synth_initialize",null);
            require(state.objects().get(0).refersTo(scan.project()) && state.objects().get(1).refersTo(scan.track())
                && state.objects().get(device+2).refersTo(scan.device()),"Device changed during inspection");
            require(DeviceReadiness.mapped(new SynthEdits.Address(project,track,device),scan),"Wait for synth controls");
            var product=SynthProfile.identify(scan);
            profile.controls(product).forEach((label,x)->{
                String path=scan.uniquePath(label);
                if(path==null) { unavailable.add(label); return; }
                String key="device/"+device+"/"+path;
                require(state.values().containsKey(key) && close(state.values().get(key),scan.raw().get(path).value()),
                    "Control changed during inspection: "+label);
                if(!close(state.values().get(key),x)) { edits.put(key,x); labels.put(key,label); }
            });
            return product;
        });
        var result=new LinkedHashMap<>(preview(snap,Map.of(track,edits),null));
        boolean dry=flag(args,"dry_run",true);
        result.put("synth",synth.name());
        result.put("profile",profile.role());
        result.put("dry_run",dry);
        result.put("unavailable",unavailable);
        result.put("labels",labels);
        if(!dry && result.remove("plan_id") instanceof String plan) result.putAll(apply(plan));
        return result;
    }

    public synchronized Map<String,Object> run(String op,Map<String,Object> args) {
        try {
            return switch(op) {
                case "synth_initialize" -> initialize(args);
                case "track_snapshot" -> snapshot(text(args,"project_name"),tracks(args));
                case "track_restore" -> restore(known(snapshots,text(args,"snapshot_id")));
                case "batch_plan" -> {
                    var edits=parse(args.get("changes"));
                    yield preview(capture(text(args,"project_name"),new ArrayList<>(edits.keySet())),edits,null);
                }
                case "batch_apply" -> apply(text(args,"plan_id"));
                case "batch_revert" -> revert(text(args,"change_id"));
                case "device_chain_save","device_chain_restore" -> chain(args,op.endsWith("restore"));
                case "sidechain_configure" -> {
                    String project=text(args,"project_name");
                    guard(project);
                    boolean clear=flag(args,"disconnect",false);
                    require(clear!=args.containsKey("source_track_index"),"Provide source_track_index or disconnect=true");
                    yield model.sidechain(project,index(args.get("track_index")),index(args.get("device_index")),
                        clear?-1:index(args.get("source_track_index")),flag(args,"pre_fader",true),clear,flag(args,"dry_run",true));
                }
                case "spectrum_analyze","stereo_analyze" -> {
                    Path path=Path.of(text(args,"wav_path"));
                    require(path.isAbsolute() && Files.isRegularFile(path),"Expected local WAV");
                    yield SampleAudio.measure(path);
                }
                case "mix_analyze","mix_balance","mix_auto_balance","batch_ab" -> {
                    double start=number(args.get("start_beat")),end=number(args.get("end_beat"));
                    require(start>=0 && start<end,"Expected increasing beat range");
                    if(op.equals("batch_ab")) yield compare(args,start,end);
                    if(op.equals("mix_auto_balance")) {
                        var roles=Composition.roles(args);
                        yield mix(text(args,"project_name"),new ArrayList<>(roles.keySet()),start,end,null,roles,false);
                    }
                    double target=number(args.getOrDefault("target_lufs",-20));
                    require(target>=-60 && target<=-6,"Expected -60..-6 LUFS");
                    yield mix(text(args,"project_name"),tracks(args),start,end,op.equals("mix_balance")?target:null,Map.of(),
                        op.equals("mix_analyze") && flag(args,"allow_partial",false));
                }
                default -> throw invalid("Unknown operation");
            };
        } catch(BitwigApiException e) { throw e; }
        catch(Exception e) { throw invalid(op+" failed: "+e); }
    }
}
