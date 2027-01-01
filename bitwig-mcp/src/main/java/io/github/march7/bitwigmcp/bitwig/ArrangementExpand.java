package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangerClipEditor.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

final class ArrangementExpand {
    static final String OP="arrangement_expand";
    record Section(String name,double start,int repeats,List<Integer> tracks) {}
    record Plan(double source,double length,List<Section> sections,double end) {}
    record Clip(int track,Object timeline,Object event,double start,double length) {}
    record Copy(Clip source,double beat) {}

    static Plan plan(Map<String,Object> args) {
        double bar=MasterAudio.option(args,"beats_per_bar",4,.125,64);
        var src=(Map<?,?>)args.get("source");
        require(src!=null,"Expected source");
        double from=(MidiBatch.integer(src.get("start_bar"),1,1000000)-1)*bar;
        int bars=MidiBatch.integer(src.get("bars"),1,65536);
        double length=bars*bar;
        boolean reuse=flag(args,"use_source",false);
        double cursor=number(args.getOrDefault("destination_beat",reuse?from:from+length));
        require(!reuse || cursor==from,"use_source requires the arrangement to begin at the source");
        require(cursor>=0,"Negative destination");
        var sections=new ArrayList<Section>();
        int count=0;
        for(var row:Composition.rows(args,"sections",128)) {
            int n=MidiBatch.integer(row.get("bars"),1,65536);
            require(n%bars==0,"Section length must be a multiple of source bars");
            var tracks=Production.indices(row,"tracks");
            count+=n/bars*tracks.size();
            require(count<=4096,"Too many pattern placements");
            sections.add(new Section(text(row,"name"),cursor,n/bars,tracks));
            cursor+=n*bar;
        }
        require(!sections.isEmpty(),"Empty sections");
        return new Plan(from,length,sections,cursor);
    }

    static List<Clip> pattern(Plan plan,List<Clip> events,int track) {
        var result=new ArrayList<Clip>();
        for(var e:events) {
            double end=e.start+e.length;
            if(end<=plan.source || e.start>=plan.source+plan.length) continue;
            require(e.start>=plan.source && end<=plan.source+plan.length,
                "Source boundary cuts a clip on track "+track+" at "+e.start);
            result.add(e);
        }
        require(!result.isEmpty(),"No complete source clip on track "+track);
        return result;
    }

    static void reserve(NavigableMap<Double,Double> occupied,int track,double start,double length) {
        var prev=occupied.lowerEntry(start+length);
        require(prev==null || prev.getValue()<=start,"Overlap on track "+track+" at beat "+start);
        occupied.put(start,start+length);
    }

    static Map<String,Object> run(BitwigArrangementReader reader,String name,Map<String,Object> args) {
        Plan plan=plan(args);
        boolean dry=flag(args,"dry_run",true),alias=flag(args,"alias",false);
        return reader.readProject(OP,(project,note,group)->{
            BitwigFm4.requireProject(project,name,OP);
            var tracks=new ArrayList<Object>();
            collectArrangerTracks(invoke(project,"getTrackGroup"),group,tracks);
            var loader=project.getClass().getClassLoader();
            var occupied=new HashMap<Integer,NavigableMap<Double,Double>>();
            var patterns=new HashMap<Integer,List<Clip>>();
            var copies=new ArrayList<Copy>();
            boolean reuse=flag(args,"use_source",false);
            var moves=new LinkedHashMap<Clip,Double>();
            var markers=new LinkedHashMap<Double,String>();
            var cues=invoke(project,"getCueMarkers");
            for(var section:plan.sections) {
                if(flag(args,"create_cue_markers",false)) {
                    double beat=nativeBeat(loader,section.start);
                    for(Object cue:asList(invoke(cues,"getEvents")))
                        require(doubleValue(invoke(cue,"getTime"))!=beat,"Cue already present at "+beat);
                    markers.put(beat,section.name);
                }
                for(int i:section.tracks) {
                    if(!patterns.containsKey(i)) {
                        Object line=target(tracks,group,i,OP).timeline();
                        var events=new ArrayList<Clip>();
                        var spans=new TreeMap<Double,Double>();
                        for(Object event:asList(invoke(line,"getEvents"))) {
                            var e=new Clip(i,line,event,time(event),duration(event));
                            events.add(e);
                            reserve(spans,i,e.start,e.length);
                        }
                        occupied.put(i,spans);
                        patterns.put(i,pattern(plan,events,i));
                    }
                    for(int r=0;r<section.repeats;r++) for(var clip:patterns.get(i)) {
                        if(reuse && section.start==plan.source && r==0) continue;
                        double beat=nativeBeat(loader,section.start+r*plan.length+clip.start-plan.source);
                        reserve(occupied.get(i),i,beat,clip.length);
                        require(copies.size()<4096,"More than 4096 clips");
                        if(reuse && !plan.sections.getFirst().tracks.contains(i))
                            moves.putIfAbsent(clip,beat);
                        copies.add(new Copy(clip,beat));
                    }
                }
            }
            if(!dry) {
                var types=new Class<?>[]{loader.loadClass("com.bitwig.extension.api.project.timeline.Event")};
                modifyProject(project,()->{
                    for(var c:copies) {
                        Object copy=copyClip(c.source.event);
                        set(copy,"setTime",c.beat);
                        invoke(c.source.timeline,"addEvent",types,copy);
                        if(!alias && !Objects.equals(moves.get(c.source),c.beat)) invoke(invoke(copy,"getTarget"),"FRo");
                    }
                    // All patterns have a new home before detaching the originals.
                    for(var e:moves.keySet()) remove(e.timeline,e.event,loader);
                    for(var m:markers.entrySet()) {
                        var cue=invoke(invoke(project,"getFactory"),"createCueMarker",new Class<?>[]{double.class},m.getKey());
                        invoke(cue,"setTitle",new Class<?>[]{String.class},m.getValue());
                        invoke(cues,"addEvent",types,cue);
                    }
                    return null;
                });
                for(var c:copies) {
                    Object result=findClip(c.source.timeline,c.beat,OP);
                    if(Objects.equals(moves.get(c.source),c.beat)) continue;
                    Object original=moves.containsKey(c.source)
                        ?findClip(c.source.timeline,moves.get(c.source),OP):c.source.event;
                    require(invoke(result,"getContent").equals(invoke(original,"getContent"))==alias,
                        "Pattern link mismatch after write at "+c.beat+"; inspect arrangement");
                }
            }
            return Map.of("dry_run",dry,"alias",alias,"clip_count",copies.size(),"end_beat",plan.end,
                "source_moves",moves.entrySet().stream().map(m->Map.of("track_index",m.getKey().track,
                    "from_beat",m.getKey().start,"to_beat",m.getValue())).toList(),
                "marker_count",markers.size(),"sections",plan.sections.stream().map(s->Map.of("name",s.name,
                "start_beat",s.start,"repeats",s.repeats,"tracks",s.tracks)).toList());
        });
    }
}
