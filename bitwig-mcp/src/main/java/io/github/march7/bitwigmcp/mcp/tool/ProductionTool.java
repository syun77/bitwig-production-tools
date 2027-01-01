package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.error.*;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.features.samples.*;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class ProductionTool {
    private static final String TARGET = """
        "project_name":{"type":"string","minLength":1},"track_index":{"type":"integer","minimum":0},
        "track_name":{"type":"string","minLength":1},
        """;

    public static SyncToolSpecification track(ArrangementController controller, StructuredLogger logger, boolean analyze) {
        String op = analyze ? "track_analyze" : "track_render";
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{%s
            "start_beat":{"type":"number","minimum":0},"end_beat":{"type":"number","exclusiveMinimum":0},
            %s}}
            """.formatted(TARGET,analyze ? "\"wav_path\":{\"type\":\"string\"}" : "\"output_path\":{\"type\":\"string\"}");
        return UtilityDeviceTool.tool(op,analyze ?
            "Measure peak/RMS, LUFS, phase, width and spectrum. Supply wav_path alone or project_name, track_index, start_beat, end_beat for temporary render." :
            "Render one arranger track. Requires project_name, track_index, start_beat, end_beat and new absolute WAV output_path.",
            schema,args->{
                try {
                    if (analyze && args.keySet().equals(Set.of("wav_path")))
                        return SampleAudio.measure(wav(args.get("wav_path")));
                    if (!Set.of("project_name","track_name","track_index","start_beat","end_beat",analyze?"":"output_path")
                            .containsAll(args.keySet()) || !(args.get("project_name") instanceof String project) || project.isBlank()
                            || !(args.get("track_index") instanceof Integer track) || track<0
                            || !(args.get("start_beat") instanceof Number start) || !(args.get("end_beat") instanceof Number end)
                            || !(start.doubleValue()>=0 && start.doubleValue()<end.doubleValue() && Double.isFinite(end.doubleValue()))
                            || args.containsKey("track_name") && !(args.get("track_name") instanceof String))
                        throw new IllegalArgumentException("Check project, track and increasing beat range");
                    Path temp = analyze ? Files.createTempDirectory("bitwig-track-") : null;
                    Path path = analyze ? temp.resolve("track.wav") : wav(args.get("output_path"));
                    try {
                        var request = new AudioExportRequest(project,false,path,start.doubleValue(),end.doubleValue());
                        var result = new LinkedHashMap<>(controller.renderTrack(request,track,(String)args.get("track_name")));
                        if (analyze) {
                            result.remove("files");
                            result.putAll(SampleAudio.measure(path));
                        }
                        return result;
                    } finally {
                        if (analyze) {
                            Files.deleteIfExists(path);
                            if (Files.isDirectory(temp)) {
                                try { Files.delete(temp); } catch (DirectoryNotEmptyException pending) { /* timed-out render */ }
                            }
                        }
                    }
                } catch (IOException | IllegalArgumentException e) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,e.getMessage());
                }
            },logger);
    }

    private static Path wav(Object value) {
        if (!(value instanceof String path) || !path.toLowerCase(Locale.ROOT).endsWith(".wav") || !Path.of(path).isAbsolute())
            throw new IllegalArgumentException("Expected absolute .wav path");
        return Path.of(path);
    }

    public static SyncToolSpecification kit(SampleIndex index, BitwigApiFacade api, ArrangementController controller, StructuredLogger logger) {
        return UtilityDeviceTool.tool("drum_kit_build",
            "Preview indexed drum one-shots or explicit sample_paths by role. Set dry_run=false with project_name and track_index to fill empty pads. Inserts Drum Machine only on an empty chain.",
            """
            {"type":"object","additionalProperties":false,"properties":{%s
             "device_index":{"type":"integer","minimum":0},"dry_run":{"type":"boolean","default":true},
             "folder":{"type":"string"},"style":{"type":"string"},"genre":{"type":"string"},
             "bpm":{"type":"number","minimum":20,"maximum":400},"key":{"type":"string"},
             "roles":{"type":"array","minItems":1,"uniqueItems":true,"items":{"enum":["kick","snare","clap","closed_hat","open_hat","crash","ride"]}},
             "sample_paths":{"type":"object","additionalProperties":{"type":"string"}}}}
            """.formatted(TARGET),args->DrumKit.build(index,api,controller,args),logger);
    }
}
