package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.TrackRoutingChange;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.List;
import java.util.TreeSet;

import static io.github.march7.bitwigmcp.common.data.TrackRoutingChange.OPERATION;

public final class TrackRoutingTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Set a track's send gain, or an audio input/output route between arranger tracks.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0,"description":"Zero-based arranger track index"},
                  "action":{"type":"string","enum":["send","input","output"]},
                  "send_index":{"type":"integer","minimum":0},
                  "gain_db":{"type":"number","minimum":-96,"maximum":24},
                  "other_track_index":{"type":"integer","minimum":0},
                  "pre_fader":{"type":"boolean"}
                },"required":["track_index","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, TrackRoutingTool::validate, arranger::changeTrackRouting)).build();
    }

    public static McpServerFeatures.SyncToolSpecification grouping(ArrangementController arranger, StructuredLogger logger) {
        String operation = "track_group";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Group sibling main tracks in their existing arranger order. Refresh track indices after grouping.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_indices":{"type":"array","minItems":1,"uniqueItems":true,
                    "items":{"type":"integer","minimum":0}}
                },"required":["track_indices"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(operation, request.arguments(),
                logger, (args, name) -> {
                    if (!(args.get("track_indices") instanceof List<?> items) || items.isEmpty()) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, name, "Specify track indices");
                    }
                    var indexes = new TreeSet<Integer>();
                    for (Object item : items) {
                        if (!(item instanceof Number n) || n.doubleValue() < 0
                                || n.doubleValue() != n.intValue() || !indexes.add(n.intValue())) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, name,
                                "Track indices must be unique non-negative integers");
                        }
                    }
                    return List.copyOf(indexes);
                }, arranger::groupTracks)).build();
    }

    private static TrackRoutingChange validate(Map<String, Object> args, String operation) {
        int track = index(args, "track_index");
        TrackRoutingChange.Action action = switch (args.get("action") instanceof String value ? value : "") {
            case "send" -> {
                if (!(args.get("gain_db") instanceof Number n) || !Double.isFinite(n.doubleValue())
                        || n.doubleValue() < -96 || n.doubleValue() > 24) {
                    throw invalid("gain_db must be finite and between -96 and 24 dB");
                }
                yield new TrackRoutingChange.Send(index(args, "send_index"), n.doubleValue());
            }
            case "input" -> {
                if (args.containsKey("pre_fader") && !(args.get("pre_fader") instanceof Boolean)) {
                    throw invalid("pre_fader must be a boolean");
                }
                yield new TrackRoutingChange.Input(other(args, track), Boolean.TRUE.equals(args.get("pre_fader")));
            }
            case "output" -> new TrackRoutingChange.Output(other(args, track));
            default -> throw invalid("Unknown routing action");
        };
        return new TrackRoutingChange(track, action);
    }

    private static int other(Map<String, Object> args, int track) {
        int other = index(args, "other_track_index");
        if (other == track) {
            throw invalid("A track cannot be routed to itself");
        }
        return other;
    }

    private static int index(Map<String, Object> args, String name) {
        if (args.get(name) instanceof Number n) {
            double value = n.doubleValue();
            if (value >= 0 && value <= Integer.MAX_VALUE && value == Math.rint(value)) {
                return (int) value;
            }
        }
        throw invalid(name + " must be a non-negative integer");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
