package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.PhaseStack;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.modelcontextprotocol.server.McpServerFeatures;
import java.util.List;
import java.util.Map;
import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;
import static io.github.march7.bitwigmcp.mcp.tool.UtilityDeviceTool.*;

public final class PhaseStackTool {
    private static final String OP = "phase4_stack";

    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        return tool(OP,"Preview or apply manual per-voice offsets on Phase-4. First append stack_spread via "
            + "phase4_patch modulator. Use its module path, not /SOURCE. Changes the device's stack count to "
            + "the array length, affecting all stack routes. FILTER_FREQ and PITCH_MOD_n in semitones, "
            + "NUMERATOR_n in integers, PHASE_n in degrees, SHAPE_AMOUNT_n and PAN in native units. "
            + "All-zero offsets remove the route. Lower output before stacking.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["preview","apply"]},
              "track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},"module":{"type":"string"},
              "target":{"type":"string"},"offsets":{"type":"array","minItems":2,"maxItems":16,"items":{"type":"number"}}
            },"required":["action","track_index","device_index","project_name","module","target","offsets"]}
            """, args -> {
                String project = validateRequiredString(args,"project_name",OP);
                String action = validateRequiredString(args,"action",OP);
                String module = validateRequiredString(args,"module",OP);
                String target = validateRequiredString(args,"target",OP);
                int t=index(args,"track_index",OP), d=index(args,"device_index",OP);
                boolean apply = "apply".equals(action);
                if (!apply && !"preview".equals(action)) throw invalid(OP,"Choose preview or apply");
                if (apply && api.synthWriteBlocked()) throw invalid(OP,"Stop transport and automation write");
                if (!(args.get("offsets") instanceof List<?> offsets) || !module.matches("MOD/[0-9]+/Stack Spread"))
                    throw invalid(OP,"Supply the Stack Spread module path and voice offsets");
                String source = module+"/SOURCE";
                var state=arranger.phasePatch(OP,project,t,d,"list",Map.of(),null,null,0);
                if (!((java.util.Collection<?>)state.get("sources")).contains(source)) throw invalid(OP,"Missing Stack Spread source");
                for (Object row:(List<?>)state.get("routes")) {
                    var route=(Map<?,?>)row;
                    if (source.equals(route.get("source")) && !target.equals(route.get("target")))
                        throw invalid(OP,"This Stack Spread controls another target. Append a separate module.");
                }
                var controls=(Map<?,?>)find(state,"modules","module",module).get("controls");
                var plan=PhaseStack.plan(controls,target,offsets,find(state,"parameters","parameter",target));
                arranger.phasePatch(OP,project,t,d,"preview",plan.controls(),null,null,0);
                if (apply) {
                    arranger.phasePatch(OP,project,t,d,"set",plan.controls(),null,null,0);
                    arranger.phasePatch(OP,project,t,d,"route",Map.of(),source,target,plan.depth());
                    arranger.phasePatch(OP,project,t,d,"stack",Map.of(),null,null,offsets.size());
                }
                return Map.of("previous_voices",state.get("voices"),"voices",offsets.size(),"target",target,
                    "source",source,"offsets",offsets,"controls",plan.controls(),"depth",plan.depth(),"verified",apply);
            },logger);
    }

    private static Map<?,?> find(Map<String,Object> state,String list,String field,String name) {
        for (Object row:(List<?>)state.get(list))
            if (row instanceof Map<?,?> map && name.equals(map.get(field))) return map;
        throw invalid(OP,"Missing "+name);
    }
}
