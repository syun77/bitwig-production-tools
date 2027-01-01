package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import java.nio.file.*;
import java.io.IOException;
import java.util.concurrent.*;
import io.github.march7.bitwigmcp.common.data.*;
import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;

public final class Production {
    final BitwigArrangementReader reader;
    final BitwigApiFacade api;
    final PresetIndex presets;
    final MixModel model;
    final BitwigPresetExport exporter;
    final Map<String,Job> jobs=new LinkedHashMap<>();
    final Map<CacheKey,Path> cache=new LinkedHashMap<>();
    record CacheKey(String project,String version,int track,double start,double end,Object tempo,Object clips,Object audio,Object settings) {}
    public Production(BitwigArrangementReader reader,BitwigApiFacade api,PresetIndex presets) {
        this(reader,api,presets,new BitwigPresetExport(reader));
    }
    public Production(BitwigArrangementReader reader,BitwigApiFacade api,PresetIndex presets,BitwigPresetExport exporter) {
        this.exporter=exporter;
        this.reader=reader;
        this.api=api;
        this.presets=presets;
        model=new MixModel(reader,api);
    }
    static final class Job {
        final String id=UUID.randomUUID().toString();
        volatile String state="queued";
        volatile int done,total;
        volatile boolean cancel;
        volatile Map<String,Object> result=Map.of();
        void check() { if(cancel) throw new CancellationException(); }
        Map<String,Object> status() {
            return Map.of("job_id",id,"status",state,"completed",done,"total",total,"result",result);
        }
    }
    public Map<String,Object> run(String op,Map<String,Object> a) {
        if(op.startsWith("job_")) synchronized(jobs) {
            var job=jobs.get(text(a,"job_id"));
            require(job!=null,"Unknown or expired job");
            if(op.equals("job_cancel")) job.cancel=true;
            return job.status();
        }
        Job job=new Job();
        if(flag(a,"background",false)) {
            synchronized(jobs) {
                if(jobs.size()>=64) jobs.values().removeIf(j->!Set.of("queued","running").contains(j.state));
                require(jobs.size()<64,"Queue full");
                jobs.put(job.id,job);
            }
            Thread.ofPlatform().daemon().name("Bitwig production "+job.id).start(()->{
                try {
                    job.result=execute(op,a,job);
                    job.done=job.total;
                    job.state="completed";
                } catch(CancellationException e) { job.state="cancelled"; }
                catch(Exception e) { job.result=Map.of("error",e.toString()); job.state="failed"; }
            });
            return job.status();
        }
        try { return execute(op,a,job); }
        catch(BitwigApiException e) { throw new BitwigApiException(e.getErrorCode(),op,e.getMessage(),e); }
        catch(Exception e) { throw new BitwigApiException(ErrorCode.OPERATION_FAILED,op,e.toString(),e); }
    }
    static List<Integer> indices(Map<String,Object> a,String key) {
        var list=((List<?>)a.get(key)).stream().map(MixSession::index).toList();
        require(!list.isEmpty() && list.size()<=128 && list.stream().distinct().count()==list.size(),"Expected 1..128 unique tracks");
        return list;
    }
    private synchronized Map<String,Object> execute(String op,Map<String,Object> a,Job j) throws Exception {
        j.check();
        j.state="running";
        j.total=1;
        if(op.equals("production_template")) return TrackSetup.template(text(a,"genre"));
        if(op.equals("reference_compare")) return SectionComparison.compare(a,j);
        if(op.equals("mix_analyze_masking")) return Masking.run(this,a,j);
        if(op.equals("synth_validate_sound")) return SynthSound.run(this,a);
        if(op.equals("synth_bank_capture") || op.equals("synth_bank_restore"))
            return new LiveSynthBank(this,j).run(a,op.endsWith("restore"));
        if(op.startsWith("synth_bank_")) return new SynthBank(this,j).run(op,a);
        if(op.equals("midi_generate_drums")) return DrumPattern.generate(a);
        if(op.startsWith("midi_")) return Rhythm.run(op,a);
        if(op.equals("mix_compare_sections")) return SectionComparison.run(a,j);
        String name=text(a,"project_name");
        var project=new ProjectAssets(reader,name);
        boolean dry=flag(a,"dry_run",true);
        boolean offline=a.containsKey("wav_path")||op.equals("preset_recommend_audio")||op.startsWith("plugin_");
        if(!offline) api.productionPosition(name,null);
        switch(op) {
            case "sidechain_trigger": return SectionComposer.trigger(this,a);
            case "track_batch_create": return TrackSetup.run(this,a,j);
            case "arrangement_compose_sections": return SectionComposer.run(this,a);
            case "drum_pad_mixer": return MixerActions.drum(this,a);
            case "eq_set","effect_set": return MixerActions.effect(this,op,a);
            case "arrangement_map": return ArrangementMap.build(project,a);
            case "job_status","job_cancel": throw invalid("Unexpected dispatch");
            case "master_chain_list": return Map.of("devices",master(name));
            case "master_chain_create": return chain(name,a,dry);
            case "master_device_parameters": {
                var values=new LinkedHashMap<String,Object>();
                ((Map<?,?>)a.getOrDefault("values",Map.of())).forEach((k,v)->values.put((String)k,v));
                var result=new LinkedHashMap<>(NativeDeviceParameters.execute(reader,name,-1,index(a.get("device_index")),
                    values,flag(a,"display",false),dry));
                result.put("dry_run",dry);
                if(dry) result.put("requested",values);
                return result;
            }
            case "plugin_inspect","plugin_rescan": {
                String request=op.endsWith("rescan") && flag(a,"request_host",false)?api.productionAction(name,op):"local_inventory";
                var out=new LinkedHashMap<>(DeviceInventory.local().search((String)a.getOrDefault("query",""),null,0,1024,presets));
                out.put("scan",request);
                if(op.equals("plugin_inspect")) {
                    var metadata=new ArrayList<Map<String,Object>>();
                    for(Object item:(List<?>)out.get("devices")) {
                        var row=(Map<?,?>)item;
                        if(row.get("format").equals("clap") && metadata.size()<32)
                            metadata.add(DeviceInventory.bundleInfo(Path.of((String)row.get("path"))));
                    }
                    out.put("clap_bundles",metadata);
                }
                return out;
            }
            case "mix_snapshot": return MixVersions.run(project,api,a);
            case "arrangement_batch_replace": return BitwigArrangementMidi.replace(reader,api,a);
            case "arrangement_expand": return ArrangementExpand.run(reader,name,a);
            case "music_preview","mix_analyze_sections","master_finalize":
                return new StudioWorkflow(this, project, j).run(op,a);
            case "arrangement_fit_view": return Map.of("action",api.productionAction(name,op));
            case "arrangement_structure": return project.structure(a);
            case "arrangement_duplicate_section": return project.duplicate(a,api);
            case "arrangement_transpose": return BitwigArrangementMidi.transposeSection(reader,api,name,indices(a,"tracks"),
                number(a.get("start_beat")),number(a.get("end_beat")),MidiBatch.integer(a.get("semitones"),-127,127),dry);
            case "sidechain_auto_setup": return sidechains(name,a,dry);
            case "project_validate": return project.validate(a);
            case "project_save_version": {
                Path path=fresh(text(a,"output_path"));
                require(path.toString().endsWith(".bwproject") && path.getFileName().toString().length()>10,"Expected new .bwproject path");
                return dry?Map.of("dry_run",true,"output_path",path.toString()):reader.manageProjectFile(name,"save_as",path);
            }
            case "project_collect_samples": {
                Path dir=project.project(a).getParent().resolve("Samples-"+UUID.randomUUID());
                var info=project.validate(a);
                require(((List<?>)info.get("missing")).isEmpty(),"Resolve missing files before collection");
                return Map.of("dry_run",dry,"directory",dir.toString(),"references_rewritten",false,
                    "issues",info.get("issues"),"files",ProjectAssets.collect((Collection<?>)info.get("samples"),dir,dry));
            }
            case "render_cache_clear": {
                int count=0;
                var it=cache.entrySet().iterator();
                while(it.hasNext()) {
                    var entry=it.next();
                    if(!name.equals(entry.getKey().project())) continue;
                    discard(entry.getValue());
                    it.remove();
                    count++;
                }
                return Map.of("cleared",count);
            }
            case "preset_recommend_audio": return rank(a,j);
            case "render_batch","project_quality_check": return render(project,a,j,op.equals("project_quality_check"));
            case "master_ab": return compare(input(text(a,"wav_path")),input(text(a,"after_path")),fresh(text(a,"output_dir")));
            default: return processMaster(op,project,a,j);
        }
    }
    List<String> master(String name) {
        return reader.readProject("master_chain_list",(p,n,g)->{
            BitwigFm4.requireProject(p,name,"master_chain_list");
            var devices=asList(invoke(invoke(invoke(invoke(p,"getTrackGroup"),"masterTrack"),"deviceChain"),"getDevices"));
            var result=new ArrayList<String>();
            for(Object d:devices) {
                String title=Objects.toString(invoke(d,"getDisplayName"),"");
                // Unrenamed native devices can have an empty display name.
                result.add(title.isBlank()?String.valueOf(invoke(invoke(d,"getTarget"),"aG_")):title);
            }
            return result;
        });
    }
    private Map<String,Object> chain(String name,Map<String,Object> a,boolean dry) throws Exception {
        var before=master(name);
        var names=(List<?>)a.getOrDefault("devices",List.of("EQ+","Tool","Peak Limiter"));
        require(!names.isEmpty() && names.size()<=16,"Expected 1..16 effects");
        var inv=DeviceInventory.local();
        var entries=names.stream().map(x->inv.resolve((String)x,"bitwig")).toList();
        var expected=new ArrayList<>(before);
        if(!dry) for(var entry:entries) {
            require(master(name).equals(expected),"Master chain changed, inspect before retrying");
            api.appendMaster(name,UUID.fromString(entry.id()));
            expected.add(entry.name());
            for(int i=0;i<60 && !master(name).equals(expected);i++) Thread.sleep(50);
            require(master(name).equals(expected),"Insertion not confirmed. Check master_chain_list before retrying");
        }
        return Map.of("dry_run",dry,"before",before,"append",names,"devices",master(name));
    }
    private Map<String,Object> sidechains(String name,Map<String,Object> a,boolean dry) {
        int source=index(a.get("source_track_index"));
        boolean pre=flag(a,"pre_fader",true);
        var targets=Composition.rows(a,"targets",64);
        double threshold=option(a,"threshold_db",-22,-60,0), ratio=option(a,"ratio",4,1,20);
        boolean configure=!Collections.disjoint(a.keySet(),Set.of("attack_ms","release_ms","threshold_db","ratio"));
        var params=new LinkedHashMap<String,Object>();
        if(a.containsKey("attack_ms")) params.put("CONTENTS/ATTACK",option(a,"attack_ms",1,.1,100)+" ms");
        if(a.containsKey("release_ms")) params.put("CONTENTS/RELEASE",option(a,"release_ms",100,1,2000)+" ms");
        if(a.containsKey("threshold_db")) params.put("CONTENTS/HIGH_THRESHOLD",threshold);
        if(a.containsKey("ratio")) params.put("CONTENTS/HIGH_RATIO",1-1/ratio);
        var indices=new LinkedHashMap<Integer,Integer>();
        var dynamics=DeviceInventory.local().resolve("Dynamics","bitwig");
        model.access(name,source,null,Map.of(),false);
        for(var target:targets) {
            int i=index(target.get("track_index"));
            require(i!=source && !indices.containsKey(i),"Duplicate or self sidechain");
            model.access(name,i,null,Map.of(),false);
            int device=target.containsKey("device_index")?index(target.get("device_index")):-1;
            if(device>=0) {
                if(configure) NativeDeviceParameters.execute(reader,name,i,device,params,false,true,"Dynamics");
                var plan=model.sidechain(name,i,device,source,pre,false,true);
                require(!Boolean.TRUE.equals(plan.get("previously_connected")) || Boolean.TRUE.equals(plan.get("verified")),"Refusing to replace existing sidechain");
            }
            indices.put(i,device);
        }
        var result=new ArrayList<Map<String,Object>>();
        for(var e:indices.entrySet()) {
            int i=e.getKey(),device=e.getValue();
            if(!dry && device<0) {
                var added=api.insertAtCursor(name,i,"bitwig",dynamics.id(),dynamics.name(),false,false,reader::deviceChains,"sidechain_auto_setup");
                device=index(added.get("device_index"));
                var settings=new LinkedHashMap<>(params);
                settings.put("CONTENTS/HIGH_THRESHOLD",threshold);
                settings.put("CONTENTS/HIGH_RATIO",1-1/ratio);
                NativeDeviceParameters.execute(reader,name,i,device,settings,false,false,"Dynamics");
            }
            else if(!dry && configure) NativeDeviceParameters.execute(reader,name,i,device,params,false,false,"Dynamics");
            if(device<0) result.add(Map.of("track_index",i,"append","Dynamics","threshold_db",threshold,"ratio",ratio));
            else result.add(model.sidechain(name,i,device,source,pre,false,dry));
        }
        return Map.of("dry_run",dry,"source_track_index",source,"targets",result,"parameters",params);
    }
    static Path scratch() throws IOException {
        Path dir=Files.createTempDirectory("bw-production-");
        dir.toFile().deleteOnExit();
        Path wav=dir.resolve("render.wav");
        wav.toFile().deleteOnExit();
        return wav;
    }
    static void discard(Path wav) throws IOException {
        Files.deleteIfExists(wav);
        try { Files.deleteIfExists(wav.getParent()); }
        catch(DirectoryNotEmptyException pending) { /* Host export may still own a staging folder. */ }
    }
    void bounce(String project,double[] range,Path wav,Integer track,String name) throws InterruptedException {
        double beat=api.productionPosition(project,null);
        String selected=api.productionSelection(project,null);
        try {
            var req=new AudioExportRequest(project,false,wav,range[0],range[1]);
            if(track==null) reader.exportAudio(req);
            else reader.renderTrack(req,track,name);
        } finally {
            // setPosition is asynchronous. The next stem must not capture the render start.
            api.productionPosition(project,beat);
            api.productionSelection(project,selected);
            int stable=0;
            for(int attempt=1;attempt<=32 && stable<2;attempt++) {
                Thread.sleep(40);
                if(Math.abs(api.productionPosition(project,null)-beat)<1e-5) stable++;
                else {
                    stable=0;
                    if(attempt%8==0) api.productionPosition(project,beat);
                }
            }
            require(stable==2,"Could not confirm return to beat "+beat);
        }
    }
    private Map<String,Object> render(ProjectAssets project,Map<String,Object> a,Job j,boolean check) throws Exception {
        var indices=indices(a,"tracks");
        j.total=indices.size();
        var refresh=a.containsKey("refresh_tracks")?indices(a,"refresh_tracks"):List.of();
        require(indices.containsAll(refresh),"refresh_tracks must belong to tracks");
        double[] bounds=project.range(a);
        Path dir=a.containsKey("output_dir")?Files.createDirectory(fresh(text(a,"output_dir"))):null;
        var results=new ArrayList<Map<String,Object>>();
        for(int i:indices) {
            j.check();
            var state=model.access(project.name(),i,null,Map.of(),false);
            String version=(String)a.get("cache_key");
            CacheKey key=null;
            if(version!=null) {
                var summary=reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.SUMMARY,i,null,null,1));
                var notes=new ArrayList<ArrangementSnapshot>();
                for(var t:summary.tracks()) for(var c:t.clips()) {
                    var detail=reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,i,null,c.index(),65536));
                    require(!detail.truncated(),"Clip too large for cache");
                    notes.add(detail);
                }
                key=new CacheKey(project.name(),version,i,bounds[0],bounds[1],api.getTransportStatus().get("current_tempo"),
                    notes,reader.listArrangerAudio(i),List.of(state.name(),state.deviceNames(),state.values(),state.objects().getFirst().get().hashCode()));
            }
            Path wav=key==null?null:cache.get(key);
            boolean hit=wav!=null && Files.isRegularFile(wav) && !refresh.contains(i);
            if(!hit) wav=scratch();
            boolean keep=hit;
            try {
                if(!hit) bounce(project.name(),bounds,wav,i,state.name());
                j.check();
                var row=new LinkedHashMap<>(SampleAudio.measure(wav));
                row.put("track_index",i);
                row.put("track_name",state.name());
                row.put("cache_hit",hit);
                if(check) row.put("warnings",warnings(row));
                if(dir!=null) row.put("path",Files.copy(wav,dir.resolve("Track-"+i+".wav")).toString());
                results.add(row);
                if(key!=null && !hit) {
                    Path old=cache.put(key,wav);
                    keep=true;
                    if(old!=null) discard(old);
                    while(cache.size()>64) discard(cache.remove(cache.keySet().iterator().next()));
                }
                j.done++;
            } finally { if(!keep) discard(wav); }
        }
        return Map.of("tracks",results,"start_beat",bounds[0],"end_beat",bounds[1]);
    }
    static List<String> warnings(Map<String,Object> row) {
        var result=new ArrayList<String>();
        if(!(row.get("peak_dbfs") instanceof Number peak)||peak.doubleValue()<=-80) result.add("silence");
        else if(peak.doubleValue()>=-.01) result.add("possible_clipping");
        if(row.get("phase_correlation") instanceof Number phase && phase.doubleValue()<0) result.add("mono_cancellation");
        if(row.get("side_energy_ratio") instanceof Number side && side.doubleValue()>.7) result.add("side_heavy");
        return result;
    }
    private Map<String,Object> processMaster(String op,ProjectAssets project,Map<String,Object> a,Job j) throws Exception {
        boolean live=!a.containsKey("wav_path");
        boolean bundle=op.equals("project_export_bundle");
        Path saved=bundle?project.project(a):null;
        Path wav=live?scratch():input(text(a,"wav_path"));
        Path normalized=null;
        try {
            if(live) bounce(project.name(),project.range(a),wav,null,null);
            j.check();
            if(op.equals("master_analyze")) return analyze(wav);
            if(op.equals("master_loudness_target")) return normalize(wav,fresh(text(a,"output_path")),a);
            require(bundle||op.equals("master_export"),"Unknown operation");
            var result=new LinkedHashMap<String,Object>();
            j.total=((List<?>)a.getOrDefault("formats",List.of("wav","mp3","flac"))).size()+(bundle?2:0);
            if(a.containsKey("target_lufs")) {
                normalized=scratch();
                result.put("mastering",normalize(wav,normalized,a));
                ((Map<?,?>)result.get("mastering")).remove("output_path");
            } else require(Collections.disjoint(a.keySet(),List.of("true_peak","lra","highpass_hz","width")),"Supply target_lufs to enable processing");
            j.check();
            Path dir=Files.createDirectory(fresh(text(a,"output_dir")));
            result.put("output_dir",dir.toString());
            if(bundle) {
                api.productionPosition(project.name(),null);
                var info=project.validate(a);
                require(((List<?>)info.get("missing")).isEmpty(),"Missing samples");
                result.put("issues",info.get("issues"));
                result.put("saved_project",Files.copy(saved,dir.resolve(saved.getFileName())).toString());
                result.put("samples",ProjectAssets.collect((Collection<?>)info.get("samples"),dir.resolve("Samples"),false));
                j.done++;
                j.check();
                if(project.notes().clipCount()>0) result.put("midi",reader.exportMidi(new MidiExportRequest(dir.resolve("Arrangement.mid"),null,null)));
                j.done++;
            }
            result.put("files",export(normalized==null?wav:normalized,dir,a,j));
            return result;
        } finally {
            if(live) discard(wav);
            if(normalized!=null) discard(normalized);
        }
    }
    static double similarity(List<?> left,List<?> right) {
        double d=0;
        for(int i=0;i<left.size();i++) d+=Math.abs(number(left.get(i))-number(right.get(i)));
        return Math.clamp(1-d/2,0,1);
    }
    static Map<String,Object> rank(Map<String,Object> a,Job j) throws Exception {
        String role=text(a,"role");
        var candidates=Composition.rows(a,"candidates",128);
        j.total=candidates.size();
        var reference=a.containsKey("reference_path")?(List<?>)SampleAudio.measure(input(text(a,"reference_path"))).get("band_energy_ratios"):null;
        var rows=new ArrayList<Map<String,Object>>();
        for(var c:candidates) {
            j.check();
            Path wav=input(text(c,"wav_path"));
            var data=SampleAudio.measure(wav);
            require(data.get("peak_dbfs")!=null,"Silent candidate: "+c.get("preset_id"));
            var m=PresetWavMeasurements.read(wav,option(c,"gate_seconds",number(data.get("duration_seconds"))*.6,0,3600));
            var spectrum=m.acoustics();
            double slow=Math.min(1,m.attackSeconds()/.18),tail=Math.min(1,m.releaseSeconds()/.6);
            double bright=Math.min(1,spectrum.centroidHz()/4000);
            double wide=Math.min(1,number(data.get("side_energy_ratio"))*3);
            double low=m.bandEnergyRatios().getFirst();
            double chord=1-Math.min(1,low+.3*spectrum.flatness());
            double score=switch(role) {
                case "pad" -> (slow+tail+wide+chord)/4;
                case "bass" -> (low*2+1-wide+1-slow)/4;
                case "lead" -> (1-slow+bright+spectrum.harmonicRatio())/3;
                case "pluck" -> (1-slow+1-tail+bright)/3;
                case "chord" -> (chord+wide+spectrum.harmonicRatio())/3;
                default -> throw invalid("Expected bass, lead, pad, chord or pluck");
            };
            if(reference!=null) score=.75*score+.25*similarity(reference,m.bandEnergyRatios());
            if(c.containsKey("rating")) score=.85*score+.15*option(c,"rating",0,0,5)/5;
            data.put("attack_seconds",m.attackSeconds());
            data.put("release_seconds",m.releaseSeconds());
            data.put("release_truncated",m.releaseReachesEnd());
            data.put("harmonic_ratio",spectrum.harmonicRatio());
            data.put("centroid_hz",spectrum.centroidHz());
            data.put("chord_estimate",chord);
            rows.add(Map.of("candidate",c,"score",score,"measurements",data));
            j.done++;
        }
        rows.sort(Comparator.comparingDouble(r->-number(r.get("score"))));
        return Map.of("role",role,"ranked",rows);
    }
}
