package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Session.require;
import static io.github.march7.bitwigmcp.bitwig.Phaz6Model.*;

/** The wire contract uses target names and signed depths. Only the plug-in sees packed slots. */
final class Phaz6Macros {
    static final List<String> NAMES = List.of("Default","Glass","Attack","Tail","Air","Brightness",
        "Motion","Body","Metal","Soft","Bite","Space");
    static final List<String> TARGETS = new ArrayList<>();
    static final Map<String, Parameter> ALL;
    private static final Set<String> WITH_MACROS;
    static {
        for (int op = 1; op <= 6; op++) {
            String prefix = "op" + op + ".";
            TARGETS.add(prefix + "level");
            for (String field : List.of("rate", "eg_level"))
                for (int stage = 1; stage <= 4; stage++) TARGETS.add(prefix + field + stage);
        }
        var specs = new LinkedHashMap<>(PARAMETERS);
        for (int m = 1; m <= 4; m++) {
            String prefix = "macro" + m + ".", label = "PHAZ6 M" + m + " ";
            specs.put(prefix + "value", new Parameter(label + "Value", 0, 100));
            specs.put(prefix + "name", new Parameter(label + "Name", 0, NAMES.size()-1));
            for (int r = 1; r <= 8; r++)
                specs.put(prefix + "route" + r, new Parameter(label + "Route " + r, 0, 54 * 198));
        }
        WITH_MACROS = Set.copyOf(specs.keySet());
        specs.put("pluck",new Parameter("PHAZ6 Pluck",0,100));
        ALL = Collections.unmodifiableMap(specs);
    }

    static boolean available(Map<String,Integer> values) {
        return values.keySet().containsAll(WITH_MACROS);
    }
    static <T> Map<String,T> base(Map<String,T> values) {
        var result = new LinkedHashMap<>(values);
        result.keySet().removeIf(k -> !PARAMETERS.containsKey(k) && !k.equals("pluck"));
        return result;
    }
    static Map<String,Integer> factory(Map<String,Integer> voice, Map<String,Integer> before) {
        var after = new LinkedHashMap<>(voice);
        for (String k : before.keySet()) if (!PARAMETERS.containsKey(k)) after.put(k, 0);
        return after;
    }
    static String name(String key, int index) {
        return index == 0 ? "M" + key.charAt(5) : NAMES.get(index);
    }
    static int encode(String key, Object value) {
        if (key.endsWith(".name")) {
            for (int i=0; i<NAMES.size(); i++) if (name(key,i).equals(value)) return i;
            require(false,"Unknown macro name for " + key);
        }
        if (key.contains(".route")) {
            if (value == null) return 0;
            require(value instanceof Map<?,?> row && row.keySet().equals(Set.of("target","depth"))
                && row.get("target") instanceof String && row.get("depth") instanceof Integer, "Expected target and depth");
            var row = (Map<?,?>) value;
            int target = TARGETS.indexOf(row.get("target")), d = (int) row.get("depth");
            require(target >= 0 && d != 0 && d >= -99 && d <= 99, "Invalid route. Use null to disconnect");
            return 1 + target*198 + d + (d < 0 ? 99 : 98);
        }
        var spec = ALL.get(key);
        require(value instanceof Integer v && v >= spec.min() && v <= spec.max(), "Invalid integer for " + key);
        return (int) value;
    }
    static String target(int code) { return TARGETS.get((code-1)/198); }
    static int depth(int code) {
        int d = (code-1)%198;
        return d < 99 ? d-99 : d-98;
    }
    static void validate(Map<String,Integer> values) {
        for (int m=1; m<=4; m++) {
            var used = new HashSet<String>();
            for (int r=1; r<=8; r++) {
                int code = values.getOrDefault("macro"+m+".route"+r,0);
                require(code==0 || used.add(target(code)), "Duplicate target on M"+m);
            }
        }
    }
    static Map<String,Object> describe(Map<String,Integer> values) {
        var deltas = new HashMap<String,Integer>();
        for (int m=1; m<=4; m++) {
            String prefix = "macro"+m+".";
            var used = new HashSet<String>();
            for (int r=1; r<=8; r++) {
                int code = values.get(prefix+"route"+r);
                if (code!=0 && used.add(target(code)))
                    deltas.merge(target(code),depth(code)*values.get(prefix+"value"),Integer::sum);
            }
        }
        var result = new LinkedHashMap<String,Object>();
        for (int m=1; m<=4; m++) {
            String prefix = "macro"+m+".";
            var macro = new LinkedHashMap<String,Object>();
            macro.put("name",name(prefix,values.get(prefix+"name")));
            macro.put("value",values.get(prefix+"value"));
            var routes = new LinkedHashMap<String,Object>();
            var levels = new LinkedHashMap<String,Object>();
            for (int r=1; r<=8; r++) {
                int code = values.get(prefix+"route"+r);
                routes.put("route"+r,code==0 ? null : Map.of("target",target(code),"depth",depth(code)));
                if (code==0) continue;
                String t = target(code);
                int base = values.get(t);
                long effective = Math.round(base + deltas.get(t)/100.0);
                levels.put(t,Map.of("base",base,"effective",Math.clamp(effective,0,99)));
            }
            macro.put("routes",routes);
            macro.put("levels",levels);
            result.put("macro"+m,macro);
        }
        return result;
    }
}
