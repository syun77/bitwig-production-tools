package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Serum2PresetTool {
    private static final String OPERATION = "serum2_preset_list";
    private static final String EXTENSION = ".serumpreset";
    private static final Path PRESETS = Path.of(
        "/Library/Audio/Presets/Xfer Records/Serum 2 Presets/Presets");

    public static McpServerFeatures.SyncToolSpecification specification(StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("List local macOS Serum 2 native presets by name or folder without modifying the library.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "name":{"type":"string","description":"Case-insensitive substring of the preset filename without extension"},
                  "folder":{"type":"string","description":"Case-insensitive substring of the folder path relative to Presets"},
                  "limit":{"type":"integer","minimum":1,"maximum":100,"default":50},
                  "offset":{"type":"integer","minimum":0,"default":0}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION,
                request.arguments() == null ? Map.of() : request.arguments(), logger,
                Serum2PresetTool::parse, query -> list(PRESETS, query))).build();
    }

    static Query parse(Map<String, Object> args, String operation) {
        if (!Set.of("name", "folder", "limit", "offset").containsAll(args.keySet())) {
            throw invalid("Unexpected parameter");
        }
        return new Query(filter(args, "name"), filter(args, "folder"),
            integer(args, "limit", 50, 1, 100), integer(args, "offset", 0, 0, Integer.MAX_VALUE));
    }

    static Map<String, Object> list(Path root, Query query) {
        try {
            Path directory = root.toRealPath();
            try (var paths = Files.walk(directory)) {
                var matches = paths
                    .filter(path -> fold(path.getFileName().toString()).endsWith(EXTENSION))
                    .filter(Files::isRegularFile)
                    .map(path -> preset(path, directory))
                    .filter(preset -> fold(preset.name()).contains(query.name())
                        && fold(preset.folder()).contains(query.folder()))
                    .sorted(Comparator.comparing((Preset preset) -> fold(preset.folder()))
                        .thenComparing(preset -> fold(preset.name()))
                        .thenComparing(Preset::relativePath))
                    .toList();

                var presets = matches.stream().skip(query.offset()).limit(query.limit())
                    .map(preset -> Map.of("name", preset.name(), "folder", preset.folder(),
                        "relative_path", preset.relativePath()))
                    .toList();
                long end = (long) query.offset() + presets.size();
                var response = new LinkedHashMap<String, Object>();
                response.put("total", matches.size());
                response.put("offset", query.offset());
                response.put("limit", query.limit());
                response.put("next_offset", end < matches.size() ? end : null);
                response.put("presets", presets);
                return response;
            }
        } catch (IOException | UncheckedIOException | SecurityException e) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OPERATION,
                "Could not read the Serum 2 preset directory at " + root, e);
        }
    }

    private static Preset preset(Path file, Path root) {
        Path relative = root.relativize(file);
        String filename = file.getFileName().toString();
        String folder = relative.getParent() == null ? "" : relative.getParent().toString();
        return new Preset(filename.substring(0, filename.length() - EXTENSION.length()),
            folder, relative.toString());
    }

    private static String filter(Map<String, Object> args, String field) {
        if (args.getOrDefault(field, "") instanceof String value) {
            return fold(value.strip());
        }
        throw invalid(field + " must be a string");
    }

    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static int integer(Map<String, Object> args, String field, int fallback, int min, int max) {
        if (args.getOrDefault(field, fallback) instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= min && value <= max) {
                return (int) value;
            }
        }
        throw invalid(field + " must be an integer from " + min + " to " + max);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }

    record Query(String name, String folder, int limit, int offset) {}
    private record Preset(String name, String folder, String relativePath) {}
}
