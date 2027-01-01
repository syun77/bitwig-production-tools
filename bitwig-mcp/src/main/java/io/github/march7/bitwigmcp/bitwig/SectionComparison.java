package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;

final class SectionComparison {
    static String monitor(String mode) {
        return switch(mode) {
            case "stereo" -> "anull";
            case "mono" -> "aformat=channel_layouts=stereo,pan=mono|c0=0.5*c0+0.5*c1";
            case "bass" -> "lowpass=f=150";
            case "high" -> "highpass=f=4000";
            default -> throw invalid("Expected stereo, mono, bass or high");
        };
    }
    static Map<String,Object> run(Map<String,Object> args,Production.Job job) throws Exception {
        var files=List.of(input(text(args,"wav_path")),input(text(args,"after_path")));
        Path dir=fresh(text(args,"output_dir"));
        String filter=monitor(textOrStereo(args));
        var sections=Composition.rows(args,"excerpts",16);
        var ranges=new ArrayList<StudioWorkflow.Range>();
        for(var s:sections) {
            double start=number(s.get("start_seconds")),duration=number(s.get("duration_seconds"));
            require(duration>=1 && duration<=30,"Each excerpt must be 1..30 seconds");
            ranges.add(new StudioWorkflow.Range(text(s,"name"),start,start+duration));
        }
        job.total=ranges.size();
        Map<String,Object> first=Map.of();
        var parts=new ArrayList<Path>();
        var results=new ArrayList<Map<String,Object>>();
        Files.createDirectory(dir);
        for(var r:ranges) {
            job.check();
            String trim="atrim=start="+r.start()+":end="+r.end()+",asetpts=PTS-STARTPTS,"+filter;
            var levels=new double[2];
            for(int i=0;i<2;i++) {
                var m=meter(files.get(i),trim+","+loudness(Map.of()));
                require(m.containsKey("input_i"),"Silent or missing excerpt: "+r.name());
                levels[i]=m.get("input_i");
            }
            double target=Math.min(levels[0],levels[1]);
            for(int i=0;i<2;i++) {
                var path=dir.resolve((job.done+1)+(i==0?"-A.wav":"-B.wav"));
                process(files.get(i),trim+",volume="+(target-levels[i])+"dB,afade=t=in:d=0.015,afade=t=out:st="+
                    (r.end()-r.start()-.03)+":d=0.03",path,"pcm_s16le");
                var audio=SampleAudio.measure(path);
                require(Math.abs(number(audio.get("duration_seconds"))-(r.end()-r.start()))<.001,
                    "Excerpt runs beyond file: "+r.name());
                if(parts.isEmpty()) first=audio;
                require(first.get("sample_rate").equals(audio.get("sample_rate"))
                    && first.get("channels").equals(audio.get("channels")),"Incompatible audio formats");
                parts.add(path);
            }
            results.add(Map.of("name",r.name(),"before_lufs",levels[0],"after_lufs",levels[1],"target_lufs",target,
                "start_seconds",r.start(),"duration_seconds",r.end()-r.start()));
            job.done++;
        }
        Path output=dir.resolve("AB.wav");
        join(parts,output);
        return new LinkedHashMap<>(Map.of("sections",results,"audio_uri",output.toUri().toString(),"order","A,B per section"));
    }
    static String textOrStereo(Map<String,Object> args) {
        return args.containsKey("monitor")?text(args,"monitor"):"stereo";
    }
}
