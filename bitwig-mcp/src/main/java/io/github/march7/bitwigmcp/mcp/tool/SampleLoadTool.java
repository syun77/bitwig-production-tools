package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.SampleTargets;
import io.github.march7.bitwigmcp.bitwig.BitwigDrumPadSample;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.features.samples.SampleIndex;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class SampleLoadTool {
    private static final String OP = "sample_load";
    private static final Set<String> FIELDS = Set.of("absolute_path", "manifest_path", "position",
        "project_name", "track_name", "track_index", "device_index", "target", "note",
        "sampler_index", "replace", "dry_run", "chain_id", "pad_id", "expected_path", "source_path", "source_stamp");

    public static McpServerFeatures.SyncToolSpecification targets(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name("sample_targets")
            .description("List Single Samplers and available Drum Machine pads on the selected instrument track.")
            .inputSchema(McpJson.MAPPER, "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}").build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling("sample_targets", logger,
                () -> arranger.sampleTargets(api))).build();
    }

    public static McpServerFeatures.SyncToolSpecification specification(SampleIndex index, BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OP)
            .description("Load an original indexed sample from absolute_path or audition manifest_path + position. "
                + "sampler and pad_sampler use arranger indexes (device_chain_list). drum_pad uses list_tracks "
                + "and an empty pad only. Require matching project and track names. Use dry_run to validate, "
                + "replace=true to change an occupied Single Sampler. Does not save the project.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "absolute_path":{"type":"string","minLength":1,"description":"Original path from sample_index_search"},
                  "manifest_path":{"type":"string","minLength":1,"description":"From sample_audition_batch"},
                  "position":{"type":"integer","minimum":1,"maximum":20,"description":"1-based audition number"},
                  "project_name":{"type":"string","minLength":1},
                  "track_name":{"type":"string","minLength":1},
                  "track_index":{"type":"integer","minimum":0},
                  "device_index":{"type":"integer","minimum":0,"description":"Main-chain Sampler or Drum Machine"},
                  "target":{"type":"string","enum":["sampler","drum_pad","pad_sampler"]},
                  "note":{"type":"integer","minimum":0,"maximum":127,"description":"MIDI note for either pad target"},
                  "sampler_index":{"type":"integer","minimum":0,"default":0,"description":"Only for pad_sampler"},
                  "chain_id":{"type":"string","description":"From sample_targets. Requires original path and stamp."},
                  "pad_id":{"type":"string"},
                  "expected_path":{"type":"string"},
                  "source_path":{"type":"string"},
                  "source_stamp":{"type":"string"},
                  "replace":{"type":"boolean","default":false},
                  "dry_run":{"type":"boolean","default":false}
                },"required":["project_name","track_name","track_index","device_index","target"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OP, logger,
                () -> run(index, api, arranger, request.arguments()))).build();
    }

    static Map<String, Object> run(SampleIndex index, BitwigApiFacade api, ArrangementController arranger,
            Map<String, Object> args) {
        if (args == null || !FIELDS.containsAll(args.keySet())) throw invalid("Unexpected sample_load arguments");
        String project = text(args, "project_name");
        String trackName = text(args, "track_name");
        int track = number(args, "track_index", 0, Integer.MAX_VALUE);
        int device = number(args, "device_index", 0, Integer.MAX_VALUE);
        String target = text(args, "target");
        if (!Set.of("sampler", "drum_pad", "pad_sampler").contains(target)) throw invalid("Unknown target");
        if (target.equals("sampler") && args.containsKey("note")) throw invalid("note requires a pad target");
        if (!target.equals("pad_sampler") && args.containsKey("sampler_index"))
            throw invalid("sampler_index requires pad_sampler");
        Integer note = target.equals("sampler") ? null : number(args, "note", 0, 127);
        int sampler = args.containsKey("sampler_index") ? number(args, "sampler_index", 0, Integer.MAX_VALUE) : 0;
        boolean replace = flag(args, "replace");
        boolean dryRun = flag(args, "dry_run");
        if (target.equals("drum_pad") && replace) throw invalid("Use pad_sampler for an existing Sampler");

        Integer position = args.containsKey("position") ? number(args, "position", 1, 20) : null;
        Path path;
        try {
            path = index.source(args.containsKey("absolute_path") ? Path.of(text(args, "absolute_path")) : null,
                args.containsKey("manifest_path") ? Path.of(text(args, "manifest_path")) : null, position);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        } catch (IOException | SQLException e) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OP, "Cannot resolve sample: " + e.getMessage(), e);
        }

        BitwigDrumPadSample.Guard guard = null;
        if (args.containsKey("chain_id")) {
            String chain = text(args,"chain_id");
            String pad = target.equals("pad_sampler") ? text(args,"pad_id") : null;
            String previous = replace ? text(args,"expected_path") : null;
            String stamp = text(args,"source_stamp");
            if (!path.toString().equals(text(args,"source_path"))) throw invalid("試聴一覧が変わりました。");
            var selected = SampleTargets.selection(api);
            if (!project.equals(selected.project()) || !trackName.equals(selected.name()))
                throw invalid("選択トラックが変わりました。");
            if (target.equals("drum_pad")) {
                var targets = (java.util.List<?>) arranger.sampleTargets(api).get("targets");
                if (targets.stream().noneMatch(value -> value instanceof Map<?,?> row
                        && chain.equals(row.get("chain_id")) && target.equals(row.get("target"))
                        && note.equals(row.get("note")) && Integer.valueOf(track).equals(row.get("track_index"))
                        && Integer.valueOf(device).equals(row.get("device_index"))))
                    throw invalid("空パッドを確認できません。");
            }
            guard = new BitwigDrumPadSample.Guard(chain, pad, previous, () -> {
                if (!selected.equals(SampleTargets.selection(api))) throw invalid("選択トラックが変わりました。");
                try {
                    if (!stamp.equals(SampleIndex.sourceStamp(path))) throw invalid("原音が変わりました。");
                } catch (IOException e) { throw invalid("原音を確認できません。"); }
            });
        }

        var result = new LinkedHashMap<String, Object>();
        result.put("target", target);
        result.put("project_name", project);
        result.put("track_name", trackName);
        result.put("absolute_path", path.toString());
        if (position != null) {
            result.put("manifest_path", args.get("manifest_path"));
            result.put("position", position);
        }
        result.put("dry_run", dryRun);
        if (target.equals("drum_pad")) {
            // The controller queues insertFile. Never claim the asynchronous import has completed.
            result.putAll(api.drumMachine(new DrumMachineRequest(project, track, device,
                new DrumMachineRequest.LoadSample(note, path.toString(), trackName, dryRun, guard == null ? null : guard.checkSelection()))));
            result.put("status", dryRun ? "validated" : "requested");
        } else {
            result.putAll(arranger.drumPadSample(new BitwigDrumPadSample.Request(track, device, note, sampler,
                project, path, trackName, replace, dryRun, guard)));
            Object current = result.get("sample_path");
            boolean confirmed = path.toString().equals(current) ||
                (current != null && Boolean.TRUE.equals(result.get("changed")));
            result.put("status", dryRun ? "validated" : confirmed ? "loaded" : "unconfirmed");
        }
        return result;
    }

    private static String text(Map<String, Object> args, String name) {
        if (args.get(name) instanceof String value && !value.isBlank()) return value;
        throw invalid("Expected non-empty " + name);
    }

    private static int number(Map<String, Object> args, String name, int min, int max) {
        if (args.get(name) instanceof Number value && value.doubleValue() == value.intValue()
                && value.intValue() >= min && value.intValue() <= max) return value.intValue();
        throw invalid("Expected " + name + " in range " + min + ".." + max);
    }

    private static boolean flag(Map<String, Object> args, String name) {
        if (args.getOrDefault(name, false) instanceof Boolean value) return value;
        throw invalid("Expected boolean " + name);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OP, message);
    }
}
