package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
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
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SampleIndexTool {
    public static McpServerFeatures.SyncToolSpecification register(SampleIndex index, ArrangementController arranger,
            BitwigApiFacade bitwig, StructuredLogger logger) {
        String operation = "sample_index_register";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Update the single local SQLite sample index from an absolute folder or Bitwig Sound Content Locations. Scans recursively and "
                + "reprocesses new or changed files. Optionally enrich the exact source of a loaded Bitwig Sampler with its detected pitch.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "folder":{"type":"string","minLength":1,"description":"Absolute path of the sample folder"},
                  "include_bitwig_locations":{"type":"boolean",
                    "description":"Also index Bitwig Sound Content Locations; defaults to true when folder is omitted"},
                  "bitwig_sampler":{"type":"object","additionalProperties":false,"properties":{
                    "track_index":{"type":"integer","minimum":0,"description":"Arranger track index"},
                    "device_index":{"type":"integer","minimum":0,"description":"Main device chain index"}
                  },"required":["track_index","device_index"]}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                Map<String, Object> args = arguments(request.arguments(), Set.of("folder", "bitwig_sampler", "include_bitwig_locations"), operation);
                try {
                    Path folder = args.containsKey("folder") ? folder(args.get("folder"), operation) : null;
                    Object locationOption = args.get("include_bitwig_locations");
                    if (args.containsKey("include_bitwig_locations") && !(locationOption instanceof Boolean)) {
                        throw invalid(operation, "include_bitwig_locations must be a boolean");
                    }
                    boolean includeLocations = locationOption instanceof Boolean enabled ? enabled : folder == null;
                    if (folder == null && !includeLocations) throw invalid(operation, "Provide folder or include Bitwig locations");
                    SampleIndex.BitwigPitch pitch = null;
                    if (args.containsKey("bitwig_sampler")) {
                        if (!(args.get("bitwig_sampler") instanceof Map<?, ?> sampler)
                                || !sampler.keySet().equals(Set.of("track_index", "device_index"))) {
                            throw invalid(operation, "bitwig_sampler requires track_index and device_index");
                        }
                        int track = number(sampler.get("track_index"), 0, Integer.MAX_VALUE, "track_index", operation);
                        int device = number(sampler.get("device_index"), 0, Integer.MAX_VALUE, "device_index", operation);
                        Map<String, Object> detected = arranger.samplerSlices(
                            new SamplerSliceRequest(track, device, List.of(), new SamplerSliceRequest.AveragePitch()));
                        if (!(detected.get("source_path") instanceof String path)) {
                            throw invalid(operation, "Bitwig did not expose a local file path for this Sampler");
                        }
                        Number hz = (Number) detected.get("pitch_hz");
                        Number midi = (Number) detected.get("midi_note");
                        pitch = new SampleIndex.BitwigPitch(Path.of(path),
                            hz == null ? null : hz.doubleValue(), midi == null ? null : midi.intValue());
                    }
                    if (!includeLocations) return index.register(folder, pitch);
                    return registerLocations(index, bitwig.soundContentLocations(operation), folder, pitch, operation);
                } catch (IllegalArgumentException error) {
                    throw invalid(operation, error.getMessage());
                } catch (IOException | SQLException error) {
                    throw unavailable(operation, error);
                }
            })).build();
    }

    private static Map<String, Object> registerLocations(SampleIndex index, List<Path> locations, Path folder,
            SampleIndex.BitwigPitch pitch, String operation) throws IOException, SQLException {
        var roots = new LinkedHashSet<Path>();
        var unavailable = new ArrayList<String>();
        if (folder != null) roots.add(folder.toRealPath());
        for (Path location : locations) {
            if (Files.isDirectory(location) && Files.isReadable(location)) {
                roots.add(location.toRealPath());
            } else {
                unavailable.add(location.toString());
            }
        }
        Path source = pitch == null ? null : pitch.source().toRealPath();
        if (source != null && roots.stream().noneMatch(source::startsWith)) {
            throw invalid(operation, "The Bitwig Sampler source is outside the selected folders");
        }
        var results = new ArrayList<Map<String, Object>>();
        for (Path root : roots) {
            results.add(index.register(root, source != null && source.startsWith(root) ? pitch : null));
        }
        return Map.of("folders", results, "unavailable_bitwig_locations", unavailable);
    }

    public static McpServerFeatures.SyncToolSpecification locations(BitwigApiFacade bitwig, StructuredLogger logger) {
        String operation = "sample_index_locations";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("List folders currently configured in Bitwig Sound Content Locations without indexing them.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{}}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                if (request.arguments() != null && !request.arguments().isEmpty()) {
                    throw invalid(operation, "This operation does not take arguments");
                }
                var folders = bitwig.soundContentLocations(operation).stream()
                    .map(folder -> Map.of("folder", folder.toString(), "available",
                        Files.isDirectory(folder) && Files.isReadable(folder))).toList();
                return Map.of("bitwig_sound_content_locations", folders);
            })).build();
    }

    public static McpServerFeatures.SyncToolSpecification analyze(SampleIndex index, StructuredLogger logger) {
        String operation = "sample_index_analyze";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Analyze registered audio locally in batches for audio_tags and similar_to. Defaults to Sounds. "
                + "Use limit=0 for status, repeat until remaining=0. No playback.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "folder":{"type":"string","description":"Absolute registered root; defaults to Sounds"},
                  "retry_unavailable":{"type":"boolean","description":"Retry unavailable files in this batch after fixing the decoder"},
                  "limit":{"type":"integer","minimum":0,"maximum":128,"default":32}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                var args = arguments(request.arguments(), Set.of("folder", "limit", "retry_unavailable"), operation);
                if (!(args.getOrDefault("retry_unavailable", false) instanceof Boolean retry))
                    throw invalid(operation, "retry_unavailable must be boolean");
                try {
                    return index.analyze(args.containsKey("folder") ? folder(args.get("folder"), operation) : null,
                        number(args.getOrDefault("limit", 32), 0, 128, "limit", operation), retry);
                } catch (IllegalArgumentException error) {
                    throw invalid(operation, error.getMessage());
                } catch (IOException | SQLException error) {
                    throw unavailable(operation, error);
                }
            })).build();
    }

    private static String searchSchema(int max, int defaultLimit) {
        return """
                {"type":"object","additionalProperties":false,"properties":{
                  "audio_tags":{"type":"array","items":{"type":"string"},"minItems":1,"maxItems":10,
                    "description":"Require all measured tags: bright, dark, bass_heavy, airy, wide, narrow, fast_attack, slow_attack, punchy, sustained (or Japanese)"},
                  "similar_to":{"type":"string","description":"absolute_path of an analyzed sample. Excludes source. Nearest timbres first."},
                  "include_estimates":{"type":"boolean","default":false,"description":"Fill missing BPM and key from audio estimates"},
                  "library":{"type":"string","enum":["sounds"],"description":"Registered Sounds root. Cannot combine with folder. WaveTable excluded unless requested."},
                  "kind":{"type":"string","enum":["loop","one_shot","sfx","wavetable","unknown"]},
                  "exclude_kinds":{"type":"array","minItems":1,"maxItems":5,"uniqueItems":true,
                    "items":{"type":"string","enum":["loop","one_shot","sfx","wavetable","unknown"]}},
                  "instrument":{"type":"string","description":"kick, snare, hihat, clap, bass, vocal, percussion, rimshot, cymbal, pad, fx or Japanese equivalent"},
                  "bpm":{"type":"number","exclusiveMinimum":0},
                  "bpm_tolerance":{"type":"number","minimum":0,"description":"Requires bpm, default 0"},
                  "key":{"type":"string","description":"G#m, Ab minor, C major or a tonic without a mode"},
                  "max_seconds":{"type":"number","exclusiveMinimum":0},
                  "purpose":{"type":"string","minLength":1,"maxLength":256,"description":"Japanese or English genre, mood, scene and timbre preferences, e.g. Kawaii Future Bass or 明るい. See search_tags, tag_score and tag_match_count. Use instrument for required instruments."},
                  "required_terms":{"type":"array","maxItems":8,"uniqueItems":true,
                    "items":{"type":"string","minLength":1,"maxLength":64},
                    "description":"All terms must match complete tokens or phrases in the file or folder name, such as 909"},
                  "folder":{"type":"string","minLength":1,"description":"Optional absolute previously registered folder"},
                  "limit":{"type":"integer","minimum":1,"maximum":%d,"default":%d}
                }}
                """.formatted(max, defaultLimit);
    }

    public static McpServerFeatures.SyncToolSpecification search(SampleIndex index, StructuredLogger logger) {
        String operation = "sample_index_search";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Search samples. Use library=sounds for Documents/Sounds. With filters, purpose only ranks preferences. Use instrument, kind, bpm and key for requirements. "
                + "Put model identifiers that must match into required_terms. "
                + "Returns ranked candidates with reasons, automatic tags, and absolute file paths.")
            .inputSchema(McpJson.MAPPER, searchSchema(64, 10)).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                return search(index, request.arguments(), operation);
            })).build();
    }

    private static Map<String, Object> search(SampleIndex index, Map<String, Object> args, String operation) {
        if (args == null) throw invalid(operation, "Specify purpose or filters");
        var options = new java.util.LinkedHashMap<>(args);
        options.keySet().removeAll(Set.of("purpose", "folder", "limit", "required_terms"));
        if (!(args.getOrDefault("purpose", "") instanceof String purpose) || purpose.length() > 256
                || (purpose.isBlank() && (args.containsKey("purpose") || options.isEmpty()))) {
            throw invalid(operation, "purpose must be a non-empty string of at most 256 characters");
        }
        int limit = args.containsKey("limit") ? number(args.get("limit"), 1, 64, "limit", operation) : 10;
        List<String> requiredTerms = new ArrayList<>();
        if (args.containsKey("required_terms")) {
            if (!(args.get("required_terms") instanceof List<?> items) || items.size() > 8) {
                throw invalid(operation, "required_terms must be an array of up to 8 strings");
            }
            for (Object item : items) {
                if (!(item instanceof String term) || term.isBlank() || term.length() > 64) {
                    throw invalid(operation, "Each required term must be a non-empty string of up to 64 characters");
                }
                if (!requiredTerms.contains(term.strip())) requiredTerms.add(term.strip());
            }
        }
        try {
            return index.search(purpose, args.containsKey("folder") ? folder(args.get("folder"), operation) : null,
                requiredTerms, limit, options);
        } catch (IllegalArgumentException error) {
            throw invalid(operation, error.getMessage());
        } catch (IOException | SQLException error) {
            throw unavailable(operation, error);
        }
    }

    public static McpServerFeatures.SyncToolSpecification audition(SampleIndex index, StructuredLogger logger) {
        String operation = "sample_audition_batch";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Create a loudness-matched 24-bit stereo WAV and manifest. Use search (sample_index_search "
                + "parameters, default limit 5, max 20) or ordered sample_paths (indexed absolute paths, repeats allowed). "
                + "Returns wav_path and numbered segments. No playback or project changes.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "search":%s,
                  "sample_paths":{"type":"array","minItems":1,"maxItems":20,"items":{"type":"string","minLength":1}},
                  "gap_ms":{"type":"integer","minimum":0,"maximum":5000,"default":500},
                  "clip_seconds":{"type":"number","minimum":0.1,"maximum":12,"default":4},
                  "target_lufs":{"type":"number","minimum":-36,"maximum":-14,"default":-20}
                }}
                """.formatted(searchSchema(20, 5))).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                var args = arguments(request.arguments(), Set.of("search", "sample_paths", "gap_ms", "clip_seconds", "target_lufs"), operation);
                if (args.containsKey("search") == args.containsKey("sample_paths"))
                    throw invalid(operation, "Provide either search or sample_paths");
                int gap = number(args.getOrDefault("gap_ms", 500), 0, 5000, "gap_ms", operation);
                if (!(args.getOrDefault("clip_seconds", 4) instanceof Number seconds)
                        || !(args.getOrDefault("target_lufs", -20) instanceof Number target))
                    throw invalid(operation, "clip_seconds and target_lufs must be numbers");
                var paths = new ArrayList<Path>();
                if (args.containsKey("search")) {
                    if (!(args.get("search") instanceof Map<?, ?> fields)) throw invalid(operation, "Expected search object");
                    var params = new java.util.LinkedHashMap<String, Object>();
                    fields.forEach((key, value) -> params.put(key.toString(), value));
                    params.put("limit", number(params.getOrDefault("limit", 5), 1, 20, "limit", operation));
                    var results = search(index, params, operation);
                    for (var item : (List<?>)results.get("matches"))
                        paths.add(Path.of((String)((Map<?, ?>)item).get("absolute_path")));
                    if (paths.isEmpty()) throw invalid(operation, "No matching samples. Relax the search filters.");
                } else {
                    if (!(args.get("sample_paths") instanceof List<?> items) || items.isEmpty() || items.size() > 20)
                        throw invalid(operation, "Expected 1..20 indexed sample paths");
                    for (Object item : items) {
                        if (!(item instanceof String path) || path.isBlank()) throw invalid(operation, "Invalid sample path");
                        paths.add(Path.of(path));
                    }
                }
                try {
                    return index.audition(paths, gap, seconds.doubleValue(), target.doubleValue());
                } catch (IllegalArgumentException error) {
                    throw invalid(operation, error.getMessage());
                } catch (IOException | SQLException error) {
                    throw unavailable(operation, error);
                }
            })).build();
    }

    private static Map<String, Object> arguments(Map<String, Object> args, Set<String> supported, String operation) {
        if (args == null || !supported.containsAll(args.keySet())) throw invalid(operation, "Unsupported arguments");
        return args;
    }

    private static Path folder(Object input, String operation) {
        if (!(input instanceof String text) || text.isBlank()) throw invalid(operation, "folder is required");
        Path path = Path.of(text);
        if (!path.isAbsolute()) throw invalid(operation, "folder must be an absolute path");
        return path;
    }

    private static int number(Object input, int min, int max, String field, String operation) {
        if (input instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= min && value <= max) return (int) value;
        }
        throw invalid(operation, field + " must be an integer in range");
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private static BitwigApiException unavailable(String operation, Exception error) {
        return new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
            "Sample index operation failed: " + error.getMessage(), error);
    }
}
