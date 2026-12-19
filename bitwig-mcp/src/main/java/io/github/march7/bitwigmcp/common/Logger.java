package io.github.march7.bitwigmcp.common;

import com.bitwig.extension.controller.api.ControllerHost;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * Simple logger implementation for the Bitwig MCP extension.
 * Uses Bitwig's ControllerHost.println for logging.
 */
public class Logger {
    private final ControllerHost host;
    private final Path diagnosticsLog;

    /**
     * Creates a new Logger instance.
     *
     * @param host The Bitwig ControllerHost to use for logging
     */
    public Logger(ControllerHost host) {
        if (host == null) {
            throw new IllegalArgumentException("ControllerHost cannot be null");
        }
        this.host = host;
        this.diagnosticsLog = Path.of(System.getProperty("java.io.tmpdir"), "bitwig-mcp.log");
    }

    /**
     * Log an informational message.
     *
     * @param message The message to log
     */
    public void info(String message) {
        log("[INFO] " + message);
    }

    /**
     * Log a warning message.
     *
     * @param message The message to log
     */
    public void warn(String message) {
        log("[WARN] " + message);
    }

    /**
     * Log an error message.
     *
     * @param message The message to log
     */
    public void error(String message) {
        log("[ERROR] " + message);
    }

    /**
     * Log a debug message.
     *
     * @param message The message to log
     */
    public void debug(String message) {
        log("[DEBUG] " + message);
    }

    /**
     * Log an exception with an error message.
     *
     * @param message The error message
     * @param e       The exception to log
     */
    public void error(String message, Throwable e) {
        log("[ERROR] " + message + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
        StringWriter stringWriter = new StringWriter();
        e.printStackTrace(new PrintWriter(stringWriter));
        for (String line : stringWriter.toString().split("\\R")) {
            log(line);
        }
    }

    private void log(String line) {
        host.println(line);
        try {
            Files.writeString(
                diagnosticsLog,
                Instant.now() + " " + line + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
        } catch (Exception ignored) {
            // Bitwig console logging is the fallback.
        }
    }
}
