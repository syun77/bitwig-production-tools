package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Production.*;

record MasterFinalize(Production host,ProjectAssets project,Job job) {
    static final String GAIN="CONTENTS/GAIN", CEILING="CONTENTS/CEILING";
    record Settings(double gain,double ceiling) {
        Map<String,Double> values() { return Map.of(GAIN,gain,CEILING,ceiling); }
        Settings adjust(double error,double overshoot) {
            return new Settings(Math.clamp(gain+Math.clamp(error,-9,9),-36,36),
                Math.clamp(ceiling-(overshoot>0?overshoot+.15:0),-36,0));
        }
    }

    // Guard writes and rollback against changes to the master chain during a render.
    final class Limiter {
        final int index;
        final String id;
        final List<String> chain;
        final Settings initial;
        Settings current;
        Limiter(int index) {
            this.index=index;
            chain=host.master(project.name());
            require(chain.size()==index+1 || chain.size()==index+2 && chain.getLast().equals("Tool"),
                "Use a final Peak Limiter optionally followed by Tool");
            var state=read();
            id=state.get("device_uuid").toString();
            initial=current=settings(state);
        }
        Map<String,Object> read() {
            host.api.productionPosition(project.name(),null);
            require(host.master(project.name()).equals(chain),"Master chain changed");
            var state=NativeDeviceParameters.execute(project.reader(),project.name(),-1,index,Map.of(),false);
            require("Peak Limiter".equals(state.get("device_name")),"Expected Bitwig Peak Limiter");
            return state;
        }
        Settings settings(Map<String,Object> state) {
            var params=new HashMap<String,Double>();
            for(var row:Composition.rows(state,"parameters",128)) {
                String key=text(row,"parameter");
                if(Set.of(GAIN,CEILING).contains(key)) {
                    require(!flag(row,"automated",false),"Automated "+key);
                    params.put(key,number(row.get("value")));
                }
            }
            return new Settings(number(params.get(GAIN)),number(params.get(CEILING)));
        }
        void check() {
            var state=read();
            require(id.equals(state.get("device_uuid")) && current.equals(settings(state)),
                "Limiter changed during mastering; inspect master before retrying");
        }
        void set(Settings next) {
            check();
            var state=NativeDeviceParameters.execute(project.reader(),project.name(),-1,index,next.values(),false);
            current=settings(state);
        }
    }

    Map<String,Object> run(Map<String,Object> args) throws Exception {
        Path target=fresh(text(args,"output_path"));
        require(target.toString().endsWith(".wav"),"Use a new .wav path");
        double goal=option(args,"target_lufs",-14,-40,-5);
        double peak=option(args,"true_peak",-1,-9,0);
        double tolerance=option(args,"tolerance_lu",.5,.01,3);
        int limit=MidiBatch.integer(args.getOrDefault("max_iterations",3),1,6);
        boolean apply=flag(args,"apply_to_bitwig",false);
        boolean offline=args.containsKey("wav_path");
        require(apply==args.containsKey("limiter_index"),"Supply limiter_index only with apply_to_bitwig=true");
        require(!apply || Collections.disjoint(args.keySet(),List.of("wav_path","width","lra","highpass_hz")),
            "Bitwig mode requires live audio and uses only the final limiter");
        require(!offline || !args.containsKey("start_beat") && !args.containsKey("end_beat"),
            "wav_path uses the complete file");
        var limiter=apply?new Limiter(index(args.get("limiter_index"))):null;
        var bounds=offline?null:project.range(args);
        var source=offline?input(text(args,"wav_path")):scratch();
        var result=new LinkedHashMap<String,Object>();
        var history=new ArrayList<Map<String,Object>>();
        result.put("iterations",history);
        result.put("within_tolerance",false);
        result.put("target_lufs",goal);
        result.put("true_peak_ceiling",peak);
        job.total=limit;
        boolean committed=false;
        try {
            if(!offline && !apply) host.bounce(project.name(),bounds,source,null,null);
            var options=new HashMap<>(args);
            double targetI=goal,targetTP=peak;
            if(apply) result.put("original_limiter",limiter.initial.values());
            for(int i=0;i<limit;i++) {
                job.check();
                Path wav=scratch();
                try {
                    Map<String,Object> metrics;
                    if(apply) {
                        host.bounce(project.name(),bounds,wav,null,null);
                        limiter.check();
                        metrics=analyze(wav);
                        metrics.put("limiter",limiter.current.values());
                    } else {
                        options.put("target_lufs",targetI);
                        options.put("true_peak",targetTP);
                        metrics=normalize(source,wav,options);
                        metrics.remove("output_path");
                        metrics.remove("within_tolerance");
                    }
                    history.add(metrics);
                    job.done++;
                    job.check();
                    double error=goal-number(metrics.get("integrated_lufs"));
                    double excess=number(metrics.get("true_peak_dbtp"))-peak;
                    if(Math.abs(error)<=tolerance && excess<=0) {
                        if(apply) limiter.check();
                        Files.copy(wav,target);
                        committed=true;
                        result.put("within_tolerance",true);
                        result.put("output_path",target.toString());
                        break;
                    }
                    if(i+1==limit) break;
                    if(apply) limiter.set(limiter.current.adjust(error,excess));
                    else {
                        targetI=Math.clamp(targetI+error,-40,-5);
                        if(excess>0) targetTP=Math.max(-9,targetTP-excess-.15);
                    }
                } finally { discard(wav); }
            }
            result.put("applied_to_bitwig",apply && committed);
            return result;
        } finally {
            if(!offline) discard(source);
            if(apply && !committed && !limiter.current.equals(limiter.initial)) limiter.set(limiter.initial);
        }
    }
}
