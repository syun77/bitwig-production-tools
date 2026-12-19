package io.github.march7.bitwigmcp.common.data;

import java.util.Map;

/**
 * PNG bytes and compact metadata returned by the piano-roll MCP tool.
 */
public record ArrangementPianoRollImage(
    byte[] png,
    int width,
    int height,
    Map<String, Object> metadata
) {
    public ArrangementPianoRollImage {
        png = png.clone();
        metadata = Map.copyOf(metadata);
    }
}
