package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.features.presets.PresetPreviews;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.*;

public final class PresetPreviewTool {
    private static final String OP = "preset_preview";

    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index,
            BitwigPresetAudition audition, StructuredLogger logger) {
        var previews = new PresetPreviews(index, audition);
        var tool = McpSchema.Tool.builder().name(OP)
            .description("""
                Get measured preview WAV and Japanese description by preset_id. start renders ordered bwpreset
                preset_ids using an active named scratch project with one empty instrument chain and prepared MIDI.
                Provide project_name, render_revision, start_beat, end_beat and note_off_seconds relative to WAV.
                Poll status or cancel by job_id. analyze links a known matching wav_path to any preset_id with
                render_revision and note_off_seconds. import_cache verifies a preset_audition cache_directory.
                Updates local index only, never edits preset descriptions.
                """)
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"required":["action"],"properties":{
                  "action":{"enum":["get","analyze","import_cache","start","status","cancel"]},
                  "preset_id":{"type":"string"},"preset_ids":{"type":"array","minItems":1,"maxItems":2048,
                    "uniqueItems":true,"items":{"type":"string"}},
                  "project_name":{"type":"string"},"render_revision":{"type":"string"},
                  "wav_path":{"type":"string"},"cache_directory":{"type":"string"},
                  "start_beat":{"type":"number","minimum":0},"end_beat":{"type":"number","minimum":0},
                  "note_off_seconds":{"type":"number","minimum":0,"maximum":120},
                  "settle_ms":{"type":"integer","default":0,"minimum":0,"maximum":10000,"description":"Delay before offline export after instrument initialization"},
                  "sample_rate":{"type":"integer","default":44100,"minimum":8000,"maximum":384000},
                  "max_peak_dbfs":{"type":"number","default":-1,"minimum":-60,"maximum":-0.1},
                  "job_id":{"type":"string"},"offset":{"type":"integer","minimum":0}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OP, logger,
                () -> execute(previews, audition, request.arguments() == null ? Map.of() : request.arguments()))).build();
    }

    static Map<String, Object> execute(PresetPreviews previews, BitwigPresetAudition audition,
                                       Map<String, Object> args) throws Exception {
        String action = text(args, "action");
        return switch (action) {
            case "get" -> {
                allow(args, "preset_id");
                yield previews.get(text(args, "preset_id"));
            }
            case "analyze" -> {
                allow(args, "preset_id", "wav_path", "render_revision", "note_off_seconds");
                yield previews.analyze(text(args, "preset_id"), path(args, "wav_path"), text(args, "render_revision"),
                    number(args.get("note_off_seconds"), 0, 120));
            }
            case "import_cache" -> {
                allow(args, "cache_directory");
                yield previews.importCache(path(args, "cache_directory"));
            }
            case "status", "cancel" -> {
                allow(args, "job_id", "offset");
                yield audition.status(text(args, "job_id"), integer(args.getOrDefault("offset", 0), 0, Integer.MAX_VALUE),
                    action.equals("cancel"));
            }
            case "start" -> {
                allow(args, "preset_ids", "project_name", "render_revision", "start_beat", "end_beat",
                    "note_off_seconds", "sample_rate", "max_peak_dbfs", "settle_ms");
                if (!(args.get("preset_ids") instanceof List<?> ids) || ids.isEmpty() || ids.size() > 2048
                    || ids.stream().anyMatch(id -> !(id instanceof String s) || s.isBlank())
                    || new HashSet<>(ids).size() != ids.size()) throw invalid("Expected distinct preset_ids");
                double from = number(args.get("start_beat"), 0, Double.MAX_VALUE);
                double to = number(args.get("end_beat"), 0, Double.MAX_VALUE);
                if (to <= from) throw invalid("end_beat must follow start_beat");
                yield previews.start(ids.stream().map(String.class::cast).toList(), text(args, "project_name"),
                    text(args, "render_revision"), from, to, number(args.get("note_off_seconds"), 0, 120),
                    integer(args.getOrDefault("sample_rate", 44100), 8000, 384000),
                    number(args.getOrDefault("max_peak_dbfs", -1), -60, -.1),
                    integer(args.getOrDefault("settle_ms", 0), 0, 10000));
            }
            default -> throw invalid("Unknown preview action");
        };
    }

    private static void allow(Map<String, Object> args, String... fields) {
        var allowed = Set.of(fields);
        for (String key : args.keySet()) if (!key.equals("action") && !allowed.contains(key)) throw invalid(key);
    }

    private static String text(Map<String, Object> args, String key) {
        if (args.get(key) instanceof String s && !s.isBlank()) return s;
        throw invalid("Missing " + key);
    }

    private static Path path(Map<String, Object> args, String key) {
        var path = Path.of(text(args, key)).normalize();
        if (!path.isAbsolute()) throw invalid("Absolute path required");
        return path;
    }

    private static double number(Object input, double min, double max) {
        if (input instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) return n.doubleValue();
        throw invalid("Expected number in range " + min + " to " + max);
    }

    private static int integer(Object input, int min, int max) {
        double value = number(input, min, max);
        if (value != Math.rint(value)) throw invalid("Expected integer");
        return (int) value;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OP, message);
    }
}
