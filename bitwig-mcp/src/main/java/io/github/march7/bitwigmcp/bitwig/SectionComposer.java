package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.common.data.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.option;

/** Build independent variations on a phrase. The original stays in place. */
final class SectionComposer {
    static List<Map<String,Object>> vary(List<ArrangementSnapshot.NoteInfo> notes,Map<String,Object> section,
            double length,long seed,boolean last) {
        int shift=MidiBatch.integer(section.getOrDefault("semitones",0),-48,48);
        double velocity=option(section,"velocity_scale",1,.01,4);
        double density=option(section,"density",1,0,1);
        double end=length-(last?option(section,"rest_beats",0,0,length):0);
        var result=new ArrayList<Map<String,Object>>();
        var random=new Random(seed);
        var attacks=new TreeMap<Double,Double>();
        for(var n:notes) {
            double t=n.contentTimeBeats();
            if(n.muted() || t<0 || t>=end || attacks.computeIfAbsent(t,k->random.nextDouble())>=density) continue;
            int key=n.midiNote()+shift;
            require(key>=0 && key<=127,"Transposition outside MIDI");
            result.add(Map.of("start_beat",t,"channel",n.channel(),"key",key,
                "velocity",(int)Math.clamp(Math.round(n.velocity()*127*velocity),1,127),
                "release_velocity",(int)Math.round(n.releaseVelocity()*127),
                "duration_beats",Math.min(n.durationBeats(),end-t)));
        }
        return result;
    }

    static Map<String,Object> trigger(Production host,Map<String,Object> args) {
        String name=text(args,"project_name");
        int source=index(args.get("source_track_index")),dest=index(args.get("track_index"));
        require(source!=dest,"Use a separate trigger track");
        int key=MidiBatch.integer(args.getOrDefault("note",36),0,127);
        int trigger=MidiBatch.integer(args.getOrDefault("trigger_note",key),0,127);
        double duration=option(args,"duration_beats",.125,.01,1);
        var summary=new ProjectAssets(host.reader,name).notes();
        var src=summary.tracks().stream().filter(t->t.index()==source).findFirst()
            .orElseThrow(()->invalid("Missing source clips"));
        var target=host.model.access(name,dest,null,Map.of(),false);
        require(!target.deviceNames().isEmpty() && summary.tracks().stream().noneMatch(t->t.index()==dest && !t.clips().isEmpty())
            && ProjectAssets.clips(host.reader.listArrangerAudio(dest),dest).isEmpty(),
            "Prepare an empty MIDI trigger track with an instrument");
        var clips=new ArrayList<Map<String,Object>>();
        for(var c:src.clips()) {
            if(c.muted()) continue;
            require(!c.loopEnabled() && c.playStartBeats()==0,"Use non-looping source clips without offset");
            var detail=host.reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,source,null,c.index(),16384));
            var clip=detail.tracks().getFirst().clips().getFirst();
            require(!detail.truncated() && clip.contentRef().equals(c.contentRef()),"Source changed or too large");
            var hits=new TreeSet<Double>();
            for(var n:clip.notes()) if(!n.muted() && n.midiNote()==key && n.contentTimeBeats()>=0
                    && n.contentTimeBeats()<clip.durationBeats()) hits.add(n.contentTimeBeats());
            if(hits.isEmpty()) continue;
            var notes=new ArrayList<Map<String,Object>>();
            for(double t:hits) {
                Double next=hits.higher(t);
                double gap=(next==null?clip.durationBeats():next)-t;
                notes.add(Map.of("start_beat",t,"key",trigger,"duration_beats",Math.min(duration,gap),"velocity",110));
            }
            clips.add(Map.of("name","Trigger "+key,"track_index",dest,"start_beat",clip.startBeats(),
                "length_beats",clip.durationBeats(),"notes",notes));
        }
        require(!clips.isEmpty(),"No matching drum notes");
        require(summary.equals(new ProjectAssets(host.reader,name).notes()),"Arrangement changed");
        var current=host.model.access(name,dest,target,Map.of(),false);
        require(current.values().get("volume_db")<=-99,"Lower the dedicated trigger fader to -100 dB first");
        return MidiBatch.run("arrangement_batch_create",Map.of("project_name",name,"dry_run",flag(args,"dry_run",true),
            "clips",clips),host.reader,host.api);
    }

    static Map<String,Object> run(Production host,Map<String,Object> args) {
        String name=text(args,"project_name");
        var options=Composition.rows(args,"parts",128);
        var request=new HashMap<>(args);
        request.put("sections",options);
        var plan=ArrangementExpand.plan(request);
        var clips=new ArrayList<Map<String,Object>>();
        var originals=new LinkedHashMap<Integer,List<ArrangementSnapshot.NoteInfo>>();
        var summary=new ProjectAssets(host.reader,name).notes();
        int total=0;
        for(int j=0;j<options.size();j++) {
            var section=plan.sections().get(j);
            var opt=options.get(j);
            for(int track:section.tracks()) {
                if(!originals.containsKey(track)) {
                    var source=summary.tracks().stream().filter(t->t.index()==track).findFirst()
                        .orElseThrow(()->invalid("Missing source track "+track)).clips().stream()
                        .filter(c->close(c.startBeats(),plan.source()) && close(c.durationBeats(),plan.length())).findFirst()
                        .orElseThrow(()->invalid("Expected one exact phrase clip on track "+track));
                    var detail=host.reader.readNoteClips(new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,track,null,source.index(),16384));
                    var clip=detail.tracks().getFirst().clips().getFirst();
                    require(!detail.truncated() && source.contentRef().equals(clip.contentRef()) && !clip.loopEnabled()
                        && !clip.muted() && clip.playStartBeats()==0 && close(clip.startBeats(),plan.source())
                        && close(clip.durationBeats(),plan.length()),"Use an unchanged, unmuted clip without offset or loop");
                    originals.put(track,clip.notes());
                }
                for(int r=0;r<section.repeats();r++) {
                    var notes=vary(originals.get(track),opt,plan.length(),index(args.getOrDefault("seed",0))+31L*j+r,
                        r==section.repeats()-1);
                    if(notes.isEmpty()) continue;
                    total+=notes.size();
                    require(total<=65536 && clips.size()<256,"Split request at 256 clips or 65536 notes");
                    clips.add(Map.of("name",section.name(),"track_index",track,"start_beat",section.start()+r*plan.length(),
                        "length_beats",plan.length(),"notes",notes));
                }
            }
        }
        require(!clips.isEmpty(),"No notes after variation");
        require(summary.equals(new ProjectAssets(host.reader,name).notes()),"Arrangement changed");
        return MidiBatch.run("arrangement_batch_create",Map.of("project_name",name,"dry_run",flag(args,"dry_run",true),
            "clips",clips),host.reader,host.api);
    }
}
