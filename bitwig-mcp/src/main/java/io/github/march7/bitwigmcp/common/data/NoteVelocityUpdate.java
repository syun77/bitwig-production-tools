package io.github.march7.bitwigmcp.common.data;

/**
 * A normalized velocity update for one note grid cell.
 */
public record NoteVelocityUpdate(
    int x,
    int y,
    double velocity
) {}
