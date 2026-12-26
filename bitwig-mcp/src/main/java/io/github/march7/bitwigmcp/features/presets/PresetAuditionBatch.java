package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.*;
import io.github.march7.bitwigmcp.common.error.*;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.*;
import java.util.*;

public final class PresetAuditionBatch {
    public static final String OP = "preset_audition_batch";

    public static Map<String,Object> create(PresetIndex index, ClassLoader loader, List<String> ids,
            PresetRecommender.Request request, int gapMs, double target) throws Exception {
        // Explicit IDs are checked individually below. Ranking needs all current previews.
        var snapshot = request == null ? index.indexed() : index.snapshot();
        var result = new LinkedHashMap<String,Object>();
        var candidates = new HashMap<String,Map<?,?>>();
        if (request!=null) {
            var ranked = PresetRecommender.recommend(snapshot, index, loader, request);
            request.midi().describe(result);
            result.put("genre",ranked.get("genre"));
            result.put("role",ranked.get("role"));
            result.put("personalization",ranked.get("personalization"));
            result.put("preference_profile",ranked.get("preference_profile"));
            result.put("unrated_only",ranked.get("unrated_only"));
            result.put("use_ratings",ranked.get("use_ratings"));
            ids = new ArrayList<>();
            for (var item : (List<?>)ranked.get("presets")) {
                var candidate = (Map<?,?>)item;
                String id = (String)candidate.get("id");
                ids.add(id);
                candidates.put(id,candidate);
            }
        }
        if (ids.isEmpty()) throw invalid("No candidates. Relax the recommendation filters");
        var byId = new HashMap<String,PresetIndex.Entry>();
        for (var key : snapshot.previews().keySet()) {
            var entry = snapshot.entries().get(key);
            if (entry!=null) byId.put(entry.id(),entry);
        }
        var takes = new ArrayList<PresetPreview>();
        var segments = new ArrayList<Map<String,Object>>();
        for (String id : ids) {
            var entry = byId.get(id);
            if (entry==null) throw invalid("No indexed preview for "+id+". Use preset_search with has_preview=true");
            entry.checkFile(index.library());
            var take = snapshot.previews().get(entry.relative());
            if (!take.available(false)) throw invalid("Missing or changed WAV for "+id);
            takes.add(take);
            var item = new LinkedHashMap<String,Object>();
            item.put("position",takes.size());
            item.put("id",id);
            item.put("plugin",entry.plugin());
            String file = Path.of(entry.relative()).getFileName().toString();
            item.put("name",entry.info()==null ? file.substring(0,file.lastIndexOf('.')) : entry.info().name());
            item.put("category",entry.meta().category());
            item.put("revision",take.revision());
            if (candidates.containsKey(id)) {
                var candidate=candidates.get(id);
                for (String key:List.of("fit","rank_score","midi_preferred","voice_mode","voices","glide","feedback","inferred_preference","profile_adjustment"))
                    if (candidate.containsKey(key)) item.put(key,candidate.get(key));
            }
            if (take.measurements().acoustics()!=null) item.put("tone_tags",PresetTone.from(take.measurements()).tags());
            segments.add(item);
        }
        var plan = PresetBatchAudio.plan(takes,gapMs,target);
        long frame = 0;
        for (int i=0; i<takes.size(); i++) {
            var item = segments.get(i);
            var level = plan.levels().get(i);
            double gain = plan.target()-level.lufs();
            item.put("start_frame",frame);
            item.put("start_s",rounded((double)frame/plan.rate()));
            frame += takes.get(i).measurements().frames();
            item.put("end_frame",frame);
            item.put("end_s",rounded((double)frame/plan.rate()));
            item.put("source_lufs",rounded(level.lufs()));
            item.put("gain_db",rounded(gain));
            item.put("peak_dbfs",rounded(level.peak()+gain));
            frame += plan.gap();
        }
        Path root = Files.createDirectories(index.cache().resolveSibling("preset-audition-batches")).toAbsolutePath();
        Path dest = root.resolve(UUID.randomUUID().toString());
        result.put("wav_path",dest.resolve("audition.wav").toString());
        result.put("manifest_path",dest.resolve("manifest.json").toString());
        result.put("sample_rate",plan.rate());
        result.put("duration_s",rounded((double)plan.frames()/plan.rate()));
        result.put("gap_ms",gapMs);
        result.put("requested_lufs",target);
        result.put("target_lufs",rounded(plan.target()));
        result.put("peak_ceiling_dbfs",PresetBatchAudio.CEILING);
        result.put("segments",segments);

        Path temp = Files.createTempDirectory(root,".render-");
        try {
            PresetBatchAudio.write(temp.resolve("audition.wav"),takes,plan);
            Files.writeString(temp.resolve("manifest.json"),JsonMapper.shared().writeValueAsString(result));
            Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception failure) {
            Files.deleteIfExists(temp.resolve("audition.wav"));
            Files.deleteIfExists(temp.resolve("manifest.json"));
            Files.deleteIfExists(temp);
            throw failure;
        }
        return result;
    }

    private static double rounded(double value) { return Math.round(value*1000)/1000.; }
    public static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }
}
