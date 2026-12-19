package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.api.Color;
import com.bitwig.extension.controller.api.SceneBank;
import com.bitwig.extension.controller.api.ControllerHost;
import com.bitwig.extension.controller.api.Scene;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Facade for Bitwig Scene Bank operations (scene name lookup, color, etc).
 */
public class SceneBankFacade {
    private static final long SNAPSHOT_QUIET_PERIOD_MS = 75;
    private static final long SNAPSHOT_POLL_FALLBACK_MS = 100;

    private final ControllerHost host;
    private final SceneBank sceneBank;
    private final Logger logger;
    private final int capacity;
    private final Object stateMonitor = new Object();
    private long stateRevision;
    private volatile boolean itemCountObserved;
    private volatile int scrollPosition = Integer.MIN_VALUE;

    public SceneBankFacade(ControllerHost host, Logger logger, int capacity) {
        this.host = host;
        this.logger = logger;
        this.capacity = capacity;
        this.sceneBank = host.createSceneBank(capacity);
        sceneBank.itemCount().markInterested();
        sceneBank.itemCount().addValueObserver(ignored -> {
            itemCountObserved = true;
            signalStateChanged();
        });
        sceneBank.scrollPosition().markInterested();
        sceneBank.scrollPosition().addValueObserver(value -> {
            scrollPosition = value;
            signalStateChanged();
        });

        for (int i = 0; i < capacity; i++) {
            Scene scene = sceneBank.getItemAt(i);
            scene.name().markInterested();
            scene.exists().markInterested();
            scene.color().markInterested();
            scene.clipCount().markInterested();
            scene.sceneIndex().markInterested();
            scene.name().addValueObserver(ignored -> signalStateChanged());
            scene.exists().addValueObserver(ignored -> signalStateChanged());
            scene.clipCount().addValueObserver(ignored -> signalStateChanged());
            scene.sceneIndex().addValueObserver(ignored -> signalStateChanged());
        }
    }

    private void signalStateChanged() {
        synchronized (stateMonitor) {
            stateRevision++;
            stateMonitor.notifyAll();
        }
    }

    public int getSceneCount() {
        return Math.max(0, Math.min(sceneBank.itemCount().get(), capacity));
    }

    public String getSceneName(int index) {
        Scene scene = getScene(index);
        return scene == null ? null : scene.name().get();
    }

    /**
     * Finds the first scene index with the given name (case-sensitive).
     * Returns -1 if not found.
     */
    public int findSceneByName(String sceneName) {
        SceneSnapshot snapshot = awaitStableSnapshot(ignored -> true, 2000);
        if (snapshot == null) {
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                "findSceneByName",
                "Timed out waiting for a complete scene snapshot"
            );
        }
        for (SceneState scene : snapshot.scenes()) {
            if (sceneName.equals(scene.name())) {
                return scene.index();
            }
        }
        return -1;
    }

    public Scene getScene(int index) {
        if (index < 0) {
            return null;
        }
        for (int bankIndex = 0; bankIndex < capacity; bankIndex++) {
            Scene scene = sceneBank.getItemAt(bankIndex);
            if (scene.exists().get() && scene.sceneIndex().get() == index) {
                return scene;
            }
        }
        return null;
    }

    public Map<String, Object> getSceneInfo(int index) {
        Scene scene = getScene(index);
        if (scene == null || !scene.exists().get()) {
            return null;
        }

        Map<String, Object> sceneInfo = new LinkedHashMap<>();
        sceneInfo.put("index", scene.sceneIndex().get());
        sceneInfo.put("name", scene.name().get());
        sceneInfo.put("color", formatSceneColor(scene.color().get()));
        sceneInfo.put("clip_count", scene.clipCount().get());
        return sceneInfo;
    }

    /**
     * Gets all scenes in the project with their details.
     * Handles pagination across the full scene bank to return all scenes.
     *
     * @return A list of scene information maps
     */
    public List<Map<String, Object>> getAllScenesInfo() {
        logger.info("SceneBankFacade: Getting all scenes info");
        SceneSnapshot snapshot = awaitStableSnapshot(ignored -> true, 2000);
        if (snapshot == null) {
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                "getAllScenesInfo",
                "Timed out waiting for a complete scene snapshot"
            );
        }

        List<Map<String, Object>> scenesInfo = new ArrayList<>();
        for (SceneState scene : snapshot.scenes()) {
            scenesInfo.add(scene.toMap());
        }
        logger.info("SceneBankFacade: Retrieved " + scenesInfo.size() + " scenes");
        return scenesInfo;
    }

    public SceneSnapshot awaitStableSnapshot(
            Predicate<SceneSnapshot> condition, long timeoutMs) {
        return awaitStableSnapshot(condition, timeoutMs, -1);
    }

    public SceneSnapshot awaitStableSnapshot(
            Predicate<SceneSnapshot> condition, long timeoutMs, long minimumRevisionExclusive) {
        host.scheduleTask(() -> sceneBank.scrollPosition().set(0), 0);

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        SceneSnapshot candidate = null;
        long candidateSince = 0;

        while (System.nanoTime() < deadline) {
            SceneSnapshot current = captureSnapshot();
            long now = System.nanoTime();
            long revision = revision();
            if (revision > minimumRevisionExclusive && current.complete() && condition.test(current)) {
                if (current.equals(candidate)) {
                    if (now - candidateSince >= TimeUnit.MILLISECONDS.toNanos(SNAPSHOT_QUIET_PERIOD_MS)) {
                        return current;
                    }
                } else {
                    candidate = current;
                    candidateSince = now;
                }
            } else {
                candidate = null;
            }

            long remainingMs = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - now));
            long waitMs = Math.min(remainingMs, SNAPSHOT_POLL_FALLBACK_MS);
            if (candidate != null) {
                long quietRemainingNanos = TimeUnit.MILLISECONDS.toNanos(SNAPSHOT_QUIET_PERIOD_MS)
                    - (now - candidateSince);
                waitMs = Math.min(waitMs, Math.max(1, TimeUnit.NANOSECONDS.toMillis(quietRemainingNanos)));
            }

            synchronized (stateMonitor) {
                long revisionBeforeWait = stateRevision;
                try {
                    stateMonitor.wait(waitMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
                if (revisionBeforeWait != stateRevision) {
                    candidateSince = System.nanoTime();
                }
            }
        }
        return null;
    }

    public long revision() {
        synchronized (stateMonitor) {
            return stateRevision;
        }
    }

    private SceneSnapshot captureSnapshot() {
        int count = getSceneCount();
        Map<Integer, SceneState> scenesByIndex = new TreeMap<>();
        boolean duplicateIndex = false;

        for (int bankIndex = 0; bankIndex < capacity; bankIndex++) {
            Scene scene = sceneBank.getItemAt(bankIndex);
            if (!scene.exists().get()) {
                continue;
            }
            int sceneIndex = scene.sceneIndex().get();
            if (sceneIndex < 0 || sceneIndex >= count) {
                continue;
            }
            SceneState state = new SceneState(
                sceneIndex,
                scene.name().get(),
                formatSceneColor(scene.color().get()),
                scene.clipCount().get()
            );
            duplicateIndex |= scenesByIndex.put(sceneIndex, state) != null;
        }

        boolean complete = itemCountObserved
            && scrollPosition == 0
            && !duplicateIndex
            && scenesByIndex.size() == count;
        if (complete) {
            for (int sceneIndex = 0; sceneIndex < count; sceneIndex++) {
                if (!scenesByIndex.containsKey(sceneIndex)) {
                    complete = false;
                    break;
                }
            }
        }
        return new SceneSnapshot(count, List.copyOf(scenesByIndex.values()), complete);
    }

    public record SceneSnapshot(int count, List<SceneState> scenes, boolean complete) {
        public SceneState scene(int index) {
            return scenes.stream().filter(scene -> scene.index() == index).findFirst().orElse(null);
        }
    }

    public record SceneState(int index, String name, String color, int clipCount) {
        public Map<String, Object> toMap() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("index", index);
            result.put("name", name);
            result.put("color", color);
            result.put("clip_count", clipCount);
            return result;
        }
    }

    /**
     * Formats a Color object into an RGB string format, or returns null if color is not available.
     *
     * @param color The Color object from Bitwig API
     * @return RGB string in format "rgb(r,g,b)" or null if color not available
     */
    private String formatSceneColor(Color color) {
        try {
            if (color == null) {
                return null;
            }

            // Get color values with fallback to default gray if API calls fail
            double red = 0.5;   // Default gray
            double green = 0.5;
            double blue = 0.5;

            try {
                red = color.getRed();
                green = color.getGreen();
                blue = color.getBlue();
            } catch (Exception e) {
                // Use defaults if color API calls fail
                logger.info("SceneBankFacade: Using default color values due to API access issue");
            }

            return String.format("rgb(%d,%d,%d)",
                (int) (red * 255),
                (int) (green * 255),
                (int) (blue * 255));

        } catch (Exception e) {
            logger.warn("SceneBankFacade: Error formatting scene color: " + e.getMessage());
            return null;
        }
    }
}
