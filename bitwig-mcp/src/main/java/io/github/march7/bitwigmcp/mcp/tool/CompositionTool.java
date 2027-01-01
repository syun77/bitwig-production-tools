package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.*;
import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import java.util.*;

public final class CompositionTool {
    private static final String NOTES="""
        {"type":"array","minItems":1,"maxItems":16384,"items":{"type":"object","additionalProperties":false,
        "required":["key","start_beat","duration_beats"],"properties":{
        "key":{"type":"integer","minimum":0,"maximum":127},"channel":{"type":"integer","minimum":0,"maximum":15},
        "velocity":{"type":"integer","minimum":1,"maximum":127},"release_velocity":{"type":"integer","minimum":0,"maximum":127},
        "start_beat":{"type":"number","minimum":0},"duration_beats":{"type":"number","exclusiveMinimum":0}}}}
        """;
    private static final String CLIP="track_index name start_beat length_beats notes";
    private static final String LANE="project_name track_index ?device_index parameter ?dry_run ?replace ";
    private static final String TARGET="target_id revision";
    private static String schema(String key) {
        return switch(key) {
            case "notes" -> NOTES;
            case "clips" -> "{\"type\":\"array\",\"minItems\":1,\"maxItems\":256,\"items\":"+object(CLIP)+"}";
            case "points" -> """
                {"type":"array","minItems":1,"maxItems":2048,"items":{"type":"object","additionalProperties":false,
                "required":["value"],"oneOf":[{"required":["beat"]},{"required":["bar"]}],
                "properties":{"bar":{"type":"integer","minimum":1},"beat":{"type":"number","minimum":0},
                "value":{"type":"number","minimum":0,"maximum":1},"curvature":{"type":"number","minimum":-1,"maximum":1},
                "shape":{"type":"string","enum":["hold","linear"]}}}}
                """;
            case "changes" -> """
                {"type":"array","minItems":1,"maxItems":123,"items":{"type":"object","additionalProperties":false,
                "required":["key","from","to"],"properties":{"key":{"type":"string"},"from":{"type":"number","minimum":0,"maximum":1},
                "to":{"type":"number","minimum":0,"maximum":1}}}}
                """;
            case "tracks" -> """
                {"type":"array","minItems":1,"maxItems":32,"items":{"type":"object","additionalProperties":false,
                "required":["track_index","role"],"properties":{"track_index":{"type":"integer","minimum":0},
                "role":{"type":"string","enum":["kick","bass","lead","snare","clap","drums","hats","arp","pad","fx","vocal"]},
                "target_lufs":{"type":"number","minimum":-60,"maximum":-6}}}}
                """;
            case "dry_run","replace" -> "{\"type\":\"boolean\"}";
            case "track_index","device_index","seed","steps","velocity_range","count","note","velocity","duration_ms" ->
                "{\"type\":\"integer\",\"minimum\":0}";
            case "start_beat","end_beat","length_beats","destination_beat","timing_beats","from","to","period_beats",
                    "gain","offset","time_scale","beats_per_bar" -> "{\"type\":\"number\"}";
            default -> "{\"type\":\"string\",\"minLength\":1}";
        };
    }
    private static String object(String fields) {
        var keys=new StringJoiner(",");
        var required=new StringJoiner(",");
        for(String field:fields.split(" ")) {
            String key=field.replace("?","");
            keys.add("\""+key+"\":"+schema(key));
            if(!field.startsWith("?")) required.add("\""+key+"\"");
        }
        return """
            {"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
            """.formatted(keys,required);
    }
    public static SyncToolSpecification spec(String op,Composition tools,MixSession mix,StructuredLogger logger) {
        String fields=switch(op) {
            case "midi_validate" -> "length_beats notes";
            case "midi_humanize" -> "length_beats notes ?seed ?velocity_range ?timing_beats";
            case "arrangement_create_midi_clip" -> "project_name ?dry_run "+CLIP;
            case "arrangement_batch_create" -> "project_name ?dry_run clips";
            case "automation_batch_set" -> LANE+"points ?beats_per_bar";
            case "automation_generate_curve" -> LANE+"start_beat end_beat from to ?curve ?steps";
            case "automation_generate_lfo" -> LANE+"start_beat end_beat from to period_beats ?curve ?steps";
            case "automation_copy" -> LANE+"start_beat end_beat destination_beat ?time_scale ?gain ?offset";
            case "automation_scale" -> LANE+"start_beat end_beat ?time_scale ?gain ?offset";
            case "prism_inspect" -> "project_name track_index device_index";
            case "prism_plan" -> TARGET+" changes";
            case "prism_preset_select" -> TARGET+" preset ?dry_run";
            case "prism_apply" -> "plan_id";
            case "prism_revert" -> "change_id";
            case "prism_generate_variations" -> TARGET+" ?seed ?count";
            case "prism_analyze" -> TARGET+" ?start_beat ?end_beat";
            case "prism_audition" -> TARGET+" note velocity duration_ms";
            case "mix_auto_balance" -> "project_name tracks start_beat end_beat ?genre";
            default -> throw new IllegalArgumentException(op);
        };
        String description=switch(op) {
            case "midi_validate" -> "Check note ranges, duplicates and same-channel pitch overlaps. Note times are relative to clip start.";
            case "midi_humanize" -> "Return seeded timing and velocity variations without crossing clip boundaries or overlapping same pitches.";
            case "arrangement_create_midi_clip","arrangement_batch_create" -> "Create arranger MIDI directly. Preflight all clips. Absolute clip beats, relative notes. Preview by default, dry_run=false writes.";
            case "automation_batch_set" -> "Add normalized points to one lane.";
            case "automation_generate_curve" -> "Generate linear, exponential, logarithmic or s_curve points.";
            case "automation_generate_lfo" -> "Generate sine, triangle, saw or square LFO. steps per cycle.";
            case "automation_copy" -> "Copy points in inclusive beat range to another beat on the same lane.";
            case "automation_scale" -> "Transform points in place around start_beat. value*gain+offset.";
            case "prism_inspect" -> "Inspect Prism XT CLAP PX controls, mapping, display ranges and presets.";
            case "prism_plan" -> "Preview normalized PX changes including PX FX Pluck (0..1 in steps of 0.01). Use exact PX names, from and to.";
            case "prism_preset_select" -> "Preview factory sound by name. Use prism_apply or explicitly dry_run=false.";
            case "prism_apply" -> "Apply a Prism plan while stopped and verify values.";
            case "prism_revert" -> "Restore changed Prism values, preserving conflicts.";
            case "prism_generate_variations" -> "Return seeded alternative prism_plan changes preserving output.";
            case "prism_analyze" -> "Summarize Prism settings and active layers. Supply both start_beat and end_beat for rendered track metrics including stereo correlation.";
            case "prism_audition" -> "Audition the inspected Prism sound with a timed note.";
            default -> "Preview role-based LUFS balance for trance, house, techno or pop. Optional per-track target_lufs. Use batch_apply and batch_revert.";
        };
        if(op.startsWith("automation_")) description+=" Preview by default. dry_run=false writes. replace=true allows overwriting matching beats.";
        var allowed=Set.of(fields.replace("?","").split(" "));
        return UtilityDeviceTool.tool(op,description,object(fields),args->{
            if(!allowed.containsAll(args.keySet())) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,"Unexpected field");
            return op.equals("mix_auto_balance")?mix.run(op,args):tools.run(op,args);
        },logger);
    }
}
