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

    public static McpServerFeatures.SyncToolSpecification search(SampleIndex index, StructuredLogger logger) {
        String operation = "sample_index_search";
        var tool = McpSchema.Tool.builder().name(operation)
            .description("Search the local sample index for a purpose, for example short 909 kick. "
                + "Put model identifiers that must match into required_terms. "
                + "Returns ranked candidates with reasons, automatic tags, and absolute file paths.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "purpose":{"type":"string","minLength":1,"maxLength":256,"description":"Use or keywords, such as short 909 kick"},
                  "required_terms":{"type":"array","maxItems":8,"uniqueItems":true,
                    "items":{"type":"string","minLength":1,"maxLength":64},
                    "description":"All terms must match complete tokens or phrases in the file or folder name, such as 909"},
                  "folder":{"type":"string","minLength":1,"description":"Optional absolute previously registered folder"},
                  "limit":{"type":"integer","minimum":1,"maximum":64,"default":10}
                },"required":["purpose"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger, () -> {
                Map<String, Object> args = arguments(request.arguments(), Set.of("purpose", "folder", "limit", "required_terms"), operation);
                if (!(args.get("purpose") instanceof String purpose) || purpose.isBlank() || purpose.length() > 256) {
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
                        requiredTerms, limit);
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
