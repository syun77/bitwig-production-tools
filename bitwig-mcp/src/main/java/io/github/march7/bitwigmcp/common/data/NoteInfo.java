package io.github.march7.bitwigmcp.common.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Snapshot of a Bitwig note grid cell.
 */
public record NoteInfo(
    int channel,
    int x,
    int y,
    int midiNote,
    String state,
    double velocity,
    double releaseVelocity,
    double velocitySpread,
    double duration,
    double pan,
    double timbre,
    double pressure,
    double gain,
    double transpose,
    boolean isSelected,
    double chance,
    boolean chanceEnabled,
    boolean occurrenceEnabled,
    String occurrence,
    boolean recurrenceEnabled,
    int recurrenceLength,
    int recurrenceMask,
    boolean repeatEnabled,
    int repeatCount,
    double repeatCurve,
    double repeatVelocityEnd,
    double repeatVelocityCurve,
    boolean isMuted
) {
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("channel", channel);
        map.put("x", x);
        map.put("y", y);
        map.put("midi_note", midiNote);
        map.put("state", state);
        map.put("velocity", velocity);
        map.put("release_velocity", releaseVelocity);
        map.put("velocity_spread", velocitySpread);
        map.put("duration", duration);
        map.put("pan", pan);
        map.put("timbre", timbre);
        map.put("pressure", pressure);
        map.put("gain", gain);
        map.put("transpose", transpose);
        map.put("is_selected", isSelected);
        map.put("chance", chance);
        map.put("chance_enabled", chanceEnabled);
        map.put("occurrence_enabled", occurrenceEnabled);
        map.put("occurrence", occurrence);
        map.put("recurrence_enabled", recurrenceEnabled);
        map.put("recurrence_length", recurrenceLength);
        map.put("recurrence_mask", recurrenceMask);
        map.put("repeat_enabled", repeatEnabled);
        map.put("repeat_count", repeatCount);
        map.put("repeat_curve", repeatCurve);
        map.put("repeat_velocity_end", repeatVelocityEnd);
        map.put("repeat_velocity_curve", repeatVelocityCurve);
        map.put("is_muted", isMuted);
        return map;
    }
}
