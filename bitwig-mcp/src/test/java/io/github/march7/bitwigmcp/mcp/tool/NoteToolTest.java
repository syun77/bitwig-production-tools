package io.github.march7.bitwigmcp.mcp.tool;

import com.bitwig.extension.controller.api.ControllerHost;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.ClipSliceInfo;
import io.github.march7.bitwigmcp.common.data.NoteBatchMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.data.NoteInfo;
import io.github.march7.bitwigmcp.common.data.NoteMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteRange;
import io.github.march7.bitwigmcp.common.data.NoteVelocityUpdate;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.features.NoteController;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NoteToolTest {
    @Test
    void addMapsAbsoluteStepToCursorPageAndKeepsMidiPitch() {
        NoteController controller = mock(NoteController.class);
        when(controller.addLauncherClipNote(
                any(), any(), anyDouble(), anyInt(), anyInt(), anyDouble(), anyDouble()))
            .thenAnswer(invocation -> new NoteMutationResult(
                "note_added",
                invocation.getArgument(0),
                invocation.getArgument(1),
                null,
                "Added note."
            ));
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("clip_target", "launcher");
        arguments.put("track_index", 5);
        arguments.put("scene_index", 7);
        arguments.put("step", 130);
        arguments.put("midi_note", 64);
        arguments.put("channel", 3);
        arguments.put("velocity", 0.6);
        arguments.put("duration", 0.5);

        McpSchema.CallToolResult result = NoteTool.addSpecification(controller, logger())
            .callHandler()
            .apply(null, new McpSchema.CallToolRequest("note_add", arguments, null));

        ArgumentCaptor<NoteClipTarget> targetCaptor = ArgumentCaptor.forClass(NoteClipTarget.class);
        ArgumentCaptor<NoteRange> rangeCaptor = ArgumentCaptor.forClass(NoteRange.class);
        verify(controller).addLauncherClipNote(
            targetCaptor.capture(), rangeCaptor.capture(),
            org.mockito.ArgumentMatchers.eq(0.25),
            org.mockito.ArgumentMatchers.eq(2),
            org.mockito.ArgumentMatchers.eq(64),
            org.mockito.ArgumentMatchers.eq(0.6),
            org.mockito.ArgumentMatchers.eq(0.5)
        );

        assertFalse(result.isError());
        assertEquals(5, targetCaptor.getValue().trackIndex());
        assertEquals(7, targetCaptor.getValue().sceneIndex());
        assertEquals(new NoteRange(128, 128, 0, 128, 3), rangeCaptor.getValue());
        String json = responseJson(result);
        assertTrue(json.contains("\"step\":130"));
        assertTrue(json.contains("\"midi_note\":64"));
        assertFalse(json.contains("\"x\":"));
        assertFalse(json.contains("\"y\":"));
    }

    @Test
    void readReturnsAbsoluteStepAndReportedMidiPitch() {
        NoteController controller = mock(NoteController.class);
        NoteRange range = new NoteRange(128, 16, 0, 128, 0);
        when(controller.readSelectedClipNotes(any(), anyDouble())).thenReturn(new ClipSliceInfo(
            "selected_launcher_clip",
            null,
            0.25,
            range,
            List.of(note(0, 2, 4, 64, 0.72))
        ));
        Map<String, Object> arguments = Map.of(
            "clip_target", "selected",
            "start_step", 128,
            "step_count", 16
        );

        McpSchema.CallToolResult result = NoteTool.readSpecification(controller, logger())
            .callHandler()
            .apply(null, new McpSchema.CallToolRequest("note_read", arguments, null));

        assertFalse(result.isError());
        String json = responseJson(result);
        assertTrue(json.contains("\"step\":130"));
        assertTrue(json.contains("\"start_beats\":32.5"));
        assertTrue(json.contains("\"midi_note\":64"));
        assertFalse(json.contains("\"x\":"));
        assertFalse(json.contains("\"y\":"));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void velocityUpdatesAreGroupedIntoOrderedCursorPages() {
        NoteController controller = mock(NoteController.class);
        when(controller.updateSelectedClipVelocities(any(), anyDouble(), anyList()))
            .thenAnswer(invocation -> {
                NoteRange range = invocation.getArgument(0);
                List<NoteVelocityUpdate> updates = invocation.getArgument(2);
                List<NoteInfo> notes = updates.stream()
                    .map(update -> note(
                        range.channel(),
                        update.x(),
                        update.y(),
                        update.y(),
                        update.velocity()
                    ))
                    .toList();
                return new NoteBatchMutationResult(
                    "note_velocities_updated", null, range, notes, "Updated notes."
                );
            });
        List<Map<String, Object>> updates = List.of(
            velocity(0, 60, 0.20),
            velocity(127, 62, 0.30),
            velocity(128, 64, 0.40),
            velocity(255, 65, 0.50),
            velocity(256, 67, 0.60)
        );
        Map<String, Object> arguments = Map.of(
            "clip_target", "selected",
            "updates", updates
        );

        McpSchema.CallToolResult result = NoteTool.velocitySpecification(controller, logger())
            .callHandler()
            .apply(null, new McpSchema.CallToolRequest("note_set_velocities", arguments, null));

        ArgumentCaptor<NoteRange> rangeCaptor = ArgumentCaptor.forClass(NoteRange.class);
        ArgumentCaptor<List<NoteVelocityUpdate>> updatesCaptor = ArgumentCaptor.forClass(List.class);
        verify(controller, org.mockito.Mockito.times(3)).updateSelectedClipVelocities(
            rangeCaptor.capture(),
            org.mockito.ArgumentMatchers.eq(0.25),
            updatesCaptor.capture()
        );
        assertEquals(List.of(0, 128, 256), rangeCaptor.getAllValues().stream()
            .map(NoteRange::startStep)
            .toList());
        assertEquals(List.of(0, 127), updatesCaptor.getAllValues().get(0).stream()
            .map(NoteVelocityUpdate::x)
            .toList());
        assertEquals(List.of(0, 127), updatesCaptor.getAllValues().get(1).stream()
            .map(NoteVelocityUpdate::x)
            .toList());
        assertEquals(List.of(0), updatesCaptor.getAllValues().get(2).stream()
            .map(NoteVelocityUpdate::x)
            .toList());
        assertFalse(result.isError());
        String json = responseJson(result);
        assertTrue(json.contains("\"updated_count\":5"));
        assertTrue(json.contains("\"step\":128"));
        assertTrue(json.contains("\"step\":256"));
        assertTrue(json.contains("\"midi_note\":67"));
    }

    @Test
    void selectedTargetRejectsSceneCoordinatesWithoutCallingBitwig() {
        NoteController controller = mock(NoteController.class);
        Map<String, Object> arguments = Map.of(
            "clip_target", "selected",
            "scene_index", 0,
            "start_step", 0,
            "step_count", 16
        );

        McpSchema.CallToolResult result = NoteTool.readSpecification(controller, logger())
            .callHandler()
            .apply(null, new McpSchema.CallToolRequest("note_read", arguments, null));

        assertTrue(result.isError());
        verify(controller, never()).readSelectedClipNotes(any(), anyDouble());
    }

    private static StructuredLogger logger() {
        ControllerHost host = mock(ControllerHost.class);
        return new StructuredLogger(new Logger(host), "NoteToolTest");
    }

    private static String responseJson(McpSchema.CallToolResult result) {
        return ((McpSchema.TextContent) result.content().getFirst()).text();
    }

    private static Map<String, Object> velocity(int step, int midiNote, double value) {
        return Map.of("step", step, "midi_note", midiNote, "velocity", value);
    }

    private static NoteInfo note(int channel, int x, int y, int midiNote, double velocity) {
        return new NoteInfo(
            channel,
            x,
            y,
            midiNote,
            "NoteOn",
            velocity,
            0.0,
            0.0,
            0.5,
            0.0,
            0.0,
            0.0,
            1.0,
            0.0,
            false,
            1.0,
            false,
            false,
            "Always",
            false,
            1,
            1,
            false,
            0,
            0.0,
            velocity,
            0.0,
            false
        );
    }
}
