package io.github.march7.bitwigmcp.bitwig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static io.github.march7.bitwigmcp.bitwig.PhasePatch.invalid;

public record PhaseStack(Map<String,Object> controls, double depth) {
    public static double limit(String target) {
        if (target.equals("CONTENTS/FILTER_FREQ")) return 96;
        if (target.matches("CONTENTS/PITCH_MOD_[1-4]")) return 48;
        if (target.matches("CONTENTS/NUMERATOR_[1-4]")) return 99;
        if (target.matches("CONTENTS/PHASE_[1-4]")) return 360;
        if (target.matches("CONTENTS/(SHAPE_AMOUNT_[1-4]|PAN)")) return 1;
        return 0;
    }

    public static PhaseStack plan(Map<?,?> controls, String target, List<?> offsets, Map<?,?> parameter) {
        double limit = limit(target);
        if (limit==0 || offsets.size()<2 || offsets.size()>16) throw invalid("Choose a supported target and 2..16 offsets");
        if (Boolean.TRUE.equals(parameter.get("automated"))) throw invalid("Target is automated");
        double base = ((Number)parameter.get("value")).doubleValue();
        double min = ((Number)parameter.get("minimum")).doubleValue();
        double max = ((Number)parameter.get("maximum")).doubleValue();
        double depth = 0;
        for (Object value : offsets) {
            if (!(value instanceof Number n)) throw invalid("Expected numeric offsets");
            double delta = n.doubleValue();
            if (!Double.isFinite(delta) || Math.abs(delta)>limit || base+delta<min || base+delta>max
                    || (target.startsWith("CONTENTS/NUMERATOR_") && delta!=Math.rint(delta)))
                throw invalid("Offset outside target range or non-integer ratio");
            depth = Math.max(depth,Math.abs(delta));
        }
        var values = new LinkedHashMap<String,Object>();
        values.put(path(controls,"DISTRIBUTION_TYPE"),"Manual");
        for (int i=0;i<offsets.size();i++)
            values.put(path(controls,"VOICE_STACK_MAP_"+(i+1)),
                depth==0 ? 0 : ((Number)offsets.get(i)).doubleValue()/depth);
        return new PhaseStack(values,depth);
    }

    private static String path(Map<?,?> controls,String key) {
        if (controls.get(key) instanceof String path) return path;
        throw invalid("Missing Stack Spread control "+key);
    }
}
