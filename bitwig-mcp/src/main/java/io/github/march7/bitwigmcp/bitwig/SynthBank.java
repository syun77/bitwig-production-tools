package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import io.github.march7.bitwigmcp.common.data.ArrangementSnapshot;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.modifyProject;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

record SynthBank(Production host,Production.Job job) {
    record Patch(String name,SynthPlugin synth,Path preset,Map<String,Double> values) {
        Map<String,Object> row() {
            return Map.of("name",name,"synth",synth.name(),"preset_path",preset.toString(),"values",values);
        }
    }
    static String safe(String name) {
        require(name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _.-]{0,79}"),"Use a simple patch name");
        return name;
    }
    static Map<String,Double> values(Object obj) {
        require(obj instanceof Map<?,?> map && !map.isEmpty() && map.size()<=512,"Provide 1..512 normalized parameters");
        var result=new TreeMap<String,Double>();
        ((Map<?,?>)obj).forEach((key,v)->{
            double n=number(v);
            require(key instanceof String path && !path.isBlank() && n>=0 && n<=1,"Expected path or label and 0..1 value");
            result.put((String)key,n);
        });
        return result;
    }
    static Patch patch(Map<String,Object> row) {
        var id=text(row,"synth").toUpperCase(Locale.ROOT).replace(" ","").replace("_","");
        var synth=SynthPlugin.valueOf(id.equals("PRISMXT")?"PRISM":id);
        var path=Path.of(text(row,"preset_path")).normalize();
        require(path.isAbsolute() && path.toString().endsWith(".bwpreset") && Files.isRegularFile(path),"Supply an existing absolute .bwpreset");
        return new Patch(safe(text(row,"name")),synth,path,values(row.get("values")));
    }
    static Patch blend(Patch a,Patch b,double amount,String name) {
        require(a.synth==b.synth && a.preset.equals(b.preset) && a.values.keySet().equals(b.values.keySet()),
            "Use the same instrument, base preset and continuous parameter keys");
        var out=new TreeMap<String,Double>();
        a.values.forEach((k,v)->out.put(k,v*(1-amount)+b.values.get(k)*amount));
        return new Patch(safe(name),a.synth,a.preset,out);
    }
    static Map<String,Object> recipes(String op,Map<String,Object> args) {
        var rows=Composition.rows(args,"patches",2);
        require(rows.size()==2,"Supply two endpoints");
        var a=patch(rows.getFirst());
        var b=patch(rows.getLast());
        String name=text(args,"name");
        if(op.endsWith("morph")) return blend(a,b,option(args,"amount",.5,0,1),name).row();
        int count=MidiBatch.integer(args.getOrDefault("count",6),2,64);
        var patches=new ArrayList<Map<String,Object>>();
        for(int i=0;i<count;i++) patches.add(blend(a,b,i/(count-1.0),name+" "+(i+1)).row());
        return Map.of("patches",patches);
    }
    Map<String,Object> normalizePreviews(Map<String,Object> args) throws Exception {
        Path dir=fresh(text(args,"output_dir"));
        var rows=Composition.rows(args,"previews",64);
        var levels=new LinkedHashMap<Path,Double>();
        double target=option(args,"target_lufs",-18,-40,-5);
        job.total=2*rows.size();
        for(var row:rows) {
            job.check();
            var p=input(text(row,"wav_path"));
            var m=analyze(p);
            double level=number(m.get("integrated_lufs"));
            target=Math.min(target,level-number(m.get("true_peak_dbtp"))-1.1);
            require(levels.put(p,level)==null,"Duplicate preview");
            job.done++;
        }
        Files.createDirectory(dir);
        var out=new ArrayList<Map<String,Object>>();
        for(var e:levels.entrySet()) {
            job.check();
            Path path=dir.resolve((job.done-rows.size()+1)+".wav");
            process(e.getKey(),"volume="+(target-e.getValue())+"dB",path,"pcm_s24le");
            out.add(Map.of("source",e.getKey().toString(),"wav_path",path.toString(),"measurement",analyze(path)));
            job.done++;
        }
        return Map.of("matched_lufs",target,"previews",out);
    }
    SynthParameters scan(Object project,Class<?> group,String name,Patch patch,Object device) throws ReflectiveOperationException {
        var scan=SynthParameters.read(project,group,name,0,0,"synth_bank",patch.synth);
        require(scan.device()==device && scan.pluginId().startsWith("clap:"),"Wrong scratch instrument");
        return scan;
    }
    static Map<String,Double> resolve(SynthParameters scan,Patch patch,boolean verify) {
        var edits=new TreeMap<String,Double>();
        patch.values.forEach((key,v)->{
            var path=scan.raw().containsKey(key)?key:scan.uniquePath(key);
            require(path!=null,"Unknown or ambiguous parameter: "+key);
            var raw=scan.raw().get(path);
            require(!Dens8Bridge.reserved(raw.name()) && !Phaz6Session.VIEW.equalsIgnoreCase(raw.name())
                && edits.put(path,v)==null,"Reserved or duplicate parameter: "+key);
            require(!verify || close(raw.value(),v),"Readback mismatch: "+key+" = "+raw.value());
        });
        return edits;
    }
    void verify(String name,Patch patch,Object device) {
        host.reader.readProject("synth_bank",(p,n,g)->resolve(scan(p,g,name,patch,device),patch,true));
    }
    ArrangementSnapshot.NoteInfo singleNote(String name,double end) {
        host.api.productionPosition(name,null);
        var snapshot=host.reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,0,null,null,16));
        return singleNote(snapshot,end);
    }
    static ArrangementSnapshot.NoteInfo singleNote(ArrangementSnapshot snapshot,double end) {
        require(snapshot.tracks().size()==1,"Prepare a single MIDI test track");
        var clips=snapshot.tracks().getFirst().clips();
        require(!snapshot.truncated() && clips.size()==1,"Prepare a single MIDI test clip");
        var c=clips.getFirst();
        require(c.notes().size()==1 && !c.loopEnabled() && !c.muted() && c.playStartBeats()==0 && c.startBeats()==0,
            "Use one non-looping note clip at beat zero");
        var note=c.notes().getFirst();
        require(!note.muted() && note.contentTimeBeats()==0 && note.durationBeats()<=Math.min(end,c.durationBeats()),
            "Use one audible note at zero within end_beat");
        return note;
    }
    Map<String,Object> run(String op,Map<String,Object> args) throws Exception {
        if(op.endsWith("generate") || op.endsWith("morph")) return recipes(op,args);
        if(op.endsWith("normalize")) return normalizePreviews(args);
        boolean save=op.endsWith("save"), audition=op.endsWith("audition");
        String name=text(args,"project_name");
        var patches=Composition.rows(args,"patches",64).stream().map(SynthBank::patch).toList();
        require(patches.stream().map(p->p.name.toLowerCase(Locale.ROOT)).distinct().count()==patches.size(),"Duplicate patch names");
        Path dir=save || audition?fresh(text(args,"output_dir")):null;
        double end=option(args,"end_beat",8,.25,64);
        var exporter=host.exporter;
        var loader=new BitwigPresetAudition(host.reader,exporter,host.api);
        exporter.acquireScratch();
        try {
            host.api.productionPosition(name,null);
            require(host.api.isAudioEngineActive() && !host.api.synthWriteBlocked(),"Activate and stop scratch project");
            var target=exporter.target(name,0,true);
            if(!save) singleNote(name,end);
            if(flag(args,"dry_run",true)) return Map.of("dry_run",true,"count",patches.size(),"project_name",name);
            if(dir!=null) Files.createDirectory(dir);
            var out=new ArrayList<Map<String,Object>>();
            job.total=patches.size();
            for(var patch:patches) {
                job.check();
                host.api.productionPosition(name,null);
                Object device=exporter.loadBitwigPreset(target,patch.preset);
                try {
                    loader.waitForInstrument(target,device);
                    Thread.sleep(350);
                    if(save) {
                        host.reader.readProject(op,(p,n,g)->modifyProject(p,()->{
                            var state=scan(p,g,name,patch,device);
                            var edits=resolve(state,patch,false);
                            state.write(op,host.api,edits.keySet(),edits,new ArrayList<>(),key->key);
                            return true;
                        }));
                        Thread.sleep(250);
                        verify(name,patch,device);
                        Path file=dir.resolve(patch.name+".bwpreset");
                        exporter.saveDevice(name,0,0,file,(p,g)->resolve(scan(p,g,name,patch,device),patch,true));
                        out.add(new Patch(patch.name,patch.synth,file,patch.values).row());
                    } else {
                        verify(name,patch,device);
                        var test=singleNote(name,end);
                        Path wav=audition?dir.resolve(patch.name+".wav"):Production.scratch();
                        try {
                            host.bounce(name,new double[]{0,end},wav,0,null);
                            verify(name,patch,device);
                            var m=analyze(wav);
                            require(m.get("peak_dbfs") instanceof Number peak && peak.doubleValue()>-90,"Silent patch: "+patch.name);
                            var row=new LinkedHashMap<>(patch.row());
                            row.put("measurement",m);
                            row.put("sound_check",SynthSound.check(wav,test.midiNote(),35,false,null));
                            row.put("warnings",Production.warnings(m));
                            if(audition) row.put("wav_path",wav.toString());
                            out.add(row);
                        } finally { if(!audition) Production.discard(wav); }
                    }
                } finally { exporter.remove(target,device); }
                job.done++;
            }
            return Map.of(audition?"previews":"patches",out,"dry_run",false);
        } finally { exporter.releaseScratch(); }
    }
}
