package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigApiFacade.BankChannel;

final class TrackSetup {
    private static final Map<String,Integer> TEMPOS=Map.of("Uplifting Trance",138,"Kawaii Future Bass",150,
        "Melodic Dubstep",145,"Progressive House",128,"Synthwave",108,"Liquid Drum & Bass",174,"J-Core",175);
    static Map<String,Object> template(String genre) {
        require(TEMPOS.containsKey(genre),"Choose "+TEMPOS.keySet());
        boolean fast=TEMPOS.get(genre)>=150;
        String lead=genre.equals("Synthwave")?"DENS8":"Prism XT";
        String bass=genre.equals("Melodic Dubstep") || genre.contains("Drum")?"MORPH":"DENS8";
        var rows=new ArrayList<Map<String,Object>>();
        String[][] roles={{"Offbeat Bass",bass,"bass_mono"},{"Pure Sub","MORPH","bass_mono"},
            {"Rolling Bass","DENS8","bass_stereo"},{"Anthem Saw",lead,"lead"},{"Crystal Pluck","PHAZ6","pluck"},
            {"Wide Harmony","Prism XT","chord"},{"Heaven Pad","MORPH","pad"},{"FM Attack","PHAZ6","arp"}};
        int[] levels={-8,-10,-12,-8,-12,-13,-14,-16};
        for(int i=0;i<roles.length;i++) {
            var role=roles[i];
            rows.add(Map.of("name",role[0],"instrument",role[1],"profile",role[2],"volume_db",levels[i]));
        }
        return Map.of("genre",genre,"bpm",TEMPOS.get(genre),"key","F# minor","channels",rows,
            "section_bars",genre.equals("Uplifting Trance")?List.of(32,32,16,32,16,32,16,16,32):
                fast?List.of(16,16,8,32,16,8,32,16):List.of(16,32,16,16,32,16,16),
            "section_names",genre.equals("Uplifting Trance")?List.of("Intro","Groove","Arp","Break","Build","Anthem","Variation","Final","Outro"):
                fast?List.of("Intro","Verse","Build","Drop","Break","Build 2","Final","Outro"):
                    List.of("Intro","Groove","Break","Build","Main","Final","Outro"),
            "target_lufs",-14);
    }
    static int position(List<BankChannel> layout) {
        for(int i=0;i<layout.size();i++) if(Set.of("effect","master").contains(layout.get(i).type())) return i;
        return layout.size();
    }
    static boolean inserted(List<BankChannel> before,List<BankChannel> now,int at) {
        if(now.size()!=before.size()+1) return false;
        var rest=new ArrayList<>(now);
        var item=rest.remove(at);
        return item.type().equals("instrument") && !item.id().isBlank() && rest.equals(before)
            && before.stream().noneMatch(x->x.id().equals(item.id()));
    }
    static Map<String,Object> run(Production host,Map<String,Object> args,Production.Job job) throws Exception {
        String name=text(args,"project_name");
        boolean dry=flag(args,"dry_run",true);
        require(args.containsKey("genre")!=args.containsKey("channels"),"Supply genre or channels");
        var rows=Composition.rows(args.containsKey("channels")?args:template(text(args,"genre")),"channels",32);
        var layout=host.api.batchLayout(name);
        int start=position(layout);
        var used=new HashSet<String>();
        layout.forEach(c->used.add(c.name()));
        var devices=new ArrayList<DeviceInventory.Entry>();
        var inventory=DeviceInventory.local();
        for(var row:rows) {
            Composition.fields(row,"name","instrument","profile","volume_db","pan","preset");
            require(used.add(text(row,"name")),"Track name already in use: "+row.get("name"));
            MasterAudio.option(row,"volume_db",-10,-100,6);
            MasterAudio.option(row,"pan",0,-1,1);
            var entry=inventory.resolve(text(row,"instrument"),"clap");
            require(Arrays.stream(SynthPlugin.values()).anyMatch(p->p.clapId.equals(entry.id())),"Unsupported synth");
            if(row.containsKey("profile")) SynthProfile.parse(row);
            if(row.containsKey("preset")) require(entry.id().equals(SynthPlugin.PRISM.clapId)
                && !row.containsKey("profile") && PrismSession.PRESETS.contains(text(row,"preset")),"Use one Prism preset or profile");
            devices.add(entry);
        }
        if(dry) return Map.of("dry_run",true,"first_index",start,"channels",rows);
        job.total=rows.size();
        var done=new ArrayList<Integer>();
        var mix=new MixSession(host.reader,host.api,host.exporter);
        var prism=new PrismSession(host.reader,host.api,mix);
        for(int j=0;j<rows.size();j++) {
            job.check();
            int i=start+j;
            var row=rows.get(j);
            var synth=devices.get(j);
            try {
                host.api.appendInstrument(name,layout,i);
                var now=host.api.batchLayout(name);
                for(int n=0;n<50 && !inserted(layout,now,i);n++) {
                    Thread.sleep(60);
                    now=host.api.batchLayout(name);
                }
                require(inserted(layout,now,i),"New track not uniquely confirmed");
                String id=now.get(i).id();
                host.api.changeTrack(new ProjectObjectChange(name,i,new ProjectObjectChange.TrackName(text(row,"name"))));
                for(int n=0;n<30 && !text(row,"name").equals(now.get(i).name());n++) {
                    Thread.sleep(50);
                    now=host.api.batchLayout(name);
                }
                require(inserted(layout,now,i) && id.equals(now.get(i).id()) && text(row,"name").equals(now.get(i).name()),
                    "New track name not confirmed");
                layout=now;
                require(text(row,"name").equals(host.reader.deviceChains(i).get("track_name")),"Arranger index differs from bank");
                host.reader.mixerLevel(host.api,name,i,"volume",number(row.getOrDefault("volume_db",-10)));
                if(row.containsKey("pan")) host.reader.mixerLevel(host.api,name,i,"pan",number(row.get("pan")));
                require(((List<?>)host.reader.deviceChains(i).get("devices")).isEmpty(),"New chain no longer empty");
                host.api.insertAtCursor(name,i,"clap",synth.id(),synth.name(),true,false,host.reader::deviceChains,"track_batch_create");
                var loaded=DeviceReadiness.await(host.reader,name,i,0,"clap:"+synth.id(),System.nanoTime()+15_000_000_000L);
                require(Boolean.TRUE.equals(loaded.get("ready")) && layout.equals(host.api.batchLayout(name)),"Loading or track change");
                if(row.containsKey("profile")) {
                    var result=mix.run("synth_initialize",Map.of("project_name",name,"track_index",i,"profile",row.get("profile"),"dry_run",false));
                    require(Set.of("verified","unchanged").contains(result.get("status")),"Profile failed: "+result.get("status"));
                } else if(row.containsKey("preset")) {
                    var state=prism.run("prism_inspect",Map.of("project_name",name,"track_index",i,"device_index",0));
                    var result=prism.run("prism_preset_select",Map.of("target_id",state.get("target_id"),"revision",state.get("revision"),
                        "preset",row.get("preset"),"dry_run",false));
                    require(!result.containsKey("error"),"Preset failed");
                }
                done.add(i);
                job.done++;
            } catch(Exception ex) {
                throw invalid("Completed "+done+". Inspect track "+i+" before retry: "+ex.getMessage());
            }
        }
        return Map.of("dry_run",false,"created",done,"channels",rows);
    }
}
