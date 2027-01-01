package io.github.march7.bitwigmcp.bitwig;

import java.io.*;
import java.util.*;
import io.github.march7.bitwigmcp.bitwig.SynthEdits.*;
import io.github.march7.bitwigmcp.bitwig.SynthParameters.Raw;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Composition.*;

final class PrismSession implements Host<PrismSession.State> {
    static final List<String> PRESETS=List.of("Init","Kawaii Future Bass","Melodic Dubstep","Trance","Progressive House");
    record Control(double min,double max,double step,double[] factory) {
        double display(double x) { return min+x*(max-min); }
        double snap(double x) {
            require(x>=0 && x<=1,"Expected 0..1");
            return step==0?x:Math.round(x*(max-min)/step)*step/(max-min);
        }
    }
    static final Map<String,Control> CONTROLS=load();
    private static Map<String,Control> load() {
        var map=new LinkedHashMap<String,Control>();
        try(var input=new BufferedReader(new InputStreamReader(
                PrismSession.class.getResourceAsStream("/prism/controls.tsv"),java.nio.charset.StandardCharsets.UTF_8))) {
            for(String line;(line=input.readLine())!=null;) {
                String[] cols=line.split("\t");
                double[] values=Arrays.stream(cols).skip(1).mapToDouble(Double::parseDouble).toArray();
                map.put(cols[0],new Control(values[0],values[1],values[2],Arrays.copyOfRange(values,3,8)));
            }
        } catch(IOException e) { throw new UncheckedIOException(e); }
        return Collections.unmodifiableMap(map);
    }
    record State(Address address,Identity identity,Map<String,Raw> raw,Map<String,String> paths,
                 Map<String,Double> values,String pluginId) implements Snapshot<Double> {
        public double normalized(String key,Double value) { return value; }
        public boolean matches(String key,Double expected) {
            return values.containsKey(key) && close(values.get(key),expected);
        }
        void check(State now) {
            require(paths.equals(now.paths) && raw.equals(now.raw),"Prism XT controls changed. Inspect again.");
        }
        boolean complete() {
            return values.size()==CONTROLS.size() ||
                (values.size()==CONTROLS.size()-1 && !values.containsKey("PX FX Pluck"));
        }
        public Map<String,Object> response() {
            var entries=new LinkedHashMap<String,Object>();
            values.forEach((key,x)->{
                var spec=CONTROLS.get(key);
                entries.put(key,Map.of("path",paths.get(key),"normalized",x,"display_value",spec.display(x),
                    "minimum",spec.min,"maximum",spec.max,"step",spec.step));
            });
            return Map.of("project_name",address.project(),"track_index",address.track(),"device_index",address.device(),
                "plugin_id",pluginId,"values",entries,"presets",PRESETS,"editable",complete(),
                "unsupported",CONTROLS.keySet().stream().filter(k->!values.containsKey(k)).toList());
        }
    }
    private final BitwigArrangementReader reader;
    private final BitwigApiFacade api;
    private final SynthEdits<Double,State> session;
    private final MixSession mix;
    PrismSession(BitwigArrangementReader reader,BitwigApiFacade api,MixSession mix) {
        this.mix=mix;
        this.reader=reader;
        this.api=api;
        session=new SynthEdits<>("prism",this,System::nanoTime);
    }
    static State state(Address address,SynthParameters scan) {
        var paths=new LinkedHashMap<String,String>();
        var raw=new LinkedHashMap<String,Raw>();
        var values=new LinkedHashMap<String,Double>();
        for(String key:CONTROLS.keySet()) {
            String path=scan.uniquePath(key);
            if(path==null) continue;
            Raw item=scan.raw().get(path);
            if(item.value()>=0 && item.value()<=1) {
                paths.put(key,path);
                raw.put(path,item);
                values.put(key,item.value());
            }
        }
        return new State(address,new Identity(scan.project(),scan.track(),scan.device()),raw,paths,values,scan.pluginId());
    }
    private SynthParameters scan(Object project,Class<?> group,Address a,Identity expected) throws ReflectiveOperationException {
        var scan=SynthParameters.read(project,group,a.project(),a.track(),a.device(),"prism",SynthPlugin.PRISM);
        if(expected!=null) expected.check(scan.project(),scan.track(),scan.device(),"prism");
        return scan;
    }
    public State read(Address a,Identity expected) {
        return reader.readProject("prism_inspect",(p,n,g)->state(a,scan(p,g,a,expected)));
    }
    public void write(State before,Map<String,Double> edits,List<String> sent) {
        reader.readProject("prism_apply",(p,n,g)->BitwigArrangementReader.modifyProject(p,()->{
            var scan=scan(p,g,before.address,before.identity);
            before.check(state(before.address,scan));
            require(api.isAudioEngineActive(),"Activate audio first");
            scan.write("prism",api,edits.keySet().stream().map(before.paths::get).toList(),edits,sent,before.paths::get);
            return true;
        }));
    }
    public Map<String,Object> audition(State s,int note,int velocity,int duration) {
        var names=reader.readProject("prism_audition",(p,n,g)->{
            s.check(state(s.address,scan(p,g,s.address,s.identity)));
            return SynthParameters.trackNames(p,g,s.address);
        });
        return api.auditionSynth("Prism XT",s.address,names,note,velocity,duration);
    }
    static List<Map<String,Object>> changes(State s,Map<String,Double> to) {
        var changes=new ArrayList<Map<String,Object>>();
        to.forEach((key,value)->{
            double x=CONTROLS.get(key).snap(value);
            if(!s.matches(key,x)) changes.add(Map.of("key",key,"from",s.values.get(key),"to",x));
        });
        return changes;
    }
    static List<List<Map<String,Object>>> variations(State s,int seed,int count) {
        var random=new Random(seed);
        var result=new ArrayList<List<Map<String,Object>>>();
        for(int i=0;i<count;i++) {
            var variation=new LinkedHashMap<String,Double>();
            s.values.forEach((key,x)->{
                if(key.startsWith("PX Easy ") && !key.equals("PX Easy Output"))
                    variation.put(key,Math.clamp(x+.24*(random.nextDouble()-.5),0,1));
            });
            result.add(changes(s,variation));
        }
        return result;
    }
    synchronized Map<String,Object> run(String op,Map<String,Object> args) {
        if(op.equals("prism_inspect")) {
            var s=read(new Address(text(args,"project_name"),index(args.get("track_index")),index(args.get("device_index"))),null);
            var result=new LinkedHashMap<>(s.response());
            String id=SynthEdits.id();
            result.put("target_id",id);
            result.put("revision",session.remember(id,s));
            return result;
        }
        if(op.equals("prism_apply")) return session.apply(text(args,"plan_id"));
        if(op.equals("prism_revert")) return session.revert(text(args,"change_id"));
        String target=text(args,"target_id"),revision=text(args,"revision");
        State s=session.target(target,revision);
        require(s.complete(),"Incomplete PX mapping");
        s.check(session.reread(s));
        if(op.equals("prism_audition")) {
            int pitch=index(args.get("note")),velocity=index(args.get("velocity")),duration=index(args.get("duration_ms"));
            SynthEdits.checkNote("prism",pitch,velocity,duration);
            return audition(s,pitch,velocity,duration);
        }
        if(op.equals("prism_generate_variations"))
            return Map.of("variations",variations(s,index(args.getOrDefault("seed",0)),MidiBatch.integer(args.getOrDefault("count",5),1,16)));
        if(op.equals("prism_analyze")) {
            var layers=new ArrayList<String>();
            var names=List.of("Air","Main","Body","Core","Sub","Noise");
            boolean solo=names.stream().anyMatch(k->s.values.get("PX "+k+" Solo")>.5);
            for(String name:names) {
                String key="PX "+name+" ";
                if(s.values.get(key+"Level")>0 && s.values.get(key+"Mute")<.5 && (!solo||s.values.get(key+"Solo")>.5)) layers.add(name);
            }
            var result=new LinkedHashMap<String,Object>(Map.of("basis","settings","engine_prism",s.values.get("PX Engine Prism")>.5,"active_layers",layers,
                "voices",Math.round(1+31*s.values.get("PX Saw Voices")),"width",s.values.get("PX Easy Width"),
                "mono",s.values.get("PX Smart Mono")>.5));
            if(args.containsKey("start_beat")||args.containsKey("end_beat")) {
                var measured=mix.run("mix_analyze",Map.of("project_name",s.address.project(),"tracks",List.of(s.address.track()),
                    "start_beat",number(args.get("start_beat")),"end_beat",number(args.get("end_beat"))));
                s.check(session.reread(s));
                result.put("track_audio",((Map<?,?>)measured.get("tracks")).get(s.address.track()));
            }
            return result;
        }
        var values=new LinkedHashMap<String,Double>();
        if(op.equals("prism_preset_select")) {
            int id=PRESETS.indexOf(text(args,"preset"));
            require(id>=0,"Expected one of "+PRESETS);
            s.values.keySet().forEach(key->values.put(key,CONTROLS.get(key).factory[id]));
        } else {
            for(var row:rows(args,"changes",CONTROLS.size())) {
                fields(row,"key","from","to");
                String key=text(row,"key");
                require(!values.containsKey(key) && s.matches(key,number(row.get("from"))),"Duplicate, unknown or stale "+key);
                values.put(key,number(row.get("to")));
            }
        }
        var preview=changes(s,values);
        if(preview.isEmpty()) return Map.of("status","unchanged","changes",preview);
        var edits=new LinkedHashMap<String,Double>();
        for(var change:preview) edits.put((String)change.get("key"),(Double)change.get("to"));
        String plan=session.plan(target,revision,s,edits);
        if(op.equals("prism_preset_select") && !flag(args,"dry_run",true)) return session.apply(plan);
        return Map.of("plan_id",plan,"changes",preview,"expires_in_seconds",300);
    }
}
