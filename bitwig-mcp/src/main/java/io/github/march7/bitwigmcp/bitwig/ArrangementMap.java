package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

final class ArrangementMap {
    record Block(int track,String type,String name,double start,double end,int events,boolean muted) {}
    static Map<String,Object> build(ProjectAssets project,Map<String,Object> args) throws Exception {
        double[] bounds=project.range(args);
        double meter=MasterAudio.option(args,"beats_per_bar",4,.25,32);
        var markers=project.reader().listCueMarkers();
        var ranges=StudioWorkflow.split(bounds,((List<?>)markers.get("markers")).isEmpty()
            ?List.of():Composition.rows(markers,"markers",4096));
        var names=new TreeMap<Integer,String>();
        var blocks=new ArrayList<Block>();
        for(var t:project.notes().tracks()) {
            names.put(t.index(),t.name());
            for(var c:t.clips()) blocks.add(new Block(t.index(),"MIDI",c.name(),c.startBeats(),c.startBeats()+c.durationBeats(),
                c.contentNoteCount(),c.muted() || !t.active()));
        }
        var audio=project.reader().listArrangerAudio(null);
        for(Object item:(List<?>)audio.get("tracks")) {
            var track=(Map<?,?>)item;
            int i=index(track.get("track_index"));
            names.put(i,(String)track.get("track_name"));
            for(Object obj:(List<?>)track.get("clips")) {
                var c=(Map<?,?>)obj;
                blocks.add(new Block(i,"Audio",(String)c.get("name"),number(c.get("start_beat")),number(c.get("end_beat")),
                    ((List<?>)c.get("events")).size(),false));
            }
        }
        blocks.removeIf(b->b.end<=bounds[0] || b.start>=bounds[1]);
        var sections=new ArrayList<Map<String,Object>>();
        for(var r:ranges) {
            var active=new TreeSet<Integer>();
            for(var b:blocks) if(!b.muted && b.end>r.start() && b.start<r.end()) active.add(b.track);
            sections.add(Map.of("name",r.name(),"start_beat",r.start(),"end_beat",r.end(),"tracks",active,"track_count",active.size()));
        }
        var out=new LinkedHashMap<String,Object>();
        out.put("project_name",project.name());
        out.put("sections",sections);
        out.put("markers",markers.get("markers"));
        out.put("tracks",names);
        out.put("blocks",blocks);
        out.put("beats_per_bar",meter);
        if(args.containsKey("output_path")) {
            Path path=MasterAudio.fresh(text(args,"output_path"));
            require(path.toString().endsWith(".html"),"Use .html");
            Files.writeString(path,html(out),StandardOpenOption.CREATE_NEW);
            out.put("output_path",path.toString());
        }
        // Convert records to plain JSON values for MCP clients.
        return JsonMapper.shared().readValue(JsonMapper.shared().writeValueAsString(out),new tools.jackson.core.type.TypeReference<Map<String,Object>>(){});
    }
    static String html(Map<String,Object> data) throws Exception {
        try(var in=ArrangementMap.class.getResourceAsStream("/arrangement-map.html")) {
            return new String(in.readAllBytes(),StandardCharsets.UTF_8).replace("/*DATA*/",
                JsonMapper.shared().writeValueAsString(data).replace("<","\\u003c"));
        }
    }
}
