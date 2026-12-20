package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.MsegCurveRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.Set;

import static io.github.march7.bitwigmcp.common.data.MsegCurveRequest.OPERATION;

public final class MsegCurveTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Read, add, update or delete curve points on a main-chain MSEG device or one of its modulators. "
                + "Re-read point indices after edits. Values are normalized and phase uses Bitwig's native curve units.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0},
                  "modulator_index":{"type":"integer","minimum":0},
                  "action":{"type":"string","enum":["list","add","update","delete"]},
                  "point_index":{"type":"integer","minimum":0},
                  "phase":{"type":"number","minimum":0},
                  "value":{"type":"number","minimum":0,"maximum":1},
                  "curvature":{"type":"number","minimum":-1,"maximum":1}
                },"required":["track_index","device_index","action"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, MsegCurveTool::validate, arranger::msegCurve)).build();
    }

    private static MsegCurveRequest validate(Map<String, Object> args, String operation) {
        String action = String.valueOf(args.get("action"));
        if (!Set.of("list", "add", "update", "delete").contains(action)) {
            throw invalid("Unknown MSEG action");
        }
        Integer point = args.containsKey("point_index") ? index(args, "point_index") : null;
        Double phase = number(args, "phase", 0, Double.MAX_VALUE);
        Double value = number(args, "value", 0, 1);
        Double curvature = number(args, "curvature", -1, 1);
        boolean editFields = phase != null || value != null || curvature != null;
        if ((action.equals("list") && (point != null || editFields))
                || (action.equals("add") && (point != null || phase == null || value == null || curvature != null))
                || (action.equals("update") && (point == null || !editFields))
                || (action.equals("delete") && (point == null || editFields))) {
            throw invalid("Add requires phase and value, update requires a point and a change, delete requires a point");
        }
        Integer modulator = args.containsKey("modulator_index") ? index(args, "modulator_index") : null;
        return new MsegCurveRequest(index(args, "track_index"), index(args, "device_index"), modulator,
            action, point, phase, value, curvature);
    }

    private static int index(Map<String, Object> args, String field) {
        Double n = number(args, field, 0, Integer.MAX_VALUE);
        if (n == null || n != Math.rint(n)) {
            throw invalid(field + " must be a non-negative integer");
        }
        return n.intValue();
    }

    private static Double number(Map<String, Object> args, String field, double min, double max) {
        if (!args.containsKey(field)) {
            return null;
        }
        if (args.get(field) instanceof Number n && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= min && n.doubleValue() <= max) {
            return n.doubleValue();
        }
        throw invalid(field + " is outside its supported range");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
