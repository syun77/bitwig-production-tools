package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.TranscriptionRequest;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static io.github.march7.bitwigmcp.common.data.TranscriptionRequest.*;

public final class TranscriptionTool {
    public static McpServerFeatures.SyncToolSpecification specification(ArrangementController controller,
            BooleanSupplier engineActive, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Render one track post-fader, transcribe locally with NeuralNote, insert and verify a new MIDI clip. "
                + "Use unique exact arranger names, constant tempo and meter, 1-based inclusive bars. "
                + "Refuses overlaps. Does not save. Long-running: allow time for inference; check destination before retrying.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "project_name":{"type":"string","minLength":1},
                  "source_track":{"type":"string","minLength":1},
                  "destination_track":{"type":"string","minLength":1},
                  "start_bar":{"type":"integer","minimum":1},
                  "end_bar":{"type":"integer","minimum":1,"description":"Inclusive"},
                  "instrument":{"type":"string","description":"NeuralNote instrument such as synth_lead, voice or acoustic_piano"},
                  "clip_name":{"type":"string","minLength":1,"maxLength":64}
                },"required":["project_name","source_track","destination_track","start_bar","end_bar","instrument"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION, request.arguments(),
                logger, TranscriptionTool::parse, params -> {
                    if (!engineActive.getAsBoolean()) throw invalid("Enable the active project's audio engine");
                    return controller.transcribe(params);
                })).build();
    }

    static TranscriptionRequest parse(Map<String,Object> args, String operation) {
        int start = bar(args.get("start_bar")), end = bar(args.get("end_bar"));
        return new TranscriptionRequest(text(args,"project_name"), text(args,"source_track"),
            text(args,"destination_track"), start, end, text(args,"instrument"),
            args.containsKey("clip_name") ? text(args,"clip_name") : "Transcription " + start + "-" + end);
    }

    private static String text(Map<String,Object> args, String key) {
        if (args.get(key) instanceof String value) return value;
        throw invalid("Missing string: " + key);
    }

    private static int bar(Object value) {
        if (value instanceof Number n && n.intValue() == n.doubleValue()) return n.intValue();
        throw invalid("Bar numbers must be integers");
    }
}
