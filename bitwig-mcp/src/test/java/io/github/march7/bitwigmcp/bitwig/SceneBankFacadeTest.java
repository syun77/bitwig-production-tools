package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.callback.IntegerValueChangedCallback;
import com.bitwig.extension.controller.api.BooleanValue;
import com.bitwig.extension.controller.api.ControllerHost;
import com.bitwig.extension.controller.api.IntegerValue;
import com.bitwig.extension.controller.api.Scene;
import com.bitwig.extension.controller.api.SceneBank;
import com.bitwig.extension.controller.api.SettableColorValue;
import com.bitwig.extension.controller.api.SettableIntegerValue;
import com.bitwig.extension.controller.api.SettableStringValue;
import io.github.march7.bitwigmcp.common.Logger;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SceneBankFacadeTest {
    @Test
    void stableSnapshotUsesAbsoluteSceneIndicesInsteadOfBankOffsets() {
        SceneFixture fixture = sceneFixture(2, 0, 1);

        SceneBankFacade.SceneSnapshot snapshot = fixture.facade().awaitStableSnapshot(
            ignored -> true,
            500
        );

        assertNotNull(snapshot);
        assertTrue(snapshot.complete());
        assertEquals(3, snapshot.count());
        assertEquals(List.of(0, 1, 2), snapshot.scenes().stream()
            .map(SceneBankFacade.SceneState::index)
            .toList());
        assertEquals("Scene 0", snapshot.scene(0).name());
        assertEquals("Scene 2", snapshot.scene(2).name());
        verify(fixture.scrollPosition()).set(0);
    }

    @Test
    void stableSnapshotRejectsDuplicateAbsoluteSceneIndices() {
        SceneFixture fixture = sceneFixture(0, 0, 2);

        SceneBankFacade.SceneSnapshot snapshot = fixture.facade().awaitStableSnapshot(
            ignored -> true,
            125
        );

        assertNull(snapshot);
    }

    private static SceneFixture sceneFixture(int... absoluteIndices) {
        ControllerHost host = mock(ControllerHost.class);
        SceneBank sceneBank = mock(SceneBank.class);
        IntegerValue itemCount = mock(IntegerValue.class);
        SettableIntegerValue scrollPosition = mock(SettableIntegerValue.class);
        AtomicReference<IntegerValueChangedCallback> itemCountObserver = new AtomicReference<>();
        AtomicReference<IntegerValueChangedCallback> scrollPositionObserver = new AtomicReference<>();

        when(host.createSceneBank(absoluteIndices.length)).thenReturn(sceneBank);
        when(sceneBank.itemCount()).thenReturn(itemCount);
        when(sceneBank.scrollPosition()).thenReturn(scrollPosition);
        when(itemCount.get()).thenReturn(absoluteIndices.length);
        doAnswer(invocation -> {
            itemCountObserver.set(invocation.getArgument(0));
            return null;
        }).when(itemCount).addValueObserver(any(IntegerValueChangedCallback.class));
        doAnswer(invocation -> {
            scrollPositionObserver.set(invocation.getArgument(0));
            return null;
        }).when(scrollPosition).addValueObserver(any(IntegerValueChangedCallback.class));
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(host).scheduleTask(any(Runnable.class), anyLong());

        for (int bankIndex = 0; bankIndex < absoluteIndices.length; bankIndex++) {
            Scene scene = scene(absoluteIndices[bankIndex]);
            when(sceneBank.getItemAt(bankIndex)).thenReturn(scene);
        }

        SceneBankFacade facade = new SceneBankFacade(
            host,
            new Logger(host),
            absoluteIndices.length
        );
        itemCountObserver.get().valueChanged(absoluteIndices.length);
        scrollPositionObserver.get().valueChanged(0);
        return new SceneFixture(facade, scrollPosition);
    }

    private static Scene scene(int absoluteIndex) {
        Scene scene = mock(Scene.class);
        BooleanValue exists = mock(BooleanValue.class);
        IntegerValue sceneIndex = mock(IntegerValue.class);
        IntegerValue clipCount = mock(IntegerValue.class);
        SettableStringValue name = mock(SettableStringValue.class);
        SettableColorValue color = mock(SettableColorValue.class);

        when(scene.exists()).thenReturn(exists);
        when(scene.sceneIndex()).thenReturn(sceneIndex);
        when(scene.clipCount()).thenReturn(clipCount);
        when(scene.name()).thenReturn(name);
        when(scene.color()).thenReturn(color);
        when(exists.get()).thenReturn(true);
        when(sceneIndex.get()).thenReturn(absoluteIndex);
        when(clipCount.get()).thenReturn(absoluteIndex + 1);
        when(name.get()).thenReturn("Scene " + absoluteIndex);
        when(color.get()).thenReturn(null);
        return scene;
    }

    private record SceneFixture(
        SceneBankFacade facade,
        SettableIntegerValue scrollPosition
    ) {}
}
