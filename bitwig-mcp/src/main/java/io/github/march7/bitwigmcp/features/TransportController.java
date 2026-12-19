package io.github.march7.bitwigmcp.features;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

/**
 * Controller class for transport control features.
 * Bridges between MCP tools and Bitwig API operations for transport control.
 */
public class TransportController {
    private final BitwigApiFacade bitwigApiFacade;
    private final Logger logger;

    /**
     * Creates a new TransportController instance.
     *
     * @param bitwigApiFacade The facade for Bitwig API interactions
     * @param logger          The logger for logging operations
     */
    public TransportController(BitwigApiFacade bitwigApiFacade, Logger logger) {
        this.bitwigApiFacade = bitwigApiFacade;
        this.logger = logger;
    }

    /**
     * Starts the transport playback.
     *
     * @return A message indicating the operation result
     */
    public String startTransport() {
        try {
            logger.info("TransportController: Starting transport playback");
            bitwigApiFacade.startTransport();
            return "Transport playback started.";
        } catch (Exception e) {
            logger.info("TransportController: Error starting transport playback: " + e.getMessage());
            throw new BitwigApiException(ErrorCode.TRANSPORT_ERROR, "startTransport", "Failed to start transport playback", e);
        }
    }

    /**
     * Stops the transport playback.
     *
     * @return A message indicating the operation result
     */
    public String stopTransport() {
        try {
            logger.info("TransportController: Stopping transport playback");
            bitwigApiFacade.stopTransport();
            return "Transport playback stopped.";
        } catch (Exception e) {
            logger.info("TransportController: Error stopping transport playback: " + e.getMessage());
            throw new BitwigApiException(ErrorCode.TRANSPORT_ERROR, "stopTransport", "Failed to stop transport playback", e);
        }
    }

    /**
     * Sets the project tempo in BPM.
     *
     * @param bpm The tempo in beats per minute
     * @return A message indicating the operation result
     */
    public String setTempo(double bpm) {
        try {
            logger.info("TransportController: Setting tempo to " + bpm + " BPM");
            bitwigApiFacade.setTempo(bpm);
            return "Tempo set to " + bpm + " BPM.";
        } catch (BitwigApiException e) {
            throw e;
        } catch (Exception e) {
            logger.info("TransportController: Error setting tempo: " + e.getMessage());
            throw new BitwigApiException(ErrorCode.TRANSPORT_ERROR, "setTempo", "Failed to set tempo", e);
        }
    }

    /**
     * Sets the project time signature.
     *
     * @param numerator The time signature numerator
     * @param denominator The time signature denominator
     * @return A message indicating the operation result
     */
    public String setTimeSignature(int numerator, int denominator) {
        try {
            logger.info("TransportController: Setting time signature to " + numerator + "/" + denominator);
            bitwigApiFacade.setTimeSignature(numerator, denominator);
            return "Time signature set to " + numerator + "/" + denominator + ".";
        } catch (BitwigApiException e) {
            throw e;
        } catch (Exception e) {
            logger.info("TransportController: Error setting time signature: " + e.getMessage());
            throw new BitwigApiException(ErrorCode.TRANSPORT_ERROR, "setTimeSignature", "Failed to set time signature", e);
        }
    }
}
