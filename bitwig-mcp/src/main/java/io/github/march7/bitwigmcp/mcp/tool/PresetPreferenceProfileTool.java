package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.*;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.sql.SQLException;
import java.util.*;
import static io.github.march7.bitwigmcp.features.presets.PresetPreferenceProfile.OP;

public final class PresetPreferenceProfileTool {
    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index,StructuredLogger logger) {
        var tool=McpSchema.Tool.builder().name(OP)
            .description("Read-only profile of latest explicit preset_rate feedback per preset and scope. Compare positive vs negative acoustic means, tone scores and tags. Filter by genre and/or role. Check comparison and counts before interpreting deltas. No global fallback for filtered profiles.")
            .inputSchema(McpJson.MAPPER,"""
              {"type":"object","additionalProperties":false,"properties":{
                "genre":{"type":"string","description":"Optional exact genre or alias from preset_recommend."},
                "role":{"type":"string","description":"Optional role or alias, e.g. プラック."},
                "group_by":{"type":"string","enum":["overall","genre","role","genre_role"],"default":"overall"},
                "top_k":{"type":"integer","minimum":1,"maximum":32,"default":5,"description":"Maximum tags and tone deltas per group."},
                "limit":{"type":"integer","minimum":1,"maximum":20,"default":5,"description":"Groups per page."},
                "offset":{"type":"integer","minimum":0,"default":0}
              }}
              """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange,request)->McpErrorHandler.executeWithErrorHandling(OP,logger,()->
                run(index,request.arguments()==null?Map.of():request.arguments()))).build();
    }

    static Map<String,Object> run(PresetIndex index,Map<String,Object> args) throws SQLException {
        if (!Set.of("genre","role","group_by","top_k","limit","offset").containsAll(args.keySet()))
            throw invalid("Unknown preference profile option");
        if (!(args.getOrDefault("group_by","overall") instanceof String group)
                || !Set.of("overall","genre","role","genre_role").contains(group))
            throw invalid("Expected group_by overall, genre, role or genre_role");
        return PresetPreferenceProfile.analyze(index,filter(args,"genre"),filter(args,"role"),group,
            number(args,"top_k",5,1,32),number(args,"limit",5,1,20),number(args,"offset",0,0,Integer.MAX_VALUE));
    }

    private static String filter(Map<String,Object> args,String key) {
        if (!args.containsKey(key)) return "";
        if (!(args.get(key) instanceof String value) || value.isBlank()) throw invalid("Expected nonempty "+key);
        return value.strip();
    }

    private static int number(Map<String,Object> args,String key,int fallback,int min,int max) {
        if (!(args.getOrDefault(key,fallback) instanceof Number n) || n.intValue()!=n.doubleValue()
                || n.intValue()<min || n.intValue()>max) throw invalid("Expected integer "+key+" "+min+".."+max);
        return n.intValue();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }
}
