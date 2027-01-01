package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest;
import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest.Kind;
import io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest.Point;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.data.ArrangerExpressionRequest.OPERATION;

public final class ArrangerExpressionTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Read or replace the points of one arranger note expression or an audio event's gain envelope. "
                + "A single point at beat 0 sets a static value. Setting points replaces the whole envelope.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "clip_index":{"type":"integer","minimum":0,"description":"MIDI clip index from arrangement_get_note_clips"},
                  "audio_clip_start_beat":{"type":"number","minimum":0,"description":"Exact start of an audio clip for audio gain editing"},
                  "expected_revision":{"type":"string","description":"Require this selected MIDI clip revision"},
                  "expected_curve":{"type":"string","description":"Required curve_revision for guarded replacement"},
                  "event_index":{"type":"integer","minimum":0,"description":"note_index or event_index from the clip inventory"},
                  "expression":{"type":"string","enum":["gain","pan","transpose","timbre","pressure"]},
                  "points":{"type":"array","maxItems":4096,"items":{"type":"object","additionalProperties":false,
                    "properties":{"beat":{"type":"number","minimum":0},"value":{"type":"number"}},
                    "required":["beat","value"]},"description":"Replacement points in ascending event-relative beats. Gain is dB, transpose semitones, others percent. Omit to read."}
                },"required":["track_index","event_index","expression"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, ArrangerExpressionTool::validate, arranger::arrangerExpression)).build();
    }

    private static ArrangerExpressionRequest validate(Map<String, Object> args, String operation) {
        int track = index(args.get("track_index"), "track_index");
        int event = index(args.get("event_index"), "event_index");
        if (args.containsKey("clip_index") == args.containsKey("audio_clip_start_beat")) {
            throw invalid("Choose exactly one of clip_index and audio_clip_start_beat");
        }
        Integer clip = args.containsKey("clip_index") ? index(args.get("clip_index"), "clip_index") : null;
        Double audio = clip == null ? number(args.get("audio_clip_start_beat"), "audio_clip_start_beat") : null;
        if (audio != null && audio < 0) {
            throw invalid("audio_clip_start_beat cannot be negative");
        }
        Kind kind;
        try {
            kind = Kind.valueOf(String.valueOf(args.get("expression")).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw invalid("Unknown expression");
        }
        if (audio != null && kind != Kind.GAIN) {
            throw invalid("Use the gain expression for audio events");
        }
        List<Point> replacement = null;
        if (args.containsKey("points")) {
            if (!(args.get("points") instanceof List<?> points) || points.size() > 4096) {
                throw invalid("points must be an array with at most 4096 entries");
            }
            replacement = new ArrayList<>();
            double previous = -1;
            for (Object row : points) {
                if (!(row instanceof Map<?, ?> point)) {
                    throw invalid("Each point must specify beat and value");
                }
                double beat = number(point.get("beat"), "beat");
                double value = number(point.get("value"), "value");
                if (beat < 0 || beat - previous < 1e-6 || value < kind.minimum || value > kind.maximum) {
                    throw invalid("Points must be ordered, separated, and within the expression's value range");
                }
                replacement.add(new Point(beat, value));
                previous = beat;
            }
        }
        String revision = (String) args.get("expected_revision");
        String curve = (String) args.get("expected_curve");
        if (revision != null && (clip == null || revision.isBlank() || replacement != null && curve == null)
                || curve != null && revision == null) throw invalid("Missing MIDI selection or curve revision");
        return new ArrangerExpressionRequest(track, clip, audio, event, kind, replacement, revision, curve);
    }

    private static int index(Object value, String name) {
        double n = number(value, name);
        if (n < 0 || n > Integer.MAX_VALUE || n != Math.rint(n)) {
            throw invalid(name + " must be a non-negative integer");
        }
        return (int) n;
    }

    private static double number(Object value, String name) {
        if (value instanceof Number n && Double.isFinite(n.doubleValue())) {
            return n.doubleValue();
        }
        throw invalid(name + " must be a finite number");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
