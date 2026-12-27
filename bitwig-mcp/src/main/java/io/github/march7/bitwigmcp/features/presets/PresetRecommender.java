package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetFavorites;
import io.github.march7.bitwigmcp.bitwig.PresetPreview;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import tools.jackson.databind.json.JsonMapper;
import io.github.march7.bitwigmcp.features.SearchTags;
import io.github.march7.bitwigmcp.features.SearchTagStore;

import java.nio.file.Path;
import java.util.*;

/** Read-only, deterministic shortlist of indexed Bitwig presets with current measured audio. */
public final class PresetRecommender {
    public static final String OP="preset_recommend";
    record Profile(List<String> aliases, List<String> categories, Map<String,Integer> targets, Double releaseBeats) {}
    record Catalog(Map<String,Profile> genres, Map<String,Profile> roles) {}
    private static final Catalog CATALOG;
    static {
        try (var in=PresetRecommender.class.getResourceAsStream("/preset-profiles.json")) {
            CATALOG=JsonMapper.shared().readValue(Objects.requireNonNull(in),Catalog.class);
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    public record Request(String genre, String role, String description, Double bpm, List<String> plugins,
                          List<String> required, List<String> avoid, boolean preferFavorites, boolean diverse, int limit,
                          boolean useRatings, double personalizationStrength, boolean unratedOnly, double profileStrength,
                          boolean profileFallback, PresetMidi midi) {
        public Request(String genre,String role,String description,Double bpm,List<String> plugins,
                       List<String> required,List<String> avoid,boolean preferFavorites,boolean diverse,int limit,
                       boolean useRatings,double personalizationStrength,boolean unratedOnly,double profileStrength,
                       boolean profileFallback) {
            this(genre,role,description,bpm,plugins,required,avoid,preferFavorites,diverse,limit,
                useRatings,personalizationStrength,unratedOnly,profileStrength,profileFallback,PresetMidi.NONE);
        }
        public Request(String genre,String role,String description,Double bpm,List<String> plugins,
                       List<String> required,List<String> avoid,boolean preferFavorites,boolean diverse,int limit,
                       boolean useRatings,double personalizationStrength,boolean unratedOnly,double profileStrength) {
            this(genre,role,description,bpm,plugins,required,avoid,preferFavorites,diverse,limit,
                useRatings,personalizationStrength,unratedOnly,profileStrength,true);
        }
        public Request(String genre,String role,String description,Double bpm,List<String> plugins,
                       List<String> required,List<String> avoid,boolean preferFavorites,boolean diverse,int limit,
                       boolean useRatings,double personalizationStrength,boolean unratedOnly) {
            this(genre,role,description,bpm,plugins,required,avoid,preferFavorites,diverse,limit,
                useRatings,personalizationStrength,unratedOnly,personalizationStrength);
        }
        public Request(String genre,String role,String description,Double bpm,List<String> plugins,
                       List<String> required,List<String> avoid,boolean preferFavorites,boolean diverse,int limit) {
            this(genre,role,description,bpm,plugins,required,avoid,preferFavorites,diverse,limit,true,1,false);
        }
    }
    private record Candidate(String id, String plugin, String name, String category, Path path,
                             double score, double tagBonus, Map<String,Object> evidence, List<String> tags) {}

    private static String key(String text) {
        return PresetSearch.fold(text).replaceAll("[ _ー‐-]+","");
    }

    private static String resolve(Map<String,Profile> profiles,String input,String kind) {
        String wanted=key(input);
        for (var entry:profiles.entrySet()) {
            if (key(entry.getKey()).equals(wanted) ||
                entry.getValue().aliases().stream().anyMatch(alias->key(alias).equals(wanted))) return entry.getKey();
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,"Unknown "+kind+". Choose from "+profiles.keySet());
    }

    static String genre(String name) { return resolve(CATALOG.genres(),name,"genre"); }
    static String role(String name) { return resolve(CATALOG.roles(),name,"role"); }

    public static Map<String,Object> catalog() {
        return Map.of("genres",CATALOG.genres().keySet(),"roles",CATALOG.roles().keySet(),
                "plugins",PresetIndex.PLUGINS,"avoid_extra",List.of("harsh","heavy_bass"));
    }

    private static Map<String,Integer> values(PresetWavMeasurements m) {
        var values=new HashMap<>(PresetTone.from(m).scores());
        values.put("attack",(int)Math.round(100*m.attackSeconds()/(m.attackSeconds()+.05)));
        values.put("width",(int)Math.round(100*Math.clamp((m.sideMidDb()+30)/33,0,1)));
        values.put("low",(int)Math.round(100*m.bandEnergyRatios().getFirst()));
        return values;
    }

    // Compare only the axes specified by each profile. Missing axes are not zero measurements.
    private static double fit(Profile profile,Map<String,Integer> values) {
        return profile.targets().entrySet().stream().filter(e->values.containsKey(e.getKey()))
            .mapToDouble(e->100-Math.abs(e.getValue()-values.get(e.getKey()))).average().orElseThrow();
    }

    static Map<String,Profile> requestedGenres(SearchTags.Query query) {
        var profiles = new TreeMap<String,Profile>();
        for (var concept : query.concepts()) {
            for (var entry : CATALOG.genres().entrySet()) {
                if (concept.containsKey("genre/" + entry.getKey())) profiles.put(entry.getKey(), entry.getValue());
            }
        }
        return profiles;
    }

    static Map<String,Integer> genreFits(Map<String,Profile> profiles, PresetPreview preview) {
        if (profiles.isEmpty() || preview == null || preview.measurements().acoustics() == null
                || preview.measurements().bandEnergyRatios().size() != 4) return Map.of();
        var axes = values(preview.measurements());
        var scores = new TreeMap<String,Integer>();
        profiles.forEach((name, profile) -> scores.put(name, (int)Math.round(fit(profile, axes))));
        return scores;
    }

    private static void explain(Map<String,Object> evidence, Profile profile, Map<String,Integer> values) {
        profile.targets().entrySet().stream()
            .filter(e->values.containsKey(e.getKey()) && !evidence.containsKey(e.getKey()))
            .min(Comparator.<Map.Entry<String,Integer>>comparingInt(e->Math.abs(e.getValue()-values.get(e.getKey())))
                .thenComparing(Map.Entry::getKey))
            .ifPresent(e->evidence.put(e.getKey(),values.get(e.getKey())));
    }

    private static boolean excluded(Request request,List<String> tags,Map<String,Integer> values) {
        if (!tags.containsAll(request.required())) return true;
        for (String avoid:request.avoid()) {
            if (tags.contains(avoid) || (avoid.equals("heavy_bass") && values.get("low")>=50)
                    || (avoid.equals("harsh") && values.get("brightness")>=80 && values.get("noise")>=65)) return true;
        }
        return false;
    }

    private static Candidate evaluate(Request req,Profile genre,Profile role,PresetLanguage intent,
                                      PresetIndex.Entry entry,PresetPreview preview,Path library,SearchTagStore.Cached cached) {
        String category=entry.meta().category();
        if (!role.categories().contains(category) || !intent.accepts(category)
                || (!req.plugins().isEmpty() && !req.plugins().contains(entry.plugin()))
                || (!intent.plugins.isEmpty() && !intent.plugins.contains(entry.plugin()))) return null;
        var m=preview.measurements();
        if (m==null || m.acoustics()==null || m.bandEnergyRatios().size()!=4) return null;
        var values=values(m);
        var tags=preview.describe().tags();
        if (excluded(req,tags,values)) return null;
        int preference=intent.score(m);
        if (preference<0) return null;
        var evidence=new LinkedHashMap<String,Object>();
        explain(evidence,role,values);
        explain(evidence,genre,values);
        double roleFit=fit(role,values);
        if (req.bpm()!=null && role.releaseBeats()!=null) {
            double beats=m.releaseSeconds()*req.bpm()/60;
            double excess=Math.max(0,beats-role.releaseBeats());
            roleFit=.8*roleFit+20/(1+excess/role.releaseBeats());
            evidence.put(m.releaseReachesEnd()?"release_min_beats":"release_beats",Math.round(beats*100)/100.);
        }
        double genreFit=fit(genre,values);
        evidence.put("role_fit",Math.round(roleFit));
        evidence.put("genre_fit",Math.round(genreFit));
        double score=.65*roleFit+.35*genreFit;
        if (intent.measured) {
            score=.65*score+.35*preference/100;
            evidence.putAll(intent.evidence(m));
        }
        if (!intent.terms.isEmpty()) {
            String text=PresetSearch.fold(entry.relative()+" "+entry.meta().tags()+" "+entry.meta().comment());
            var matched=intent.terms.stream().filter(text::contains).toList();
            score=.95*score+5.*matched.size()/intent.terms.size();
            if (!matched.isEmpty()) evidence.put("keywords",matched);
        }
        double tagBonus = 0;
        if (intent.tags.active()) {
            var auto = PresetTags.get(entry, preview, tags, cached);
            int match = intent.tags.score(auto);
            evidence.put("tag_score", match);
            evidence.put("search_tags", auto);
            tagBonus = .15 * match;
        }
        var path=library.resolve(entry.relative());
        String file=path.getFileName().toString();
        return new Candidate(entry.id(),entry.plugin(),file.substring(0,file.lastIndexOf('.')),category,path,
                score,tagBonus,evidence,PresetTone.from(m).tags());
    }

    public static Map<String,Object> recommend(PresetIndex index,ClassLoader loader,Request request) throws Exception {
        return recommend(index.snapshot(),index,loader,request);
    }

    static Map<String,Object> recommend(PresetIndex.Snapshot snapshot,PresetIndex index,ClassLoader loader,Request request) throws Exception {
        var observations=request.useRatings()?new PresetRatings(index).current(snapshot):List.<PresetRatings.Observation>of();
        return recommend(snapshot,index.library(),request,paths->{
            if (paths.isEmpty()) return Set.of();
            var result=new HashSet<Path>();
            BitwigPresetFavorites.sync(loader,paths,false).forEach((path,state)->{
                if ("already_favorite".equals(state)) result.add(path);
            });
            return result;
        },observations,request.midi().chords() ? index.voicings() : Map.of());
    }

    @FunctionalInterface
    interface Favorites { Set<Path> read(List<Path> paths) throws Exception; }

    static Map<String,Object> recommend(PresetIndex.Snapshot snapshot,Path library,Request request,Favorites favorites)
            throws Exception {
        return recommend(snapshot,library,request,favorites,List.of(),Map.of());
    }

    private static Map<String,Object> recommend(PresetIndex.Snapshot snapshot,Path library,Request request,
            Favorites favorites,List<PresetRatings.Observation> observations, Map<String,PresetVoicing> voicings) throws Exception {
        String genreName=genre(request.genre());
        String roleName=role(request.role());
        var feedback=PresetRatings.direct(observations,genreName,roleName);
        var genre=CATALOG.genres().get(genreName);
        var role=CATALOG.roles().get(roleName);
        var intent=new PresetLanguage(request.description(),"semantic");
        var pool=new ArrayList<Candidate>();
        var model=new PresetPersonalization(snapshot,feedback,request.useRatings()?request.personalizationStrength():0);
        var profile=new PresetProfileRanking(snapshot,observations,genreName,roleName,
            request.useRatings()?request.profileStrength():0,request.profileFallback());
        var adjustments=new HashMap<String,PresetProfileRanking.Adjustment>();
        var predictions=new HashMap<String,PresetPersonalization.Prediction>();
        var verified = new HashMap<String,PresetVoicing>();
        for (var e:snapshot.previews().entrySet()) {
            var entry=snapshot.entries().get(e.getKey());
            if (entry==null || entry.info()!=null) continue;
            var candidate=evaluate(request,genre,role,intent,entry,e.getValue(),library,snapshot.tags().get(e.getKey()));
            if (candidate==null) continue;
            if (feedback.containsKey(candidate.id())) {
                if (request.unratedOnly()) continue;
            } else {
                profile.score(e.getValue()).ifPresent(adj->adjustments.put(candidate.id(),adj));
                model.predict(e.getValue()).ifPresent(prediction->predictions.put(candidate.id(),prediction));
            }
            var voice = voicings.get(candidate.id());
            if (voice != null && voice.current(library,entry)) {
                verified.put(candidate.id(),voice);
            }
            pool.add(candidate);
        }
        var starred=request.preferFavorites()?favorites.read(pool.stream().map(Candidate::path).toList()):Set.<Path>of();
        var result=new LinkedHashMap<String,Object>();
        request.midi().describe(result);
        result.put("genre",genreName);
        result.put("role",roleName);
        result.put("genre_targets",genre.targets());
        result.put("role_targets",role.targets());
        if (request.bpm()!=null && role.releaseBeats()!=null) {
            result.put("bpm",request.bpm());
            result.put("release_budget_beats",role.releaseBeats());
        }
        if (!intent.labels.isEmpty()) result.put("preferences",intent.labels);
        if (!intent.plugins.isEmpty()) result.put("description_plugins",intent.plugins);
        if (!snapshot.offline().isEmpty()) result.put("unavailable",snapshot.offline());
        if (!intent.terms.isEmpty()) result.put("optional_keywords",intent.terms);
        result.put("eligible",pool.size());
        var picks=new ArrayList<Map<String,Object>>();
        var counts=new HashMap<String,Integer>();
        result.put("use_ratings",request.useRatings());
        result.put("unrated_only",request.unratedOnly());
        result.put("personalization",model.status(predictions.size()));
        result.put("preference_profile",profile.status());
        java.util.function.ToDoubleFunction<Candidate> ranking=c->c.score()+c.tagBonus()
            +(feedback.containsKey(c.id())?feedback.get(c.id()).points():0)
            +(predictions.containsKey(c.id())?predictions.get(c.id()).points():0)
            +(adjustments.containsKey(c.id())?adjustments.get(c.id()).points():0)
            +(starred.contains(c.path())?5:0)
            -(request.diverse()?3*counts.getOrDefault(c.plugin(),0):0);
        var order = Comparator.comparing((Candidate c)->request.midi().preferred(verified.get(c.id()))).reversed()
            .thenComparing(Comparator.comparingDouble(ranking).reversed()).thenComparing(Candidate::id);
        while (!pool.isEmpty() && picks.size()<request.limit()) {
            var best=pool.stream().min(order).orElseThrow();
            double score=ranking.applyAsDouble(best);
            pool.remove(best);
            counts.merge(best.plugin(),1,Integer::sum);
            var item=new LinkedHashMap<String,Object>();
            item.put("rank",picks.size()+1);
            item.put("id",best.id());
            if (request.midi().chords()) item.put("midi_preferred",request.midi().preferred(verified.get(best.id())));
            if (verified.containsKey(best.id())) verified.get(best.id()).describe(item);
            item.put("plugin",best.plugin());
            item.put("name",best.name());
            item.put("category",best.category());
            item.put("fit",Math.round(best.score()*10)/10.);
            item.put("rank_score",Math.round(score*10)/10.);
            if (feedback.containsKey(best.id())) item.put("feedback",feedback.get(best.id()).summary());
            if (predictions.containsKey(best.id())) item.put("inferred_preference",predictions.get(best.id()).summary());
            if (adjustments.containsKey(best.id())) item.put("profile_adjustment",adjustments.get(best.id()).details());
            item.put("evidence",best.evidence());
            item.put("tone_tags",best.tags());
            if (request.preferFavorites()) item.put("favorite",starred.contains(best.path()));
            picks.add(item);
        }
        result.put("presets",picks);
        if (picks.isEmpty()) result.put("hint","Check measured previews, role categories and filters: "+role.categories());
        return result;
    }
}
