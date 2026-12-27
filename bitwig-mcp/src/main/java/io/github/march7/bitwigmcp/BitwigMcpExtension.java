package io.github.march7.bitwigmcp;

import com.bitwig.extension.controller.ControllerExtension;
import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.config.ConfigManager;
import io.github.march7.bitwigmcp.config.PreferencesBackedConfigManager;
import io.github.march7.bitwigmcp.config.ConfigChangeObserver;
import io.github.march7.bitwigmcp.mcp.McpServerManager;
import io.github.march7.bitwigmcp.server.JettyServerManager;

import org.eclipse.jetty.servlet.ServletHolder;

/**
 * Main extension class for the Bitwig MCP extension.
 * Handles lifecycle events (init, exit) and owns the primary components.
 * Manages the Jetty server and servlet context for multiple servlets.
 */
public class BitwigMcpExtension extends ControllerExtension implements ConfigChangeObserver {
    private static final String MCP_ENDPOINT_PATH = "/mcp";

    private MidiCopySocket midiCopySocket;
    private Logger logger;
    private ConfigManager configManager;
    private McpServerManager mcpServerManager;
    private JettyServerManager jettyServerManager;

    /**
     * Creates a new BitwigMcpExtension instance.
     *
     * @param definition The extension definition
     * @param host       The Bitwig ControllerHost
     */
    protected BitwigMcpExtension(final BitwigMcpExtensionDefinition definition, final ControllerHost host) {
        super(definition, host);
    }

    /**
     * Initialize the extension.
     * This is called when the extension is enabled in Bitwig Studio.
     */
    @Override
    public void init() {
        final ControllerHost host = getHost();

        // Initialize the logger
        logger = new Logger(host);
        logger.info("BitwigMcpExtension.init() entered");

        // Initialize the config manager with Bitwig preferences integration
        configManager = new PreferencesBackedConfigManager(logger, host);

        // Initialize the Jetty server manager
        jettyServerManager = new JettyServerManager(logger, configManager, (BitwigMcpExtensionDefinition)getExtensionDefinition(), host);

        // Initialize and start the MCP server
        mcpServerManager = new McpServerManager(logger, configManager, (BitwigMcpExtensionDefinition)getExtensionDefinition(), host);

        // Register this extension as configuration change observers
        configManager.addObserver(this);

        // Start the Jetty server and MCP server
        startServer();

        // Log startup message
        logger.info(String.format("Bitwig MCP Extension Loaded - Version %s", getExtensionDefinition().getVersion()));
    }

    /**
     * Starts the Jetty server and registers all servlets.
     */
    private void startServer() {
        ClassLoader previousClassLoader = useExtensionClassLoader();
        try {
            logger.info("BitwigMcpExtension.startServer() entered");
            // Create MCP servlet from the MCP server manager
            ServletHolder mcpServlet = mcpServerManager.createMcpServlet(MCP_ENDPOINT_PATH);

            // Start Jetty server with the MCP servlet
            jettyServerManager.startServer(mcpServlet, MCP_ENDPOINT_PATH, mcpServerManager.auditionServlet());
            try {
                midiCopySocket = new MidiCopySocket(61179, mcpServerManager::copySelectedMidi);
            } catch (java.io.IOException e) {
                logger.error("X-TOUCH MINI MIDI copy port 61179 unavailable", e);
            }
        } catch (Throwable t) {
            logger.error("Failed to create MCP servlet or start server", t);
            try {
                getHost().showPopupNotification("Bitwig MCP server failed to start: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            } catch (Throwable ignored) {
                // Logging above is the fallback.
            }
        } finally {
            Thread.currentThread().setContextClassLoader(previousClassLoader);
        }
    }

    private ClassLoader useExtensionClassLoader() {
        Thread currentThread = Thread.currentThread();
        ClassLoader previousClassLoader = currentThread.getContextClassLoader();
        ClassLoader extensionClassLoader = BitwigMcpExtension.class.getClassLoader();
        logger.info("BitwigMcpExtension: using extension context ClassLoader " + extensionClassLoader
            + " (previous " + previousClassLoader + ")");
        currentThread.setContextClassLoader(extensionClassLoader);
        return previousClassLoader;
    }

    /**
     * Stops the Jetty server and all servlets.
     */
    private void stopServer() {
        jettyServerManager.stopServer();
    }

    /**
     * Gracefully restarts the server with new configuration.
     */
    private void restartServer() {
        ClassLoader previousClassLoader = useExtensionClassLoader();
        try {
            // Create MCP servlet from the MCP server manager
            ServletHolder mcpServlet = mcpServerManager.createMcpServlet(MCP_ENDPOINT_PATH);

            // Restart Jetty server with the MCP servlet
            jettyServerManager.restartServer(mcpServlet, MCP_ENDPOINT_PATH, mcpServerManager.auditionServlet());
        } catch (Throwable t) {
            logger.error("Failed to create MCP servlet or restart server", t);
        } finally {
            Thread.currentThread().setContextClassLoader(previousClassLoader);
        }
    }

    /**
     * Called when the MCP server host changes.
     * Triggers a graceful restart of the entire server.
     *
     * @param oldHost The previous host value
     * @param newHost The new host value
     */
    @Override
    public void onHostChanged(String oldHost, String newHost) {
        logger.info("Bitwig MCP Extension: Host changed from '" + oldHost + "' to '" + newHost + "', restarting server");
        restartServer();
    }

    /**
     * Called when the MCP server port changes.
     * Triggers a graceful restart of the entire server.
     *
     * @param oldPort The previous port value
     * @param newPort The new port value
     */
    @Override
    public void onPortChanged(int oldPort, int newPort) {
        logger.info("Bitwig MCP Extension: Port changed from " + oldPort + " to " + newPort + ", restarting server");
        restartServer();
    }

    /**
     * Clean up when the extension is closed.
     * This is called when the extension is disabled in Bitwig Studio or when Bitwig
     * Studio is closed.
     */
    @Override
    public void exit() {
        if (logger != null) {
            logger.info("Bitwig MCP Extension shutting down");
        }

        if (midiCopySocket != null) midiCopySocket.close();
        // Stop the server (which includes MCP server)
        stopServer();
    }

    /**
     * Called when GUI updates should be performed.
     */
    @Override
    public void flush() {
        // No GUI updates needed for now
    }
}
