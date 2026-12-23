package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigPresetFavorites;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class SpireFavoriteSyncTool {
    private static final String OPERATION = "spire_favorite_sync";
    private static final String SUFFIX = ".bwpreset";

    public static McpServerFeatures.SyncToolSpecification specification(ClassLoader loader, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("Preview or add Spire favorites from one exact folder to matching Spire CLAP Bitwig presets. "
                + "Apply adds only; if any source has no unique matching preset, the batch is blocked.")
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "action":{"enum":["preview","apply"]},
                  "spire_folder":{"type":"string","description":"Exact Spire library-relative folder path"},
                  "library":{"enum":["user","factory"],"default":"user"},
                  "bitwig_directory":{"type":"string","description":"Absolute destination directory under Bitwig My Library"}
                },"required":["action","spire_folder","bitwig_directory"]}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(OPERATION, logger,
                () -> execute(loader, request.arguments()))).build();
    }

    private static Map<String, Object> execute(ClassLoader loader, Map<String, Object> args) throws Exception {
        String folder = validateRequiredString(args, "spire_folder", OPERATION);
        String action = validateRequiredString(args, "action", OPERATION);
        Path directory = Path.of(validateRequiredString(args, "bitwig_directory", OPERATION));
        if (!directory.isAbsolute() || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "Use an existing absolute Bitwig directory");
        }
        directory = directory.toRealPath();
        var candidates = new HashMap<String, List<Path>>();
        try (var files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.toLowerCase(Locale.ROOT).endsWith(SUFFIX)
                        && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    candidates.computeIfAbsent(key(name.substring(0, name.length() - SUFFIX.length())),
                        ignored -> new ArrayList<>()).add(file);
                }
            }
        }

        var matches = new ArrayList<Map<String, String>>();
        var paths = new LinkedHashMap<Path, List<Map<String, String>>>();
        boolean factory = "factory".equals(args.get("library"));
        for (var source : SpirePresetTool.favorites(folder, factory, OPERATION)) {
            var row = new LinkedHashMap<String, String>();
            row.put("spire_name", source.name());
            List<Path> files = candidates.getOrDefault(key(stem(source)), List.of());
            if (files.size() != 1) {
                row.put("status", files.isEmpty() ? "missing" : "ambiguous");
            } else {
                Path file = files.getFirst();
                row.put("bitwig_path", file.toString());
                if (BitwigPresetFavorites.isSpireClap(loader, file)) {
                    paths.computeIfAbsent(file, ignored -> new ArrayList<>()).add(row);
                } else {
                    row.put("status", "not_spire_clap");
                }
            }
            matches.add(row);
        }
        var unique = new ArrayList<Path>();
        for (var target : paths.entrySet()) {
            if (target.getValue().size() == 1) unique.add(target.getKey());
            else target.getValue().forEach(row -> row.put("status", "ambiguous"));
        }
        boolean blocked = unique.size() != matches.size();
        Map<Path, String> statuses = BitwigPresetFavorites.sync(loader, unique, !blocked && action.equals("apply"));
        for (Path path : unique) paths.get(path).getFirst().put("status", statuses.get(path));
        return Map.of("action", action, "blocked", blocked, "total", matches.size(),
            "added", statuses.values().stream().filter("added"::equals).count(), "results", matches);
    }

    private static String stem(SpirePresetTool.Favorite source) {
        String filename = source.filename();
        if (filename == null || filename.isBlank()) return source.name();
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
