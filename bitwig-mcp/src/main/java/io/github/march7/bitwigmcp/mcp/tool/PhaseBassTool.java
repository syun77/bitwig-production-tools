package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.modelcontextprotocol.server.McpServerFeatures;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;
import static io.github.march7.bitwigmcp.mcp.tool.UtilityDeviceTool.*;

public final class PhaseBassTool {
    private static final String OP = "phase4_bass";

    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        return tool(OP, "Preview or apply a Reese or Donk to an existing Phase-4. Replaces oscillator, PM, "
            + "filter and envelope base values. Keeps routes and FX. Octave-dependent detune in cents and "
            + "fixed Hz offset can be combined. Shape and modulation are native XY controls.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["preview","apply"]},
              "style":{"type":"string","enum":["reese","donk"]},
              "track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "detune_cents":{"type":"number","minimum":0,"maximum":50},
              "offset_hz":{"type":"number","minimum":0,"maximum":10},
              "shape":{"type":"number","minimum":0,"maximum":1},
              "modulation":{"type":"number","minimum":0,"maximum":1}
            },"required":["action","style","track_index","device_index","project_name"]}
            """, args -> {
                String action = validateRequiredString(args,"action",OP);
                boolean preview = "preview".equals(action);
                if (!preview && !"apply".equals(action)) throw invalid(OP,"Choose preview or apply");
                if (!preview && api.synthWriteBlocked()) throw invalid(OP,"Stop transport and automation write");
                return arranger.phasePatch(OP, validateRequiredString(args,"project_name",OP),
                    index(args,"track_index",OP),index(args,"device_index",OP),
                    preview ? "preview" : "set", values(args),null,null,0);
            }, logger);
    }

    private static double number(Map<String,Object> args, String key, double fallback, double max) {
        if (args.getOrDefault(key,fallback) instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() <= max)
            return n.doubleValue();
        throw invalid(OP,"Out of range: " + key);
    }

    static Map<String,Object> values(Map<String,Object> args) {
        boolean reese = "reese".equals(args.get("style"));
        if (!reese && !"donk".equals(args.get("style"))) throw invalid(OP,"Choose reese or donk");
        double pitch = number(args,"detune_cents",reese ? 8 : 0,50) / 100;
        double hz = number(args,"offset_hz",reese ? .65 : 0,10);
        var v = new LinkedHashMap<String,Object>();
        // Keep the fundamental centered. Pair two outer oscillators and use the fourth for harmonics.
        for (int i=1;i<=4;i++) {
            int sign = i==2 ? -1 : i==3 ? 1 : 0;
            v.put("ENABLE_"+i,1);
            v.put("KEYTRACK"+i,1);
            v.put("NUMERATOR_"+i,reese ? (i==4 ? 2 : 1) : i);
            v.put("DENOMINATOR_"+i,1);
            v.put("PITCH_MOD_"+i,sign*pitch);
            v.put("FREQ_OFFSET_"+i,java.math.BigDecimal.valueOf(hz*sign).toPlainString()+" Hz");
            v.put("STEREO"+i,0);
            v.put("PHASE_"+i,0);
            v.put("FORMANT"+i,1);
            v.put("SHAPE"+i,reese ? i-1 : 4);
            v.put("SHAPE_AMOUNT_"+i,reese ? .68 : .15);
            v.put("MIX_"+i,i==1 ? 1 : reese && i!=4 ? .55 : 0);
            v.put("PM"+i+"M",1);
            v.put("PRE"+i,0);
            v.put("FCFM"+i,0);
            for (int j=1;j<=4;j++) v.put("PM"+i+j,0);
        }
        v.put("PM21",reese ? .48 : .76);
        v.put("PM32",reese ? .38 : .52);
        v.put("PM41",reese ? .31 : .28);
        v.put("GLOBAL_SHAPE",number(args,"shape",.85,1));
        v.put("GLOBAL_MODULATION",number(args,"modulation",.9,1));
        v.put("PITCH",0);
        v.put("OUTPUT",reese ? .52 : .65);
        v.put("FILTER_TYPE",0);
        v.put("FILTER_FREQ",reese ? 81 : 49);
        v.put("FILTER_DRIVE",1.08);
        v.put("FILTER_RESO",reese ? .18 : .37);
        v.put("FEEDBACK",reese ? .06 : .12);
        v.put("FEG_AMOUNT",reese ? 14 : 55);
        v.put("FEG_ATTACK","1 ms");
        v.put("FEG_DECAY",reese ? "550 ms" : "105 ms");
        v.put("FEG_SUSTAIN",0);
        v.put("FEG_RELEASE","80 ms");
        v.put("AEG_ATTACK",reese ? "12 ms" : "1 ms");
        v.put("AEG_DECAY",reese ? "420 ms" : "240 ms");
        v.put("AEG_SUSTAIN",reese ? .83 : 0);
        v.put("AEG_RELEASE",reese ? "145 ms" : "60 ms");
        var paths = new LinkedHashMap<String,Object>();
        v.forEach((key,value)->paths.put("CONTENTS/"+key,value));
        return paths;
    }
}
