package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PresetRecommenderTest {
    private final Map<String,PresetIndex.Entry> entries=new HashMap<>();
    private final Map<String,PresetPreview> previews=new HashMap<>();
    private final Path root=Path.of("Test");
    private static final PresetRecommender.Favorites NO_READ=paths->{throw new AssertionError("Unexpected UI read");};

    private void add(String name,String category,boolean bright,double release) {
        String path=name+".bwpreset";
        entries.put(path,new PresetIndex.Entry(name.split("/")[0],path,"",new PresetMetadata(category,"","","","")));
        var a=new PresetAcoustics(bright?2200:300,bright?3500:400,.00001,.21,27,.88,21,
                bright?.3:.98,.09,-5.,-25.);
        var m=new PresetWavMeasurements(44100,24,88200,2,-6,-27,bright?-3:-28,0,0,release,false,
                bright?List.of(.05,.12,.62,.21):List.of(.86,.12,.01,.01),a);
        previews.put(path,new PresetPreview(name,"","","recipe",1,"manual",m));
    }

    private PresetRecommender.Request request(String genre,String role,String description) {
        return new PresetRecommender.Request(genre,role,description,null,List.of(),List.of(),List.of(),false,false,5);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> run(PresetRecommender.Request req,PresetRecommender.Favorites favorites) throws Exception {
        var snapshot=new PresetIndex.Snapshot(entries,Set.of(),previews);
        return (List<Map<String,Object>>)PresetRecommender.recommend(snapshot,root,req,favorites).get("presets");
    }

    @Test void genreRoleAndPreferencesAffectOrder() throws Exception {
        add("Hive/A","Plucks",true,.5);
        add("Spire/B","Pluck",false,.5);
        add("Spire/C","Bass",false,.2);
        add("Hive/D","Synth Bass",true,.2);
        assertEquals("A",run(request("Kawaii Future Bass","プラック",""),NO_READ).getFirst().get("name"));
        assertEquals("B",run(request("ローファイ","Pluck",""),NO_READ).getFirst().get("name"));
        assertEquals("B",run(request("Kawaii Future Bass","Pluck","暗い"),NO_READ).getFirst().get("name"));
        assertEquals("C",run(request("EDM","サブベース",""),NO_READ).getFirst().get("name"));
        assertEquals("D",run(request("EDM","Mid Bass",""),NO_READ).getFirst().get("name"));
        assertTrue(run(request("Jazz House","エレピ",""),NO_READ).isEmpty());
        assertThrows(BitwigApiException.class,()->run(request("unknown","Pad",""),NO_READ));
    }

    @Test void favoritesAreOptionalAndDistinctFromAcousticFit() throws Exception {
        add("Hive/A","Pad",true,1);
        add("Spire/B","Pad",true,1);
        var ordinary=run(request("Trance","Pad",""),NO_READ);
        var other=ordinary.getLast();
        var req=new PresetRecommender.Request("Trance","Pad","",null,List.of(),List.of(),List.of(),true,false,1);
        var picks=run(req,paths->Set.of(root.resolve(other.get("plugin")+"/"+other.get("name")+".bwpreset")));
        assertEquals(1,picks.size());
        assertEquals(other.get("id"),picks.getFirst().get("id"));
        assertEquals(other.get("fit"),picks.getFirst().get("fit"));
        assertEquals(true,picks.getFirst().get("favorite"));
    }

    @Test void respectsStrictFiltersAndReleaseInBeats() throws Exception {
        add("Hive/Long","Pluck",true,1.2);
        add("Hive/Short","Pluck",true,.1);
        add("Hive/Sub","Pluck",false,.05);
        add("Spire/Other","Pluck",true,.1);
        var req=new PresetRecommender.Request("EDM","Pluck","",150.,List.of("Hive"),List.of("fast_attack"),
                List.of("heavy_bass"),false,false,5);
        var picks=run(req,NO_READ);
        assertEquals(List.of("Short","Long"),picks.stream().map(p->p.get("name")).toList());
        assertEquals(.25,((Map<?,?>)picks.getFirst().get("evidence")).get("release_beats"));
        assertEquals(picks,run(req,NO_READ));
    }

    @Test void transferIsBoundedAndOnlyUsesComparableSounds() {
        add("Hive/Test","Pluck",true,.5);
        add("Hive/Dark","Pluck",false,2);
        var target=previews.get("Hive/Test.bwpreset");
        var votes=new HashMap<String,PresetRatings.Feedback>();
        var snapshot=new PresetIndex.Snapshot(entries,Set.of(),previews);
        for (int n=0;n<5;n++) {
            String name="Spire/"+n;
            add(name,"Pluck",true,.5);
            votes.put(entries.get(name+".bwpreset").id(),new PresetRatings.Feedback(n,5,"adopted",true));
            var model=new PresetPersonalization(snapshot,votes,1);
            var pred=model.predict(target).orElseThrow();
            assertEquals(Math.min(5,2.5*(n+1)),pred.points());
            assertEquals(Math.min(n+1,3),pred.sources().size());
            assertTrue(model.predict(previews.get("Hive/Dark.bwpreset")).isEmpty());
            assertTrue(model.predict(new PresetPreview("","","","different",1,"manual",target.measurements())).isEmpty());
            assertTrue(model.predict(new PresetPreview("","","","recipe",.4,"manual",target.measurements())).isEmpty());
        }
        votes.clear();
        votes.put(entries.get("Spire/0.bwpreset").id(),new PresetRatings.Feedback(6,1,"rejected",true));
        votes.put(entries.get("Spire/1.bwpreset").id(),new PresetRatings.Feedback(7,5,"adopted",false));
        assertEquals(0,new PresetPersonalization(snapshot,votes,1).predict(target).orElseThrow().points());
    }

    @Test void everyProfileIsResolvable() throws Exception {
        for (String category:List.of("Lead","Synth","Pad","Pluck","Bass","Arpeggio","FX","Piano",
                "Electric Piano","Brass","Strings","Bell","Guitar","Drum")) {
            add("Hive/"+category,category,true,.3);
        }
        var catalog=PresetRecommender.catalog();
        for (var genre:(Set<?>)catalog.get("genres"))
            for (var role:(Set<?>)catalog.get("roles"))
                assertFalse(run(request(genre.toString(),role.toString(),""),NO_READ).isEmpty());
    }

    @Test void tagPreferencesAffectRankingButNotAcousticFit() throws Exception {
        add("Hive/Moonlight","Pad",true,1);
        add("Hive/Sunshine","Pad",true,1);
        var hits = run(request("Trance","Pad","月明かり"),NO_READ);
        assertEquals("Moonlight", hits.getFirst().get("name"));
        assertEquals(hits.getLast().get("fit"), hits.getFirst().get("fit"));
        assertEquals(90, ((Map<?,?>)hits.getFirst().get("evidence")).get("tag_score"));
    }

    @Test void genreFitCanRankWithoutTaggingThePresetAsThatGenre() {
        add("Hive/A","Electric Piano",true,.1);
        add("Hive/B","Electric Piano",false,.1);
        var search = new PresetSearch("シティポップのエレピ","",List.of(),"","all","all",List.of(),false,5,0,null,"",List.of());
        var items = (List<?>)search.search(root,entries.values(),previews).get("presets");
        assertEquals(2,items.size());
        var best = (Map<?,?>)items.getFirst();
        assertEquals(0,best.get("tag_score"));
        assertTrue(((Map<?,?>)best.get("genre_fit")).containsKey("City Pop"));
        assertFalse(best.get("search_tags").toString().contains("City Pop"));
    }
}
