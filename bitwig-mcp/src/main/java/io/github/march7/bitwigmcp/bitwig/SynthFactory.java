package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.features.presets.PresetRecommender.Request;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;

public final class SynthFactory {
    record Catalog(Map<String,String> labels, Map<String,Integer> steps, Map<String,Map<String,Double>> patches) {}
    static final Catalog DENS = new JsonMapper().readValue(
        SynthFactory.class.getResourceAsStream("/dens8/catalog.json"), Catalog.class);

    static Map<String,Double> patch(String id) {
        if (!id.equals("template:supersaw")) return DENS.patches.get(id);
        var values = new LinkedHashMap<>(DENS.patches.get("dens8:Leads/Super-Saw"));
        values.putAll(Map.of("Volume",.15,"Unison",1.,"Polyphony",15./31,"UnisonVoices",7./31,
            "UnisonDetune",.32,"Osc2Detune",.125,"Osc1SawWave",1.,"Osc2SawWave",1.,
            "Osc1PulseWave",0.,"Osc2PulseWave",0.));
        values.putAll(Map.of("Osc1Vol",.92,"Osc2Vol",.87,"FilterCutoff",.65,
            "Osc1Pitch",.5,"Osc2Pitch",.5,"Tune",.5,"Transpose",.5));
        double[] pan = {.12,.88,.4,.6,.24,.76,.48,.52};
        for (int i=0;i<pan.length;i++) values.put("PanVoice"+(i+1),pan[i]);
        return values;
    }

    private record Entry(String id,String plugin,String name,String category,String tags,int score) {}
    private static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
    private static String category(String role) {
        String s = lower(role);
        for (String row : List.of("lead|リード","pad|パッド","bass|ベース","pluck|プラック|arp|アルペジオ",
                "keys|piano|ピアノ|chord|コード","strings|ストリングス","fx|効果音","brass|ブラス",
                "bell|ベル","percussion|drum|ドラム")) {
            String[] terms = row.split("[|]");
            for (String t : terms) if (s.contains(t)) return terms[0];
        }
        return s;
    }

    public static Map<String,Object> recommend(Request request) {
        String role = category(request.role());
        String genre = lower(request.genre());
        String desc = lower(request.description());
        var pool = new ArrayList<Entry>();
        if (request.plugins().contains("DENS8")) DENS.patches.forEach((id,values)->{
            String cat = id.substring(6,id.indexOf('/'));
            String name = id.substring(id.lastIndexOf('/')+1);
            boolean stack = values.getOrDefault("Unison",0.)>.5 && values.getOrDefault("UnisonVoices",0.)>.03;
            String tags = "analog " + (stack ? "unison detuned " : "")
                + (values.getOrDefault("Osc1SawWave",0.)>.5 ? "saw " : "")
                + (values.getOrDefault("FilterCutoff",0.)>.65 ? "bright " : "warm ")
                + (Math.abs(values.getOrDefault("PanVoice1",.5)-values.getOrDefault("PanVoice2",.5))>.3 ? "wide " : "");
            rank(pool,id,"DENS8",name,cat,tags,role,genre,desc);
        });
        if (request.plugins().contains("PHAZ6")) for (var v : Phaz6Catalog.VOICES.values())
            rank(pool,v.id(),"PHAZ6",v.name(),v.category(),"fm",role,genre,desc);
        pool.sort(Comparator.comparingInt(Entry::score).reversed().thenComparing(Entry::id));
        var picks = new ArrayList<Map<String,Object>>();
        var counts = new HashMap<String,Integer>();
        int eligible = pool.size();
        while (!pool.isEmpty() && picks.size()<request.limit()) {
            var best = Collections.max(pool, Comparator.comparingInt(e ->
                e.score - (request.diverse()? 20*counts.getOrDefault(e.plugin,0):0)));
            pool.remove(best);
            counts.merge(best.plugin,1,Integer::sum);
            picks.add(Map.of("id",best.id,"preset_id",best.id,"plugin",best.plugin,"name",best.name,
                "category",best.category,"rank",picks.size()+1,"rank_score",best.score,"tone_tags",List.of(best.tags.trim().split(" +")),
                "next_tool",best.plugin.equals("PHAZ6")?"phaz6_preset_select":"dens8_preset_plan"));
        }
        return Map.of("presets",picks,"eligible",eligible,"basis","factory_metadata_and_parameters",
            "measured",false,"genre",request.genre(),"role",request.role());
    }

    private static void rank(List<Entry> pool,String id,String plugin,String name,String cat,String tags,
                             String role,String genre,String desc) {
        if (!category(cat).equals(role) && !lower(name).contains(role)) return;
        String text = lower(name)+" "+tags;
        int score = 40;
        if (genre.matches(".*(trance|トランス|edm).*")) {
            if (text.contains("saw")) score+=8;
            if (text.contains("unison")) score+=6;
        }
        if (genre.matches(".*(jazz|ジャズ|funk).*") && tags.contains("fm")) score+=6;
        for (String term : (genre+" "+desc).split("[^\\p{L}0-9]+"))
            if (term.length()>1 && text.replace("-","").contains(term)) score+=10;
        if ((desc.contains("saw")||desc.contains("ノコギリ")) && text.contains("saw")) score+=8;
        if (desc.contains("広") && tags.contains("wide") || desc.contains("明る") && tags.contains("bright")) score+=8;
        pool.add(new Entry(id,plugin,name,cat,tags,score));
    }
}
