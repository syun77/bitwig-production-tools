package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.option;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

final class MixerActions {
    static final Map<String,Integer> PADS=Map.of("kick",36,"snare",38,"clap",39,"closed_hat",42,"open_hat",46,"crash",49,"ride",51);
    static int pad(Map<String,Object> row) {
        require(row.containsKey("role")!=row.containsKey("note"),"Supply one of role or note");
        return MidiBatch.integer(row.getOrDefault("note",PADS.get(row.getOrDefault("role",""))),0,127);
    }
    static Map<String,Object> drum(Production h,Map<String,Object> args) {
        String project=text(args,"project_name");
        int track=index(args.get("track_index")),device=index(args.getOrDefault("device_index",0));
        boolean dry=flag(args,"dry_run",true);
        var list=new DrumMachineRequest(project,track,device,new DrumMachineRequest.ListPads(null));
        var before=h.api.drumMachine(list);
        if(!args.containsKey("pads")) return before;
        var plans=new LinkedHashMap<Integer,Map<String,Object>>();
        for(var row:Composition.rows(args,"pads",128)) {
            Composition.fields(row,"role","note","volume","pan","mute","solo");
            int note=pad(row);
            var settings=new LinkedHashMap<>(row);
            settings.remove("role"); settings.remove("note");
            require(!settings.isEmpty() && plans.put(note,settings)==null,"Empty or duplicate pad");
            for(String key:settings.keySet()) {
                if(Set.of("mute","solo").contains(key)) flag(row,key,false);
                else settings.put(key,option(row,key,0,0,1));
            }
            find(before,note);
        }
        if(dry) return Map.of("dry_run",true,"before",before,"changes",plans);
        var done=new ArrayList<Integer>();
        for(var e:plans.entrySet()) {
            int note=e.getKey();
            require(find(before,note).equals(find(h.api.drumMachine(list),note)),"Pad changed: "+note);
            for(var setting:e.getValue().entrySet()) {
                require(!h.api.synthWriteBlocked(),"Stop transport; completed pads "+done);
                h.api.drumMachine(new DrumMachineRequest(project,track,device,
                    new DrumMachineRequest.SetPad(note,setting.getKey(),setting.getValue())));
            }
            var now=find(h.api.drumMachine(list),note);
            e.getValue().forEach((key,v)->require(v instanceof Number?close(number(v),number(now.get(key))):v.equals(now.get(key)),
                "Pad readback mismatch "+note+" "+key+"; completed "+done));
            done.add(note);
        }
        return Map.of("verified",true,"before",before,"after",h.api.drumMachine(list));
    }

    private static Map<?,?> find(Map<String,Object> state,int note) {
        for(Object p:(List<?>)state.get("pads"))
            if(p instanceof Map<?,?> row && Objects.equals(row.get("note"),note)) return row;
        throw invalid("Missing pad "+note);
    }

    static Map<String,Object> eq(Map<String,Object> args) {
        var values=new LinkedHashMap<String,Object>();
        int band=0;
        for(var row:Composition.rows(args,"bands",8)) {
            int i=MidiBatch.integer(row.getOrDefault("band",++band),1,8);
            String type=text(row,"type");
            boolean cut=type.equals("highpass") || type.equals("lowpass");
            require(cut || !row.containsKey("slope"),"Slope is only for cuts");
            int code=switch(type) {
                case "bell" -> 3;
                case "notch" -> 4;
                case "low_shelf" -> 5;
                case "high_shelf" -> 6;
                case "off" -> 13;
                case "lowpass","highpass" -> {
                    int slope=List.of(6,12,24,36,48).indexOf(MidiBatch.integer(row.getOrDefault("slope",12),6,48));
                    require(slope>=0,"Expected 6,12,24,36 or 48 dB/oct");
                    yield (type.equals("highpass")?List.of(10,1,11,16,17):List.of(9,0,8,14,15)).get(slope);
                }
                default -> throw invalid("Unknown EQ band type");
            };
            require(values.put("CONTENTS/TYPE"+i,code)==null,"Duplicate EQ band");
            if(code==13) { require(row.size()==(row.containsKey("band")?2:1),"Off takes no parameters");continue; }
            double freq=number(row.get("frequency_hz"));
            require(freq>0,"Expected positive frequency");
            values.put("CONTENTS/FREQ"+i,freq+" Hz");
            if(!cut && code!=4) values.put("CONTENTS/GAIN"+i,option(row,"gain_db",0,-30,30));
            else require(!row.containsKey("gain_db"),"No gain for cuts/notches");
            values.put("CONTENTS/Q"+i,Math.log10(option(row,"q",cut?.707:1,.01,100)));
        }
        return values;
    }

    static Map<String,Object> effect(Production host,String op,Map<String,Object> args) {
        String project=text(args,"project_name");
        int track=args.containsKey("track_index")?index(args.get("track_index")):-1;
        require((track==-1)==flag(args,"master",false),"Specify track_index or master=true");
        int device=index(args.get("device_index"));
        boolean dry=flag(args,"dry_run",true);
        var values=new LinkedHashMap<String,Object>();
        String expected;
        if(op.equals("eq_set")) {
            expected="EQ+";
            values.putAll(eq(args));
        } else {
            expected=text(args,"device_name");
            require(args.get("values") instanceof Map<?,?> m && !m.isEmpty(),"Provide effect parameters");
            ((Map<?,?>)args.get("values")).forEach((k,v)->{
                String key=k.toString().toUpperCase(Locale.ROOT);
                if(key.equals("DECAY")) key="REVERB_TIME";
                if(key.equals("PRE_DELAY")) key="PRE-DELAY";
                if(!key.startsWith("CONTENTS/")) key="CONTENTS/"+key;
                require(values.put(key,v)==null,"Duplicate effect parameter");
            });
        }
        var preview=NativeDeviceParameters.execute(host.reader,project,track,device,values,false,true);
        require(expected.equalsIgnoreCase((String)preview.get("device_name")),"Device mismatch: "+preview.get("device_name"));
        if(dry) return preview;
        require(!host.api.synthWriteBlocked(),"Stop playback, recording and automation writing");
        return NativeDeviceParameters.execute(host.reader,project,track,device,values,false,false,expected);
    }
}
