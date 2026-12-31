package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import tools.jackson.databind.json.JsonMapper;

final class Phaz6Model {
    record Parameter(String label, int min, int max) {
        double normalized(int value) {
            return (double) (value - min) / (max - min);
        }
        int decode(double value) {
            return min + (int) Math.round(value * (max - min));
        }
    }

    private static final tools.jackson.databind.JsonNode SCHEMA = JsonMapper.shared().readTree(
        Phaz6Model.class.getResourceAsStream("/phaz6/mcp-parameters.json"));
    private static final String PLUGIN_ID = "vst3:" + SCHEMA.get("vst3_class_id").asString();
    static final Map<String, Parameter> PARAMETERS = parameters();

    static boolean matchesPlugin(String id) {
        // Bitwig appends the version to the VST3 class ID. The display name can be a preset title.
        int version = id.indexOf(':', "vst3:".length());
        return PLUGIN_ID.equalsIgnoreCase(version < 0 ? id : id.substring(0, version));
    }

    private static final int[][] FLAGS = JsonMapper.shared().readValue(
        Phaz6Model.class.getResourceAsStream("/phaz6/routing.json"), int[][].class);

    private static Map<String, Parameter> parameters() {
        var result = new LinkedHashMap<String, Parameter>();
        for (var row : SCHEMA.get("parameters")) {
            String template = row.get("key").asString();
            for (int op = 1; op <= (template.contains("{n}") ? 6 : 1); op++) {
                for (int stage = 1; stage <= (template.contains("{s}") ? 4 : 1); stage++) {
                    String key = expand(template, op, stage);
                    String label = expand(row.get("label").asString(), op, stage);
                    result.put(key, new Parameter(label, row.get("min").asInt(), row.get("max").asInt()));
                }
            }
        }
        if (result.size() != 86) throw new IllegalStateException("Incomplete PHAZ6 schema");
        return Collections.unmodifiableMap(result);
    }

    private static String expand(String text, int op, int stage) {
        return text.replace("{n}", Integer.toString(op)).replace("{s}", Integer.toString(stage));
    }

    static List<Map<String, Object>> routing(int algorithm) {
        int[] bus = new int[3], inputs = new int[6], flags = FLAGS[algorithm - 1];
        for (int i = 5; i >= 0; i--) {
            int f = flags[5 - i], out = f & 3;
            inputs[i] = bus[(f >> 4) & 3];
            if (out != 0) bus[out] = ((f & 4) == 0 ? 0 : bus[out]) | (1 << i);
        }
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 6; i++) {
            var targets = new ArrayList<Integer>();
            for (int j = 0; j < 6; j++) if ((inputs[j] & (1 << i)) != 0) targets.add(j + 1);
            int f = flags[5 - i];
            rows.add(Map.of("op", i + 1, "role", (f & 3) == 0 ? "carrier" : "modulator",
                "targets", targets, "feedback_in", (f & 64) != 0, "feedback_out", (f & 128) != 0));
        }
        return rows;
    }
}
