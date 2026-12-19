package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangementAudioEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementAudioMaterial;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ArrangementAudioTool {
    public static McpServerFeatures.SyncToolSpecification split(ArrangementController controller, StructuredLogger logger) {
        return specification(controller, logger, "arrangement_split_audio_clip",
            "Split the single arranger audio clip containing split_beat on the exact track. "
                + "An existing audio clip boundary is a no-op.",
            """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "split_beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"}
                },"required":["track_index","split_beat"]}
                """, false);
    }

    public static McpServerFeatures.SyncToolSpecification bounce(ArrangementController controller, StructuredLogger logger) {
        return specification(controller, logger, "arrangement_bounce_audio_in_place",
            "Bounce exactly one arranger audio clip in place using Bitwig's native pre-FX bounce. "
                + "Both bounds must exactly match the clip. Returns the verified local WAV path.",
            """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "start_beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"},
                  "end_beat":{"type":"number","exclusiveMinimum":0,"description":"Exclusive end in quarter-note beats"}
                },"required":["track_index","start_beat","end_beat"]}
                """, true);
    }

    private static final Set<String> WARP_MODES = Set.of("RAW", "REPITCH", "STRETCH", "STRETCH_HD",
        "SLICE", "CYCLIC", "ELASTIQUE", "ELASTIQUE_PRO", "ELASTIQUE_ECO", "ELASTIQUE_SOLO");

    public static List<McpServerFeatures.SyncToolSpecification> material(
            ArrangementController controller, StructuredLogger logger) {
        return List.of(
            materialTool(controller, logger, ArrangementAudioMaterial.Insert.OPERATION,
                "Place a local audio file on an audio or hybrid track. Uses the current project tempo to size "
                    + "the RAW clip. Existing clips are protected from overlap.",
                """
                "audio_path":{"type":"string","description":"Absolute path to a Bitwig-supported audio file"}
                """, "audio_path"),
            materialTool(controller, logger, ArrangementAudioMaterial.Fades.OPERATION,
                "Set ordinary clip-edge fades. Specify either or both lengths in quarter-note beats. Zero clears a fade.",
                """
                "fade_in_beats":{"type":"number","minimum":0},
                "fade_out_beats":{"type":"number","minimum":0}
                """),
            materialTool(controller, logger, ArrangementAudioMaterial.Event.OPERATION,
                "Set an audio event's static gain and/or stretch algorithm. Setting gain replaces its gain envelope. "
                    + "Use arrangement_get_audio_clips to find the event_index.",
                """
                "event_index":{"type":"integer","minimum":0},
                "gain_db":{"type":"number","minimum":-120,"maximum":24},
                "warp_mode":{"type":"string","enum":["RAW","REPITCH","STRETCH","STRETCH_HD","SLICE","CYCLIC",
                    "ELASTIQUE","ELASTIQUE_PRO","ELASTIQUE_ECO","ELASTIQUE_SOLO"]}
                """, "event_index"),
            materialTool(controller, logger, ArrangementAudioMaterial.Crossfade.OPERATION,
                "Crossfade the audio clip starting at start_beat into its adjacent right-hand clip. "
                    + "Uses Bitwig's native fade-out drag, which can extend the left clip into the available source tail. "
                    + "Returns the actual fades and whether a crossfade was applied.",
                """
                "duration_beats":{"type":"number","exclusiveMinimum":0}
                """, "duration_beats"));
    }

    private static McpServerFeatures.SyncToolSpecification materialTool(
            ArrangementController controller, StructuredLogger logger, String name, String description,
            String properties, String... requiredProperties) {
        List<String> required = new ArrayList<>(List.of("track_index", "start_beat"));
        required.addAll(List.of(requiredProperties));
        String requiredJson = String.join("\",\"", required);
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0},
              "start_beat":{"type":"number","minimum":0,"description":"Zero-based quarter-note beat"},
              %s
            },"required":["%s"]}
            """.formatted(properties, requiredJson);
        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(McpSchema.Tool.builder().name(name).description(description).inputSchema(McpJson.MAPPER, schema).build())
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(name, request.arguments(), logger,
                ArrangementAudioTool::validateMaterial, controller::editAudioMaterial))
            .build();
    }

    private static ArrangementAudioMaterial validateMaterial(Map<String, Object> args, String operation) {
        int index = index(args, "track_index", operation);
        double start = number(args, "start_beat", operation);
        return switch (operation) {
            case ArrangementAudioMaterial.Insert.OPERATION -> {
                if (!(args.get("audio_path") instanceof String value) || value.isBlank()) {
                    throw invalid(operation, "audio_path must be a readable absolute file path");
                }
                Path path;
                try {
                    path = Path.of(value).normalize();
                } catch (InvalidPathException exception) {
                    throw invalid(operation, "audio_path is invalid");
                }
                if (!path.isAbsolute() || !Files.isRegularFile(path) || !Files.isReadable(path)) {
                    throw invalid(operation, "audio_path must be a readable absolute file path");
                }
                yield new ArrangementAudioMaterial.Insert(index, start, path);
            }
            case ArrangementAudioMaterial.Fades.OPERATION -> {
                Double fadeIn = args.containsKey("fade_in_beats") ? number(args, "fade_in_beats", operation) : null;
                Double fadeOut = args.containsKey("fade_out_beats") ? number(args, "fade_out_beats", operation) : null;
                if (fadeIn == null && fadeOut == null) {
                    throw invalid(operation, "Specify fade_in_beats, fade_out_beats, or both");
                }
                yield new ArrangementAudioMaterial.Fades(index, start, fadeIn, fadeOut);
            }
            case ArrangementAudioMaterial.Event.OPERATION -> {
                int event = index(args, "event_index", operation);
                Double gain = args.containsKey("gain_db") ? gain(args.get("gain_db"), operation) : null;
                String mode = null;
                if (args.containsKey("warp_mode")) {
                    if (!(args.get("warp_mode") instanceof String value) || !WARP_MODES.contains(value)) {
                        throw invalid(operation, "warp_mode must be one of the documented mode names");
                    }
                    mode = value;
                }
                if (gain == null && mode == null) {
                    throw invalid(operation, "Specify gain_db, warp_mode, or both");
                }
                yield new ArrangementAudioMaterial.Event(index, start, event, gain, mode);
            }
            case ArrangementAudioMaterial.Crossfade.OPERATION -> {
                double duration = number(args, "duration_beats", operation);
                if (duration <= 0) {
                    throw invalid(operation, "duration_beats must be greater than zero");
                }
                yield new ArrangementAudioMaterial.Crossfade(index, start, duration);
            }
            default -> throw invalid(operation, "Unknown audio material operation");
        };
    }

    private static double gain(Object value, String operation) {
        if (value instanceof Number number && Double.isFinite(number.doubleValue())
                && number.doubleValue() >= -120 && number.doubleValue() <= 24) {
            return number.doubleValue();
        }
        throw invalid(operation, "gain_db must be finite and between -120 and 24 dB");
    }

    private static int index(Map<String, Object> args, String key, String operation) {
        double value = number(args, key, operation);
        if (value > Integer.MAX_VALUE || value != Math.rint(value)) {
            throw invalid(operation, key + " must be a non-negative integer");
        }
        return (int) value;
    }

    private static McpServerFeatures.SyncToolSpecification specification(
            ArrangementController controller, StructuredLogger logger,
            String name, String description, String schema, boolean bounce) {
        var tool = McpSchema.Tool.builder()
            .name(name)
            .description(description)
            .inputSchema(McpJson.MAPPER, schema)
            .build();
        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(
                name, request.arguments(), logger, (arguments, operation) -> validate(arguments, operation, bounce),
                controller::editArrangerAudio))
            .build();
    }

    private static ArrangementAudioEdit validate(Map<String, Object> args, String operation, boolean bounce) {
        double index = number(args, "track_index", operation);
        if (index > Integer.MAX_VALUE || index != Math.rint(index)) {
            throw invalid(operation, "track_index must be a non-negative integer");
        }
        double start = number(args, bounce ? "start_beat" : "split_beat", operation);
        Double end = bounce ? number(args, "end_beat", operation) : null;
        if (end != null && end <= start) {
            throw invalid(operation, "end_beat must be greater than start_beat");
        }
        return new ArrangementAudioEdit((int) index, start, end);
    }

    private static double number(Map<String, Object> args, String key, String operation) {
        if (args.get(key) instanceof Number number && Double.isFinite(number.doubleValue())
                && number.doubleValue() >= 0) {
            return number.doubleValue();
        }
        throw invalid(operation, key + " must be a finite non-negative number");
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
