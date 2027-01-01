package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Composition.*;

final class MidiBatch {
    record Clip(int track,String name,double start,double length,List<MidiNoteFile.Note> notes) {}
    static int integer(Object x,int min,int max) {
        double n=number(x);
        require(n>=min && n<=max && n==Math.rint(n),"Expected integer "+min+".."+max);
        return (int)n;
    }
    static List<MidiNoteFile.Note> notes(Map<String,Object> args,double length) {
        var result=new ArrayList<MidiNoteFile.Note>();
        for(var row:rows(args,"notes",16384)) {
            fields(row,"key","velocity","channel","start_beat","duration_beats","release_velocity");
            double beat=number(row.get("start_beat")), duration=number(row.get("duration_beats"));
            int key=integer(row.get("key"),0,127);
            require(beat>=0 && duration>0 && beat+duration<=length+1e-9,"Note outside clip: "+key+" at "+beat);
            result.add(new MidiNoteFile.Note(integer(row.getOrDefault("channel",0),0,15),key,beat,duration,
                integer(row.getOrDefault("velocity",100),1,127),integer(row.getOrDefault("release_velocity",64),0,127)));
        }
        result.sort(Comparator.comparingDouble(MidiNoteFile.Note::start));
        var ends=new HashMap<Integer,Double>();
        for(var note:result) {
            int voice=note.channel()*128+note.key();
            require(ends.getOrDefault(voice,0.)<=note.start()+1e-10,
                "Duplicate or overlapping key "+note.key()+" on channel "+note.channel()+" at "+note.start());
            ends.put(voice,note.start()+note.duration());
        }
        return result;
    }

    static List<Map<String,Object>> humanize(Map<String,Object> args,double length,List<MidiNoteFile.Note> notes) {
        var random=new Random(integer(args.getOrDefault("seed",0),0,Integer.MAX_VALUE));
        int velocity=integer(args.getOrDefault("velocity_range",5),0,126);
        double timing=number(args.getOrDefault("timing_beats",.015));
        require(timing>=0 && timing<=.5,"timing_beats must be 0..0.5");
        var ends=new HashMap<Integer,Double>();
        var next=new double[notes.size()];
        for(int i=notes.size()-1;i>=0;i--) {
            var n=notes.get(i);
            int voice=n.channel()*128+n.key();
            next[i]=ends.getOrDefault(voice,length);
            ends.put(voice,n.start());
        }
        ends.clear();
        var out=new ArrayList<Map<String,Object>>();
        for(int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            int voice=n.channel()*128+n.key();
            double lo=ends.getOrDefault(voice,0.),hi=Math.max(lo,next[i]-n.duration());
            double beat=Math.clamp(n.start()+timing*(2*random.nextDouble()-1),lo,hi);
            ends.put(voice,beat+n.duration());
            out.add(Map.of("key",n.key(),"channel",n.channel(),"start_beat",beat,"duration_beats",n.duration(),
                "velocity",Math.clamp(n.velocity()+random.nextInt(2*velocity+1)-velocity,1,127),
                "release_velocity",n.releaseVelocity()));
        }
        return out;
    }

    static void checkRanges(List<Clip> clips) {
        var last=new HashMap<Integer,Double>();
        for(var clip:clips.stream().sorted(Comparator.comparingDouble(Clip::start)).toList()) {
            require(clip.start>=last.getOrDefault(clip.track,0.),"Overlapping clips on track "+clip.track);
            last.put(clip.track,clip.start+clip.length);
        }
    }

    static Map<String,Object> run(String op,Map<String,Object> args,BitwigArrangementReader reader,BitwigApiFacade api) {
        if(op.startsWith("midi_")) {
            double length=number(args.get("length_beats"));
            require(length>0,"Expected positive length");
            var notes=notes(args,length);
            if(op.equals("midi_humanize")) return Map.of("notes",humanize(args,length,notes),"note_count",notes.size());
            return Map.of("valid",true,"note_count",notes.size(),"min_key",notes.stream().mapToInt(MidiNoteFile.Note::key).min().orElseThrow(),
                "max_key",notes.stream().mapToInt(MidiNoteFile.Note::key).max().orElseThrow());
        }
        String name=text(args,"project_name");
        boolean dry=flag(args,"dry_run",true);
        var clips=new ArrayList<Clip>();
        int count=0;
        boolean batch=op.equals("arrangement_batch_create");
        for(var row:batch?rows(args,"clips",256):List.of(args)) {
            if(batch) fields(row,"track_index","name","start_beat","length_beats","notes");
            double start=number(row.get("start_beat")),length=number(row.get("length_beats"));
            require(start>=0 && length>0 && Double.isFinite(start+length),"Invalid clip range");
            var notes=notes(row,length);
            count+=notes.size();
            require(count<=65536,"Too many notes");
            clips.add(new Clip(index(row.get("track_index")),text(row,"name"),start,length,notes));
        }
        checkRanges(clips);
        return reader.readProject(op,(project,noteClass,group)->{
            var tracks=MixModel.tracks(project,group,name);
            var factory=invoke(project,"getFactory");
            var event=project.getClass().getClassLoader().loadClass("com.bitwig.extension.api.project.timeline.Event");
            var prepared=new ArrayList<PreparedClip>();
            for(var clip:clips) {
                Object track=MixModel.track(tracks,group,clip.track);
                String type=((Enum<?>)invoke(track,"getTrackType")).name();
                require(Set.of("INSTRUMENT","HYBRID").contains(type),"Expected instrument or hybrid track");
                var timeline=invoke(track,"clipTimeline");
                var request=new ArrangementMidiImport(null,clip.track,clip.start,null,clip.length);
                prepared.add(prepareClip(factory,timeline,event,request,new MidiNoteFile(clip.notes,clip.length),
                    (String)invoke(track,"getTitle"),clip.name));
            }
            var info=prepared.stream().map(PreparedClip::info).toList();
            var canonical=new ArrayList<Clip>();
            for(var row:info) {
                double start=number(row.get("start_beat"));
                canonical.add(new Clip(index(row.get("track_index")),"",start,number(row.get("end_beat"))-start,List.of()));
            }
            checkRanges(canonical);
            if(!dry) modifyProject(project,()->{
                require(!api.synthWriteBlocked(),"Stop playback, recording and automation writing");
                for(var item:prepared) item.insert();
                return true;
            });
            return Map.of("dry_run",dry,"clips",info,"clip_count",info.size());
        });
    }
}
