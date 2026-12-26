package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.*;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.*;
import static io.github.march7.bitwigmcp.features.presets.PresetRatings.*;

public final class PresetRateTool {
    private static final String FIELDS="""
        "preset_id":{"type":"string","format":"uuid","description":"Use segments[].id or presets[].id."},
        "rating":{"type":"integer","minimum":1,"maximum":5},
        "decision":{"type":"string","enum":["adopted","rejected","undecided","clear"],"description":"clear resets rating and decision for this scope, preserving history."},
        "reason":{"type":"string","maxLength":500}
        """;

    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index,StructuredLogger logger) {
        var tool=McpSchema.Tool.builder().name(OP)
            .description("Record explicit feedback on auditioned presets. Send preset_id with rating and/or decision, or ratings[] for one atomic batch. Supply genre and role together to scope ranking to that context, omit both for global. action=history is read-only. Never infer a decision from audition alone.")
            .inputSchema(McpJson.MAPPER,"""
              {"type":"object","additionalProperties":false,"properties":{
                "action":{"type":"string","enum":["rate","history"],"default":"rate"},
                "genre":{"type":"string"},"role":{"type":"string"},
                %s,
                "ratings":{"type":"array","minItems":1,"maxItems":20,"items":{"type":"object","required":["preset_id"],"additionalProperties":false,"properties":{%s}}},
                "limit":{"type":"integer","minimum":1,"maximum":100,"default":10},
                "before_id":{"type":"integer","minimum":1,"description":"History cursor from next_before_id"}
              }}
              """.formatted(FIELDS,FIELDS)).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange,request)->McpErrorHandler.executeWithErrorHandling(OP,logger,()->
                run(index,request.arguments()==null?Map.of():request.arguments()))).build();
    }

    static Map<String,Object> run(PresetIndex index, Map<String,Object> args) throws Exception {
        var context=new Context(text(args,"genre"),text(args,"role"));
        if ("history".equals(args.get("action"))) {
            check(args,"action","genre","role","preset_id","limit","before_id");
            String id=args.containsKey("preset_id")?id(args):"";
            int limit=args.containsKey("limit")?(int)integer(args.get("limit"),100):10;
            long before=args.containsKey("before_id")?integer(args.get("before_id"),Long.MAX_VALUE):Long.MAX_VALUE;
            return new PresetRatings(index).history(id,context,limit,before);
        }
        if (!"rate".equals(args.getOrDefault("action","rate"))) throw invalid("Expected rate or history");
        var changes=new ArrayList<Change>();
        if (args.containsKey("ratings")) {
            check(args,"action","genre","role","ratings");
            if (!(args.get("ratings") instanceof List<?> list) || list.isEmpty() || list.size()>20)
                throw invalid("Expected 1..20 ratings");
            for (var item:list) {
                if (!(item instanceof Map<?,?> row)) throw invalid("Expected a rating object");
                changes.add(change(row));
            }
        } else {
            var fields=new HashMap<>(args);
            fields.keySet().removeAll(Set.of("action","genre","role"));
            changes.add(change(fields));
        }
        return new PresetRatings(index).save(index,context,changes);
    }

    private static Change change(Map<?,?> row) {
        check(row,"preset_id","rating","decision","reason");
        Integer rating=row.containsKey("rating")?(int)integer(row.get("rating"),5):null;
        String decision=row.containsKey("decision")?text(row,"decision"):null;
        if (decision!=null && !Set.of("adopted","rejected","undecided","clear").contains(decision))
            throw invalid("Invalid decision");
        if (rating==null && decision==null || rating!=null && "clear".equals(decision))
            throw invalid("Supply rating and/or decision, or clear alone");
        String reason=text(row,"reason");
        if (reason.length()>500) throw invalid("Expected reason up to 500 characters");
        return new Change(id(row),rating,decision,reason);
    }

    private static void check(Map<?,?> args,String... keys) {
        if (!Set.of(keys).containsAll(args.keySet())) throw invalid("Expected only "+Arrays.toString(keys));
    }

    private static String id(Map<?,?> args) {
        String id=text(args,"preset_id");
        if (!id.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) throw invalid("Expected preset_id UUID");
        return id.toLowerCase(Locale.ROOT);
    }

    private static String text(Map<?,?> args,String key) {
        if (!args.containsKey(key)) return "";
        if (!(args.get(key) instanceof String s) || s.isBlank()) throw invalid("Expected nonempty "+key);
        return s.strip();
    }

    private static long integer(Object value,long max) {
        if (!(value instanceof Number n) || n.longValue()!=n.doubleValue() || n.longValue()<1 || n.longValue()>max)
            throw invalid("Expected integer 1.."+max);
        return n.longValue();
    }
}
