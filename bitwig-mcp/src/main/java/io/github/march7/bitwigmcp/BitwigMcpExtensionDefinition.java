package io.github.march7.bitwigmcp;

import com.bitwig.extension.api.PlatformType;
import com.bitwig.extension.controller.ControllerExtensionDefinition;
import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.AppConstants;

import java.util.UUID;

/**
 * Definition class for the Bitwig MCP extension.
 * This defines metadata such as name, author, version, etc.
 */
public class BitwigMcpExtensionDefinition extends ControllerExtensionDefinition {
    private static final UUID DRIVER_ID = UUID.fromString("119ed015-b926-437e-a5ea-bb2712a87812");

    @Override
    public String getName() {
        return AppConstants.APP_NAME;
    }

    @Override
    public String getAuthor() {
        return AppConstants.APP_AUTHOR;
    }

    @Override
    public String getVersion() {
        return AppConstants.APP_VERSION;
    }

    @Override
    public UUID getId() {
        return DRIVER_ID;
    }

    @Override
    public String getHardwareVendor() {
        return "syun77";
    }

    @Override
    public String getHardwareModel() {
        return "Bitwig MCP Server";
    }

    @Override
    public int getRequiredAPIVersion() {
        return 26;
    }

    @Override
    public boolean isUsingBetaAPI() {
        // API 26 still gates LauncherColumn progress behind the beta opt-in.
        return true;
    }

    @Override
    public int getNumMidiInPorts() {
        return 0;
    }

    @Override
    public int getNumMidiOutPorts() {
        return 0;
    }

    @Override
    public String getHelpFilePath() {
        return "https://github.com/March7-code/Bitwig-mcp";
    }

    // This method may not be part of the current API version
    public boolean isUsingBitwigMidiAPI() {
        return false;
    }

    @Override
    public void listAutoDetectionMidiPortNames(
            final com.bitwig.extension.controller.AutoDetectionMidiPortNamesList list,
            final PlatformType platformType) {
        // No MIDI auto-detection needed
    }

    @Override
    public BitwigMcpExtension createInstance(final ControllerHost host) {
        return new BitwigMcpExtension(this, host);
    }
}
