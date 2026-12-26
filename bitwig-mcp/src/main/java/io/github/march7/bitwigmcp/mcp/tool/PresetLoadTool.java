package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;

public final class PresetLoadTool {
    private static final String OP = "preset_load";

    public static McpServerFeatures.SyncToolSpecification specification(PresetIndex index, BitwigApiFacade api,
                                                                        StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OP)
            .description("Load a preset_search ID (loadable KORG M1 or saved .bwpreset) on the selected instrument "
                + "or hybrid track. Match project and zero-based track position. Replacing an instrument requires replace=true. "
                + "Use dry_run=true to inspect the target without loading. Verify requested changes with device_chain_list.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"required":["preset_id","project_name","track_index"],
                 "properties":{"preset_id":{"type":"string","format":"uuid"},"project_name":{"type":"string"},
                  "track_index":{"type":"integer","minimum":0},"replace":{"type":"boolean","default":false},
                  "dry_run":{"type":"boolean","default":false}}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OP, logger, () ->
                run(index, api, request.arguments() == null ? Map.of() : request.arguments()))).build();
    }

    static Map<String,Object> run(PresetIndex index, BitwigApiFacade api, Map<String,Object> args) throws SQLException {
        if (!Set.of("preset_id", "project_name", "track_index", "replace", "dry_run").containsAll(args.keySet())
                || !(args.get("preset_id") instanceof String id) || id.isBlank()
                || !(args.get("project_name") instanceof String project) || project.isBlank()
                || !(args.get("track_index") instanceof Number track) || track.intValue() < 0
                || track.doubleValue() != track.intValue()
                || !(args.getOrDefault("replace", false) instanceof Boolean replace)
                || !(args.getOrDefault("dry_run", false) instanceof Boolean dryRun))
            throw invalid("Expected preset_id, project_name, track_index and optional boolean replace, dry_run");
        var target = api.selectedPresetTarget(null, null);
        if (!target.project().equals(project) || target.position() != track.intValue())
            throw invalid("Selected project or track does not match");
        if (target.replace() && !replace && !dryRun) throw invalid("Existing instrument requires replace=true");
        PresetIndex.AuditionFile file;
        try {
            file = index.loadFile(id);
        } catch (IOException ex) {
            throw invalid(ex.getMessage());
        }
        if (!dryRun) api.selectedPresetTarget(target, file.path().toString());
        return Map.of("requested", !dryRun, "preset_id", id, "preset_path", file.path().toString(),
            "project_name", project, "track_index", target.position(), "track_name", target.track(),
            "device_index", target.index(), "replace", target.replace(),
            "previous_device", target.replace() ? target.chain().get(target.index()).name() : "");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OP, message);
    }
}
