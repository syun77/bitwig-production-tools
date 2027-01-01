package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Composition.*;

record AutomationBatch(String op,Map<String,Object> args,BitwigApiFacade api) {
    record Point(double beat,double value,String shape,double curvature) {
        Point {
            require(Double.isFinite(beat) && beat>=0 && value>=0 && value<=1 && curvature>=-1 && curvature<=1
                && Set.of("linear","hold").contains(shape),"Invalid automation point at "+beat);
        }
        Map<String,Object> info() {
            return Map.of("beat",beat,"value",value,"shape",shape,"curvature",curvature);
        }
    }
    static Point point(Map<String,Object> row,boolean discrete) {
        fields(row,"beat","value","shape","curvature");
        return new Point(number(row.get("beat")),number(row.get("value")),
            row.containsKey("shape")?text(row,"shape"):discrete?"hold":"linear",number(row.getOrDefault("curvature",0)));
    }
    static Point timedPoint(Map<String,Object> row,boolean discrete,double beats) {
        require(row.containsKey("beat")!=row.containsKey("bar"),"Specify beat or bar");
        if(row.containsKey("beat")) return point(row,discrete);
        var converted=new HashMap<>(row);
        converted.put("beat",(MidiBatch.integer(converted.remove("bar"),1,1000000)-1)*beats);
        return point(converted,discrete);
    }
    static List<Point> generate(String op,Map<String,Object> args) {
        double start=number(args.get("start_beat")),end=number(args.get("end_beat"));
        require(start>=0 && end>start,"Expected increasing beat range");
        boolean lfo=op.equals("automation_generate_lfo");
        double period=lfo?number(args.get("period_beats")):end-start;
        double from=number(args.get("from")),to=number(args.get("to"));
        require(from>=0 && from<=1 && to>=0 && to<=1 && period>0,"Invalid endpoints or period");
        String curve=args.containsKey("curve")?text(args,"curve"):lfo?"sine":"linear";
        int steps=MidiBatch.integer(args.getOrDefault("steps",lfo?16:32),2,1024);
        double total=(end-start)/period*steps;
        require(total>0 && total<=2047,"Limit is 2048 points");
        var result=new ArrayList<Point>();
        for(int i=0;i<=Math.ceil(total);i++) {
            double beat=i>=total?end:start+period*((double)i/steps);
            double x=lfo?Math.min(i,total)/steps:(double)i/steps;
            if(lfo) x-=Math.floor(x);
            double value=lfo?switch(curve) {
                case "sine" -> .5-.5*Math.cos(2*Math.PI*x);
                case "triangle" -> 1-Math.abs(2*x-1);
                case "square" -> x<.5?1:0;
                case "saw" -> x;
                case "pumping" -> Math.sin(x*Math.PI/2);
                default -> throw invalid("Expected sine, square, saw or triangle");
            }:switch(curve) {
                case "linear" -> x;
                case "exponential" -> Math.expm1(4*x)/Math.expm1(4);
                case "logarithmic" -> Math.log1p(Math.expm1(4)*x)/4;
                case "s_curve","smooth" -> x*x*(3-2*x);
                default -> throw invalid("Expected linear, exponential, logarithmic or s_curve");
            };
            result.add(new Point(beat,Math.clamp(from+(to-from)*value,0,1),
                curve.equals("square") || (curve.equals("saw") || curve.equals("pumping")) && i%steps==steps-1?"hold":"linear",0));
        }
        return result;
    }
    Map<String,Object> run(BitwigArrangementReader reader) {
        String parameter=text(args,"parameter");
        Integer device=args.containsKey("device_index")?index(args.get("device_index")):null;
        require(device!=null || Set.of("pan","mute","volume").contains(parameter),"Invalid mixer parameter");
        return BitwigTrackAutomation.access(reader,new TrackAutomation(index(args.get("track_index")),parameter,
            device,"list",null,null,null,null,null),this);
    }

    static TrackAutomation edit(TrackAutomation target,Point p,String action) {
        return new TrackAutomation(target.track(),target.parameter(),target.deviceIndex(),action,p.beat,null,p.value,p.shape,p.curvature);
    }

    Map<String,Object> perform(Object project,Object track,BitwigTrackAutomation.Lane lane,TrackAutomation target)
            throws ReflectiveOperationException {
        BitwigFm4.requireProject(project,text(args,"project_name"),op);
        boolean dry=flag(args,"dry_run",true);
        var existing=new TreeMap<Double,Point>();
        for(var row:lane.read(target)) {
            Point p=point(row,lane.discrete());
            existing.put(p.beat,p);
        }
        List<Point> planned;
        boolean scale=op.equals("automation_scale");
        if(op.startsWith("automation_generate")) planned=generate(op,args);
        else if(scale || op.equals("automation_copy")) {
            double start=number(args.get("start_beat")),end=number(args.get("end_beat"));
            require(start>=0 && start<end,"Invalid source range");
            double dest=scale?start:number(args.get("destination_beat"));
            double factor=number(args.getOrDefault("time_scale",1));
            double gain=number(args.getOrDefault("gain",1)),offset=number(args.getOrDefault("offset",0));
            require(dest>=0 && factor>0,"Expected positive time scale and nonnegative destination");
            planned=existing.subMap(start,true,end,true).values().stream().map(p->
                new Point(dest+(p.beat-start)*factor,p.value*gain+offset,p.shape,p.curvature)).toList();
        } else planned=rows(args,"points",2048).stream().map(r->timedPoint(r,lane.discrete(),MasterAudio.option(args,"beats_per_bar",4,.125,64))).toList();
        require(!planned.isEmpty() && planned.size()<=2048,"Expected 1..2048 points");
        var updates=new TreeMap<Double,Point>();
        for(Point p:planned) {
            double beat=lane.canonicalBeat(p.beat);
            require(!lane.discrete() || p.shape.equals("hold") && p.curvature==0,"Discrete controls need hold points");
            require(updates.put(beat,new Point(beat,p.value,p.shape,p.curvature))==null,"Duplicate beat after quantization");
        }
        var removed=new TreeMap<Double,Point>();
        if(scale) removed.putAll(existing.subMap(number(args.get("start_beat")),true,number(args.get("end_beat")),true));
        boolean replace=flag(args,"replace",false);
        for(double beat:updates.keySet()) if(existing.containsKey(beat) && !removed.containsKey(beat)) {
            require(replace,"Existing point at "+beat+"; specify replace=true to overwrite matching beats");
            removed.put(beat,existing.get(beat));
        }
        if(!dry) {
            Object raw=invoke(track,"getTarget");
            modifyProject(project,()->{
                require(!api.synthWriteBlocked(),"Stop playback, recording and automation writing");
                // Bitwig can generate an initial point when creating the lane.
                // Capture it before writing, and preserve it unless explicitly addressed.
                if(existing.isEmpty()) {
                    lane.ensureLane(raw);
                    for(var row:lane.read(target)) {
                        Point p=point(row,lane.discrete());
                        existing.put(p.beat,p);
                        if(updates.containsKey(p.beat)) removed.put(p.beat,p);
                    }
                }
                var added=new ArrayList<Point>();
                var deleted=new ArrayList<Point>();
                try {
                    // Keep at least one point in the lane even while moving the final point.
                    for(Point p:updates.values()) {
                        Point old=removed.get(p.beat);
                        lane.edit(edit(target,p,old==null?"add":"update"),raw);
                        if(old==null) added.add(p);
                        else deleted.add(old);
                    }
                    for(Point p:removed.values()) if(!updates.containsKey(p.beat)) {
                        lane.edit(edit(target,p,"delete"),raw);
                        deleted.add(p);
                    }
                    var actual=lane.read(target);
                    require(actual.size()==existing.size()-removed.size()+updates.size(),"Point count mismatch");
                    int found=0;
                    for(var row:actual) {
                        Point want=updates.get(number(row.get("beat")));
                        if(want==null) continue;
                        found++;
                        require(lane.discrete() || Math.abs(number(row.get("value"))-want.value)<1e-5,
                            "Point value mismatch at "+want.beat);
                    }
                    require(found==updates.size(),"Time mismatch");
                } catch(ReflectiveOperationException | RuntimeException failure) {
                    for(Point p:deleted) lane.edit(edit(target,p,updates.containsKey(p.beat)?"update":"add"),raw);
                    for(Point p:added) lane.edit(edit(target,p,"delete"),raw);
                    throw failure;
                }
                return true;
            });
        }
        return Map.of("dry_run",dry,"parameter",target.parameter(),"track_index",target.track(),
            "removed",removed.size(),"point_count",updates.size(),"points",updates.values().stream().map(Point::info).toList());
    }
}
