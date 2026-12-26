package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.*;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import static io.github.march7.bitwigmcp.features.presets.PresetAuditionBatch.*;

public final class PresetAuditionBatchTool {
    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index,ClassLoader loader,StructuredLogger logger,PresetMidiTarget midiTarget) {
        var tool = McpSchema.Tool.builder().name(OP)
            .description("Create one loudness-matched stereo WAV from indexed previews. Supply either ordered preset_ids (repeats allowed) or recommend with genre and role. Returns wav_path, manifest_path and segments with times, tags and gain. No playback or project edits.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "preset_ids":{"type":"array","minItems":1,"maxItems":20,"items":{"type":"string","format":"uuid"}},
                  "recommend":%s,
                  "gap_ms":{"type":"integer","minimum":0,"maximum":5000,"default":500},
                  "target_lufs":{"type":"number","minimum":-36,"maximum":-14,"default":-20,"description":"Common target lowered if needed for -1 dBFS sample peak."}
                }}
                """.formatted(PresetRecommendationTool.RECOMMEND_SCHEMA)).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange,request)->McpErrorHandler.executeWithErrorHandling(OP,logger,()->
                run(index,loader,request.arguments()==null?Map.of():request.arguments(),midiTarget))).build();
    }

    static Map<String,Object> run(PresetIndex index, ClassLoader loader, Map<String,Object> args) throws Exception {
        return run(index,loader,args,null);
    }

    static Map<String,Object> run(PresetIndex index, ClassLoader loader, Map<String,Object> args, PresetMidiTarget midiTarget) throws Exception {
        if (!Set.of("preset_ids","recommend","gap_ms","target_lufs").containsAll(args.keySet())
                || args.containsKey("preset_ids")==args.containsKey("recommend"))
            throw invalid("Supply exactly one of preset_ids or recommend");
        if (!(args.getOrDefault("gap_ms",500) instanceof Number gap) || gap.intValue()!=gap.doubleValue()
                || gap.intValue()<0 || gap.intValue()>5000) throw invalid("Expected integer gap_ms 0..5000");
        if (!(args.getOrDefault("target_lufs",-20) instanceof Number target) || !Double.isFinite(target.doubleValue())
                || target.doubleValue() < -36 || target.doubleValue() > -14) throw invalid("Expected target_lufs -36..-14");
        var ids = new ArrayList<String>();
        PresetRecommender.Request request = null;
        if (args.containsKey("recommend")) {
            if (!(args.get("recommend") instanceof Map<?,?> params) || params.containsKey("action"))
                throw invalid("Expected recommendation parameters including genre and role");
            var options = new HashMap<String,Object>();
            params.forEach((k,v)->options.put(k.toString(),v));
            request = PresetRecommendationTool.parse(options,midiTarget);
        } else {
            if (!(args.get("preset_ids") instanceof List<?> list) || list.isEmpty() || list.size()>20)
                throw invalid("Expected 1..20 preset_ids");
            for (var value : list) {
                if (!(value instanceof String id) || !id.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))
                    throw invalid("Expected preset UUIDs");
                ids.add(id.toLowerCase(Locale.ROOT));
            }
        }
        return create(index,loader,ids,request,gap.intValue(),target.doubleValue());
    }
}
