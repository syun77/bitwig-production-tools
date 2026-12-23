package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.sqlite.JDBC;
import org.sqlite.SQLiteConfig;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SpirePresetTool {
    private static final String OPERATION = "spire_preset_list";

    public static McpServerFeatures.SyncToolSpecification specification(StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(OPERATION)
            .description("""
                List presets in the local macOS Spire library without modifying it.
                Filter by name or folder substring (case-insensitive) and by factory or user library.
                """)
            .inputSchema(McpJson.MAPPER, """
                {"type":"object","additionalProperties":false,"properties":{
                  "name":{"type":"string","description":"Substring of the Spire preset name"},
                  "folder":{"type":"string","description":"Substring of its library-relative folder path"},
                  "library":{"type":"string","enum":["all","factory","user"],"default":"all"},
                  "limit":{"type":"integer","minimum":1,"maximum":100,"default":50},
                  "offset":{"type":"integer","minimum":0,"default":0}
                }}
                """).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithValidation(OPERATION,
                request.arguments() == null ? Map.of() : request.arguments(), logger,
                SpirePresetTool::parse, SpirePresetTool::list)).build();
    }

    private static Query parse(Map<String, Object> args, String operation) {
        if (!Set.of("name", "folder", "library", "limit", "offset").containsAll(args.keySet())) {
            throw invalid("Unexpected parameter");
        }
        String library = string(args, "library", "all");
        if (!Set.of("all", "factory", "user").contains(library)) {
            throw invalid("library must be all, factory, or user");
        }
        return new Query(string(args, "name", "").toLowerCase(Locale.ROOT),
            string(args, "folder", "").toLowerCase(Locale.ROOT), library,
            integer(args, "limit", 50, 1, 100), integer(args, "offset", 0, 0, Integer.MAX_VALUE));
    }

    private static Map<String, Object> list(Query query) {
        var results = new ArrayList<Map<String, Object>>();
        int total = 0;
        // Stream one SQLite snapshot, applying Unicode-aware literal substring filters before paging.
        try (var connection = openWorkspace(OPERATION);
             var statement = connection.prepareStatement("""
                 SELECT p.name, d.path, p.filename, d.is_factory
                 FROM vst_preset AS p JOIN vst_dir_tree AS d ON d.id = p.dir_id
                 WHERE (? IS NULL OR d.is_factory = ?)
                 ORDER BY d.is_factory DESC, d.path COLLATE NOCASE, p.name COLLATE NOCASE, p.id
                 """)) {
            Integer factory = switch (query.library()) {
                case "factory" -> 1;
                case "user" -> 0;
                default -> null;
            };
            statement.setObject(1, factory);
            statement.setObject(2, factory);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String name = rows.getString(1);
                    String folder = rows.getString(2);
                    if (!name.toLowerCase(Locale.ROOT).contains(query.name())
                            || !folder.toLowerCase(Locale.ROOT).contains(query.folder())) {
                        continue;
                    }
                    if (total++ >= query.offset() && results.size() < query.limit()) {
                        boolean isFactory = rows.getBoolean(4);
                        var preset = new LinkedHashMap<String, Object>();
                        preset.put("name", name);
                        preset.put("folder", folder);
                        preset.put("library", isFactory ? "factory" : "user");
                        if (!isFactory) {
                            String filename = rows.getString(3);
                            preset.put("relative_path", folder.isEmpty() ? filename : folder + "/" + filename);
                        }
                        results.add(preset);
                    }
                }
            }
        } catch (SQLException e) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OPERATION,
                "Could not query the Spire workspace database in read-only mode", e);
        }
        var response = new LinkedHashMap<String, Object>();
        response.put("total", total);
        response.put("offset", query.offset());
        response.put("limit", query.limit());
        response.put("next_offset", query.offset() + results.size() < total ? query.offset() + results.size() : null);
        response.put("presets", results);
        return response;
    }

    record Favorite(String name, String filename) {}

    static List<Favorite> favorites(String folder, boolean factory, String operation) throws SQLException {
        try (var database = openWorkspace(operation);
             var query = database.prepareStatement("""
                 SELECT p.name, p.filename
                 FROM vst_preset AS p JOIN vst_dir_tree AS d ON d.id = p.dir_id
                 WHERE d.path = ? AND d.is_factory = ? AND p.is_favorite = 1
                 ORDER BY p.name COLLATE NOCASE, p.id
                 """)) {
            query.setString(1, folder);
            query.setInt(2, factory ? 1 : 0);
            var favorites = new ArrayList<Favorite>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) favorites.add(new Favorite(rows.getString(1), rows.getString(2)));
            }
            return favorites;
        }
    }

    private static Connection openWorkspace(String operation) throws SQLException {
        Path database = workspace().resolve("workspace.db");
        if (!Files.isRegularFile(database)) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
                "Spire workspace.db was not found in its configured workspace");
        }
        var config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(1000);
        return new JDBC().connect("jdbc:sqlite:" + database.toUri(), config.toProperties());
    }

    private static Path workspace() {
        Path settings = Path.of(System.getProperty("user.home"),
            "Library", "Application Support", "RevealSound", "spire_config.json");
        try {
            var directory = JsonMapper.shared().readTree(Files.readString(settings)).path("workspace_dir");
            if (directory.isString()) {
                Path path = Path.of(directory.asString());
                if (path.isAbsolute()) {
                    return path;
                }
            }
        } catch (IOException | InvalidPathException | tools.jackson.core.JacksonException e) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OPERATION,
                "Could not read the Spire workspace setting", e);
        }
        throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OPERATION,
            "The Spire workspace_dir setting must contain an absolute path");
    }

    private static String string(Map<String, Object> args, String field, String fallback) {
        if (args.getOrDefault(field, fallback) instanceof String value) {
            return value.strip();
        }
        throw invalid(field + " must be a string");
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

    private record Query(String name, String folder, String library, int limit, int offset) {}
}
