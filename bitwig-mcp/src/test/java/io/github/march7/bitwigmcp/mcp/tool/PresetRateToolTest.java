package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.features.presets.*;
import io.github.march7.bitwigmcp.common.data.ArrangementPianoRollSnapshot.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PresetRateToolTest {
    @TempDir Path root;
    private PresetIndex index;
    private final Map<String,Object> options=Map.of("genre","EDM","role","Pluck");

    private void seed() throws Exception { seed(false); }

    private void seed(boolean contrasting) throws Exception { seed(contrasting,List.of("A","B")); }

    private void seed(boolean contrasting,List<String> names) throws Exception {
        index=new PresetIndex(root,root.resolve("db"));
        var folder=Files.createDirectories(root.resolve("Hive"));
        for (String name:names) Files.writeString(folder.resolve(name+".bwpreset"),name);
        index.refresh();
        try (var db=new org.sqlite.JDBC().connect("jdbc:sqlite:"+root.resolve("db"),new Properties());
             var stmt=db.createStatement()) {
            stmt.executeUpdate("UPDATE presets SET category='Pluck'");
        }
        int rate=44100;
        var buf=ByteBuffer.allocate(44+rate*4).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(0x46464952).putInt(36+rate*4).putInt(0x45564157).putInt(0x20746d66).putInt(16)
           .putShort((short)1).putShort((short)2).putInt(rate).putInt(rate*4)
           .putShort((short)4).putShort((short)16).putInt(0x61746164).putInt(rate*4);
        for (int i=0;i<rate;i++) {
            short v=i>=rate*0.7 ? 0 : (short)(10000*Math.sin(2*Math.PI*440*i/rate));
            buf.putShort(v).putShort(v);
        }
        var preview=new PresetPreviews(index,null);
        var query=new PresetSearch("","",List.of(),"","all","all",List.of(),false,10,0,null,"",List.of());
        var original=buf.array().clone();
        for (var item:(List<?>)index.search(query).get("presets")) {
            String id=(String)((Map<?,?>)item).get("id");
            System.arraycopy(original,0,buf.array(),0,original.length);
            if (contrasting && ((String)((Map<?,?>)item).get("name")).startsWith("B")) {
                buf.position(44);
                for (int i=0;i<rate;i++) {
                    short v=i>=rate*0.7 ? 0 : (short)(10000*Math.sin(2*Math.PI*6000*i/rate));
                    buf.putShort(v).putShort(v);
                }
            }
            preview.analyze(id,Files.write(root.resolve(id+".wav"),buf.array()),"test",.5);
        }
    }

    private Map<String,Object> rate(Map<String,Object> args) throws Exception {
        return PresetRateTool.run(index,args);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> recommend(Map<String,Object> args) throws Exception {
        return (List<Map<String,Object>>)PresetRecommender.recommend(index,null,PresetRecommendationTool.parse(args)).get("presets");
    }

    @Test void persistentFeedbackChangesRankOnlyAndFlowsIntoBatch() throws Exception {
        seed();
        var base=recommend(options);
        var a=base.getFirst().get("id");
        var b=base.getLast().get("id");
        assertEquals(2,rate(Map.of("ratings",List.of(Map.of("preset_id",a,"decision","rejected"),
            Map.of("preset_id",b,"rating",5,"reason","明るい")))).get("saved"));
        index=new PresetIndex(root,root.resolve("db"));
        rate(Map.of("preset_id",b,"decision","adopted"));
        var top=recommend(options).getFirst();
        assertEquals(b,top.get("id"));
        assertEquals(10,((Map<?,?>)top.get("feedback")).get("points"));
        assertEquals(base.getLast().get("fit"),top.get("fit"));
        assertEquals(a,recommend(Map.of("genre","EDM","role","Pluck","use_ratings",false)).getFirst().get("id"));
        var batch=PresetAuditionBatchTool.run(index,null,Map.of("recommend",options));
        var first=(Map<?,?>)((List<?>)batch.get("segments")).getFirst();
        assertEquals(b,first.get("id"));
        assertEquals(top.get("feedback"),first.get("feedback"));
        var page=rate(Map.of("action","history","preset_id",b,"limit",1));
        var older=rate(Map.of("action","history","preset_id",b,"before_id",page.get("next_before_id")));
        assertEquals("明るい",((Map<?,?>)((List<?>)older.get("events")).getFirst()).get("reason"));
        rate(Map.of("genre","EDM","role","プラック","preset_id",b,"decision","rejected","rating",1));
        assertEquals(a,recommend(options).getFirst().get("id"));
        assertEquals(b,recommend(Map.of("genre","Trance","role","Pluck")).getFirst().get("id"));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",b,"decision","clear"));
        assertEquals(top,recommend(options).getFirst());
        assertEquals(2,((List<?>)rate(Map.of("action","history","genre","EDM","role","Pluck")).get("events")).size());
        index.refresh();
        assertEquals(5,((List<?>)rate(Map.of("action","history")).get("events")).size());
    }

    @Test void inferenceRespectsScopeAndNeverCreatesRatings() throws Exception {
        seed();
        var original=recommend(options);
        var a=original.getFirst().get("id");
        var b=original.getLast().get("id");
        rate(Map.of("genre","EDM","role","プラック","preset_id",a,"rating",5,"decision","adopted"));
        var explore=Map.<String,Object>of("genre","EDM","role","Pluck","unrated_only",true);
        var results=recommend(explore);
        assertEquals(1,results.size());
        var predicted=results.getFirst();
        assertEquals(b,predicted.get("id"));
        assertFalse(predicted.containsKey("feedback"));
        assertEquals(original.getLast().get("fit"),predicted.get("fit"));
        var inference=(Map<?,?>)predicted.get("inferred_preference");
        assertEquals(2.5,inference.get("points"));
        assertEquals(a,((Map<?,?>)((List<?>)inference.get("sources")).getFirst()).get("preset_id"));
        assertFalse(recommend(options).getFirst().containsKey("inferred_preference"));
        assertEquals(original,recommend(Map.of("genre","EDM","role","Pluck","use_ratings",false)));
        assertTrue(recommend(Map.of("genre","Trance","role","Pluck")).stream()
            .noneMatch(v->v.containsKey("inferred_preference")));
        var scaled=new HashMap<>(explore);
        scaled.put("personalization_strength",.5);
        assertEquals(1.25,((Map<?,?>)recommend(scaled).getFirst().get("inferred_preference")).get("points"));
        scaled.put("personalization_strength",0);
        assertEquals(original.getLast().get("rank_score"),recommend(scaled).getFirst().get("rank_score"));
        var batch=PresetAuditionBatchTool.run(index,null,Map.of("recommend",explore));
        var first=(Map<?,?>)((List<?>)batch.get("segments")).getFirst();
        assertEquals(inference,first.get("inferred_preference"));
        assertEquals("active",((Map<?,?>)batch.get("personalization")).get("status"));
        assertEquals(1,((List<?>)rate(Map.of("action","history")).get("events")).size());
        rate(Map.of("genre","EDM","role","Pluck","preset_id",a,"rating",1,"decision","rejected"));
        assertEquals(-2.5,((Map<?,?>)recommend(explore).getFirst().get("inferred_preference")).get("points"));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",a,"decision","clear"));
        assertEquals(original,recommend(options));
    }

    private Map<String,Object> profile(Map<String,Object> args) throws Exception {
        return PresetPreferenceProfileTool.run(index,args);
    }

    private Map<?,?> firstProfile(Map<String,Object> args) throws Exception {
        return (Map<?,?>)((List<?>)profile(args).get("profiles")).getFirst();
    }

    @Test void profileUsesCurrentExplicitRatingsAndComparesSounds() throws Exception {
        seed(true);
        assertEquals("no_ratings",profile(Map.of()).get("status"));
        assertFalse(Files.exists(root.resolve("preset-ratings.sqlite3")));
        var ids=new HashMap<String,Object>();
        for (var row:recommend(options)) ids.put((String)row.get("name"),row.get("id"));
        var a=ids.get("A");
        var b=ids.get("B");
        rate(Map.of("genre","EDM","role","Pluck","preset_id",b,"rating",1));
        assertEquals("one_sided",firstProfile(options).get("comparison"));
        rate(Map.of("genre","EDM","role","プラック","preset_id",b,"rating",5,"decision","adopted"));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",a,"decision","rejected"));
        var group=firstProfile(options);
        assertEquals("limited",group.get("comparison"));
        assertEquals(2,group.get("observations"));
        assertEquals(1,group.get("adopted"));
        assertEquals(1,group.get("rejected"));
        var pos=(Map<?,?>)group.get("positive");
        assertEquals(1,pos.get("count"));
        assertTrue((double)((Map<?,?>)pos.get("feature_means")).get("centroid_hz")>5000);
        assertTrue(((List<?>)group.get("tags")).stream().anyMatch(v->Math.abs((double)((Map<?,?>)v).get("delta_pp"))==100));
        assertTrue(((List<?>)group.get("tone_deltas")).stream().anyMatch(v->"brightness".equals(((Map<?,?>)v).get("axis"))
            && (double)((Map<?,?>)v).get("delta")>0));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",b,"decision","clear"));
        assertEquals("one_sided",firstProfile(options).get("comparison"));
        Files.writeString(root.resolve(a+".wav"),"stale");
        assertEquals("no_current_measurements",profile(options).get("status"));
        assertEquals(1,profile(options).get("skipped"));
    }

    @Test void profileSeparatesContextsAndPaginatesWithoutFallback() throws Exception {
        seed();
        var id=recommend(options).getFirst().get("id");
        rate(Map.of("preset_id",id,"rating",5));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",id,"rating",3));
        rate(Map.of("genre","Trance","role","Pluck","preset_id",id,"rating",1));
        rate(Map.of("genre","EDM","role","Pad","preset_id",id,"rating",4));
        assertEquals(4,profile(Map.of()).get("observations"));
        assertEquals(1,firstProfile(Map.of()).get("unique_presets"));
        assertEquals(2,profile(Map.of("genre","EDM")).get("observations"));
        assertEquals(2,profile(Map.of("role","プラック")).get("observations"));
        assertEquals("neutral_only",firstProfile(options).get("comparison"));
        assertEquals("no_ratings",profile(Map.of("genre","Jazz House")).get("status"));
        assertEquals(3,profile(Map.of("group_by","genre")).get("total_groups"));
        assertEquals(3,profile(Map.of("group_by","role")).get("total_groups"));
        var page=profile(Map.of("group_by","genre_role","limit",1));
        assertEquals(4,page.get("total_groups"));
        assertEquals(1,page.get("next_offset"));
        assertEquals(3,((List<?>)profile(Map.of("group_by","genre_role","offset",1)).get("profiles")).size());
        assertEquals(4,((List<?>)rate(Map.of("action","history")).get("events")).size());
    }

    @Test void profileRankingIsScopedBoundedAndSharedWithAuditions() throws Exception {
        seed(true,List.of("A","A1","A2","A3","B","B1","B2","B3"));
        var args=new HashMap<>(options);
        args.put("limit",10);
        args.put("personalization_strength",0);
        args.put("profile_strength",1);
        args.put("profile_fallback",false);
        var original=recommend(args);
        var ids=new HashMap<String,Object>();
        for (var item:original) ids.put((String)item.get("name"),item.get("id"));
        assertEquals(8,ids.size());
        for (String name:List.of("A1","A2","A3","B1","B2"))
            rate(Map.of("genre","EDM","role","プラック","preset_id",ids.get(name),
                "rating",name.startsWith("B")?5:1));
        rate(Map.of("preset_id",ids.get("B3"),"rating",5));
        assertTrue(recommend(args).stream().noneMatch(x->x.containsKey("profile_adjustment")));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",ids.get("B3"),"rating",5));
        var all=recommend(args);
        assertEquals(2,all.stream().filter(x->x.containsKey("profile_adjustment")).count());
        assertTrue(all.stream().filter(x->x.containsKey("feedback")).noneMatch(x->x.containsKey("profile_adjustment")));
        assertTrue(recommend(Map.of("genre","Trance","role","Pluck","limit",10,"profile_fallback",false)).stream()
            .noneMatch(x->x.containsKey("profile_adjustment")));
        args.put("unrated_only",true);
        var ranked=recommend(args);
        assertEquals(2,ranked.size());
        for (var item:ranked) {
            boolean bright=item.get("name").equals("B");
            var adj=(Map<?,?>)item.get("profile_adjustment");
            assertTrue(Math.abs((double)adj.get("points"))<=1.5);
            for (String key:List.of("points","acoustic_points","tone_points","tag_points"))
                assertTrue((double)adj.get(key)*(bright?1:-1)>0,key);
            assertFalse(item.containsKey("inferred_preference"));
            assertEquals(original.stream().filter(x->x.get("id").equals(item.get("id"))).findFirst().orElseThrow().get("fit"),item.get("fit"));
        }
        var batch=PresetAuditionBatchTool.run(index,null,Map.of("recommend",args));
        var status=(Map<?,?>)batch.get("preference_profile");
        assertEquals("active",status.get("status"));
        assertEquals(3,status.get("positive"));
        assertEquals(3,status.get("negative"));
        assertEquals(ranked.getFirst().get("profile_adjustment"),
            ((Map<?,?>)((List<?>)batch.get("segments")).getFirst()).get("profile_adjustment"));
        args.put("profile_strength",0);
        assertTrue(recommend(args).stream().noneMatch(x->x.containsKey("profile_adjustment")));
        args.remove("profile_strength");
        args.remove("personalization_strength");
        assertTrue(recommend(args).stream().allMatch(x->x.containsKey("profile_adjustment")));
        args.remove("unrated_only");
        args.put("use_ratings",false);
        assertEquals(original,recommend(args));
        assertEquals(7,((List<?>)rate(Map.of("action","history")).get("events")).size());
        rate(Map.of("genre","EDM","role","Pluck","preset_id",ids.get("B3"),"decision","clear"));
        args.remove("use_ratings");
        assertTrue(recommend(args).stream().noneMatch(x->x.containsKey("profile_adjustment")));
    }

    private Map<?,?> rankingStatus(Map<String,Object> args) throws Exception {
        return (Map<?,?>)PresetRecommender.recommend(index,null,PresetRecommendationTool.parse(args)).get("preference_profile");
    }

    @Test void fallbackSelectsOneScopeAndPreservesDirectFeedback() throws Exception {
        seed(true,List.of("A","A1","A2","A3","B","B1","B2","B3"));
        var args=new HashMap<>(options);
        args.put("limit",10);
        var ids=new HashMap<String,Object>();
        for (var item:recommend(args)) ids.put((String)item.get("name"),item.get("id"));
        assertEquals("none",rankingStatus(args).get("scope"));
        var votes=new ArrayList<Map<String,Object>>();
        for (String name:List.of("A1","A2","A3","B1","B2","B3"))
            votes.add(Map.of("preset_id",ids.get(name),"rating",name.startsWith("B")?5:1));
        rate(Map.of("genre","Trance","role","Pad","ratings",votes));
        var broad=rankingStatus(args);
        assertEquals("overall",broad.get("scope"));
        assertEquals(4,((List<?>)broad.get("attempts")).size());
        assertEquals(.375,broad.get("max_points"));
        assertTrue(recommend(args).stream().noneMatch(x->x.containsKey("feedback")||x.containsKey("inferred_preference")));
        rate(Map.of("genre","EDM","role","Pad","ratings",votes));
        assertEquals("genre",rankingStatus(args).get("scope"));
        assertEquals(.75,rankingStatus(args).get("max_points"));
        rate(Map.of("genre","Trance","role","プラック","ratings",votes));
        var role=rankingStatus(args);
        assertEquals("role",role.get("scope"));
        assertEquals(1.125,role.get("max_points"));
        assertEquals(2,((List<?>)role.get("attempts")).size());
        var batch=PresetAuditionBatchTool.run(index,null,Map.of("recommend",args));
        assertEquals(role,batch.get("preference_profile"));
        var segment=(Map<?,?>)((List<?>)batch.get("segments")).getFirst();
        assertEquals("role",((Map<?,?>)segment.get("profile_adjustment")).get("scope"));
        args.put("profile_fallback",false);
        assertEquals("insufficient_data",rankingStatus(args).get("status"));
        assertTrue(recommend(args).stream().noneMatch(x->x.containsKey("profile_adjustment")));
        args.remove("profile_fallback");
        rate(Map.of("genre","EDM","role","Pluck","ratings",votes));
        var exact=rankingStatus(args);
        assertEquals("exact",exact.get("scope"));
        assertEquals(1,((List<?>)exact.get("attempts")).size());
        assertEquals(1.5,exact.get("max_points"));
        assertEquals(6,recommend(args).stream().filter(x->x.containsKey("feedback")&&!x.containsKey("profile_adjustment")).count());
        args.put("use_ratings",false);
        assertEquals("disabled",rankingStatus(args).get("status"));
        assertEquals(List.of(),rankingStatus(args).get("attempts"));
    }

    @Test void fallbackCountsOnlyDistinctCurrentPresetsAndHonorsNeutralAndClear() throws Exception {
        seed(true,List.of("A","A1","A2","A3","B","B1","B2","B3"));
        var args=Map.<String,Object>of("genre","EDM","role","Pluck","limit",10);
        var ids=new HashMap<String,Object>();
        for (var item:recommend(args)) ids.put((String)item.get("name"),item.get("id"));
        var votes=new ArrayList<Map<String,Object>>();
        for (String name:List.of("A1","A2","A3","B1","B2"))
            votes.add(Map.of("preset_id",ids.get(name),"rating",name.startsWith("B")?5:1));
        for (String genre:List.of("Trance","Jazz House"))
            rate(Map.of("genre",genre,"role","Pluck","ratings",votes));
        assertEquals(2,rankingStatus(args).get("positive"));
        assertEquals("none",rankingStatus(args).get("scope"));
        rate(Map.of("preset_id",ids.get("B3"),"rating",5));
        assertEquals("overall",rankingStatus(args).get("scope"));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",ids.get("B3"),"rating",3));
        rate(Map.of("genre","Trance","role","Pluck","preset_id",ids.get("B3"),"rating",5));
        assertEquals("none",rankingStatus(args).get("scope"));
        rate(Map.of("genre","EDM","role","Pluck","preset_id",ids.get("B3"),"decision","clear"));
        assertEquals("role",rankingStatus(args).get("scope"));
        Files.writeString(root.resolve(ids.get("B3")+".wav"),"stale");
        assertEquals("none",rankingStatus(args).get("scope"));
    }

    @Test void profileValidatesFilters() {
        for (var arg:Map.of("role","invalid","genre"," ","group_by","plugin","offset",-1,"limit",1.5,"top_k",0,
                "other",true).entrySet())
            assertThrows(BitwigApiException.class,()->profile(Map.of(arg.getKey(),arg.getValue())));
    }

    @Test void invalidBatchWritesNothing() throws Exception {
        seed();
        var id=recommend(options).getFirst().get("id");
        var valid=Map.of("preset_id",id,"rating",4);
        for (var bad:List.<Map<String,Object>>of(Map.of("preset_id",id,"rating",0),Map.of("preset_id",id,"rating",2.5),
                Map.of("preset_id",id,"decision","unknown"),Map.of("preset_id",id,"decision","clear","rating",2),
                Map.of("preset_id",id,"reason","only"),Map.of("ratings",List.of(valid,valid)),
                Map.of("ratings",List.of(valid,Map.of("preset_id",UUID.randomUUID().toString(),"rating",5))),
                Map.of("action","history","rating",3),Map.of("genre","EDM","ratings",List.of(valid)))) {
            assertThrows(BitwigApiException.class,()->rate(bad));
        }
        assertEquals(List.of(),rate(Map.of("action","history")).get("events"));
    }

    @Test void midiRankingAppliesBeforeLimitAndFlowsIntoAuditions() throws Exception {
        seed();
        var original = recommend(options);
        var winner = original.getLast().get("id");
        var chord = new PresetMidiTarget(()->5, track->new TrackLane(track,"Keys",0,true,List.of(),
            List.of(new NoteOccurrence(0,1,60),new NoteOccurrence(0,1,64),new NoteOccurrence(0,1,67))));
        var lead = new PresetMidiTarget(()->6, track->new TrackLane(track,"Lead",0,true,List.of(),
            List.of(new NoteOccurrence(0,1.01,60),new NoteOccurrence(1,2,64))));
        try (var db = new org.sqlite.JDBC().connect("jdbc:sqlite:"+root.resolve("db"),new Properties());
             var stmt=db.createStatement()) {
            stmt.execute("CREATE TABLE preset_voicings(preset_id TEXT PRIMARY KEY,plugin,path,stamp,mode,voices,glide,analyzer_version)");
            try (var insert=db.prepareStatement("INSERT INTO preset_voicings VALUES(?,'Hive',?,?,?,?,?,1)")) {
                for (var item:original) {
                    boolean poly = item.get("id").equals(winner);
                    var path=root.resolve("Hive/"+item.get("name")+".bwpreset");
                    insert.setObject(1,item.get("id"));
                    insert.setString(2,path.toString());
                    insert.setString(3,Files.size(path)+"/"+Files.getLastModifiedTime(path).to(java.util.concurrent.TimeUnit.NANOSECONDS));
                    insert.setString(4,poly?"poly":"mono");
                    insert.setInt(5,poly?3:1);
                    insert.setInt(6,poly?0:1);
                    insert.executeUpdate();
                }
            }
        }
        var ranked=PresetRecommender.recommend(index,null,PresetRecommendationTool.parse(options,chord));
        var first=(Map<?,?>)((List<?>)ranked.get("presets")).getFirst();
        assertEquals(winner,first.get("id"));
        assertEquals(true,first.get("midi_preferred"));
        assertEquals(2,((List<?>)ranked.get("presets")).size());
        var melody=PresetRecommender.recommend(index,null,PresetRecommendationTool.parse(options,lead));
        assertEquals(original,melody.get("presets"));
        var batch=PresetAuditionBatchTool.run(index,null,Map.of("recommend",options),chord);
        assertEquals(winner,((Map<?,?>)((List<?>)batch.get("segments")).getFirst()).get("id"));
        assertEquals(3,((Map<?,?>)batch.get("target_midi")).get("required_voices"));
        var result=index.search(PresetLibraryTool.parse(Map.of("limit",1,"diverse",true,"track_index",2),"preset_search",chord));
        assertEquals(2,((Map<?,?>)result.get("target_midi")).get("track_index"));
        assertEquals(winner,((Map<?,?>)((List<?>)result.get("presets")).getFirst()).get("id"));
        var bypass=index.search(PresetLibraryTool.parse(Map.of("match_midi",false),"preset_search",chord));
        assertFalse(bypass.containsKey("target_midi"));
        var fallback=index.search(PresetLibraryTool.parse(Map.of(),"preset_search",new PresetMidiTarget(()->5,i->{throw new IllegalStateException();})));
        assertEquals(bypass.get("presets"),fallback.get("presets"));
        assertEquals("unknown",((Map<?,?>)fallback.get("target_midi")).get("kind"));
    }
}
