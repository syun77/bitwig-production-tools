package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.data.ClipSliceInfo;
import io.github.march7.bitwigmcp.common.data.NoteBatchMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.data.NoteInfo;
import io.github.march7.bitwigmcp.common.data.NoteMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteRange;
import io.github.march7.bitwigmcp.common.data.NoteVelocityUpdate;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;
import io.github.march7.bitwigmcp.features.NoteController;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

/** MCP tools for launcher clip note operations using semantic note coordinates. */
public final class NoteTool {
    private static final String READ_TOOL = "note_read";
    private static final String ADD_TOOL = "note_add";
    private static final String DELETE_TOOL = "note_delete";
    private static final String UPDATE_TOOL = "note_update";
    private static final String VELOCITY_TOOL = "note_set_velocities";
    private static final double DEFAULT_STEP_SIZE_BEATS = 0.25;
    private static final int NOTE_GRID_WIDTH = 128;
    private static final int MIDI_KEY_COUNT = 128;

    private NoteTool() {}

    public static McpServerFeatures.SyncToolSpecification readSpecification(
            NoteController controller, StructuredLogger logger) {
        return specification(
            READ_TOOL,
            "Read actual note onsets from an explicitly selected or directly targeted launcher clip. Returns only index, clip-local step, beat position, MIDI note, duration, and velocity; launcher targeting does not change the Bitwig editor selection.",
            noteSchema("""
                "start_step": {"type": "integer", "minimum": 0, "default": 0, "description": "First clip-local step to read"},
                "step_count": {"type": "integer", "minimum": 1, "maximum": 128, "default": 128, "description": "Number of clip-local steps to read"}
                """, "[\"clip_target\"]"),
            controller,
            logger,
            (args, launcher) -> {
                int startStep = optionalStep(args, "start_step", 0, READ_TOOL);
                int stepCount = optionalPositiveInteger(args, "step_count", NOTE_GRID_WIDTH, READ_TOOL);
                if (stepCount > NOTE_GRID_WIDTH) {
                    throw invalid(READ_TOOL, "step_count must be at most " + NOTE_GRID_WIDTH);
                }
                int channel = channel(args, READ_TOOL);
                double stepSize = stepSize(args, READ_TOOL);
                NoteRange range = new NoteRange(startStep, stepCount, 0, MIDI_KEY_COUNT, channel);
                ClipSliceInfo result = launcher
                    ? controller.readLauncherClipNotes(parseTarget(args, READ_TOOL), range, stepSize)
                    : controller.readSelectedClipNotes(range, stepSize);
                return semanticSliceMap(result);
            }
        );
    }

    public static McpServerFeatures.SyncToolSpecification addSpecification(
            NoteController controller, StructuredLogger logger) {
        return specification(
            ADD_TOOL,
            "Add or overwrite one note by clip-local step and MIDI note in an explicitly selected or directly targeted launcher clip.",
            noteSchema("""
                "step": {"type": "integer", "minimum": 0, "description": "Clip-local note start step"},
                "midi_note": {"type": "integer", "minimum": 0, "maximum": 127, "description": "MIDI note number"},
                "velocity": {"type": "number", "minimum": 0.0, "maximum": 1.0, "description": "Normalized velocity"},
                "duration": {"type": "number", "exclusiveMinimum": 0.0, "description": "Duration in beats"}
                """, "[\"clip_target\", \"step\", \"midi_note\", \"velocity\", \"duration\"]"),
            controller,
            logger,
            (args, launcher) -> {
                NoteGridAddress address = noteAddress(args, ADD_TOOL);
                double stepSize = stepSize(args, ADD_TOOL);
                double velocity = ParameterValidator.validateRequiredDouble(args, "velocity", ADD_TOOL);
                double duration = ParameterValidator.validateRequiredDouble(args, "duration", ADD_TOOL);
                NoteMutationResult result = launcher
                    ? controller.addLauncherClipNote(
                        parseTarget(args, ADD_TOOL), address.range(), stepSize,
                        address.x(), address.y(), velocity, duration)
                    : controller.addSelectedClipNote(
                        address.range(), stepSize, address.x(), address.y(), velocity, duration);
                return semanticMutationMap(result, address, stepSize);
            }
        );
    }

    public static McpServerFeatures.SyncToolSpecification deleteSpecification(
            NoteController controller, StructuredLogger logger) {
        return specification(
            DELETE_TOOL,
            "Delete one NoteOn cell by clip-local step and MIDI note from an explicitly selected or directly targeted launcher clip.",
            noteSchema("""
                "step": {"type": "integer", "minimum": 0, "description": "Clip-local note start step"},
                "midi_note": {"type": "integer", "minimum": 0, "maximum": 127, "description": "MIDI note number"}
                """, "[\"clip_target\", \"step\", \"midi_note\"]"),
            controller,
            logger,
            (args, launcher) -> {
                NoteGridAddress address = noteAddress(args, DELETE_TOOL);
                double stepSize = stepSize(args, DELETE_TOOL);
                NoteMutationResult result = launcher
                    ? controller.deleteLauncherClipNote(
                        parseTarget(args, DELETE_TOOL), address.range(), stepSize,
                        address.x(), address.y())
                    : controller.deleteSelectedClipNote(
                        address.range(), stepSize, address.x(), address.y());
                return semanticMutationMap(result, address, stepSize);
            }
        );
    }

    public static McpServerFeatures.SyncToolSpecification updateSpecification(
            NoteController controller, StructuredLogger logger) {
        return specification(
            UPDATE_TOOL,
            "Update one NoteOn cell by clip-local step and MIDI note in an explicitly selected or directly targeted launcher clip.",
            noteSchema("""
                "step": {"type": "integer", "minimum": 0, "description": "Clip-local note start step"},
                "midi_note": {"type": "integer", "minimum": 0, "maximum": 127, "description": "MIDI note number"},
                "attributes": {"type": "object", "minProperties": 1, "description": "Mutable NoteStep attributes"}
                """, "[\"clip_target\", \"step\", \"midi_note\", \"attributes\"]"),
            controller,
            logger,
            (args, launcher) -> {
                NoteGridAddress address = noteAddress(args, UPDATE_TOOL);
                double stepSize = stepSize(args, UPDATE_TOOL);
                Map<String, Object> attributes = attributes(args, UPDATE_TOOL);
                NoteMutationResult result = launcher
                    ? controller.updateLauncherClipNote(
                        parseTarget(args, UPDATE_TOOL), address.range(), stepSize,
                        address.x(), address.y(), attributes)
                    : controller.updateSelectedClipNote(
                        address.range(), stepSize, address.x(), address.y(), attributes);
                return semanticMutationMap(result, address, stepSize);
            }
        );
    }

    public static McpServerFeatures.SyncToolSpecification velocitySpecification(
            NoteController controller, StructuredLogger logger) {
        return specification(
            VELOCITY_TOOL,
            "Set velocities on notes identified by clip-local step and MIDI note. Updates are automatically grouped into Bitwig cursor pages.",
            noteSchema("""
                "updates": {
                  "type": "array",
                  "minItems": 1,
                  "maxItems": 256,
                  "items": {
                    "type": "object",
                    "properties": {
                      "step": {"type": "integer", "minimum": 0},
                      "midi_note": {"type": "integer", "minimum": 0, "maximum": 127},
                      "velocity": {"type": "number", "minimum": 0.0, "maximum": 1.0}
                    },
                    "required": ["step", "midi_note", "velocity"],
                    "additionalProperties": false
                  }
                }
                """, "[\"clip_target\", \"updates\"]"),
            controller,
            logger,
            (args, launcher) -> updateVelocities(args, launcher, controller)
        );
    }

    private static Map<String, Object> updateVelocities(
            Map<String, Object> args, boolean launcher, NoteController controller) {
        double stepSize = stepSize(args, VELOCITY_TOOL);
        int channel = channel(args, VELOCITY_TOOL);
        List<SemanticVelocityUpdate> updates = semanticVelocityUpdates(args, VELOCITY_TOOL);
        Map<Integer, List<SemanticVelocityUpdate>> pages = new TreeMap<>();
        for (SemanticVelocityUpdate update : updates) {
            int pageStart = cursorPageStart(update.step());
            pages.computeIfAbsent(pageStart, ignored -> new ArrayList<>()).add(update);
        }

        NoteClipTarget requestedTarget = launcher ? parseTarget(args, VELOCITY_TOOL) : null;
        NoteClipTarget resolvedTarget = null;
        List<Map<String, Object>> updatedNotes = new ArrayList<>();
        for (Map.Entry<Integer, List<SemanticVelocityUpdate>> page : pages.entrySet()) {
            NoteRange range = new NoteRange(page.getKey(), NOTE_GRID_WIDTH, 0, MIDI_KEY_COUNT, channel);
            List<NoteVelocityUpdate> pageUpdates = new ArrayList<>();
            for (SemanticVelocityUpdate update : page.getValue()) {
                pageUpdates.add(new NoteVelocityUpdate(
                    update.step() - page.getKey(), update.midiNote(), update.velocity()));
            }

            NoteBatchMutationResult pageResult = launcher
                ? controller.updateLauncherClipVelocities(requestedTarget, range, stepSize, pageUpdates)
                : controller.updateSelectedClipVelocities(range, stepSize, pageUpdates);
            if (pageResult.target() != null) {
                resolvedTarget = pageResult.target();
            }
            for (NoteInfo note : pageResult.notes()) {
                updatedNotes.add(semanticNoteMap(note, range, stepSize));
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("action", "note_velocities_updated");
        if (resolvedTarget != null) {
            result.put("target", resolvedTarget.toMap());
        }
        result.put("updated_count", updatedNotes.size());
        result.put("notes", updatedNotes);
        result.put("message", "Updated " + updatedNotes.size() + " note velocities.");
        return result;
    }

    private static McpServerFeatures.SyncToolSpecification specification(
            String name,
            String description,
            String schema,
            NoteController controller,
            StructuredLogger logger,
            NoteOperation operation) {
        var tool = McpSchema.Tool.builder()
            .name(name)
            .description(description)
            .inputSchema(io.github.march7.bitwigmcp.mcp.McpJson.MAPPER, schema)
            .build();
        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, request) -> McpErrorHandler.executeWithErrorHandling(name, logger, () -> {
                Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                boolean launcher = launcherTarget(args, name);
                validateTargetFields(args, name, launcher);
                return operation.execute(args, launcher);
            });
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler(handler).build();
    }

    private static String noteSchema(String operationProperties, String required) {
        return """
            {
              "type": "object",
              "properties": {
                "clip_target": {"type": "string", "enum": ["selected", "launcher"], "description": "selected uses the user-selected launcher clip; launcher uses an explicit track and scene slot"},
                "track_index": {"type": "integer", "minimum": 0, "description": "Target track index for clip_target=launcher"},
                "track_name": {"type": "string", "description": "Target track name when track_index is omitted"},
                "instrument_name": {"type": "string", "description": "Device name used to resolve the target track"},
                "scene_index": {"type": "integer", "minimum": 0, "description": "Target launcher scene index"},
                "scene_name": {"type": "string", "description": "Target scene name when scene_index is omitted"},
                "channel": {"type": "integer", "minimum": 0, "maximum": 15, "default": 0, "description": "Zero-based MIDI channel"},
                "step_size_beats": {"type": "number", "exclusiveMinimum": 0.0, "default": 0.25, "description": "Beat duration of one clip-local step"},
            %s
              },
              "required": %s,
              "additionalProperties": false
            }""".formatted(operationProperties.stripTrailing(), required);
    }

    private static Map<String, Object> semanticSliceMap(ClipSliceInfo slice) {
        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("source", slice.source());
        if (slice.target() != null) {
            clip.put("target", slice.target().toMap());
        }
        clip.put("step_size_beats", slice.stepSizeBeats());
        clip.put("start_step", slice.range().startStep());
        clip.put("step_count", slice.range().stepCount());

        List<Map<String, Object>> notes = new ArrayList<>();
        for (NoteInfo note : slice.notes()) {
            if ("NoteOn".equals(note.state())) {
                notes.add(compactReadNoteMap(
                    notes.size(), note, slice.range(), slice.stepSizeBeats()));
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clip", clip);
        result.put("note_count", notes.size());
        result.put("notes", notes);
        return result;
    }

    private static Map<String, Object> compactReadNoteMap(
            int index, NoteInfo note, NoteRange range, double stepSizeBeats) {
        int step = range.startStep() + note.x();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("index", index);
        result.put("step", step);
        result.put("start_beats", step * stepSizeBeats);
        result.put("midi_note", note.midiNote());
        result.put("duration", note.duration());
        result.put("velocity", note.velocity());
        return result;
    }

    private static Map<String, Object> semanticMutationMap(
            NoteMutationResult mutation, NoteGridAddress address, double stepSizeBeats) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("action", mutation.action());
        if (mutation.target() != null) {
            result.put("target", mutation.target().toMap());
        }
        Map<String, Object> note = mutation.note() == null
            ? noteIdentityMap(address.step(), address.midiNote(), address.channel(), stepSizeBeats)
            : semanticNoteMap(mutation.note(), mutation.range(), stepSizeBeats);
        result.put("note", note);
        result.put("message", mutation.message());
        return result;
    }

    private static Map<String, Object> semanticNoteMap(
            NoteInfo note, NoteRange range, double stepSizeBeats) {
        int step = range.startStep() + note.x();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("step", step);
        result.put("start_beats", step * stepSizeBeats);
        for (Map.Entry<String, Object> entry : note.toMap().entrySet()) {
            if (!"x".equals(entry.getKey()) && !"y".equals(entry.getKey())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    private static Map<String, Object> noteIdentityMap(
            int step, int midiNote, int channel, double stepSizeBeats) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("step", step);
        result.put("start_beats", step * stepSizeBeats);
        result.put("midi_note", midiNote);
        result.put("channel", channel);
        return result;
    }

    private static NoteGridAddress noteAddress(Map<String, Object> args, String operation) {
        int step = ParameterValidator.validateStep(
            ParameterValidator.validateRequiredInteger(args, "step", operation), "step", operation);
        int midiNote = ParameterValidator.validateMidiNote(
            ParameterValidator.validateRequiredInteger(args, "midi_note", operation), "midi_note", operation);
        int channel = channel(args, operation);
        int pageStart = cursorPageStart(step);
        return new NoteGridAddress(
            step,
            midiNote,
            channel,
            new NoteRange(pageStart, NOTE_GRID_WIDTH, 0, MIDI_KEY_COUNT, channel),
            step - pageStart,
            midiNote
        );
    }

    private static int cursorPageStart(int step) {
        return (step / NOTE_GRID_WIDTH) * NOTE_GRID_WIDTH;
    }

    private static boolean launcherTarget(Map<String, Object> args, String operation) {
        String target = ParameterValidator.validateRequiredString(args, "clip_target", operation);
        return switch (target) {
            case "launcher" -> true;
            case "selected" -> false;
            default -> throw invalid(operation, "clip_target must be selected or launcher");
        };
    }

    private static void validateTargetFields(Map<String, Object> args, String operation, boolean launcher) {
        boolean hasTrack = args.get("track_index") != null
            || nonBlank(args.get("track_name")) || nonBlank(args.get("instrument_name"));
        boolean hasScene = args.get("scene_index") != null || nonBlank(args.get("scene_name"));
        if (launcher && (!hasTrack || !hasScene)) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "clip_target=launcher requires one track identifier and one scene identifier"
            );
        }
        if (!launcher && (hasTrack || hasScene)) {
            throw invalid(operation, "clip_target=selected cannot be combined with track or scene identifiers");
        }
    }

    private static boolean nonBlank(Object value) {
        return value instanceof String text && !text.trim().isEmpty();
    }

    private static NoteClipTarget parseTarget(Map<String, Object> args, String operation) {
        return new NoteClipTarget(
            optionalInteger(args, "track_index", operation),
            optionalString(args, "track_name", operation),
            optionalString(args, "instrument_name", operation),
            optionalInteger(args, "scene_index", operation),
            optionalString(args, "scene_name", operation)
        );
    }

    private static int channel(Map<String, Object> args, String operation) {
        Integer value = optionalInteger(args, "channel", operation);
        return ParameterValidator.validateMidiChannel(value == null ? 0 : value, operation);
    }

    private static double stepSize(Map<String, Object> args, String operation) {
        Object value = args.get("step_size_beats");
        if (value == null) {
            return DEFAULT_STEP_SIZE_BEATS;
        }
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE, operation, "step_size_beats must be a number");
        }
        return ParameterValidator.validatePositiveDuration(
            number.doubleValue(), "step_size_beats", operation);
    }

    private static int optionalStep(
            Map<String, Object> args, String name, int defaultValue, String operation) {
        Integer value = optionalInteger(args, name, operation);
        return ParameterValidator.validateStep(value == null ? defaultValue : value, name, operation);
    }

    private static int optionalPositiveInteger(
            Map<String, Object> args, String name, int defaultValue, String operation) {
        Integer value = optionalInteger(args, name, operation);
        return ParameterValidator.validatePositiveCount(value == null ? defaultValue : value, name, operation);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> attributes(Map<String, Object> args, String operation) {
        Object value = ParameterValidator.validateRequired(args, "attributes", operation);
        if (!(value instanceof Map<?, ?> map)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE, operation, "attributes must be an object");
        }
        return new LinkedHashMap<>((Map<String, Object>) map);
    }

    @SuppressWarnings("unchecked")
    private static List<SemanticVelocityUpdate> semanticVelocityUpdates(
            Map<String, Object> args, String operation) {
        Object value = ParameterValidator.validateRequired(args, "updates", operation);
        if (!(value instanceof List<?> items) || items.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE, operation, "updates must be a non-empty array");
        }
        List<SemanticVelocityUpdate> updates = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> map)) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER_TYPE, operation, "each update must be an object");
            }
            Map<String, Object> update = (Map<String, Object>) map;
            int step = ParameterValidator.validateStep(
                ParameterValidator.validateRequiredInteger(update, "step", operation), "step", operation);
            int midiNote = ParameterValidator.validateMidiNote(
                ParameterValidator.validateRequiredInteger(update, "midi_note", operation), "midi_note", operation);
            double velocity = ParameterValidator.validateNormalizedValue(
                ParameterValidator.validateRequiredDouble(update, "velocity", operation), "velocity", operation);
            updates.add(new SemanticVelocityUpdate(step, midiNote, velocity));
        }
        return updates;
    }

    private static Integer optionalInteger(Map<String, Object> args, String name, String operation) {
        Object value = args.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE, operation, name + " must be an integer");
        }
        return number.intValue();
    }

    private static String optionalString(Map<String, Object> args, String name, String operation) {
        Object value = args.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE, operation, name + " must be a string");
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private record NoteGridAddress(
        int step,
        int midiNote,
        int channel,
        NoteRange range,
        int x,
        int y
    ) {}

    private record SemanticVelocityUpdate(int step, int midiNote, double velocity) {}

    @FunctionalInterface
    private interface NoteOperation {
        Map<String, Object> execute(Map<String, Object> args, boolean launcher);
    }
}
