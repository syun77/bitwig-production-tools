package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

public final class Composition {
    private final BitwigArrangementReader reader;
    private final BitwigApiFacade api;
    private final PrismSession prism;
    public Composition(BitwigArrangementReader reader,BitwigApiFacade api,MixSession mix) {
        this.reader=reader;
        this.api=api;
        prism=new PrismSession(reader,api,mix);
    }
    static void fields(Map<String,Object> row,String... keys) {
        require(Set.of(keys).containsAll(row.keySet()),"Unexpected property, expected "+Arrays.toString(keys));
    }
    static List<Map<String,Object>> rows(Map<String,Object> args,String key,int max) {
        if(!(args.get(key) instanceof List<?> list) || list.isEmpty() || list.size()>max)
            throw invalid("Expected 1.."+max+" "+key);
        var result=new ArrayList<Map<String,Object>>();
        for(Object item:list) {
            if(!(item instanceof Map<?,?> map)) throw invalid("Expected object in "+key);
            var row=new LinkedHashMap<String,Object>();
            map.forEach((k,v)->row.put((String)k,v));
            result.add(row);
        }
        return result;
    }
    public synchronized Map<String,Object> run(String op,Map<String,Object> args) {
        if(op.startsWith("prism_")) return prism.run(op,args);
        if(op.startsWith("automation_")) return new AutomationBatch(op,args,api).run(reader);
        return MidiBatch.run(op,args,reader,api);
    }

    record Role(String name,double target) {}
    static final List<String> ROLES=List.of("kick","bass","lead","snare","clap","drums","hats","arp","pad","fx","vocal");
    static Map<Integer,Role> roles(Map<String,Object> args) {
        String genre=args.containsKey("genre")?text(args,"genre").toLowerCase(Locale.ROOT):"trance";
        int[] levels=switch(genre) {
            case "trance","90s trance" -> new int[]{-18,-21,-21,-24,-24,-21,-28,-27,-29,-32,-20};
            case "house" -> new int[]{-18,-20,-23,-24,-23,-21,-26,-28,-30,-32,-20};
            case "techno" -> new int[]{-17,-20,-24,-24,-25,-20,-26,-26,-30,-30,-23};
            case "pop" -> new int[]{-21,-22,-23,-23,-24,-22,-29,-28,-30,-33,-18};
            default -> throw invalid("Expected trance, house, techno or pop");
        };
        var result=new LinkedHashMap<Integer,Role>();
        for(var item:rows(args,"tracks",32)) {
            fields(item,"track_index","role","target_lufs");
            int i=index(item.get("track_index"));
            String role=text(item,"role").toLowerCase(Locale.ROOT);
            int position=ROLES.indexOf(role);
            require(position>=0,"Expected role in "+ROLES);
            double value=number(item.getOrDefault("target_lufs",levels[position]));
            require(value>=-60 && value<=-6,"Expected -60..-6 LUFS");
            require(result.put(i,new Role(role,value))==null,"Duplicate track");
        }
        return result;
    }
}
