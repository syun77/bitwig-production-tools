package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.data.LauncherNoteModulation;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.*;

public final class NoteEventModulationTool {
    private static final String OPERATION = "launcher_note_event_modulation";

    public static McpServerFeatures.SyncToolSpecification specification(BitwigApiFacade facade, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Read or set a Launcher note's Event Modulator amount for its own track volume, pan, or a device remote control on that track.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "track_index":{"type":"integer","minimum":0},"scene_index":{"type":"integer","minimum":0},
                  "step":{"type":"integer","minimum":0,"maximum":1000000},"channel":{"type":"integer","minimum":0,"maximum":15},
                  "midi_note":{"type":"integer","minimum":0,"maximum":127},
                  "step_size_beats":{"type":"number","minimum":0.0010416666666666667,"maximum":64},
                  "parameter":{"type":"string","enum":["volume","pan","device_remote"]},
                  "device_index":{"type":"integer","minimum":0},
                  "remote_index":{"type":"integer","minimum":0,"maximum":7},
                  "amount":{"type":"number","minimum":-1,"maximum":1,"description":"Omit to read; in a write response amount is the previous value"},
                  "project_name":{"type":"string","minLength":1}
                },"required":["track_index","scene_index","step","midi_note","parameter"],
                "dependentRequired":{"amount":["project_name"],"project_name":["amount"]}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OPERATION, logger,
                () -> execute(facade, request.arguments() == null ? Map.of() : request.arguments()))).build();
    }

    private static Map<String, Object> execute(BitwigApiFacade facade, Map<String, Object> args) {
        int track = index(args, "track_index", Integer.MAX_VALUE);
        int scene = index(args, "scene_index", Integer.MAX_VALUE);
        int step = index(args, "step", 1_000_000);
        int pitch = index(args, "midi_note", 127);
        int channel = args.containsKey("channel") ? index(args, "channel", 15) : 0;
        double stepSize = args.containsKey("step_size_beats") ? number(args, "step_size_beats", 1.0 / 960, 64) : .25;
        String parameter = validateRequiredString(args, "parameter", OPERATION);
        boolean remote = parameter.equals("device_remote");
        if (!remote && !parameter.equals("volume") && !parameter.equals("pan")) {
            throw invalid("parameter must be volume, pan, or device_remote");
        }
        if (!remote && (args.containsKey("device_index") || args.containsKey("remote_index"))) {
            throw invalid("Device indices require parameter=device_remote");
        }
        Integer device = remote ? index(args, "device_index", Integer.MAX_VALUE) : null;
        Integer remoteIndex = remote ? index(args, "remote_index", 7) : null;
        Double amount = args.containsKey("amount") ? number(args, "amount", -1, 1) : null;
        String project = amount == null ? null : validateRequiredString(args, "project_name", OPERATION);
        if (amount == null && args.containsKey("project_name")) throw invalid("project_name is only used with amount");
        return facade.launcherNoteModulation(new LauncherNoteModulation(new NoteClipTarget(track, null, scene, null),
            step, pitch, channel, stepSize, parameter, device, remoteIndex, amount, project), OPERATION);
    }

    private static int index(Map<String, Object> args, String field, int max) {
        double value = number(args, field, 0, max);
        if (value != Math.rint(value)) throw invalid(field + " must be an integer");
        return (int) value;
    }

    private static double number(Map<String, Object> args, String field, double min, double max) {
        double value = validateRequiredDouble(args, field, OPERATION);
        if (!Double.isFinite(value) || value < min || value > max) throw invalid(field + " is outside the supported range");
        return value;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
