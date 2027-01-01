package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import io.github.march7.bitwigmcp.common.data.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import tools.jackson.databind.json.JsonMapper;

record ProjectAssets(BitwigArrangementReader reader,String name) {
    ArrangementSnapshot notes() {
        return reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.SUMMARY,null,null,null,1));
    }
    static List<Map<?,?>> clips(Map<String,Object> audio,Integer index) {
        var result=new ArrayList<Map<?,?>>();
        for(Object item:(List<?>)audio.get("tracks")) {
            var track=(Map<?,?>)item;
            if(index==null || index.equals(track.get("track_index")))
                for(Object c:(List<?>)track.get("clips")) result.add((Map<?,?>)c);
        }
        return result;
    }
    double[] range(Map<String,Object> a) {
        if(a.containsKey("start_beat")||a.containsKey("end_beat")) {
            double lo=number(a.get("start_beat")),hi=number(a.get("end_beat"));
            require(lo>=0 && hi>lo,"Expected increasing beat range");
            return new double[]{lo,hi};
        }
        double lo=Double.POSITIVE_INFINITY,hi=0;
        for(var t:notes().tracks()) for(var c:t.clips()) {
            lo=Math.min(lo,c.startBeats());
            hi=Math.max(hi,c.startBeats()+c.durationBeats());
        }
        for(var c:clips(reader.listArrangerAudio(null),null)) {
            lo=Math.min(lo,number(c.get("start_beat")));
            hi=Math.max(hi,number(c.get("end_beat")));
        }
        require(hi>lo,"Specify start_beat and end_beat for an empty arrangement");
        return new double[]{Math.max(0,lo),hi};
    }
    Map<String,Object> structure(Map<String,Object> a) {
        String action=(String)a.getOrDefault("action","list");
        if(action.equals("list")) return Map.of("midi",notes().toMap(),"audio",reader.listArrangerAudio(null),
            "markers",reader.listCueMarkers().get("markers"));
        require(Set.of("add","update","delete").contains(action),"Expected list/add/update/delete");
        double beat=number(a.get("beat"));
        Double next=a.containsKey("new_beat")?number(a.get("new_beat")):null;
        require(beat>=0 && (next==null||next>=0),"Invalid beat");
        String title=text(a,"name");
        if(flag(a,"dry_run",true)) return Map.of("dry_run",true,"request",a,"current",reader.listCueMarkers());
        return reader.editCueMarker(new CueMarkerChange(action,beat,title,next,(String)a.get("new_name")));
    }
    Map<String,Object> duplicate(Map<String,Object> a,BitwigApiFacade api) {
        var selected=Production.indices(a,"tracks");
        var raised=a.containsKey("transpose_tracks")?Production.indices(a,"transpose_tracks"):selected;
        require(selected.containsAll(raised),"transpose_tracks must be a subset of tracks");
        int interval=MidiBatch.integer(a.getOrDefault("semitones",0),-127,127);
        double[] bounds=range(a);
        double dest=number(a.get("destination_beat"));
        require(dest>=0,"Invalid destination");
        var clips=new ArrayList<Map<String,Object>>();
        var audio=reader.listArrangerAudio(null);
        for(int i:selected) {
            for(var c:clips(audio,i)) require(number(c.get("end_beat"))<=bounds[0] || number(c.get("start_beat"))>=bounds[1],
                "Section contains audio; select MIDI tracks only");
            var summary=reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.SUMMARY,i,null,null,1));
            for(var track:summary.tracks()) for(var c:track.clips()) {
                double end=c.startBeats()+c.durationBeats();
                if(c.startBeats()>=bounds[1]||end<=bounds[0]) continue;
                require(c.startBeats()>=bounds[0] && end<=bounds[1] && !c.muted() && !c.loopEnabled()
                    && c.playStartBeats()==0,"Only complete unmuted MIDI clips without loop or offset");
                var detail=reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,i,null,c.index(),16384));
                require(!detail.truncated(),"Clip too large");
                var notes=new ArrayList<Map<String,Object>>();
                var src=detail.tracks().getFirst().clips().getFirst();
                require(src.startBeats()==c.startBeats() && src.contentRef().equals(c.contentRef()),"Clip changed");
                for(var note:src.notes()) {
                    require(!note.muted(),"Muted notes are unsupported");
                    notes.add(Map.of("start_beat",note.contentTimeBeats(),"duration_beats",note.durationBeats(),
                        "key",note.midiNote()+(raised.contains(i)?interval:0),"channel",note.channel(),
                        "velocity",Math.max(1,Math.round(note.velocity()*127)),"release_velocity",Math.round(note.releaseVelocity()*127)));
                }
                clips.add(Map.of("track_index",i,"name",c.name().isBlank()?"Copy":c.name(),
                    "length_beats",c.durationBeats(),"start_beat",dest+(c.startBeats()-bounds[0]),"notes",notes));
            }
        }
        return MidiBatch.run("arrangement_batch_create",Map.of("project_name",name,"clips",clips,"dry_run",flag(a,"dry_run",true)),reader,api);
    }
    static void sample(Object device,Set<String> paths,List<String> issues) throws ReflectiveOperationException {
        if(BitwigSamplerSlices.component(device)==null) return;
        var row=new HashMap<String,Object>();
        if(!SampleTargets.single(device,row)) issues.add("Unresolved sampler or multisample");
        if(row.get("sample_path") instanceof String path) paths.add(path);
    }
    Map<String,Object> validate(Map<String,Object> a) {
        var paths=new TreeSet<String>();
        var issues=new ArrayList<String>();
        for(Object path:(List<?>)a.getOrDefault("samples",List.of())) paths.add((String)path);
        for(var c:clips(reader.listArrangerAudio(null),null)) {
            for(Object path:(List<?>)c.get("source_paths")) paths.add((String)path);
            for(Object event:(List<?>)c.get("events"))
                if(!((Map<?,?>)event).containsKey("source_path")) issues.add("Missing audio event in "+c.get("name"));
        }
        reader.readProject("project_validate",(project,n,g)->{
            var channels=new ArrayList<>(MixModel.tracks(project,g,name));
            channels.add(invoke(invoke(project,"getTrackGroup"),"masterTrack"));
            for(Object t:channels) {
                if(g.isInstance(t)) continue;
                for(Object d:asList(invoke(invoke(t,"deviceChain"),"getDevices"))) {
                    String label=Objects.toString(invoke(d,"getDisplayName"),"");
                    if(label.matches("(?i).*(missing|unknown|not found|unavailable).*")) issues.add(label);
                    sample(d,paths,issues);
                    if(BitwigSamplerSlices.drumGrid(d)==null) continue;
                    for(int key=0;key<128;key++) {
                        Object pad=BitwigSamplerSlices.drumPadChain(d,key);
                        if(pad!=null && Boolean.TRUE.equals(invoke(pad,"hasDeviceChain")))
                            for(Object child:asList(invoke(invoke(pad,"getDeviceChain"),"getDevices"))) sample(child,paths,issues);
                    }
                }
            }
            return true;
        });
        if(a.containsKey("plugins")) {
            var inv=DeviceInventory.local();
            for(Object plugin:(List<?>)a.get("plugins")) if(!inv.installed((String)plugin)) issues.add("Not installed: "+plugin);
        }
        var missing=paths.stream().filter(x->!Path.of(x).isAbsolute()||!Files.isRegularFile(Path.of(x))).toList();
        return Map.of("samples",paths,"missing",missing,"issues",issues,"ok",missing.isEmpty()&&issues.isEmpty(),
            "scope","Arranger audio, main-chain and drum Single Samplers, visible device names and supplied dependencies");
    }
    Path project(Map<String,Object> a) throws IOException {
        Path p=Path.of(text(a,"project_path"));
        require(p.isAbsolute() && Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS) &&
            p.getFileName().toString().equals(name+".bwproject"),"Supply the saved project file matching project_name");
        return p.toRealPath();
    }
    static Map<String,String> collect(Collection<?> paths,Path dir,boolean dry) throws IOException {
        var manifest=new LinkedHashMap<String,String>();
        if(!dry) Files.createDirectory(dir);
        for(Object raw:paths) {
            Path source=Path.of((String)raw);
            require(source.isAbsolute() && Files.isRegularFile(source) &&
                source.getFileName().toString().matches("(?i).+\\.(wav|wave|aif|aiff|flac|ogg|mp3|m4a|caf|opus)"),"Expected local audio: "+source);
            Path target=dir.resolve(String.format(Locale.ROOT,"%04d-",manifest.size()+1)+source.getFileName());
            if(!dry) Files.copy(source,target);
            manifest.put(source.toString(),target.getFileName().toString());
        }
        if(!dry) Files.writeString(dir.resolve("manifest.json"),JsonMapper.shared().writeValueAsString(manifest),StandardOpenOption.CREATE_NEW);
        return manifest;
    }
}
