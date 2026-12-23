package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetDescription;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigPresetDescription.OPERATION;

public final class PresetDescriptionTool {
    public static McpServerFeatures.SyncToolSpecification specification(ClassLoader loader, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Preview or update only the descriptions of explicit existing .bwpreset files. "
                + "Preserves file identity and audio content; refuses edits that require replacing the file.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"enum":["preview","apply"]},
                  "items":{"type":"array","minItems":1,"maxItems":256,"items":{
                    "type":"object","additionalProperties":false,"properties":{
                      "preset_path":{"type":"string","minLength":1},
                      "description":{"type":"string","maxLength":1000},
                      "expected_description":{"type":"string"}
                    },"required":["preset_path","description"]}}
                },"required":["action","items"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OPERATION, logger, () -> {
                Map<String, Object> args = request.arguments();
                var edits = new ArrayList<BitwigPresetDescription.Edit>();
                for (Object value : (List<?>) args.get("items")) {
                    Map<?, ?> item = (Map<?, ?>) value;
                    try {
                        edits.add(new BitwigPresetDescription.Edit(Path.of((String) item.get("preset_path")),
                            (String) item.get("description"), (String) item.get("expected_description")));
                    } catch (InvalidPathException error) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "Invalid preset_path");
                    }
                }
                return BitwigPresetDescription.update(loader, edits, "apply".equals(args.get("action")));
            })).build();
    }
}
