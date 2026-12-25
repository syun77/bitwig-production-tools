package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import org.sqlite.JDBC;
import org.sqlite.SQLiteConfig;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;

public final class SpireWorkspace {
    public static Connection open(Path settings, String operation) throws SQLException {
        return openDatabase(database(settings, operation), operation);
    }

    static Connection openDatabase(Path database, String operation) throws SQLException {
        if (!Files.isRegularFile(database)) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
                "Spire workspace.db was not found in its configured workspace");
        }
        var config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(1000);
        return new JDBC().connect("jdbc:sqlite:" + database.toUri(), config.toProperties());
    }

    public static final Path SETTINGS = Path.of(System.getProperty("user.home"),
        "Library", "Application Support", "RevealSound", "spire_config.json");

    public static Path database(Path settings, String operation) {
        try {
            var directory = JsonMapper.shared().readTree(Files.readString(settings)).path("workspace_dir");
            if (directory.isString()) {
                Path path = Path.of(directory.asString());
                if (path.isAbsolute()) {
                    return path.resolve("workspace.db");
                }
            }
        } catch (IOException | InvalidPathException | tools.jackson.core.JacksonException e) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
                "Could not read the Spire workspace setting", e);
        }
        throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
            "The Spire workspace_dir setting must contain an absolute path");
    }

}
