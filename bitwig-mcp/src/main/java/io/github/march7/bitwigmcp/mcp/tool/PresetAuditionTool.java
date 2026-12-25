package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition.Item;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition.Request;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition.VelocityRecipe;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition.OPERATION;
import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class PresetAuditionTool {
    public static McpServerFeatures.SyncToolSpecification specification(BitwigPresetAudition audition, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("""
                Reuse cached or explicitly supplied audition WAVs, then render changed native or external instrument
                .bwpreset files in a single-track scratch project with audition MIDI and an empty device chain.
                Validate the first pending renders before proceeding, and save WAVs and versioned measurements.
                Change render_revision when the MIDI, tempo, mix, audio settings or plug-in version changes.
                Poll status using job_id and next_offset. Cancel stops between items.
                """)
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"enum":["start","status","cancel"]},
                  "project_name":{"type":"string","minLength":1},
                  "render_revision":{"type":"string","minLength":1},
                  "cache_directory":{"type":"string","minLength":1},
                  "pilot_count":{"type":"integer","minimum":1,"maximum":8,"default":3},
                  "sample_rate":{"type":"integer","minimum":8000,"maximum":384000,"default":44100},
                  "max_peak_dbfs":{"type":"number","minimum":-60,"maximum":-0.1,"default":-1},
                  "items":{"type":"array","minItems":1,"maxItems":2048,"items":{
                    "type":"object","additionalProperties":false,"properties":{
                      "preset_path":{"type":"string","minLength":1},
                      "start_beat":{"type":"number","minimum":0},
                      "end_beat":{"type":"number","minimum":0},
                      "note_off_seconds":{"type":"number","minimum":0},
                      "velocity_comparison":{"type":"object","additionalProperties":false,"properties":{
                        "midi_note":{"type":"integer","minimum":0,"maximum":127},
                        "weak_velocity":{"type":"integer","minimum":1,"maximum":127},
                        "strong_velocity":{"type":"integer","minimum":1,"maximum":127},
                        "weak_start_seconds":{"type":"number","minimum":0},
                        "strong_start_seconds":{"type":"number","minimum":0},
                        "note_duration_seconds":{"type":"number","minimum":0.15,"maximum":10}
                      },"required":["midi_note","weak_velocity","strong_velocity","weak_start_seconds","strong_start_seconds","note_duration_seconds"],
                        "description":"Measure an existing isolated weak and strong note of the same pitch and duration. Start times are relative to the exported range."},
                      "existing_wav":{"type":"string","minLength":1,
                        "description":"Existing stereo 24-bit WAV known to match the preset and render recipe. Imported only on the first encounter for this filename."},
                      "legacy_preset_path":{"type":"string","minLength":1,
                        "description":"Optional original .bwpreset backup for upgrading an old cache after a metadata edit. The file hash must match the old record and its audio payload must match the current preset."}
                    },"required":["preset_path","start_beat","end_beat","note_off_seconds"]}},
                  "job_id":{"type":"string","minLength":1},
                  "offset":{"type":"integer","minimum":0,"default":0}
                },"required":["action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OPERATION, logger,
                () -> execute(audition, request.arguments()))).build();
    }

    private static Map<String, Object> execute(BitwigPresetAudition audition, Map<String, Object> args) {
        String action = validateRequiredString(args, "action", OPERATION);
        if (action.equals("status") || action.equals("cancel")) {
            allowed(args, Set.of("action", "job_id", "offset"));
            return audition.status(validateRequiredString(args, "job_id", OPERATION),
                integer(args.getOrDefault("offset", 0), "offset", 0, Integer.MAX_VALUE), action.equals("cancel"));
        }
        if (!action.equals("start")) throw invalid("Use start, status or cancel");
        allowed(args, Set.of("action", "project_name", "render_revision", "cache_directory",
            "pilot_count", "sample_rate", "max_peak_dbfs", "items"));
        if (!(args.get("items") instanceof List<?> inputs) || inputs.isEmpty()) throw invalid("Specify audition items");
        var items = new ArrayList<Item>();
        var names = new HashSet<String>();
        for (Object input : inputs) {
            if (!(input instanceof Map<?, ?> item)) throw invalid("Each item must be an object");
            Path preset = path(item.get("preset_path"), "preset_path");
            String name = preset.getFileName().toString().toLowerCase(Locale.ROOT);
            if (!name.endsWith(".bwpreset") || !names.add(name) || !Files.isRegularFile(preset, LinkOption.NOFOLLOW_LINKS)) {
                throw invalid("Use existing .bwpreset files with distinct names: " + preset);
            }
            double start = number(item.get("start_beat"), "start_beat", 0, Double.MAX_VALUE);
            double end = number(item.get("end_beat"), "end_beat", 0, Double.MAX_VALUE);
            if (end <= start) throw invalid("end_beat must be after start_beat");
            double off = number(item.get("note_off_seconds"), "note_off_seconds", 0, 120);
            Path wav = item.containsKey("existing_wav") ? path(item.get("existing_wav"), "existing_wav") : null;
            Path legacy = item.containsKey("legacy_preset_path")
                ? path(item.get("legacy_preset_path"), "legacy_preset_path") : null;
            if (legacy != null && !Files.isRegularFile(legacy, LinkOption.NOFOLLOW_LINKS)) {
                throw invalid("legacy_preset_path must point to an existing file");
            }
            VelocityRecipe comparison = item.containsKey("velocity_comparison")
                ? velocityRecipe(item.get("velocity_comparison")) : null;
            items.add(new Item(preset, start, end, off, wav, legacy, comparison));
        }
        return audition.start(new Request(validateRequiredString(args, "project_name", OPERATION),
            validateRequiredString(args, "render_revision", OPERATION), path(args.get("cache_directory"), "cache_directory"),
            integer(args.getOrDefault("pilot_count", 3), "pilot_count", 1, 8),
            integer(args.getOrDefault("sample_rate", 44100), "sample_rate", 8000, 384000),
            number(args.getOrDefault("max_peak_dbfs", -1), "max_peak_dbfs", -60, -0.1), List.copyOf(items)));
    }

    private static VelocityRecipe velocityRecipe(Object value) {
        if (!(value instanceof Map<?, ?> pair)) throw invalid("Specify a velocity_comparison object");
        int note = integer(pair.get("midi_note"), "midi_note", 0, 127);
        int weak = integer(pair.get("weak_velocity"), "weak_velocity", 1, 127);
        int strong = integer(pair.get("strong_velocity"), "strong_velocity", 1, 127);
        double weakStart = number(pair.get("weak_start_seconds"), "weak_start_seconds", 0, 120);
        double strongStart = number(pair.get("strong_start_seconds"), "strong_start_seconds", 0, 120);
        double duration = number(pair.get("note_duration_seconds"), "note_duration_seconds", 0.15, 10);
        if (strong <= weak || strongStart < weakStart + duration + 0.3) {
            throw invalid("Place the stronger note after the weak note and at least 0.3 seconds after its note-off");
        }
        return new VelocityRecipe(note, weak, strong, weakStart, strongStart, duration);
    }

    private static Path path(Object value, String field) {
        if (value instanceof String text) {
            try {
                Path path = Path.of(text).normalize();
                if (path.isAbsolute() && path.getFileName() != null) return path;
            } catch (InvalidPathException ignored) {
                // Report the field with the same validation error as a relative path.
            }
        }
        throw invalid(field + " must be an absolute path");
    }

    private static int integer(Object value, String field, int min, int max) {
        double number = number(value, field, min, max);
        if (Math.rint(number) != number) throw invalid(field + " must be an integer");
        return (int) number;
    }

    private static double number(Object value, String field, double min, double max) {
        if (value instanceof Number n && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= min && n.doubleValue() <= max) return n.doubleValue();
        throw invalid(field + " is out of range");
    }

    private static void allowed(Map<String, Object> args, Set<String> fields) {
        if (!fields.containsAll(args.keySet())) throw invalid("Unexpected parameter for this action");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
