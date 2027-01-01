package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Production.*;

record StudioWorkflow(Production host, ProjectAssets project, Job job) {
    record Range(String name,double start,double end) {
        Range {
            require(Double.isFinite(start) && Double.isFinite(end) && end>start && start>=0,"Invalid range: "+name);
        }
        double[] bounds() { return new double[]{start,end}; }
    }

    Map<String,Object> run(String op,Map<String,Object> args) throws Exception {
        return switch(op) {
            case "mix_analyze_sections" -> sections(args);
            case "music_preview" -> preview(args);
            case "master_finalize" -> new MasterFinalize(host,project,job).run(args);
            default -> throw invalid("Unknown workflow");
        };
    }

    static List<Range> split(double[] bounds,List<Map<String,Object>> markers) {
        var cuts=new TreeMap<Double,String>();
        for(var row:markers) {
            double beat=number(row.get("beat"));
            if(beat>=bounds[0] && beat<bounds[1])
                cuts.merge(beat,Objects.toString(row.get("name"),""),(a,b)->a+" / "+b);
        }
        cuts.putIfAbsent(bounds[0],"Start");
        require(cuts.size()<=128,"Supply at most 128 ranges");
        var result=new ArrayList<Range>();
        cuts.forEach((beat,name)->result.add(new Range(name,beat,
            cuts.higherKey(beat)==null?bounds[1]:cuts.higherKey(beat))));
        return result;
    }

    List<Range> ranges(Map<String,Object> args) {
        if(args.containsKey("ranges")) {
            var result=new ArrayList<Range>();
            for(var row:Composition.rows(args,"ranges",128)) {
                var range=new Range(text(row,"name"),number(row.get("start_beat")),number(row.get("end_beat")));
                require(result.isEmpty() || range.start>=result.getLast().end,"Order ranges without overlap");
                result.add(range);
            }
            return result;
        }
        var cues=project.reader().listCueMarkers();
        return split(project.range(args),((List<?>)cues.get("markers")).isEmpty()
            ?List.of():Composition.rows(cues,"markers",4096));
    }

    private Map<String,Object> measure(Range range,Integer track) throws Exception {
        job.check();
        Path wav=scratch();
        try {
            host.bounce(project.name(),range.bounds(),wav,track,null);
            var m=analyze(wav);
            m.put("warnings",warnings(m));
            job.done++;
            return m;
        } finally { discard(wav); }
    }

    private Map<String,Object> sections(Map<String,Object> args) throws Exception {
        var ranges=ranges(args);
        var tracks=args.containsKey("tracks")?MixSession.tracks(args):List.<Integer>of();
        job.total=ranges.size()*(1+tracks.size());
        require(job.total<=512,"More than 512 renders; split the request");
        var rows=new ArrayList<Map<String,Object>>();
        Number previous=null;
        for(var r:ranges) {
            var m=measure(r,null);
            var stems=new LinkedHashMap<String,Object>();
            for(int i:tracks) stems.put(Integer.toString(i),measure(r,i));
            if(m.get("integrated_lufs") instanceof Number level) {
                if(previous!=null) m.put("delta_lu",level.doubleValue()-previous.doubleValue());
                previous=level;
            } else previous=null;
            rows.add(Map.of("name",r.name,"start_beat",r.start,"end_beat",r.end,"master",m,"tracks",stems));
        }
        return Map.of("sections",rows);
    }

    private Map<String,Object> preview(Map<String,Object> args) throws Exception {
        var bounds=project.range(args);
        var tracks=args.containsKey("tracks")?MixSession.tracks(args):List.<Integer>of();
        var alternate=args.containsKey("after_path")?input(text(args,"after_path")):null;
        Path dir=Files.createDirectory(fresh(text(args,"output_dir")));
        Path mix=dir.resolve("Preview.wav");
        var files=new ArrayList<String>();
        job.total=1+tracks.size()+(alternate==null?0:1);
        host.bounce(project.name(),bounds,mix,null,null);
        files.add(mix.toString());
        job.done++;
        var result=new LinkedHashMap<String,Object>();
        var metrics=analyze(mix);
        result.put("master",metrics);
        result.put("files",files);
        result.put("audio_uri",mix.toUri().toString());
        for(int i:tracks) {
            job.check();
            Path file=dir.resolve("Track-"+i+".wav");
            host.bounce(project.name(),bounds,file,i,null);
            files.add(file.toString());
            job.done++;
        }
        if(alternate!=null) {
            job.check();
            require(Math.abs(number(metrics.get("duration_seconds"))-number(
                io.github.march7.bitwigmcp.features.samples.SampleAudio.measure(alternate).get("duration_seconds")))<.01,
                "A/B needs the same duration; preview retained in "+dir);
            Path ab=dir.resolve("AB");
            result.put("comparison",compare(mix,alternate,ab));
            files.add(ab.resolve("A.wav").toString());
            files.add(ab.resolve("B.wav").toString());
            job.done++;
        }
        return result;
    }
}
