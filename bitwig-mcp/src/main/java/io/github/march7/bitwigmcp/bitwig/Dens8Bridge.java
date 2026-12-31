package io.github.march7.bitwigmcp.bitwig;

import java.util.*;

// Append-only host interface. Target order follows Dens8Macros::ids, not the order in SPECS.
final class Dens8Bridge {
    static final String VIEW = "DENS8 View", EDITOR = "DENS8 Editor State";
    static final List<String> MODES = List.of("expert", "analog_lab", "macros");
    static final List<String> STATES = List.of("closed", "expert", "analog_lab", "macros", "preview", "editing");
    private static final List<String> TARGETS = List.of("FilterCutoff", "Osc2Detune", "AmpEnvAttack",
        "AmpEnvRelease", "FilterResonance", "FilterEnvAmount", "FilterEnvAttack", "FilterEnvDecay",
        "FilterEnvSustain", "FilterEnvRelease", "AmpEnvDecay", "AmpEnvSustain", "Dens8Edge");

    private static final java.util.regex.Pattern ROUTE = java.util.regex.Pattern.compile("(?i)DENS8 M[1-4] Route [1-8]");
    static boolean reserved(String label) {
        return VIEW.equalsIgnoreCase(label) || EDITOR.equalsIgnoreCase(label)
            || ROUTE.matcher(label).matches();
    }

    private static int code(SynthParameters scan, String label, int max) {
        String path = scan.uniquePath(label);
        return path == null ? -1 : decode(scan.raw().get(path).value(), max);
    }
    private static int decode(double value, int max) {
        int n = (int)Math.round(value * max);
        return value >= 0 && value <= 1 && Math.abs(value * max - n) < .001 ? n : -1;
    }

    record View(String path, int mode, int state) {
        boolean available() { return mode >= 0 && state >= 0; }
        boolean busy() { return state >= 4; }
        Map<String,Object> describe() {
            var out = new LinkedHashMap<String,Object>();
            out.put("view_available", available());
            if (mode >= 0) out.put("view", MODES.get(mode));
            out.put("editor_state", state < 0 ? "unknown" : STATES.get(state));
            out.put("editor_visible", state < 0 ? "unknown" : state != 0);
            if (state >= 0) out.put("view_busy", busy());
            return out;
        }
    }
    static View view(SynthParameters scan) {
        return new View(scan.uniquePath(VIEW), code(scan, VIEW, 2), code(scan, EDITOR, 5));
    }

    static Map<String,Object> routes(BitwigDens8.State s) {
        var unavailable = Map.<String,Object>of("routes_available", false, "effective_values_available", false);
        // v0.6.3 normalized routes against 12 targets, v0.7 against 13.
        int maximum = 200 * (s.edge() ? TARGETS.size() : TARGETS.size() - 1);
        var codes = new TreeMap<String,Integer>(String.CASE_INSENSITIVE_ORDER);
        for (var raw : s.raw().values()) {
            String name = raw.name().trim();
            if (ROUTE.matcher(name).matches() && codes.put(name, decode(raw.value(), maximum)) != null)
                return unavailable;
        }
        if (codes.size() != 32) return unavailable;
        var rows = new ArrayList<Map<String,Object>>();
        var offsets = new HashMap<String,Double>();
        for (int m = 1; m <= 4; m++) {
            String macro = "M" + m;
            var seen = new HashSet<String>();
            for (int slot = 1; slot <= 8; slot++) {
                int n = codes.getOrDefault("DENS8 " + macro + " Route " + slot, -1);
                if (n < 0) return unavailable;
                if (n == 0) {
                    rows.add(Map.of("macro", macro, "slot", slot, "assigned", false));
                    continue;
                }
                String key = TARGETS.get((n - 1) / 200);
                if (!seen.add(key)) return unavailable;
                int d = (n - 1) % 200;
                int depth = d < 100 ? d - 100 : d - 99;
                rows.add(Map.of("macro", macro, "slot", slot, "assigned", true, "target", key, "depth", depth));
                if (s.complete()) offsets.merge(key, s.values().get(macro) * depth / 100, Double::sum);
            }
        }
        var out = new LinkedHashMap<String,Object>();
        out.put("routes_available", true);
        out.put("routes", rows);
        out.put("effective_values_available", s.complete());
        if (s.complete()) {
            var effective = new LinkedHashMap<String,Object>();
            for (var spec : s.baseSpecs()) {
                double base = s.values().get(spec.id());
                double now = Math.clamp(base + offsets.getOrDefault(spec.id(), 0.), 0., 1.);
                effective.put(spec.id(), Map.of("base", base, "now", now, "unit", spec.unit(),
                    "base_display", spec.convert().applyAsDouble(base), "now_display", spec.convert().applyAsDouble(now)));
            }
            out.put("effective_values", effective);
        }
        return out;
    }
}
