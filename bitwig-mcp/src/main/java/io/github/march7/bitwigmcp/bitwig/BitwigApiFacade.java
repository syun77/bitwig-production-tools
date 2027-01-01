package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.api.Color;
import com.bitwig.extension.controller.api.*;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.data.AutomationRampResult;
import io.github.march7.bitwigmcp.common.data.ClipSliceInfo;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.data.LauncherNoteModulation;
import io.github.march7.bitwigmcp.common.data.NoteBatchMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteClipTarget;
import io.github.march7.bitwigmcp.common.data.NoteInfo;
import io.github.march7.bitwigmcp.common.data.NoteMutationResult;
import io.github.march7.bitwigmcp.common.data.NoteRange;
import io.github.march7.bitwigmcp.common.data.NoteVelocityUpdate;
import io.github.march7.bitwigmcp.common.data.ParameterInfo;
import io.github.march7.bitwigmcp.common.data.ParameterSetting;
import io.github.march7.bitwigmcp.common.data.TransportChange;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange;
import io.github.march7.bitwigmcp.common.data.ProjectObjectChange.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.error.BitwigMcpErrorHandler;
import io.github.march7.bitwigmcp.common.validation.ParameterValidator;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Facade for Bitwig API interactions.
 * This class abstracts the Bitwig API and provides simplified methods for common operations.
 */
@SuppressWarnings("deprecation")
public class BitwigApiFacade {

    /**
     * Constants used throughout the BitwigApiFacade.
     */
    private static final class Constants {
        public static final String DEFAULT_PROJECT_NAME = "Unknown Project";
        public static final String DEFAULT_BEAT_POSITION = "1.1.1:0";
        public static final String DEFAULT_COLOR = "rgb(128,128,128)";
        public static final String DEFAULT_TIME_STRING = "0:00.000";
        public static final int MAX_TRACKS = 128;
        public static final int MAX_SCENES = 128;
        public static final int MAX_DEVICES_PER_TRACK = 128;
        public static final int TICKS_PER_SIXTEENTH = 240;
        public static final int BEATS_PER_MEASURE = 4;
        public static final int SIXTEENTHS_PER_BEAT = 4;
        public static final int DEVICE_PARAMETER_COUNT = 8;
        public static final int PROJECT_PARAMETER_COUNT = 8;
        public static final int NOTE_GRID_WIDTH = 128;
        public static final int NOTE_GRID_HEIGHT = 128;
        public static final int LAUNCHER_CURSOR_SETTLE_DELAY_MS = 150;
        public static final int LAUNCHER_CURSOR_SETTLE_TIMEOUT_MS = 2000;
        public static final int LAUNCHER_SLOT_POLL_DELAY_MS = 25;
        public static final int LAUNCHER_SLOT_STATE_TIMEOUT_MS = 3000;
        public static final int SCENE_STATE_TIMEOUT_MS = 3000;
        public static final int BROWSER_RESULT_COUNT = 64;
        public static final int BROWSER_SETTLE_DELAY_MS = 250;
        public static final int BROWSER_SETTLE_TIMEOUT_MS = 3000;
        public static final int BROWSER_MAX_SCAN_PAGES = 128;

        private Constants() {} // Prevent instantiation
    }

    private final ControllerHost host;
    private final Transport transport;
    private final Parameter globalRootKey;
    private final Parameter globalScale;
    private final Application application;
    private final MasterTrack masterTrack;

    double productionPosition(String project,Double seek) {
        return onActiveProject(project,"render_batch",name->{
            if(synthWriteBlocked()) throw MixSession.invalid("Stop transport and automation writing first");
            double before=transport.getPosition().get();
            if(seek!=null) transport.setPosition(seek);
            return before;
        });
    }

    String productionSelection(String project,String restore) {
        return onActiveProject(project,"render_batch",name->{
            String id=cursorTrack.channelId().get();
            if(restore!=null && !restore.isBlank() && !restore.equals(id)) {
                for(int i=0;i<trackBank.getSizeOfBank();i++) {
                    Track track=trackBank.getItemAt(i);
                    if(restore.equals(track.channelId().get())) { track.selectInEditor(); break; }
                }
            }
            return id;
        });
    }

    void appendMaster(String project,java.util.UUID uuid) {
        onActiveProject(project,"master_chain_create",name->{
            if(synthWriteBlocked()) throw MixSession.invalid("Stop transport first");
            masterTrack.endOfDeviceChainInsertionPoint().insertBitwigDevice(uuid);
            return true;
        });
    }

    String productionAction(String project,String op) {
        return onActiveProject(project,op,name->{
            if(op.equals("arrangement_fit_view")) {
                application.zoomToFit();
                return "zoom_to_fit_requested";
            }
            for(var action:application.getActions()) {
                String id=action.getId().replaceAll("[^a-zA-Z]","").toLowerCase(java.util.Locale.ROOT);
                if(java.util.Set.of("rescanplugins","rescanallplugins","rescanpluginlocations").contains(id)) {
                    action.invoke();
                    return action.getId();
                }
            }
            return "host_rescan_unavailable";
        });
    }
    private final Logger logger;
    private final CursorDevice cursorDevice;
    private final InsertionPoint cursorChainStart;
    private final InsertionPoint cursorChainEnd;
    private static final UUID FM4_ID = UUID.fromString("7a0a94df-3aa4-4bb5-8e24-2511999871ad");
    private final RemoteControlsPage deviceParameterBank;
    private final TrackBank trackBank;
    private final SceneBankFacade sceneBankFacade;
    private final Object sceneOperationLock = new Object();
    private final CursorTrack cursorTrack;
    private final CursorTrack targetedClipCursorTrack;
    private final PinnableCursorClip targetedLauncherCursorClip;
    private final CursorTrack targetedDeviceCursorTrack;
    private final PinnableCursorDevice targetedDeviceCursor;
    private final RemoteControlsPage targetedDeviceParameterBank;
    private final ModulationSourceBank targetedModulationSources;
    private final BitwigDrumPads targetedDrumPads;
    private final TunerOutput targetedTunerOutput;
    private static final UUID TUNER_ID = UUID.fromString("e0ec7fdd-8b04-468b-8ebe-d320495957dc");
    private static final UUID SAMPLER_ID = UUID.fromString("468bc14b-b2e7-45a1-9666-e83117fe404e");
    private static final UUID TOOL_ID = UUID.fromString("e67b9c56-838d-4fba-8e3e-ae4e02cccbcb");
    private final BrowserPanel browserPanel;
    private final BrowserSourceList browserPanelSources;
    private final BrowserFilterBank browserPanelFilters;
    private final List<BrowserFilterItemBank> browserPanelFilterItems = new ArrayList<>();
    private final BrowserResultsItemBank browserPanelResults;
    private final HardwareActionBindable clearBrowserPanelFilters;
    private final PopupBrowser popupBrowser;
    private final List<BrowserFilterItem> popupWildcards;
    private final BrowserResultsItemBank popupResults;
    private final Map<String, BrowserFilterItemBank> popupFilters;
    private final CursorTrack browserCursorTrack;
    private final RemoteControlsPage projectParameterBank;
    private final SelectedPresetTarget presetTarget;
    private final List<DeviceBank> trackDeviceBanks;
    private final Project project;
    private final Browser deviceBrowser;
    private final DeviceBrowsingSession deviceBrowsingSession;
    private final PresetBrowsingSession presetBrowsingSession;
    private final BrowserResultsItemBank deviceBrowserResults;
    private final BrowserResultsItemBank presetBrowserResults;
    private final MidiCopy midiCopy;
    private final Clip selectedLauncherCursorClip;

    /**
     * Creates a new BitwigApiFacade instance.
     *
     * @param host   The Bitwig ControllerHost
     * @param logger The logger for logging operations
     */
    public BitwigApiFacade(ControllerHost host, Logger logger, boolean betaApi) {
        this.host = host;
        this.transport = host.createTransport();
        transport.arrangerLoopStart().markInterested();
        transport.arrangerLoopDuration().markInterested();
        transport.isPunchInEnabled().markInterested();
        transport.isPunchOutEnabled().markInterested();
        this.application = host.createApplication();
        application.canUndo().markInterested();
        application.canRedo().markInterested();
        this.project = host.getProject();
        this.logger = logger;
        this.globalRootKey = observeScaleParameter(transport.rootKey());
        this.globalScale = observeScaleParameter(transport.scale());

        // Mark transport properties as interested for status queries
        transport.isPlaying().markInterested();
        transport.isArrangerRecordEnabled().markInterested();
        transport.isArrangerLoopEnabled().markInterested();
        transport.isMetronomeEnabled().markInterested();
        transport.automationWriteMode().markInterested();
        transport.isArrangerAutomationWriteEnabled().markInterested();
        transport.isClipLauncherAutomationWriteEnabled().markInterested();
        transport.tempo().markInterested();
        transport.tempo().value().markInterested();
        transport.timeSignature().markInterested();
        transport.getPosition().markInterested();
        transport.playPositionInSeconds().markInterested();

        // Mark application properties as interested for status queries
        application.projectName().markInterested();
        application.hasActiveEngine().markInterested();

        // Initialize device control - use CursorTrack.createCursorDevice() instead of deprecated host.createCursorDevice()
        this.cursorTrack = host.createCursorTrack(0, 0);
        cursorTrack.channelId().markInterested();
        cursorTrack.addVuMeterObserver(128, 0, false, value -> {
            if (auditionChannel != null && auditionChannel.equals(cursorTrack.channelId().get()))
                auditionPeak = Math.max(auditionPeak, value);
        });
        this.presetTarget = new SelectedPresetTarget(cursorTrack);
        this.cursorDevice = cursorTrack.createCursorDevice();
        CursorDevice insertionCursor = cursorTrack.createCursorDevice("bitwig-mcp-insertion-device",
            "Bitwig MCP Insertion Device", 0, CursorDeviceFollowMode.FOLLOW_SELECTION);
        var insertionChain = insertionCursor.deviceChain();
        this.cursorChainStart = insertionChain.startOfDeviceChainInsertionPoint();
        this.cursorChainEnd = insertionChain.endOfDeviceChainInsertionPoint();
        this.deviceParameterBank = cursorDevice.createCursorRemoteControlsPage(Constants.DEVICE_PARAMETER_COUNT);
        this.targetedClipCursorTrack = host.createCursorTrack(
            "bitwig-mcp-target-clip-track",
            "Bitwig MCP Target Clip Track",
            0,
            Constants.MAX_SCENES,
            false
        );
        this.targetedLauncherCursorClip = targetedClipCursorTrack.createLauncherCursorClip(
            "bitwig-mcp-target-launcher-clip",
            "Bitwig MCP Target Launcher Clip",
            Constants.NOTE_GRID_WIDTH,
            Constants.NOTE_GRID_HEIGHT
        );

        this.targetedDeviceCursorTrack = host.createCursorTrack(
            "bitwig-mcp-target-device-track",
            "Bitwig MCP Target Device Track",
            0,
            0,
            false
        );
        this.targetedDeviceCursor = targetedDeviceCursorTrack.createCursorDevice(
            "bitwig-mcp-target-device",
            "Bitwig MCP Target Device",
            0,
            CursorDeviceFollowMode.FIRST_DEVICE
        );
        this.targetedDeviceParameterBank = targetedDeviceCursor.createCursorRemoteControlsPage(
            Constants.DEVICE_PARAMETER_COUNT
        );
        ((CursorRemoteControlsPage) targetedDeviceParameterBank).pageCount().markInterested();

        this.targetedDrumPads = new BitwigDrumPads(targetedDeviceCursor);
        this.targetedModulationSources = targetedDeviceCursor.createModulationSourceBank(128);
        targetedModulationSources.itemCount().markInterested();
        for (int index = 0; index < targetedModulationSources.getSizeOfBank(); index++) {
            ModulationSource source = targetedModulationSources.getItemAt(index);
            source.exists().markInterested();
            source.name().markInterested();
            source.isMapped().markInterested();
            source.outputValue().markInterested();
        }
        this.targetedTunerOutput = targetedDeviceCursor.createSpecificBitwigDevice(TUNER_ID).createTunerOutput();
        targetedTunerOutput.exists().markInterested();
        targetedTunerOutput.pitchHz().markInterested();
        targetedTunerOutput.pitchSemitones().markInterested();
        targetedTunerOutput.detectedNote().markInterested();
        targetedTunerOutput.errorCents().markInterested();
        targetedTunerOutput.confidence().markInterested();

        this.browserCursorTrack = host.createCursorTrack(
            "bitwig-mcp-browser-track",
            "Bitwig MCP Browser Track",
            0,
            0,
            false
        );
        // Bitwig 6.2 Beta 3 gates the side browser separately from the popup browser.
        if (betaApi) {
            this.browserPanel = host.createBrowserPanel();
            browserPanel.exists().markInterested();
            browserPanel.searchText().markInterested();
            browserPanel.selectedSourceName().markInterested();
            browserPanel.filterSummary().markInterested();
            this.browserPanelSources = browserPanel.allSources();
            browserPanelSources.names().markInterested();
            browserPanelSources.selectedIndex().markInterested();
            this.clearBrowserPanelFilters = browserPanel.clearAllFiltersAction();
            this.browserPanelFilters = browserPanel.createFilterBank(12);
            for (int i = 0; i < browserPanelFilters.getSizeOfBank(); i++) {
                BrowserFilterColumn column = browserPanelFilters.getItemAt(i);
                column.exists().markInterested();
                column.name().markInterested();
                column.filterSummary().markInterested();
                browserPanelFilterItems.add(observeBrowserFilter(column, Constants.BROWSER_RESULT_COUNT));
            }
            this.browserPanelResults = browserPanel.resultsColumn().createItemBank(Constants.BROWSER_RESULT_COUNT);
            browserPanel.resultsColumn().entryCount().markInterested();
            browserPanelResults.scrollPosition().markInterested();
            markBrowserResultsInterested(browserPanelResults);
        } else {
            browserPanel = null;
            browserPanelSources = null;
            browserPanelFilters = null;
            browserPanelResults = null;
            clearBrowserPanelFilters = null;
        }

        this.popupBrowser = host.createPopupBrowser();
        popupBrowser.exists().markInterested();
        popupWildcards = List.of(popupBrowser.categoryColumn().getWildcardItem(),
            popupBrowser.creatorColumn().getWildcardItem(), popupBrowser.tagColumn().getWildcardItem());
        this.popupResults = popupBrowser.resultsColumn().createItemBank(Constants.BROWSER_RESULT_COUNT);
        popupResults.scrollPosition().markInterested();
        popupResults.canScrollForwards().markInterested();
        markBrowserResultsInterested(popupResults);
        this.popupFilters = Map.of(
            "category", observeBrowserFilter(popupBrowser.categoryColumn(), 128),
            "creator", observeBrowserFilter(popupBrowser.creatorColumn(), 128),
            "tag", observeBrowserFilter(popupBrowser.tagColumn(), 128));
        this.deviceBrowser = browserCursorTrack.createDeviceBrowser(
            Constants.BROWSER_RESULT_COUNT,
            Constants.BROWSER_RESULT_COUNT
        );
        this.deviceBrowsingSession = deviceBrowser.getDeviceSession();
        this.presetBrowsingSession = deviceBrowser.getPresetSession();
        this.deviceBrowserResults = deviceBrowsingSession.getResults().createItemBank(Constants.BROWSER_RESULT_COUNT);
        this.presetBrowserResults = presetBrowsingSession.getResults().createItemBank(Constants.BROWSER_RESULT_COUNT);

        // Initialize project parameter access via MasterTrack (project parameters)
        masterTrack = host.createMasterTrack(0);
        this.projectParameterBank = masterTrack.createCursorRemoteControlsPage(Constants.PROJECT_PARAMETER_COUNT);

        // Initialize track bank for clip launching (support up to 128 tracks and 128 scenes for full functionality)
        this.trackBank = host.createTrackBank(Constants.MAX_TRACKS, 0, Constants.MAX_SCENES);
        this.trackBank.itemCount().markInterested();
        this.sceneBankFacade = new SceneBankFacade(host, logger, Constants.MAX_SCENES); // Support up to 128 scenes for full functionality
        this.midiCopy = new MidiCopy(host);
        this.selectedLauncherCursorClip = host.createLauncherCursorClip(
            Constants.NOTE_GRID_WIDTH,
            Constants.NOTE_GRID_HEIGHT
        );

        // Initialize device banks for each track to enable device enumeration
        this.trackDeviceBanks = new ArrayList<>();
        for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
            Track track = trackBank.getItemAt(i);
            DeviceBank deviceBank = track.createDeviceBank(Constants.MAX_DEVICES_PER_TRACK);
            trackDeviceBanks.add(deviceBank);
        }

        // Mark interest in device properties to enable value access
        cursorDevice.exists().markInterested();
        cursorDevice.name().markInterested();
        cursorDevice.isEnabled().markInterested();
        cursorDevice.deviceType().markInterested();

        // Mark interest in all device parameter properties to enable value access
        for (int i = 0; i < deviceParameterBank.getParameterCount(); i++) {
            RemoteControl parameter = deviceParameterBank.getParameter(i);
            parameter.exists().markInterested();
            parameter.name().markInterested();
            parameter.value().markInterested();
            parameter.displayedValue().markInterested();
        }

        targetedDeviceCursor.hasResource().markInterested();
        targetedDeviceCursor.sampleName().markInterested();
        targetedDeviceCursor.exists().markInterested();
        targetedDeviceCursor.name().markInterested();
        targetedDeviceCursor.position().markInterested();
        for (int i = 0; i < targetedDeviceParameterBank.getParameterCount(); i++) {
            RemoteControl parameter = targetedDeviceParameterBank.getParameter(i);
            parameter.exists().markInterested();
            parameter.name().markInterested();
            parameter.value().markInterested();
            parameter.displayedValue().markInterested();
        }

        targetedLauncherCursorClip.exists().markInterested();
        targetedLauncherCursorClip.clipLauncherSlot().sceneIndex().markInterested();

        // Mark interest in project parameters to enable value access
        for (int i = 0; i < projectParameterBank.getParameterCount(); i++) {
            RemoteControl parameter = projectParameterBank.getParameter(i);
            parameter.exists().markInterested();
            parameter.name().markInterested();
            parameter.value().markInterested();
            parameter.displayedValue().markInterested();
        }

        // Mark interest in cursor track properties for selected track details
        cursorTrack.exists().markInterested();
        cursorTrack.name().markInterested();
        cursorTrack.trackType().markInterested();
        cursorTrack.isGroup().markInterested();
        cursorTrack.mute().markInterested();
        cursorTrack.solo().markInterested();
        cursorTrack.arm().markInterested();
        cursorTrack.position().markInterested();
        cursorTrack.isMonitoring().markInterested();
        cursorTrack.monitorMode().markInterested();
        cursorTrack.volume().value().markInterested();
        cursorTrack.volume().displayedValue().markInterested();
        cursorTrack.pan().value().markInterested();
        cursorTrack.pan().displayedValue().markInterested();
        browserCursorTrack.exists().markInterested();

        // Mark interest in browser result values for instrument search/load.
        deviceBrowser.exists().markInterested();
        deviceBrowsingSession.hitCount().markInterested();
        presetBrowsingSession.hitCount().markInterested();
        markBrowserResultsInterested(deviceBrowserResults);
        markBrowserResultsInterested(presetBrowserResults);

        // Mark interest in track properties for clip launching and track listing
        for (int trackIndex = 0; trackIndex < trackBank.getSizeOfBank(); trackIndex++) {
            Track track = trackBank.getItemAt(trackIndex);
            track.name().markInterested();
            track.channelId().markInterested();
            track.position().markInterested();
            track.exists().markInterested();
            track.trackType().markInterested();
            track.isGroup().markInterested();
            track.isActivated().markInterested();
            track.color().markInterested();

            // Mark interest in device properties for this track
            DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
            for (int deviceIndex = 0; deviceIndex < deviceBank.getSizeOfBank(); deviceIndex++) {
                Device device = deviceBank.getItemAt(deviceIndex);
                device.exists().markInterested();
                device.name().markInterested();
                device.isEnabled().markInterested();
                device.deviceType().markInterested();
            }

            // Mark interest in commonly used channel controls
            track.mute().markInterested();
            track.solo().markInterested();
            track.arm().markInterested();
            track.volume().value().markInterested();
            track.volume().displayedValue().markInterested();
            track.pan().value().markInterested();
            track.pan().displayedValue().markInterested();
            track.isMonitoring().markInterested();
            track.monitorMode().markInterested();

            // Mark interest in send properties - only if send bank exists and has sends
            try {
                SendBank sendBank = track.sendBank();
                int sendBankSize = sendBank.getSizeOfBank();
                if (sendBankSize > 0) {
                    for (int sendIndex = 0; sendIndex < sendBankSize; sendIndex++) {
                        Send send = sendBank.getItemAt(sendIndex);
                        send.name().markInterested();
                        send.value().markInterested();
                        send.displayedValue().markInterested();
                        send.isEnabled().markInterested();
                    }
                }
            } catch (Exception e) {
                // Some tracks may not have send banks (e.g., master track)
            }

            track.isLauncherActive().markInterested();
            track.isQueuedForReturnToArrangement().markInterested();
            ClipLauncherSlotBank trackSlots = track.clipLauncherSlotBank();
            for (int slotIndex = 0; slotIndex < trackSlots.getSizeOfBank(); slotIndex++) {
                ClipLauncherSlot slot = trackSlots.getItemAt(slotIndex);
                slot.hasContent().markInterested();
                slot.isPlaying().markInterested();
                slot.isRecording().markInterested();
                slot.isPlaybackQueued().markInterested();
                slot.isRecordingQueued().markInterested();
                slot.isStopQueued().markInterested();
                slot.color().markInterested();
                slot.name().markInterested();
            }
        }
    }

    // ========================================
    // Helper Methods
    // ========================================

    /**
     * Finds a track by name using case-sensitive matching.
     *
     * @param trackName The name of the track to find
     * @return Optional containing the track if found, empty otherwise
     */
    private Optional<Track> findTrackByName(String trackName) {
        if (trackName == null || trackName.trim().isEmpty()) {
            return Optional.empty();
        }

        for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
            Track track = trackBank.getItemAt(i);
            if (track.exists().get() && trackName.equals(track.name().get())) {
                return Optional.of(track);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a track by index.
     *
     * @param index The index of the track to find
     * @return Optional containing the track if found and exists, empty otherwise
     */
    private Optional<Track> findTrackByIndex(int index) {
        if (index < 0 || index >= trackBank.getSizeOfBank()) {
            return Optional.empty();
        }

        Track track = trackBank.getItemAt(index);
        return track.exists().get() ? Optional.of(track) : Optional.empty();
    }

    /**
     * Gets the index of a track by name.
     *
     * @param trackName The name of the track
     * @return The track index, or -1 if not found
     */
    private int getTrackIndexByName(String trackName) {
        if (trackName == null || trackName.trim().isEmpty()) {
            return -1;
        }

        for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
            Track track = trackBank.getItemAt(i);
            if (track.exists().get() && trackName.equals(track.name().get())) {
                return i;
            }
        }
        return -1;
    }

    private void markBrowserResultsInterested(BrowserResultsItemBank results) {
        for (int i = 0; i < results.getSizeOfBank(); i++) {
            BrowserResultsItem item = results.getItemAt(i);
            item.exists().markInterested();
            item.name().markInterested();
            item.isSelected().markInterested();
        }
    }

    private <T> T runAfterLauncherCursorPrepared(
            String operation, NoteRange range, double stepSizeBeats, Function<Clip, T> action) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();

        host.scheduleTask(() -> {
            try {
                Clip clip = prepareLauncherCursorClip(selectedLauncherCursorClip, range, stepSizeBeats, operation);
                host.scheduleTask(() -> {
                    try {
                        result.set(action.apply(clip));
                    } catch (RuntimeException e) {
                        failure.set(e);
                    } finally {
                        latch.countDown();
                    }
                }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
            } catch (RuntimeException e) {
                failure.set(e);
                latch.countDown();
            }
        }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);

        try {
            if (!latch.await(Constants.LAUNCHER_CURSOR_SETTLE_TIMEOUT_MS * 2L, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out waiting for Bitwig launcher cursor clip to update"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while waiting for Bitwig launcher cursor clip to update",
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }

        return result.get();
    }

    private synchronized <T> T runOnTargetedLauncherClip(
            ResolvedLauncherClip resolved,
            String operation,
            NoteRange range,
            double stepSizeBeats,
            Function<Clip, T> action) {
        int clipOrdinal = 0;
        ClipLauncherSlotBank slotBank = resolved.track().clipLauncherSlotBank();
        for (int sceneIndex = 0; sceneIndex < resolved.sceneIndex(); sceneIndex++) {
            if (slotBank.getItemAt(sceneIndex).hasContent().get()) {
                clipOrdinal++;
            }
        }

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        int targetOrdinal = clipOrdinal;

        host.scheduleTask(() -> {
            try {
                targetedClipCursorTrack.selectChannel(resolved.track());
                host.scheduleTask(() -> {
                    try {
                        targetedLauncherCursorClip.selectFirst();
                        for (int i = 0; i < targetOrdinal; i++) {
                            targetedLauncherCursorClip.selectNext();
                        }
                        host.scheduleTask(() -> {
                            try {
                                int actualSceneIndex = targetedLauncherCursorClip.clipLauncherSlot().sceneIndex().get();
                                if (!targetedLauncherCursorClip.exists().get()
                                        || actualSceneIndex != resolved.sceneIndex()) {
                                    throw new BitwigApiException(
                                        ErrorCode.CLIP_NOT_FOUND,
                                        operation,
                                        "Unable to target launcher clip at track " + resolved.trackIndex()
                                            + ", scene " + resolved.sceneIndex(),
                                        Map.of(
                                            "track_index", resolved.trackIndex(),
                                            "scene_index", resolved.sceneIndex(),
                                            "resolved_scene_index", actualSceneIndex
                                        )
                                    );
                                }

                                Clip clip = prepareLauncherCursorClip(
                                    targetedLauncherCursorClip,
                                    range,
                                    stepSizeBeats,
                                    operation
                                );
                                host.scheduleTask(() -> {
                                    try {
                                        result.set(action.apply(clip));
                                    } catch (RuntimeException e) {
                                        failure.set(e);
                                    } finally {
                                        latch.countDown();
                                    }
                                }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
                            } catch (RuntimeException e) {
                                failure.set(e);
                                latch.countDown();
                            }
                        }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
                    } catch (RuntimeException e) {
                        failure.set(e);
                        latch.countDown();
                    }
                }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
            } catch (RuntimeException e) {
                failure.set(e);
                latch.countDown();
            }
        }, 0);

        try {
            if (!latch.await(Constants.LAUNCHER_CURSOR_SETTLE_TIMEOUT_MS * 3L, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out targeting Bitwig launcher clip"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while targeting Bitwig launcher clip",
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }
        return result.get();
    }

    private <T> T runOnTargetedDevice(
            Track targetTrack,
            Device targetDevice,
            String operation,
            Supplier<T> action) {
        return runOnTargetedDevice(targetTrack, targetDevice, operation, null, action);
    }

    private synchronized <T> T runOnTargetedDevice(Track targetTrack, Device targetDevice, String operation,
            Runnable prepare, Supplier<T> action) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();

        Runnable complete = () -> {
            try {
                result.set(action.get());
            } catch (RuntimeException e) {
                failure.set(e);
            } finally {
                latch.countDown();
            }
        };

        host.scheduleTask(() -> {
            try {
                targetedDeviceCursorTrack.selectChannel(targetTrack);
                host.scheduleTask(() -> {
                    try {
                        targetedDeviceCursor.selectDevice(targetDevice);
                        host.scheduleTask(() -> {
                            try {
                                if (!targetedDeviceCursor.exists().get()) {
                                    throw new BitwigApiException(
                                        ErrorCode.DEVICE_NOT_FOUND,
                                        operation,
                                        "Unable to target the requested device"
                                    );
                                }
                                if (prepare == null) {
                                    complete.run();
                                } else {
                                    prepare.run();
                                    host.scheduleTask(complete, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
                                }
                            } catch (RuntimeException e) {
                                failure.set(e);
                                latch.countDown();
                            }
                        }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
                    } catch (RuntimeException e) {
                        failure.set(e);
                        latch.countDown();
                    }
                }, Constants.LAUNCHER_CURSOR_SETTLE_DELAY_MS);
            } catch (RuntimeException e) {
                failure.set(e);
                latch.countDown();
            }
        }, 0);

        try {
            if (!latch.await(Constants.LAUNCHER_CURSOR_SETTLE_TIMEOUT_MS * 2L, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out targeting Bitwig device"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while targeting Bitwig device",
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }
        return result.get();
    }

    private <T> T runAfterBrowserSettles(String operation, Supplier<T> action) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();

        host.scheduleTask(() -> {
            try {
                result.set(action.get());
            } catch (RuntimeException e) {
                failure.set(e);
            } finally {
                latch.countDown();
            }
        }, Constants.BROWSER_SETTLE_DELAY_MS);

        try {
            if (!latch.await(Constants.BROWSER_SETTLE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out waiting for Bitwig browser results to update"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while waiting for Bitwig browser results to update",
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }

        return result.get();
    }

    private Clip prepareLauncherCursorClip(
            Clip clip, NoteRange range, double stepSizeBeats, String operation) {
        validateNoteRangeFitsCursor(range, operation);
        ParameterValidator.validatePositiveDuration(stepSizeBeats, "step_size_beats", operation);

        clip.setStepSize(stepSizeBeats);
        clip.scrollToStep(range.startStep());
        clip.scrollToKey(range.baseKey());
        return clip;
    }

    private void validateNoteRangeFitsCursor(NoteRange range, String operation) {
        ParameterValidator.validateStep(range.startStep(), "start_step", operation);
        ParameterValidator.validatePositiveCount(range.stepCount(), "step_count", operation);
        ParameterValidator.validateMidiNote(range.baseKey(), "base_key", operation);
        ParameterValidator.validatePositiveCount(range.keyCount(), "key_count", operation);
        ParameterValidator.validateMidiChannel(range.channel(), operation);

        if (range.stepCount() > Constants.NOTE_GRID_WIDTH) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "step_count must be between 1 and " + Constants.NOTE_GRID_WIDTH + ", got: " + range.stepCount(),
                Map.of("parameter", "step_count", "value", range.stepCount(), "max", Constants.NOTE_GRID_WIDTH)
            );
        }

        if (range.keyCount() > Constants.NOTE_GRID_HEIGHT) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "key_count must be between 1 and " + Constants.NOTE_GRID_HEIGHT + ", got: " + range.keyCount(),
                Map.of("parameter", "key_count", "value", range.keyCount(), "max", Constants.NOTE_GRID_HEIGHT)
            );
        }

        int maxMidiNote = range.baseKey() + range.keyCount() - 1;
        if (maxMidiNote > 127) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "base_key + key_count - 1 must be <= 127, got: " + maxMidiNote,
                Map.of("parameter", "key_count", "base_key", range.baseKey(), "value", range.keyCount())
            );
        }
    }

    private int normalizedVelocityToMidi(double velocity) {
        return Math.max(1, Math.min(127, (int) Math.round(velocity * 127.0)));
    }

    private NoteInfo toNoteInfo(NoteStep step, NoteRange range) {
        String state = step.state() == null ? "Empty" : step.state().name();
        String occurrence = step.occurrence() == null ? null : step.occurrence().name();
        int x = step.x();
        int y = step.y();

        return new NoteInfo(
            step.channel(),
            x,
            y,
            range.baseKey() + y,
            state,
            step.velocity(),
            step.releaseVelocity(),
            step.velocitySpread(),
            step.duration(),
            step.pan(),
            step.timbre(),
            step.pressure(),
            step.gain(),
            step.transpose(),
            step.isIsSelected(),
            step.chance(),
            step.isChanceEnabled(),
            step.isOccurrenceEnabled(),
            occurrence,
            step.isRecurrenceEnabled(),
            step.recurrenceLength(),
            step.recurrenceMask(),
            step.isRepeatEnabled(),
            step.repeatCount(),
            step.repeatCurve(),
            step.repeatVelocityEnd(),
            step.repeatVelocityCurve(),
            step.isMuted()
        );
    }

    private NoteMutationResult addPreparedLauncherClipNote(
            Clip clip, NoteRange range, int x, int y, double velocity, double duration) {
        int insertVelocity = normalizedVelocityToMidi(velocity);
        clip.setStep(range.channel(), x, y, insertVelocity, duration);
        NoteInfo note = toNoteInfo(clip.getStep(range.channel(), x, y), range);
        return new NoteMutationResult("note_added", null, range, note,
            "Note added at x " + x + ", y " + y + ".");
    }

    private ClipSliceInfo readPreparedLauncherClipNotes(
            Clip clip, NoteRange range, double stepSizeBeats, String source) {
        List<NoteInfo> notes = new ArrayList<>();

        for (int x = 0; x < range.stepCount(); x++) {
            for (int y = 0; y < range.keyCount(); y++) {
                NoteInfo note = toNoteInfo(clip.getStep(range.channel(), x, y), range);
                if (!"Empty".equals(note.state())) {
                    notes.add(note);
                }
            }
        }

        logger.info("BitwigApiFacade: Retrieved " + notes.size() + " note cells from launcher clip");
        return new ClipSliceInfo(source, null, stepSizeBeats, range, notes);
    }

    private NoteBatchMutationResult updatePreparedLauncherClipVelocities(
            Clip clip, NoteRange range, List<NoteVelocityUpdate> updates, NoteClipTarget target, String operation) {
        List<NoteInfo> notes = new ArrayList<>();
        for (NoteVelocityUpdate update : updates) {
            validateGridCoordinate(update.x(), update.y(), range, operation);
            ParameterValidator.validateNormalizedValue(update.velocity(), "velocity", operation);
            NoteStep step = requireNoteOn(
                clip.getStep(range.channel(), update.x(), update.y()),
                operation,
                update.x(),
                update.y()
            );
            step.setVelocity(update.velocity());
            notes.add(toNoteInfo(clip.getStep(range.channel(), update.x(), update.y()), range));
        }

        return new NoteBatchMutationResult(
            "note_velocities_updated",
            target,
            range,
            notes,
            "Updated " + notes.size() + " note velocities."
        );
    }

    private NoteStep requireNoteOn(NoteStep step, String operation, int x, int y) {
        if (step.state() != NoteStep.State.NoteOn) {
            String state = step.state() == null ? "null" : step.state().name();
            throw new BitwigApiException(
                ErrorCode.CLIP_NOT_FOUND,
                operation,
                "No NoteOn cell found at x " + x + ", y " + y + " (state: " + state + ")",
                Map.of("x", x, "y", y, "state", state)
            );
        }
        return step;
    }

    private void applyNoteAttributes(NoteStep step, Map<String, Object> attributes, String operation) {
        for (Map.Entry<String, Object> entry : attributes.entrySet()) {
            String name = entry.getKey();
            Object value = entry.getValue();

            switch (name) {
                case "velocity" -> step.setVelocity(requireNormalized(value, name, operation));
                case "release_velocity" -> step.setReleaseVelocity(requireNormalized(value, name, operation));
                case "velocity_spread" -> step.setVelocitySpread(requireNormalized(value, name, operation));
                case "duration" -> step.setDuration(ParameterValidator.validatePositiveDuration(
                    requireDouble(value, name, operation), name, operation));
                case "pan" -> step.setPan(requireNormalized(value, name, operation));
                case "timbre" -> step.setTimbre(requireNormalized(value, name, operation));
                case "pressure" -> step.setPressure(requireNormalized(value, name, operation));
                case "gain" -> step.setGain(requireNormalized(value, name, operation));
                case "transpose" -> step.setTranspose(requireDouble(value, name, operation));
                case "chance" -> step.setChance(requireNormalized(value, name, operation));
                case "chance_enabled" -> step.setIsChanceEnabled(requireBoolean(value, name, operation));
                case "occurrence_enabled" -> step.setIsOccurrenceEnabled(requireBoolean(value, name, operation));
                case "occurrence" -> step.setOccurrence(requireOccurrence(value, name, operation));
                case "recurrence_enabled" -> step.setIsRecurrenceEnabled(requireBoolean(value, name, operation));
                case "recurrence_length" -> step.setRecurrence(
                    ParameterValidator.validatePositiveCount(requireInteger(value, name, operation), name, operation),
                    step.recurrenceMask());
                case "recurrence_mask" -> step.setRecurrence(
                    step.recurrenceLength(),
                    requireInteger(value, name, operation));
                case "repeat_enabled" -> step.setIsRepeatEnabled(requireBoolean(value, name, operation));
                case "repeat_count" -> step.setRepeatCount(
                    ParameterValidator.validatePositiveCount(requireInteger(value, name, operation), name, operation));
                case "repeat_curve" -> step.setRepeatCurve(requireNormalized(value, name, operation));
                case "repeat_velocity_end" -> step.setRepeatVelocityEnd(requireNormalized(value, name, operation));
                case "repeat_velocity_curve" -> step.setRepeatVelocityCurve(requireNormalized(value, name, operation));
                case "is_muted" -> step.setIsMuted(requireBoolean(value, name, operation));
                default -> throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "Unsupported note attribute: " + name,
                    Map.of("parameter", name)
                );
            }
        }
    }

    private double requireNormalized(Object value, String parameterName, String operation) {
        return ParameterValidator.validateNormalizedValue(requireDouble(value, parameterName, operation), parameterName, operation);
    }

    private double requireDouble(Object value, String parameterName, String operation) {
        if (!(value instanceof Number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a number",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return ((Number) value).doubleValue();
    }

    private int requireInteger(Object value, String parameterName, String operation) {
        if (!(value instanceof Number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return ((Number) value).intValue();
    }

    private boolean requireBoolean(Object value, String parameterName, String operation) {
        if (!(value instanceof Boolean)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a boolean",
                Map.of("parameter", parameterName, "value", value)
            );
        }
        return (Boolean) value;
    }

    private NoteOccurrence requireOccurrence(Object value, String parameterName, String operation) {
        if (!(value instanceof String occurrenceName)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a string",
                Map.of("parameter", parameterName, "value", value)
            );
        }

        try {
            return NoteOccurrence.valueOf(occurrenceName);
        } catch (IllegalArgumentException e) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "Invalid occurrence value: " + occurrenceName,
                Map.of("parameter", parameterName, "value", occurrenceName)
            );
        }
    }

    private NoteClipTarget toNoteClipTarget(ResolvedLauncherClip resolved) {
        return new NoteClipTarget(
            resolved.trackIndex(),
            resolved.trackName(),
            resolved.instrumentName(),
            resolved.sceneIndex(),
            resolved.sceneName()
        );
    }

    private ResolvedLauncherClip resolveLauncherClip(NoteClipTarget target, String operation) {
        ResolvedLauncherClip resolved = resolveLauncherClipSlot(target, operation);
        if (!resolved.slot().hasContent().get()) {
            throw new BitwigApiException(
                ErrorCode.CLIP_NOT_FOUND,
                operation,
                "No launcher clip content at track " + resolved.trackIndex()
                    + ", scene " + resolved.sceneIndex(),
                Map.of("track_index", resolved.trackIndex(), "scene_index", resolved.sceneIndex())
            );
        }
        return resolved;
    }

    private ResolvedLauncherClip resolveLauncherClipSlot(NoteClipTarget target, String operation) {
        if (target == null) {
            throw new BitwigApiException(ErrorCode.MISSING_REQUIRED_PARAMETER, operation, "target is required");
        }

        TrackResolution trackResolution = resolveTrack(
            target.trackIndex(),
            target.trackName(),
            target.instrumentName(),
            operation
        );
        SceneResolution sceneResolution = resolveScene(target.sceneIndex(), target.sceneName(), operation);

        ClipLauncherSlotBank slotBank = trackResolution.track().clipLauncherSlotBank();
        if (sceneResolution.sceneIndex() >= slotBank.getSizeOfBank()) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "scene_index " + sceneResolution.sceneIndex() + " is out of range for track '"
                    + trackResolution.trackName() + "'",
                Map.of("scene_index", sceneResolution.sceneIndex(), "max_index", slotBank.getSizeOfBank() - 1)
            );
        }

        ClipLauncherSlot slot = slotBank.getItemAt(sceneResolution.sceneIndex());
        return new ResolvedLauncherClip(
            trackResolution.track(),
            trackResolution.trackIndex(),
            trackResolution.trackName(),
            trackResolution.instrumentName(),
            sceneResolution.sceneIndex(),
            sceneResolution.sceneName(),
            slot
        );
    }

    private TrackResolution resolveTrack(Integer trackIndex, String trackName, String instrumentName, String operation) {
        if (trackIndex == null
                && (trackName == null || trackName.trim().isEmpty())
                && (instrumentName == null || instrumentName.trim().isEmpty())) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either track_index, track_name, or instrument_name must be provided"
            );
        }

        if (trackIndex != null) {
            ParameterValidator.validateRange(trackIndex, 0, trackBank.getSizeOfBank() - 1, "track_index", operation);
            Track track = trackBank.getItemAt(trackIndex);
            if (!track.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.TRACK_NOT_FOUND,
                    operation,
                    "Track at index " + trackIndex + " does not exist",
                    Map.of("track_index", trackIndex)
                );
            }
            String resolvedName = track.name().get();
            return new TrackResolution(
                track,
                trackIndex,
                resolvedName,
                preferredInstrumentName(trackIndex, instrumentName)
            );
        }

        int resolvedIndex;
        String resolvedInstrumentName;
        if (trackName != null && !trackName.trim().isEmpty()) {
            String normalizedTrackName = ParameterValidator.validateNotEmpty(trackName, "track_name", operation);
            resolvedIndex = getTrackIndexByName(normalizedTrackName);
            if (resolvedIndex < 0) {
                throw new BitwigApiException(
                    ErrorCode.TRACK_NOT_FOUND,
                    operation,
                    "Track '" + normalizedTrackName + "' not found",
                    Map.of("track_name", normalizedTrackName)
                );
            }
            resolvedInstrumentName = preferredInstrumentName(resolvedIndex, instrumentName);
        } else {
            String normalizedInstrumentName = ParameterValidator.validateNotEmpty(instrumentName, "instrument_name", operation);
            resolvedIndex = resolveTrackIndexByInstrumentName(
                normalizedInstrumentName,
                operation
            );
            resolvedInstrumentName = normalizedInstrumentName;
        }

        Track track = trackBank.getItemAt(resolvedIndex);
        return new TrackResolution(track, resolvedIndex, track.name().get(), resolvedInstrumentName);
    }

    private ResolvedDevice resolveDevice(
            Integer trackIndex, String trackName, Integer deviceIndex, String deviceName, String operation) {
        TrackResolution trackResolution = resolveTrack(trackIndex, trackName, null, operation);
        DeviceBank deviceBank = trackDeviceBanks.get(trackResolution.trackIndex());

        if (deviceIndex != null) {
            if (deviceIndex < 0 || deviceIndex >= deviceBank.getSizeOfBank()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_RANGE,
                    operation,
                    "device_index is out of range: " + deviceIndex,
                    Map.of("device_index", deviceIndex)
                );
            }
            Device device = deviceBank.getItemAt(deviceIndex);
            if (!device.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.DEVICE_NOT_FOUND,
                    operation,
                    "Device at index " + deviceIndex + " does not exist",
                    Map.of("device_index", deviceIndex)
                );
            }
            return new ResolvedDevice(trackResolution.track(), trackResolution.trackIndex(), device, deviceIndex);
        }

        if (deviceName == null || deviceName.trim().isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either device_index or device_name must be provided"
            );
        }
        for (int i = 0; i < deviceBank.getSizeOfBank(); i++) {
            Device device = deviceBank.getItemAt(i);
            if (device.exists().get() && deviceName.equals(device.name().get())) {
                return new ResolvedDevice(trackResolution.track(), trackResolution.trackIndex(), device, i);
            }
        }
        throw new BitwigApiException(
            ErrorCode.DEVICE_NOT_FOUND,
            operation,
            "No device found with name '" + deviceName + "'",
            Map.of("device_name", deviceName)
        );
    }

    private String preferredInstrumentName(int trackIndex, String requestedInstrumentName) {
        if (requestedInstrumentName != null && !requestedInstrumentName.trim().isEmpty()
                && trackHasDeviceNamed(trackIndex, requestedInstrumentName.trim())) {
            return requestedInstrumentName.trim();
        }
        return firstInstrumentName(trackIndex);
    }

    private boolean trackHasDeviceNamed(int trackIndex, String deviceName) {
        if (trackIndex < 0 || trackIndex >= trackDeviceBanks.size()) {
            return false;
        }

        DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
        for (int deviceIndex = 0; deviceIndex < deviceBank.getSizeOfBank(); deviceIndex++) {
            Device device = deviceBank.getItemAt(deviceIndex);
            if (device.exists().get() && deviceName.equals(device.name().get())) {
                return true;
            }
        }
        return false;
    }

    private int resolveTrackIndexByInstrumentName(String instrumentName, String operation) {
        List<Map<String, Object>> matches = new ArrayList<>();

        for (int trackIndex = 0; trackIndex < trackBank.getSizeOfBank(); trackIndex++) {
            Track track = trackBank.getItemAt(trackIndex);
            if (!track.exists().get()) {
                continue;
            }

            DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
            for (int deviceIndex = 0; deviceIndex < deviceBank.getSizeOfBank(); deviceIndex++) {
                Device device = deviceBank.getItemAt(deviceIndex);
                if (device.exists().get() && instrumentName.equals(device.name().get())) {
                    matches.add(Map.of(
                        "track_index", trackIndex,
                        "track_name", track.name().get(),
                        "device_index", deviceIndex,
                        "instrument_name", device.name().get()
                    ));
                    break;
                }
            }
        }

        if (matches.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.DEVICE_NOT_FOUND,
                operation,
                "No track contains instrument/device named '" + instrumentName + "'",
                Map.of("instrument_name", instrumentName)
            );
        }
        if (matches.size() > 1) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "instrument_name '" + instrumentName + "' matches multiple tracks; provide track_index or track_name",
                Map.of("instrument_name", instrumentName, "matches", matches)
            );
        }

        return ((Number) matches.get(0).get("track_index")).intValue();
    }

    private String firstInstrumentName(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= trackDeviceBanks.size()) {
            return null;
        }

        DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
        String firstDeviceName = null;
        for (int deviceIndex = 0; deviceIndex < deviceBank.getSizeOfBank(); deviceIndex++) {
            Device device = deviceBank.getItemAt(deviceIndex);
            if (!device.exists().get()) {
                continue;
            }

            String deviceName = device.name().get();
            if (firstDeviceName == null) {
                firstDeviceName = deviceName;
            }
            if ("Instrument".equals(mapDeviceType(device.deviceType().get()))) {
                return deviceName;
            }
        }
        return firstDeviceName;
    }

    private SceneResolution resolveScene(Integer sceneIndex, String sceneName, String operation) {
        if (sceneIndex == null && (sceneName == null || sceneName.trim().isEmpty())) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER,
                operation,
                "Either scene_index or scene_name must be provided"
            );
        }

        if (sceneIndex != null) {
            ParameterValidator.validateSceneIndex(sceneIndex, operation);
            String resolvedName = getSceneName(sceneIndex);
            return new SceneResolution(sceneIndex, resolvedName);
        }

        String normalizedSceneName = ParameterValidator.validateNotEmpty(sceneName, "scene_name", operation);
        int resolvedIndex = findSceneByName(normalizedSceneName);
        if (resolvedIndex < 0) {
            for (int i = 0; i < getSceneCount(); i++) {
                String currentName = getSceneName(i);
                if (currentName != null && currentName.trim().equalsIgnoreCase(normalizedSceneName)) {
                    resolvedIndex = i;
                    break;
                }
            }
        }

        if (resolvedIndex < 0) {
            throw new BitwigApiException(
                ErrorCode.SCENE_NOT_FOUND,
                operation,
                "Scene '" + normalizedSceneName + "' not found",
                Map.of("scene_name", normalizedSceneName)
            );
        }

        return new SceneResolution(resolvedIndex, getSceneName(resolvedIndex));
    }

    private Scene requireSceneByIndex(int sceneIndex, String operation) {
        ParameterValidator.validateSceneIndex(sceneIndex, operation);
        requireSceneSnapshot(
            operation,
            snapshot -> snapshot.scene(sceneIndex) != null,
            "scene " + sceneIndex + " to become addressable"
        );
        Scene scene = sceneBankFacade.getScene(sceneIndex);
        if (scene == null || !scene.exists().get() || scene.sceneIndex().get() != sceneIndex) {
            throw new BitwigApiException(
                ErrorCode.SCENE_NOT_FOUND,
                operation,
                "Scene at index " + sceneIndex + " does not exist",
                Map.of("scene_index", sceneIndex)
            );
        }
        return scene;
    }

    private SceneBankFacade.SceneSnapshot requireStableSceneSnapshot(String operation) {
        return requireSceneSnapshot(operation, ignored -> true, "a stable scene snapshot");
    }

    private SceneBankFacade.SceneSnapshot requireSceneSnapshot(
            String operation,
            Predicate<SceneBankFacade.SceneSnapshot> condition,
            String expectedState) {
        return requireSceneSnapshot(operation, condition, expectedState, -1);
    }

    private SceneBankFacade.SceneSnapshot requireSceneSnapshot(
            String operation,
            Predicate<SceneBankFacade.SceneSnapshot> condition,
            String expectedState,
            long minimumRevisionExclusive) {
        SceneBankFacade.SceneSnapshot snapshot = sceneBankFacade.awaitStableSnapshot(
            condition,
            Constants.SCENE_STATE_TIMEOUT_MS,
            minimumRevisionExclusive
        );
        if (snapshot == null) {
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Timed out waiting for " + expectedState
            );
        }
        return snapshot;
    }

    private void runSceneCommand(String operation, Runnable command) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        host.scheduleTask(() -> {
            try {
                command.run();
            } catch (RuntimeException e) {
                failure.set(e);
            } finally {
                latch.countDown();
            }
        }, 0);

        try {
            if (!latch.await(Constants.SCENE_STATE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out submitting the scene command to Bitwig"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while submitting the scene command to Bitwig",
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }
    }

    private record TrackResolution(Track track, int trackIndex, String trackName, String instrumentName) {}
    private record ResolvedDevice(Track track, int trackIndex, Device device, int deviceIndex) {}
    private record SceneResolution(int sceneIndex, String sceneName) {}
    private record BrowserSearchScope(
        String scope,
        BrowsingSession session,
        BrowserResultsItemBank results
    ) {}
    private record BrowserMatch(String scope, int pageIndex, int resultIndex, String name, boolean exact) {}
    private record ResolvedLauncherClip(
        Track track,
        int trackIndex,
        String trackName,
        String instrumentName,
        int sceneIndex,
        String sceneName,
        ClipLauncherSlot slot
    ) {}
    private record PreparedLauncherNote(
        int step,
        int midiNote,
        double velocity,
        double duration
    ) {}

    // ========================================
    // Public API Methods
    // ========================================

    /**
     * Returns the number of tracks that currently exist in the track bank.
     *
     * @return the size of the track bank
     */
    public int getTrackBankSize() {
        return Math.max(0, Math.min(trackBank.itemCount().get(), trackBank.getSizeOfBank()));
    }

    /**
     * Returns the name of the track at the given index.
     *
     * @param index the track index
     * @return the track name
     * @throws BitwigApiException if the index is invalid or track doesn't exist
     */
    public String getTrackNameByIndex(int index) throws BitwigApiException {
        final String operation = "getTrackNameByIndex";

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            // Validate track index
            if (index < 0 || index >= trackBank.getSizeOfBank()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_RANGE,
                    operation,
                    "Track index must be between 0 and " + (trackBank.getSizeOfBank() - 1) + ", got: " + index,
                    Map.of("index", index, "max_index", trackBank.getSizeOfBank() - 1)
                );
            }

            Track track = trackBank.getItemAt(index);
            if (!track.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.TRACK_NOT_FOUND,
                    operation,
                    "Track at index " + index + " does not exist",
                    Map.of("index", index)
                );
            }

            return track.name().get();
        });
    }

    /**
     * Starts the transport playback.
     */
    public void startTransport() {
        logger.info("BitwigApiFacade: Starting transport playback");
        transport.play();
    }

    /**
     * Stops the transport playback.
     */
    public void stopTransport() {
        logger.info("BitwigApiFacade: Stopping transport playback");
        transport.stop();
    }

    /**
     * Sets the project tempo in BPM.
     */
    public void setTempo(double bpm) {
        final String operation = "setTempo";
        logger.info("BitwigApiFacade: Setting tempo to " + bpm + " BPM");

        BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ParameterValidator.validateRange(bpm, 20.0, 999.0, "bpm", operation);
            transport.tempo().setRaw(bpm);
        });
    }

    /**
     * Sets the project time signature.
     */
    public void setTimeSignature(int numerator, int denominator) {
        final String operation = "setTimeSignature";
        logger.info("BitwigApiFacade: Setting time signature to " + numerator + "/" + denominator);

        BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ParameterValidator.validateRange(numerator, 1, 64, "numerator", operation);
            validateTimeSignatureDenominator(denominator, operation);
            transport.timeSignature().set(numerator + "/" + denominator);
        });
    }

    private void validateTimeSignatureDenominator(int denominator, String operation) {
        if (denominator != 1 && denominator != 2 && denominator != 4
                && denominator != 8 && denominator != 16 && denominator != 32 && denominator != 64) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "denominator must be one of: 1, 2, 4, 8, 16, 32, 64",
                Map.of("denominator", denominator)
            );
        }
    }

    /**
     * Get the ControllerHost instance.
     *
     * @return The ControllerHost
     */
    public ControllerHost getHost() {
        return host;
    }

    /**
     * Reads non-empty note cells from an explicitly selected launcher clip.
     */
    public ClipSliceInfo readSelectedLauncherClipNotes(
            NoteRange range, double stepSizeBeats) throws BitwigApiException {
        final String operation = "readSelectedLauncherClipNotes";
        logger.info("BitwigApiFacade: Reading selected launcher clip notes");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () ->
            runAfterLauncherCursorPrepared(operation, range, stepSizeBeats,
                clip -> readPreparedLauncherClipNotes(
                    clip, range, stepSizeBeats, "selected_launcher_clip"))
        );
    }

    /**
     * Reads non-empty note cells from a launcher clip addressed by track and scene.
     */
    public ClipSliceInfo readLauncherClipNotes(
            NoteClipTarget target, NoteRange range, double stepSizeBeats) throws BitwigApiException {
        final String operation = "readLauncherClipNotes";
        logger.info("BitwigApiFacade: Reading launcher clip notes by target");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ResolvedLauncherClip resolved = resolveLauncherClip(target, operation);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);
            return runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats, clip -> {
                ClipSliceInfo slice = readPreparedLauncherClipNotes(
                    clip, range, stepSizeBeats, "launcher_clip");
                return new ClipSliceInfo(
                    slice.source(), resolvedTarget, slice.stepSizeBeats(), slice.range(), slice.notes());
            });
        });
    }

    /**
     * Adds or overwrites a note in the selected launcher clip grid window.
     */
    public NoteMutationResult addSelectedLauncherClipNote(
            NoteRange range, double stepSizeBeats, int x, int y, double velocity, double duration) throws BitwigApiException {
        final String operation = "addSelectedLauncherClipNote";
        logger.info("BitwigApiFacade: Adding note to selected launcher clip");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            return runAfterLauncherCursorPrepared(operation, range, stepSizeBeats,
                clip -> addPreparedLauncherClipNote(clip, range, x, y, velocity, duration));
        });
    }

    /**
     * Adds or overwrites a note in a targeted launcher clip without changing the editor selection.
     */
    public NoteMutationResult addLauncherClipNote(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y, double velocity, double duration)
            throws BitwigApiException {
        final String operation = "addLauncherClipNote";
        logger.info("BitwigApiFacade: Adding launcher clip note by target");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ResolvedLauncherClip resolved = resolveLauncherClip(target, operation);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);
            return runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats, clip -> {
                NoteMutationResult result = addPreparedLauncherClipNote(clip, range, x, y, velocity, duration);
                return new NoteMutationResult(result.action(), resolvedTarget, result.range(), result.note(), result.message());
            });
        });
    }

    /**
     * Deletes a NoteOn cell from the selected launcher clip grid window.
     */
    public NoteMutationResult deleteSelectedLauncherClipNote(
            NoteRange range, double stepSizeBeats, int x, int y) throws BitwigApiException {
        final String operation = "deleteSelectedLauncherClipNote";
        logger.info("BitwigApiFacade: Deleting note from selected launcher clip");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            return runAfterLauncherCursorPrepared(operation, range, stepSizeBeats, clip -> {
                requireNoteOn(clip.getStep(range.channel(), x, y), operation, x, y);
                clip.clearStep(range.channel(), x, y);
                return new NoteMutationResult("note_deleted", null, range, null,
                    "Note deleted at x " + x + ", y " + y + ".");
            });
        });
    }

    /**
     * Deletes a NoteOn cell from a targeted launcher clip without changing the editor selection.
     */
    public NoteMutationResult deleteLauncherClipNote(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y) throws BitwigApiException {
        final String operation = "deleteLauncherClipNote";
        logger.info("BitwigApiFacade: Deleting launcher clip note by target");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ResolvedLauncherClip resolved = resolveLauncherClip(target, operation);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);
            return runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats, clip -> {
                requireNoteOn(clip.getStep(range.channel(), x, y), operation, x, y);
                clip.clearStep(range.channel(), x, y);
                NoteMutationResult result = new NoteMutationResult("note_deleted", null, range, null,
                    "Note deleted at x " + x + ", y " + y + ".");
                return new NoteMutationResult(result.action(), resolvedTarget, result.range(), result.note(), result.message());
            });
        });
    }

    /**
     * Updates mutable attributes on a NoteOn cell in the selected launcher clip grid window.
     */
    public NoteMutationResult updateSelectedLauncherClipNote(
            NoteRange range, double stepSizeBeats, int x, int y, Map<String, Object> attributes) throws BitwigApiException {
        final String operation = "updateSelectedLauncherClipNote";
        logger.info("BitwigApiFacade: Updating note in selected launcher clip");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            return runAfterLauncherCursorPrepared(operation, range, stepSizeBeats, clip -> {
                NoteStep step = requireNoteOn(clip.getStep(range.channel(), x, y), operation, x, y);
                applyNoteAttributes(step, attributes, operation);
                NoteInfo note = toNoteInfo(clip.getStep(range.channel(), x, y), range);
                return new NoteMutationResult("note_updated", null, range, note,
                    "Note updated at x " + x + ", y " + y + ".");
            });
        });
    }

    /**
     * Updates a note in a targeted launcher clip without changing the editor selection.
     */
    public NoteMutationResult updateLauncherClipNote(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, int x, int y, Map<String, Object> attributes)
            throws BitwigApiException {
        final String operation = "updateLauncherClipNote";
        logger.info("BitwigApiFacade: Updating launcher clip note by target");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ResolvedLauncherClip resolved = resolveLauncherClip(target, operation);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);
            return runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats, clip -> {
                NoteStep step = requireNoteOn(clip.getStep(range.channel(), x, y), operation, x, y);
                applyNoteAttributes(step, attributes, operation);
                NoteInfo note = toNoteInfo(clip.getStep(range.channel(), x, y), range);
                NoteMutationResult result = new NoteMutationResult("note_updated", null, range, note,
                    "Note updated at x " + x + ", y " + y + ".");
                return new NoteMutationResult(result.action(), resolvedTarget, result.range(), result.note(), result.message());
            });
        });
    }

    /**
     * Updates velocities on multiple NoteOn cells in the selected launcher clip grid window.
     */
    public NoteBatchMutationResult updateSelectedLauncherClipVelocities(
            NoteRange range, double stepSizeBeats, List<NoteVelocityUpdate> updates) throws BitwigApiException {
        final String operation = "updateSelectedLauncherClipVelocities";
        logger.info("BitwigApiFacade: Updating selected launcher clip note velocities");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            return runAfterLauncherCursorPrepared(operation, range, stepSizeBeats,
                clip -> updatePreparedLauncherClipVelocities(clip, range, updates, null, operation));
        });
    }

    /**
     * Updates velocities in a targeted launcher clip without changing the editor selection.
     */
    public NoteBatchMutationResult updateLauncherClipVelocities(
            NoteClipTarget target, NoteRange range, double stepSizeBeats, List<NoteVelocityUpdate> updates)
            throws BitwigApiException {
        final String operation = "updateLauncherClipVelocities";
        logger.info("BitwigApiFacade: Updating launcher clip note velocities by target");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ResolvedLauncherClip resolved = resolveLauncherClip(target, operation);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);
            return runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats,
                clip -> updatePreparedLauncherClipVelocities(clip, range, updates, resolvedTarget, operation));
        });
    }

    /**
     * Checks if a device is currently selected.
     *
     * @return true if a device is selected, false otherwise
     */
    public boolean isDeviceSelected() {
        logger.info("BitwigApiFacade: Checking if device is selected");
        return cursorDevice.exists().get();
    }

    /**
     * Gets the name of the currently selected device.
     *
     * @return The device name
     * @throws BitwigApiException if no device is selected
     */
    public String getSelectedDeviceName() throws BitwigApiException {
        final String operation = "getSelectedDeviceName";
        logger.info("BitwigApiFacade: Getting selected device name");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            if (!isDeviceSelected()) {
                throw new BitwigApiException(
                    ErrorCode.DEVICE_NOT_SELECTED,
                    operation,
                    "No device is currently selected"
                );
            }
            return cursorDevice.name().get();
        });
    }

    /**
     * Gets the parameters of the currently selected device.
     *
     * @return A list of ParameterInfo objects representing all addressable parameters
     */
    public List<ParameterInfo> getSelectedDeviceParameters() {
        logger.info("BitwigApiFacade: Getting selected device parameters");
        if (!isDeviceSelected()) {
            logger.info("BitwigApiFacade: No device selected, returning empty parameters list");
            return new ArrayList<>();
        }
        return readRemoteControls(deviceParameterBank);
    }

    private List<ParameterInfo> readRemoteControls(RemoteControlsPage remoteControlsPage) {
        List<ParameterInfo> parameters = new ArrayList<>();
        for (int i = 0; i < remoteControlsPage.getParameterCount(); i++) {
            RemoteControl parameter = remoteControlsPage.getParameter(i);
            boolean exists = parameter.exists().get();

            if (exists) {
                String name = parameter.name().get();
                double value = parameter.value().get();
                String displayValue = parameter.displayedValue().get();

                // Handle null or empty names
                if (name != null && name.trim().isEmpty()) {
                    name = null;
                }

                parameters.add(new ParameterInfo(i, name, value, displayValue));
            }
        }

        logger.info("BitwigApiFacade: Retrieved " + parameters.size() + " remote controls");
        return parameters;
    }

    /**
     * Sets the value of a specific parameter for the currently selected device.
     *
     * @param parameterIndex The index of the parameter to set (0 to parameterCount-1)
     * @param value          The value to set (0.0-1.0)
     * @throws BitwigApiException if parameterIndex is out of range, value is out of range, no device is selected, or Bitwig API error occurs
     */
    public void setSelectedDeviceParameter(int parameterIndex, double value) throws BitwigApiException {
        final String operation = "setSelectedDeviceParameter";
        logger.info("BitwigApiFacade: Setting parameter " + parameterIndex + " to " + value);

        BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            // Check if device is selected
            if (!isDeviceSelected()) {
                throw new BitwigApiException(
                    ErrorCode.DEVICE_NOT_SELECTED,
                    operation,
                    "No device is currently selected"
                );
            }

            // Validate parameter index against actual parameter count
            int parameterCount = deviceParameterBank.getParameterCount();
            ParameterValidator.validateParameterIndex(parameterIndex, parameterCount, operation);

            // Validate value range
            ParameterValidator.validateParameterValue(value, operation);

            // Set the parameter value
            RemoteControl parameter = deviceParameterBank.getParameter(parameterIndex);
            parameter.value().setImmediately(value);

            logger.info("BitwigApiFacade: Successfully set parameter " + parameterIndex + " to " + value);
        });
    }

    public List<ParameterInfo> getTargetDeviceParameters(
            Integer trackIndex, String trackName, Integer deviceIndex, String deviceName) {
        ResolvedDevice resolved = resolveDevice(trackIndex, trackName, deviceIndex, deviceName, "getTargetDeviceParameters");
        return runOnTargetedDevice(
            resolved.track(),
            resolved.device(),
            "getTargetDeviceParameters",
            () -> readRemoteControls(targetedDeviceParameterBank)
        );
    }

    public void setTargetDeviceParameter(
            Integer trackIndex,
            String trackName,
            Integer deviceIndex,
            String deviceName,
            int parameterIndex,
            double value) {
        final String operation = "setTargetDeviceParameter";
        ParameterValidator.validateParameterValue(value, operation);
        ResolvedDevice resolved = resolveDevice(trackIndex, trackName, deviceIndex, deviceName, operation);
        runOnTargetedDevice(resolved.track(), resolved.device(), operation, () -> {
            ParameterValidator.validateParameterIndex(
                parameterIndex,
                targetedDeviceParameterBank.getParameterCount(),
                operation
            );
            RemoteControl parameter = targetedDeviceParameterBank.getParameter(parameterIndex);
            if (!parameter.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "Target device parameter " + parameterIndex + " does not exist",
                    Map.of("parameter_index", parameterIndex)
                );
            }
            parameter.value().setImmediately(value);
            return null;
        });
    }

    public void setTargetDeviceParameters(
            Integer trackIndex,
            String trackName,
            Integer deviceIndex,
            String deviceName,
            List<ParameterSetting> settings) {
        final String operation = "setTargetDeviceParameters";
        if (settings == null || settings.isEmpty()) {
            throw new BitwigApiException(
                ErrorCode.MISSING_REQUIRED_PARAMETER, operation, "settings must not be empty"
            );
        }
        ResolvedDevice resolved = resolveDevice(trackIndex, trackName, deviceIndex, deviceName, operation);
        runOnTargetedDevice(resolved.track(), resolved.device(), operation, () -> {
            for (ParameterSetting setting : settings) {
                ParameterValidator.validateParameterIndex(
                    setting.parameter_index(), targetedDeviceParameterBank.getParameterCount(), operation
                );
                ParameterValidator.validateParameterValue(setting.value(), operation);
                RemoteControl parameter = targetedDeviceParameterBank.getParameter(setting.parameter_index());
                if (!parameter.exists().get()) {
                    throw new BitwigApiException(
                        ErrorCode.INVALID_PARAMETER,
                        operation,
                        "Target device parameter " + setting.parameter_index() + " does not exist",
                        Map.of("parameter_index", setting.parameter_index())
                    );
                }
                parameter.value().setImmediately(setting.value());
            }
            return null;
        });
    }

    /**
     * Schedules a normalized ramp on a selected device remote control.
     */
    public AutomationRampResult rampSelectedDeviceParameter(
            int parameterIndex,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) throws BitwigApiException {
        final String operation = "rampSelectedDeviceParameter";
        logger.info("BitwigApiFacade: Scheduling selected device parameter ramp");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            validateAutomationRampArguments(fromValue, toValue, durationMs, steps, writeMode, operation);
            if (!isDeviceSelected()) {
                throw new BitwigApiException(
                    ErrorCode.DEVICE_NOT_SELECTED,
                    operation,
                    "No device is currently selected"
                );
            }

            int parameterCount = deviceParameterBank.getParameterCount();
            ParameterValidator.validateParameterIndex(parameterIndex, parameterCount, operation);
            String normalizedWriteMode = normalizeAutomationWriteMode(writeMode, operation);

            RemoteControl parameter = deviceParameterBank.getParameter(parameterIndex);
            if (!parameter.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "Selected device parameter " + parameterIndex + " does not exist",
                    Map.of("parameter_index", parameterIndex)
                );
            }

            Map<String, Object> target = new LinkedHashMap<>();
            target.put("target_type", "selected_device_remote_control");
            target.put("device_name", cursorDevice.name().get());
            target.put("parameter_index", parameterIndex);
            target.put("parameter_name", parameter.name().get());

            scheduleParameterRamp(parameter, fromValue, toValue, durationMs, steps, automationWrite, normalizedWriteMode, restoreControl);
            return new AutomationRampResult(
                "automation_ramp_scheduled",
                target,
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                normalizedWriteMode,
                restoreControl,
                "Scheduled selected device parameter " + parameterIndex + " ramp."
            );
        });
    }

    public AutomationRampResult rampTargetDeviceParameter(
            Integer trackIndex,
            String trackName,
            Integer deviceIndex,
            String deviceName,
            int parameterIndex,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) {
        final String operation = "rampTargetDeviceParameter";
        validateAutomationRampArguments(fromValue, toValue, durationMs, steps, writeMode, operation);
        String normalizedWriteMode = normalizeAutomationWriteMode(writeMode, operation);
        ResolvedDevice resolved = resolveDevice(trackIndex, trackName, deviceIndex, deviceName, operation);

        return runOnTargetedDevice(resolved.track(), resolved.device(), operation, () -> {
            ParameterValidator.validateParameterIndex(
                parameterIndex, targetedDeviceParameterBank.getParameterCount(), operation
            );
            RemoteControl parameter = targetedDeviceParameterBank.getParameter(parameterIndex);
            if (!parameter.exists().get()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "Target device parameter " + parameterIndex + " does not exist",
                    Map.of("parameter_index", parameterIndex)
                );
            }

            Map<String, Object> target = new LinkedHashMap<>();
            target.put("target_type", "device_remote_control");
            target.put("track_index", resolved.trackIndex());
            target.put("track_name", resolved.track().name().get());
            target.put("device_index", resolved.deviceIndex());
            target.put("device_name", resolved.device().name().get());
            target.put("parameter_index", parameterIndex);
            target.put("parameter_name", parameter.name().get());

            scheduleParameterRamp(
                parameter,
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                normalizedWriteMode,
                restoreControl
            );
            return new AutomationRampResult(
                "automation_ramp_scheduled",
                target,
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                normalizedWriteMode,
                restoreControl,
                "Scheduled targeted device parameter " + parameterIndex + " ramp."
            );
        });
    }

    /**
     * Schedules a normalized ramp on a track volume or pan parameter.
     */
    public AutomationRampResult rampTrackParameter(
            Integer trackIndex,
            String trackName,
            String instrumentName,
            String parameterName,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) throws BitwigApiException {
        final String operation = "rampTrackParameter";
        logger.info("BitwigApiFacade: Scheduling track parameter ramp");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            validateAutomationRampArguments(fromValue, toValue, durationMs, steps, writeMode, operation);
            String normalizedWriteMode = normalizeAutomationWriteMode(writeMode, operation);
            String normalizedParameter = normalizeTrackAutomationParameter(parameterName, operation);
            TrackResolution trackResolution = resolveTrack(trackIndex, trackName, instrumentName, operation);

            Parameter parameter = switch (normalizedParameter) {
                case "volume" -> trackResolution.track().volume();
                case "pan" -> trackResolution.track().pan();
                default -> throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "Unsupported track automation parameter: " + normalizedParameter,
                    Map.of("parameter", normalizedParameter)
                );
            };

            Map<String, Object> target = new LinkedHashMap<>();
            target.put("target_type", "track_parameter");
            target.put("track_index", trackResolution.trackIndex());
            target.put("track_name", trackResolution.trackName());
            target.put("instrument_name", trackResolution.instrumentName());
            target.put("parameter", normalizedParameter);

            scheduleParameterRamp(parameter, fromValue, toValue, durationMs, steps, automationWrite, normalizedWriteMode, restoreControl);
            return new AutomationRampResult(
                "automation_ramp_scheduled",
                target,
                fromValue,
                toValue,
                durationMs,
                steps,
                automationWrite,
                normalizedWriteMode,
                restoreControl,
                "Scheduled track " + normalizedParameter + " ramp."
            );
        });
    }

    private void validateAutomationRampArguments(
            double fromValue, double toValue, int durationMs, int steps, String writeMode, String operation) {
        ParameterValidator.validateNormalizedValue(fromValue, "from_value", operation);
        ParameterValidator.validateNormalizedValue(toValue, "to_value", operation);
        ParameterValidator.validateRange(durationMs, 1, 600_000, "duration_ms", operation);
        ParameterValidator.validateRange(steps, 2, 256, "steps", operation);
        normalizeAutomationWriteMode(writeMode, operation);
    }

    private String normalizeAutomationWriteMode(String writeMode, String operation) {
        String normalized = ParameterValidator.validateNotEmpty(writeMode, "write_mode", operation).toLowerCase();
        if (!normalized.equals("touch") && !normalized.equals("latch") && !normalized.equals("write")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "write_mode must be one of: touch, latch, write",
                Map.of("write_mode", writeMode)
            );
        }
        return normalized;
    }

    private String normalizeTrackAutomationParameter(String parameterName, String operation) {
        String normalized = ParameterValidator.validateNotEmpty(parameterName, "parameter", operation).toLowerCase();
        if (!normalized.equals("volume") && !normalized.equals("pan")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "parameter must be one of: volume, pan",
                Map.of("parameter", parameterName)
            );
        }
        return normalized;
    }

    private void scheduleParameterRamp(
            Parameter parameter,
            double fromValue,
            double toValue,
            int durationMs,
            int steps,
            boolean automationWrite,
            String writeMode,
            boolean restoreControl) {
        if (automationWrite) {
            transport.automationWriteMode().set(writeMode);
            transport.isArrangerAutomationWriteEnabled().set(true);
        }

        parameter.touch(true);
        int denominator = steps - 1;
        for (int i = 0; i < steps; i++) {
            double value = fromValue + ((toValue - fromValue) * i / denominator);
            long delayMs = Math.round((double) durationMs * i / denominator);
            host.scheduleTask(() -> parameter.value().set(value), delayMs);
        }
        host.scheduleTask(() -> {
            parameter.touch(false);
            if (restoreControl) {
                parameter.restoreAutomationControl();
            }
        }, durationMs + 1L);
    }

    /**
     * Finds a track by name using case-sensitive matching.
     *
     * @param trackName The name of the track to find
     * @return The track index if found
     * @throws BitwigApiException if the track is not found
     */
    public int findTrackIndexByName(String trackName) throws BitwigApiException {
        final String operation = "findTrackIndexByName";
        logger.info("BitwigApiFacade: Searching for track '" + trackName + "'");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ParameterValidator.validateNotEmpty(trackName, "trackName", operation);

            int index = getTrackIndexByName(trackName);
            if (index == -1) {
                throw new BitwigApiException(
                    ErrorCode.TRACK_NOT_FOUND,
                    operation,
                    "Track '" + trackName + "' not found",
                    Map.of("trackName", trackName)
                );
            }

            logger.info("BitwigApiFacade: Found track '" + trackName + "' at index " + index);
            return index;
        });
    }

    /**
     * Checks if a track exists by name using case-sensitive matching.
     *
     * @param trackName The name of the track to check
     * @return true if the track exists, false otherwise
     */
    public boolean trackExists(String trackName) {
        try {
            findTrackIndexByName(trackName);
            return true;
        } catch (BitwigApiException e) {
            return false;
        }
    }

    /**
     * Gets the number of clip slots available for a track.
     *
     * @param trackName The name of the track
     * @return The number of clip slots, or 0 if track not found
     */
    public int getTrackClipCount(String trackName) {
        logger.info("BitwigApiFacade: Getting clip count for track '" + trackName + "'");

        Optional<Track> trackOpt = findTrackByName(trackName);
        if (trackOpt.isPresent()) {
            // Return the number of available clip launcher slots
            return trackOpt.get().clipLauncherSlotBank().getSizeOfBank();
        }

        logger.warn("BitwigApiFacade: Track '" + trackName + "' not found for clip count check");
        return 0;
    }

    /**
     * Launches a clip at the specified track and clip index.
     *
     * @param trackName The name of the track containing the clip
     * @param clipIndex The zero-based index of the clip slot to launch
     * @throws BitwigApiException if track is not found, clip index is invalid, or launch fails
     */
    public void launchClip(String trackName, int clipIndex) throws BitwigApiException {
        final String operation = "launchClip";
        logger.info("BitwigApiFacade: Launching clip at " + trackName + "[" + clipIndex + "]");

        BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            // Validate parameters
            ParameterValidator.validateNotEmpty(trackName, "trackName", operation);
            ParameterValidator.validateClipIndex(clipIndex, operation);

            // Find the track using helper method
            Optional<Track> trackOpt = findTrackByName(trackName);
            if (trackOpt.isEmpty()) {
                throw new BitwigApiException(
                    ErrorCode.TRACK_NOT_FOUND,
                    operation,
                    "Track '" + trackName + "' not found",
                    Map.of("trackName", trackName)
                );
            }

            Track targetTrack = trackOpt.get();

            // Validate clip index within track bounds
            ClipLauncherSlotBank slotBank = targetTrack.clipLauncherSlotBank();
            if (clipIndex >= slotBank.getSizeOfBank()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_RANGE,
                    operation,
                    "Clip index " + clipIndex + " out of bounds for track '" + trackName + "' (max: " + (slotBank.getSizeOfBank() - 1) + ")",
                    Map.of("trackName", trackName, "clipIndex", clipIndex, "maxIndex", slotBank.getSizeOfBank() - 1)
                );
            }

            // Launch the clip
            ClipLauncherSlot slot = slotBank.getItemAt(clipIndex);
            slot.launch();

            logger.info("BitwigApiFacade: Successfully launched clip at " + trackName + "[" + clipIndex + "]");
        });
    }

    /**
     * Creates a new track at the requested position.
     */
    public Map<String, Object> createTrack(String type, int position) throws BitwigApiException {
        final String operation = "createTrack";
        logger.info("BitwigApiFacade: Creating " + type + " track at position " + position);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            String normalizedType = type == null ? "instrument" : type.trim().toLowerCase();
            switch (normalizedType) {
                case "audio" -> application.createAudioTrack(position);
                case "instrument" -> application.createInstrumentTrack(position);
                case "effect" -> application.createEffectTrack(position);
                default -> throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER,
                    operation,
                    "track type must be one of: instrument, audio, effect",
                    Map.of("type", type)
                );
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("action", "track_created");
            result.put("type", normalizedType);
            result.put("requested_position", position);
            result.put("message", "Requested creation of " + normalizedType + " track at position " + position + ".");
            return result;
        });
    }

    /** Creates an empty launcher clip without changing the editor selection. */
    public Map<String, Object> createLauncherClip(NoteClipTarget target, int lengthInBeats) throws BitwigApiException {
        final String operation = "createLauncherClip";
        logger.info("BitwigApiFacade: Creating launcher clip");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            if (lengthInBeats <= 0) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_RANGE,
                    operation,
                    "length_in_beats must be positive, got: " + lengthInBeats,
                    Map.of("length_in_beats", lengthInBeats)
                );
            }

            ResolvedLauncherClip resolved = resolveLauncherClipSlot(target, operation);
            resolved.slot().createEmptyClip(lengthInBeats);
            NoteClipTarget resolvedTarget = toNoteClipTarget(resolved);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("action", "launcher_clip_created");
            result.put("target", resolvedTarget.toMap());
            result.put("length_in_beats", lengthInBeats);
            result.put("selection_changed", false);
            result.put("message", "Created launcher clip at track " + resolved.trackIndex()
                + ", scene " + resolved.sceneIndex() + ".");
            return result;
        });
    }

    private static BrowserFilterItemBank observeBrowserFilter(BrowserFilterColumn column, int size) {
        BrowserFilterItemBank bank = column.createItemBank(size);
        bank.scrollPosition().markInterested();
        bank.canScrollForwards().markInterested();
        for (int index = 0; index < bank.getSizeOfBank(); index++) {
            BrowserFilterItem item = bank.getItemAt(index);
            item.exists().markInterested();
            item.name().markInterested();
            item.hitCount().markInterested();
            item.isSelected().markInterested();
        }
        return bank;
    }

    public List<java.nio.file.Path> soundContentLocations(String operation) {
        return runAfterBrowserSettles(operation, () -> {
            try {
                // Bitwig 6.2 Beta 3: application's Preferences > Locations > Sound Content Locations.
                Class<?> appClass = host.getClass().getClassLoader().loadClass("com.bitwig.flt.app.WRT");
                Object app = appClass.getMethod("frz").invoke(null);
                Object prefs = BitwigArrangementReader.invoke(BitwigArrangementReader.invoke(app, "Ofs"), "Dvx");
                List<java.nio.file.Path> paths = new ArrayList<>();
                for (Object location : BitwigArrangementReader.asList(BitwigArrangementReader.invoke(prefs, "AYN"))) {
                    var folder = (java.io.File) BitwigArrangementReader.invoke(location, "FU");
                    paths.add(folder.toPath().toAbsolutePath().normalize());
                }
                return List.copyOf(paths);
            } catch (ReflectiveOperationException error) {
                throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
                    "This Bitwig version does not expose Sound Content Locations to the sample index", error);
            }
        });
    }

    private record PanelResults(String source, String query, String filters, int count, List<String> matches) {}

    public synchronized Map<String, Object> searchBrowserPanel(
            String source, String query, boolean resetFilters, Map<String, String> filters, int limit, String operation) {
        if (browserPanel == null) {
            throw new BitwigApiException(ErrorCode.DEVICE_UNAVAILABLE, operation, "Browser Panel requires the Beta API");
        }
        runAfterBrowserSettles(operation, () -> {
            application.focusPanel("BROWSER");
            return null;
        });
        List<String> sources = runAfterBrowserSettles(operation, () -> {
            if (!browserPanel.exists().get()) {
                throw new BitwigApiException(ErrorCode.DEVICE_UNAVAILABLE, operation,
                    "The Browser Panel is unavailable in the current display profile");
            }
            List<String> names = List.of(browserPanelSources.names().get());
            if (source != null) {
                int index = -1;
                for (int i = 0; i < names.size(); i++) {
                    if (source.equalsIgnoreCase(names.get(i))) {
                        if (index >= 0) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                                "Browser source name is ambiguous: " + source);
                        }
                        index = i;
                    }
                }
                if (index < 0) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                        "Unknown browser source: " + source + ". Omit source to list available_sources.");
                }
                browserPanelSources.selectedIndex().set(index);
            }
            return names;
        });
        if (query != null || resetFilters) {
            runAfterBrowserSettles(operation, () -> {
                if (resetFilters) clearBrowserPanelFilters.invoke();
                if (query != null) browserPanel.searchText().set(query);
                return null;
            });
        }
        if (!filters.isEmpty()) {
            Map<String, Integer> columns = runAfterBrowserSettles(operation, () -> {
                Map<String, Integer> matches = new LinkedHashMap<>();
                for (String name : filters.keySet()) {
                    int match = -1;
                    for (int i = 0; i < browserPanelFilters.getSizeOfBank(); i++) {
                        BrowserFilterColumn column = browserPanelFilters.getItemAt(i);
                        if (!column.exists().get() || !name.equalsIgnoreCase(column.name().get())) continue;
                        if (match >= 0) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                                "Browser Panel filter name is ambiguous: " + name);
                        }
                        match = i;
                    }
                    if (match < 0) {
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                            "Unknown Browser Panel filter: " + name + ". See filter_options.");
                    }
                    matches.put(name, match);
                }
                return matches;
            });
            for (var entry : columns.entrySet()) {
                int index = entry.getValue();
                var bank = browserPanelFilterItems.get(index);
                selectBrowserFilter(bank, entry.getKey(), filters.get(entry.getKey()), operation);
                runAfterBrowserSettles(operation, () -> {
                    bank.scrollPosition().set(0);
                    return null;
                });
            }
        }
        runAfterBrowserSettles(operation, () -> {
            browserPanelResults.scrollPosition().set(0);
            return null;
        });
        PanelResults previous = null;
        int stableReads = 0;
        for (int attempt = 0; attempt < 12; attempt++) {
            PanelResults current = runAfterBrowserSettles(operation, () -> {
                List<String> matches = new ArrayList<>();
                for (int i = 0; i < limit; i++) {
                    BrowserResultsItem row = browserPanelResults.getItemAt(i);
                    if (row.exists().get()) {
                        String name = row.name().get();
                        if (!name.isBlank()) matches.add(name);
                    }
                }
                return new PanelResults(browserPanel.selectedSourceName().get(), browserPanel.searchText().get(),
                    browserPanel.filterSummary().get(), browserPanel.resultsColumn().entryCount().get(), matches);
            });
            stableReads = current.equals(previous) ? stableReads + 1 : 0;
            previous = current;
            if (stableReads >= 2 && (query == null || query.equals(current.query()))
                    && (source == null || source.equalsIgnoreCase(current.source()))
                    && current.matches().size() == Math.min(limit, current.count())) {
                return Map.of("source", current.source(), "query", current.query(), "filter_summary", current.filters(),
                    "available_sources", sources, "matches", current.matches(), "result_count", current.count(),
                    "truncated", current.count() > current.matches().size(),
                    "filter_options", runAfterBrowserSettles(operation, this::browserPanelFilterOptions));
            }
        }
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, operation,
            "Browser Panel results did not settle. Show the right-hand Browser Panel and try again.");
    }

    private List<Map<String, Object>> browserPanelFilterOptions() {
        List<Map<String, Object>> sections = new ArrayList<>();
        for (int i = 0; i < browserPanelFilters.getSizeOfBank(); i++) {
            BrowserFilterColumn column = browserPanelFilters.getItemAt(i);
            if (!column.exists().get()) continue;
            BrowserFilterItemBank bank = browserPanelFilterItems.get(i);
            List<Map<String, Object>> options = new ArrayList<>();
            for (int row = 0; row < bank.getSizeOfBank(); row++) {
                BrowserFilterItem item = bank.getItemAt(row);
                if (item.exists().get()) {
                    options.add(Map.of("name", item.name().get(), "hit_count", item.hitCount().get(),
                        "selected", item.isSelected().get()));
                }
            }
            sections.add(Map.of("name", column.name().get(), "summary", column.filterSummary().get(),
                "options", options, "truncated", bank.canScrollForwards().get()));
        }
        return sections;
    }

    public synchronized Map<String, Object> searchPopupBrowser(int trackIndex, String query,
            Map<String, String> filters, int limit, String operation) {
        TrackResolution target = resolveTrack(trackIndex, null, null, operation);
        runAfterBrowserSettles(operation, () -> {
            if (popupBrowser.exists().get()) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Close the currently open popup browser first");
            }
            browserCursorTrack.selectChannel(target.track());
            return null;
        });
        runAfterBrowserSettles(operation, () -> {
            if (popupBrowser.exists().get()) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Another popup browser is open");
            }
            browserCursorTrack.endOfDeviceChainInsertionPoint().browse();
            return null;
        });
        try {
            runAfterBrowserSettles(operation, () -> {
                if (!popupBrowser.exists().get()) {
                    throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation, "Bitwig did not open the insertion browser");
                }
                popupWildcards.forEach(item -> item.isSelected().set(true));
                return null;
            });
            waitForBrowserResults(operation);
            for (var entry : filters.entrySet()) {
                selectBrowserFilter(popupFilters.get(entry.getKey()), entry.getKey(), entry.getValue(), operation);
            }
            var available = runAfterBrowserSettles(operation, () -> {
                Map<String, List<String>> options = new LinkedHashMap<>();
                popupFilters.forEach((field, bank) -> options.put(field, browserFilterNames(bank)));
                popupResults.scrollPosition().set(0);
                return options;
            });
            // BrowserSearch.searchText is beta-only. Read fixed pages without changing the user's query.
            var matches = new ArrayList<String>();
            var matchesQuery = popupQuery(query);
            int count = 0;
            int scanned = 0;
            boolean more = false;
            for (int page = 0; page < 16; page++) {
                int start = page * Constants.BROWSER_RESULT_COUNT;
                PopupPage rows = runAfterBrowserSettles(operation, () -> readPopupPage(start));
                scanned += rows.names().size();
                for (String name : rows.names()) {
                    if (matchesQuery.test(name)) {
                        count++;
                        if (matches.size() < limit) matches.add(name);
                    }
                }
                more = rows.more();
                if (!more || count > limit || rows.names().isEmpty()) break;
            }
            return Map.of("track_index", trackIndex, "query", query, "filters", filters,
                "filter_options", available, "matches", matches, "result_count", count,
                "scanned_count", scanned, "truncated", count > limit || more);
        } finally {
            runAfterBrowserSettles(operation, () -> {
                if (popupBrowser.exists().get()) popupBrowser.cancel();
                return null;
            });
        }
    }

    private record PopupPage(List<String> names, boolean more) {}

    private PopupPage readPopupPage(int start) {
        var names = new ArrayList<String>();
        // The last page can overlap the previous one when the host clamps the scroll position.
        int skip = Math.max(0, start - popupResults.scrollPosition().get());
        for (int i = skip; i < popupResults.getSizeOfBank(); i++) {
            BrowserResultsItem item = popupResults.getItemAt(i);
            if (item.exists().get()) names.add(item.name().get());
        }
        boolean more = popupResults.canScrollForwards().get();
        if (more) popupResults.scrollPosition().set(start + Constants.BROWSER_RESULT_COUNT);
        return new PopupPage(names, more);
    }

    static Predicate<String> popupQuery(String query) {
        var words = query.toLowerCase(java.util.Locale.ROOT).split("\\s+");
        return name -> {
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            for (String word : words) {
                if (!lower.contains(word)) return false;
            }
            return true;
        };
    }

    private void selectBrowserFilter(BrowserFilterItemBank bank, String field, String value, String operation) {
        runAfterBrowserSettles(operation, () -> {
            bank.scrollPosition().set(0);
            return null;
        });
        for (int page = 0; page < 16; page++) {
            boolean selected = runAfterBrowserSettles(operation, () -> {
                for (int i = 0; i < bank.getSizeOfBank(); i++) {
                    BrowserFilterItem item = bank.getItemAt(i);
                    if (item.exists().get() && value.equalsIgnoreCase(item.name().get())) {
                        item.isSelected().set(true);
                        return true;
                    }
                }
                return false;
            });
            if (selected) return;
            if (!bank.canScrollForwards().get()) break;
            runAfterBrowserSettles(operation, () -> {
                bank.scrollPageForwards();
                return null;
            });
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Browser filter value was not found: " + field + "=" + value);
    }

    private static List<String> browserFilterNames(BrowserFilterItemBank bank) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < bank.getSizeOfBank(); i++) {
            BrowserFilterItem item = bank.getItemAt(i);
            if (item.exists().get() && item.hitCount().get() > 0) names.add(item.name().get());
        }
        return names;
    }

    public synchronized Map<String, Object> searchInstruments(String query, String scope, int limit) throws BitwigApiException {
        final String operation = "searchInstruments";
        logger.info("BitwigApiFacade: Searching instruments");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            String normalizedQuery = ParameterValidator.validateNotEmpty(query, "query", operation);
            int normalizedLimit = limit <= 0 ? 10 : Math.min(limit, Constants.BROWSER_RESULT_COUNT);
            List<BrowserSearchScope> scopes = browserScopes(scope, operation);
            List<Map<String, Object>> matches = new ArrayList<>();

            for (BrowserSearchScope browserScope : scopes) {
                List<BrowserMatch> scopeMatches = collectBrowserMatches(browserScope, normalizedQuery, normalizedLimit);
                for (BrowserMatch match : scopeMatches) {
                    matches.add(browserMatchToMap(match));
                    if (matches.size() >= normalizedLimit) {
                        break;
                    }
                }
                if (matches.size() >= normalizedLimit) {
                    break;
                }
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("query", normalizedQuery);
            result.put("scope", normalizedScope(scope));
            result.put("matches", matches);
            result.put("match_count", matches.size());
            return result;
        });
    }

    public synchronized Map<String, Object> loadInstrument(
            String query, String scope, Integer trackIndex, String trackName, boolean exact) throws BitwigApiException {
        final String operation = "loadInstrument";
        logger.info("BitwigApiFacade: Loading instrument");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            String normalizedQuery = ParameterValidator.validateNotEmpty(query, "query", operation);
            TrackResolution trackResolution = resolveLoadTargetTrack(trackIndex, trackName, operation);
            runAfterBrowserSettles(operation, () -> {
                browserCursorTrack.selectChannel(trackResolution.track());
                return null;
            });

            waitForBrowserResults(operation);
            BrowserMatch match = resolveBrowserMatch(normalizedQuery, scope, exact, operation);
            BrowserSearchScope browserScope = browserScope(match.scope(), operation);
            prepareBrowserScope(browserScope, operation);
            moveBrowserResultsToPage(browserScope.results(), match.pageIndex(), operation);
            runAfterBrowserSettles(operation, () -> {
                browserScope.results().getItemAt(match.resultIndex()).isSelected().set(true);
                deviceBrowser.commitSelectedResult();
                return null;
            });

            Map<String, Object> target = new LinkedHashMap<>();
            target.put("track_index", trackResolution.trackIndex());
            target.put("track_name", trackResolution.trackName());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("action", "instrument_loaded");
            result.put("query", normalizedQuery);
            result.put("scope", match.scope());
            result.put("instrument_name", match.name());
            result.put("exact_match", match.exact());
            result.put("target", target);
            result.put("message", "Loaded '" + match.name() + "' on track " + trackResolution.trackIndex() + ".");
            return result;
        });
    }

    private TrackResolution resolveLoadTargetTrack(Integer trackIndex, String trackName, String operation) {
        if (trackIndex != null) {
            return resolveTrack(trackIndex, null, null, operation);
        }
        if (trackName != null && !trackName.trim().isEmpty()) {
            return resolveTrack(null, trackName, null, operation);
        }
        if (!cursorTrack.exists().get()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No track is currently selected");
        }
        int selectedTrackIndex = cursorTrack.position().get();
        return resolveTrack(selectedTrackIndex, null, null, operation);
    }

    private BrowserMatch resolveBrowserMatch(String query, String scope, boolean exact, String operation) {
        List<Map<String, Object>> allMatches = new ArrayList<>();
        for (BrowserSearchScope browserScope : browserScopes(scope, operation)) {
            List<BrowserMatch> matches = collectBrowserMatches(browserScope, query, Constants.BROWSER_RESULT_COUNT);
            for (BrowserMatch match : matches) {
                if (!exact || match.exact()) {
                    allMatches.add(browserMatchToMap(match));
                }
            }

            Optional<BrowserMatch> best = matches.stream()
                .filter(match -> !exact || match.exact())
                .findFirst();
            if (best.isPresent()) {
                return best.get();
            }
        }

        throw new BitwigApiException(
            ErrorCode.DEVICE_NOT_FOUND,
            operation,
            "No browser result found for '" + query + "'",
            Map.of("query", query, "scope", normalizedScope(scope), "matches", allMatches)
        );
    }

    private List<BrowserMatch> collectBrowserMatches(BrowserSearchScope browserScope, String query, int limit) {
        prepareBrowserScope(browserScope, "collectBrowserMatches");
        BrowserResultsItemBank results = browserScope.results();
        resetBrowserResultsToFirstPage(results, "collectBrowserMatches");
        List<BrowserMatch> exactMatches = new ArrayList<>();
        List<BrowserMatch> partialMatches = new ArrayList<>();
        String normalizedQuery = query.toLowerCase();

        for (int page = 0; page < Constants.BROWSER_MAX_SCAN_PAGES; page++) {
            for (int i = 0; i < results.getSizeOfBank(); i++) {
                BrowserResultsItem item = results.getItemAt(i);
                if (!item.exists().get()) {
                    continue;
                }
                String name = item.name().get();
                if (name == null || name.isBlank()) {
                    continue;
                }

                boolean exact = name.equalsIgnoreCase(query);
                if (exact) {
                    exactMatches.add(new BrowserMatch(browserScope.scope(), page, i, name, true));
                } else if (name.toLowerCase().contains(normalizedQuery)) {
                    partialMatches.add(new BrowserMatch(browserScope.scope(), page, i, name, false));
                }

                if (exactMatches.size() + partialMatches.size() >= limit) {
                    return combineBrowserMatches(exactMatches, partialMatches, limit);
                }
            }

            if (!results.canScrollForwards().get()) {
                break;
            }
            results.scrollPageForwards();
            waitForBrowserResults("collectBrowserMatches");
        }

        return combineBrowserMatches(exactMatches, partialMatches, limit);
    }

    private List<BrowserMatch> combineBrowserMatches(
            List<BrowserMatch> exactMatches, List<BrowserMatch> partialMatches, int limit) {
        List<BrowserMatch> matches = new ArrayList<>();
        for (BrowserMatch match : exactMatches) {
            matches.add(match);
            if (matches.size() >= limit) {
                return matches;
            }
        }
        for (BrowserMatch match : partialMatches) {
            matches.add(match);
            if (matches.size() >= limit) {
                return matches;
            }
        }
        return matches;
    }

    private Map<String, Object> browserMatchToMap(BrowserMatch match) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("scope", match.scope());
        map.put("page_index", match.pageIndex());
        map.put("result_index", match.resultIndex());
        map.put("name", match.name());
        map.put("exact", match.exact());
        return map;
    }

    private void prepareBrowserScope(BrowserSearchScope browserScope, String operation) {
        ensureBrowserCursorTarget(operation);
        runAfterBrowserSettles(operation, () -> {
            browserCursorTrack.endOfDeviceChainInsertionPoint().browse();
            deviceBrowser.startBrowsing();
            deviceBrowser.activateSession(browserScope.session());
            clearBrowserFilters(browserScope.session());
            return null;
        });
        waitForBrowserResults(operation);
    }

    private void ensureBrowserCursorTarget(String operation) {
        if (browserCursorTrack.exists().get()) {
            return;
        }

        Track targetTrack = null;
        if (cursorTrack.exists().get()) {
            int selectedTrackIndex = cursorTrack.position().get();
            if (selectedTrackIndex >= 0 && selectedTrackIndex < trackBank.getSizeOfBank()) {
                Track selectedTrack = trackBank.getItemAt(selectedTrackIndex);
                if (selectedTrack.exists().get()) {
                    targetTrack = selectedTrack;
                }
            }
        }
        if (targetTrack == null) {
            for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                Track candidate = trackBank.getItemAt(i);
                if (candidate.exists().get()) {
                    targetTrack = candidate;
                    break;
                }
            }
        }
        if (targetTrack == null) {
            throw new BitwigApiException(
                ErrorCode.TRACK_NOT_FOUND,
                operation,
                "A project track is required to open the Bitwig device browser"
            );
        }

        Track resolvedTarget = targetTrack;
        runAfterBrowserSettles(operation, () -> {
            browserCursorTrack.selectChannel(resolvedTarget);
            return null;
        });
    }

    private void clearBrowserFilters(BrowsingSession session) {
        try {
            if (session instanceof DeviceBrowsingSession deviceSession) {
                selectWildcardFilter(deviceSession.getCategoryFilter());
                selectWildcardFilter(deviceSession.getDeviceTypeFilter());
                selectWildcardFilter(deviceSession.getFileTypeFilter());
            } else if (session instanceof PresetBrowsingSession presetSession) {
                selectWildcardFilter(presetSession.getCategoryFilter());
                selectWildcardFilter(presetSession.getPresetTypeFilter());
                selectWildcardFilter(presetSession.getFileTypeFilter());
                selectWildcardFilter(presetSession.getCreatorFilter());
                selectWildcardFilter(presetSession.getTagsFilter());
            }
        } catch (Exception e) {
            logger.info("BitwigApiFacade: Browser filter reset skipped: " + e.getMessage());
        }
    }

    private void selectWildcardFilter(BrowserFilterColumn column) {
        if (column != null) {
            column.getWildcardItem().isSelected().set(true);
        }
    }

    private void waitForBrowserResults(String operation) {
        runAfterBrowserSettles(operation, () -> null);
    }

    private void resetBrowserResultsToFirstPage(BrowserResultsItemBank results, String operation) {
        for (int i = 0; i < Constants.BROWSER_MAX_SCAN_PAGES && results.canScrollBackwards().get(); i++) {
            results.scrollPageBackwards();
            waitForBrowserResults(operation);
        }
    }

    private void moveBrowserResultsToPage(BrowserResultsItemBank results, int pageIndex, String operation) {
        resetBrowserResultsToFirstPage(results, operation);
        for (int i = 0; i < pageIndex && results.canScrollForwards().get(); i++) {
            results.scrollPageForwards();
            waitForBrowserResults(operation);
        }
    }

    private List<BrowserSearchScope> browserScopes(String scope, String operation) {
        String normalized = normalizedScope(scope);
        if ("all".equals(normalized)) {
            return List.of(
                new BrowserSearchScope("device", deviceBrowsingSession, deviceBrowserResults),
                new BrowserSearchScope("preset", presetBrowsingSession, presetBrowserResults)
            );
        }
        return List.of(browserScope(normalized, operation));
    }

    private BrowserSearchScope browserScope(String scope, String operation) {
        String normalized = normalizedScope(scope);
        return switch (normalized) {
            case "device" -> new BrowserSearchScope("device", deviceBrowsingSession, deviceBrowserResults);
            case "preset" -> new BrowserSearchScope("preset", presetBrowsingSession, presetBrowserResults);
            default -> throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "scope must be one of: all, device, preset",
                Map.of("scope", scope)
            );
        };
    }

    private String normalizedScope(String scope) {
        if (scope == null || scope.trim().isEmpty()) {
            return "all";
        }
        return scope.trim().toLowerCase();
    }

    public Map<String, Object> createScene(String name) throws BitwigApiException {
        final String operation = "createScene";
        logger.info("BitwigApiFacade: Creating scene");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                if (project == null) {
                    throw new BitwigApiException(
                        ErrorCode.BITWIG_API_ERROR, operation, "Project API is not available");
                }

                String normalizedName = name == null ? null : name.trim();
                SceneBankFacade.SceneSnapshot before = requireStableSceneSnapshot(operation);
                int sceneIndex = before.count();
                int expectedCount = before.count() + 1;

                runSceneCommand(operation, project::createScene);
                SceneBankFacade.SceneSnapshot after = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.count() == expectedCount && snapshot.scene(sceneIndex) != null,
                    "the newly created scene at index " + sceneIndex
                );

                if (normalizedName != null && !normalizedName.isEmpty()) {
                    Scene scene = requireSceneByIndex(sceneIndex, operation);
                    runSceneCommand(operation, () -> scene.name().set(normalizedName));
                    after = requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.count() == expectedCount
                            && snapshot.scene(sceneIndex) != null
                            && normalizedName.equals(snapshot.scene(sceneIndex).name()),
                        "scene " + sceneIndex + " to be named '" + normalizedName + "'"
                    );
                }

                return buildSceneCreatedResult(after.scene(sceneIndex));
            }
        });
    }

    static Map<String, Object> buildSceneCreatedResult(SceneBankFacade.SceneState scene) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("action", "scene_created");
        result.put("scene_index", scene.index());
        result.put("scene", scene.toMap());
        result.put("message", "Created scene at index " + scene.index() + ".");
        return result;
    }

    public Map<String, Object> getSceneInfo(int sceneIndex) throws BitwigApiException {
        final String operation = "getSceneInfo";
        logger.info("BitwigApiFacade: Getting scene info at index " + sceneIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            SceneBankFacade.SceneSnapshot snapshot = requireSceneSnapshot(
                operation,
                current -> current.scene(sceneIndex) != null,
                "scene " + sceneIndex + " to become addressable"
            );
            SceneBankFacade.SceneState scene = snapshot.scene(sceneIndex);
            if (scene == null) {
                throw new BitwigApiException(
                    ErrorCode.SCENE_NOT_FOUND,
                    operation,
                    "Scene at index " + sceneIndex + " does not exist",
                    Map.of("scene_index", sceneIndex)
                );
            }
            return scene.toMap();
        });
    }

    public Map<String, Object> renameScene(int sceneIndex, String name) throws BitwigApiException {
        final String operation = "renameScene";
        logger.info("BitwigApiFacade: Renaming scene " + sceneIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                String normalizedName = ParameterValidator.validateNotEmpty(name, "name", operation);
                Scene scene = requireSceneByIndex(sceneIndex, operation);
                runSceneCommand(operation, () -> scene.name().set(normalizedName));
                SceneBankFacade.SceneSnapshot after = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.scene(sceneIndex) != null
                        && normalizedName.equals(snapshot.scene(sceneIndex).name()),
                    "scene " + sceneIndex + " to be renamed"
                );

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("action", "scene_renamed");
                result.put("scene", after.scene(sceneIndex).toMap());
                result.put("message", "Renamed scene " + sceneIndex + " to '" + normalizedName + "'.");
                return result;
            }
        });
    }

    public Map<String, Object> deleteScene(int sceneIndex) throws BitwigApiException {
        final String operation = "deleteScene";
        logger.info("BitwigApiFacade: Deleting scene " + sceneIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                SceneBankFacade.SceneSnapshot before = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.scene(sceneIndex) != null,
                    "scene " + sceneIndex + " to become addressable"
                );
                SceneBankFacade.SceneState deletedState = before.scene(sceneIndex);
                Scene scene = requireSceneByIndex(sceneIndex, operation);
                runSceneCommand(operation, scene::deleteObject);
                int expectedCount = before.count() - 1;
                requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.count() == expectedCount,
                    "scene " + sceneIndex + " to be deleted"
                );

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("action", "scene_deleted");
                result.put("scene_index", sceneIndex);
                result.put("scene_name", deletedState.name());
                result.put("message", "Deleted scene " + sceneIndex + ".");
                return result;
            }
        });
    }

    public Map<String, Object> duplicateScene(int sceneIndex, Integer destinationIndex) throws BitwigApiException {
        final String operation = "duplicateScene";
        logger.info("BitwigApiFacade: Duplicating scene " + sceneIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                SceneBankFacade.SceneSnapshot before = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.scene(sceneIndex) != null,
                    "source scene " + sceneIndex + " to become addressable"
                );
                Scene source = requireSceneByIndex(sceneIndex, operation);
                Integer resolvedDestinationIndex = destinationIndex;

                if (resolvedDestinationIndex == null) {
                    runSceneCommand(operation, source::duplicateObject);
                    int expectedCount = before.count() + 1;
                    requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.count() == expectedCount,
                        "the duplicated scene to be created"
                    );
                } else {
                    ParameterValidator.validateSceneIndex(resolvedDestinationIndex, operation);
                    Scene destination = requireSceneByIndex(resolvedDestinationIndex, operation);
                    runSceneCommand(
                        operation,
                        () -> destination.replaceInsertionPoint().copySlotsOrScenes(source)
                    );
                }

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("action", "scene_duplicated");
                result.put("source_scene_index", sceneIndex);
                result.put("destination_scene_index", resolvedDestinationIndex);
                result.put("message", "Duplicated scene " + sceneIndex + ".");
                return result;
            }
        });
    }

    public Map<String, Object> insertScene(int referenceSceneIndex, String position, String name) throws BitwigApiException {
        final String operation = "insertScene";
        logger.info("BitwigApiFacade: Inserting scene " + position + " scene " + referenceSceneIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                if (project == null) {
                    throw new BitwigApiException(
                        ErrorCode.BITWIG_API_ERROR, operation, "Project API is not available");
                }

                String normalizedPosition = normalizeSceneInsertPosition(position, operation);
                String normalizedName = name == null ? null : name.trim();
                SceneBankFacade.SceneSnapshot before = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.scene(referenceSceneIndex) != null,
                    "reference scene " + referenceSceneIndex + " to become addressable"
                );
                int createdSceneIndex = before.count();
                int expectedCount = before.count() + 1;
                int expectedInsertedSceneIndex = "before".equals(normalizedPosition)
                    ? referenceSceneIndex
                    : referenceSceneIndex + 1;

                runSceneCommand(operation, project::createScene);
                SceneBankFacade.SceneSnapshot afterCreate = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.count() == expectedCount
                        && snapshot.scene(createdSceneIndex) != null,
                    "the scene used for insertion to be created"
                );

                String originalCreatedName = afterCreate.scene(createdSceneIndex).name();
                String finalName = normalizedName == null || normalizedName.isEmpty()
                    ? originalCreatedName
                    : normalizedName;
                String marker = "__bitwig_mcp_insert_" + UUID.randomUUID();
                boolean markerApplied = false;
                try {
                    Scene markedCreatedScene = requireSceneByIndex(createdSceneIndex, operation);
                    runSceneCommand(operation, () -> markedCreatedScene.name().set(marker));
                    requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.scene(createdSceneIndex) != null
                            && marker.equals(snapshot.scene(createdSceneIndex).name()),
                        "the inserted scene identity marker to be applied"
                    );
                    markerApplied = true;

                    Scene reference = requireSceneByIndex(referenceSceneIndex, operation);
                    Scene createdSceneForMove = requireSceneByIndex(createdSceneIndex, operation);
                    long revision = sceneBankFacade.revision();
                    if ("before".equals(normalizedPosition)) {
                        runSceneCommand(
                            operation,
                            () -> reference.replaceInsertionPoint().moveSlotsOrScenes(createdSceneForMove)
                        );
                    } else {
                        runSceneCommand(
                            operation,
                            () -> reference.nextSceneInsertionPoint().moveSlotsOrScenes(createdSceneForMove)
                        );
                    }

                    SceneBankFacade.SceneSnapshot afterMove = requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.count() == expectedCount
                            && snapshot.scene(expectedInsertedSceneIndex) != null
                            && marker.equals(snapshot.scene(expectedInsertedSceneIndex).name()),
                        "the new scene to reach index " + expectedInsertedSceneIndex,
                        revision
                    );

                    Scene insertedScene = requireSceneByIndex(expectedInsertedSceneIndex, operation);
                    runSceneCommand(operation, () -> insertedScene.name().set(finalName));
                    afterMove = requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.scene(expectedInsertedSceneIndex) != null
                            && finalName.equals(snapshot.scene(expectedInsertedSceneIndex).name()),
                        "the inserted scene name to be restored"
                    );
                    markerApplied = false;

                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("action", "scene_inserted");
                    result.put("reference_scene_index", referenceSceneIndex);
                    result.put("position", normalizedPosition);
                    result.put("scene", afterMove.scene(expectedInsertedSceneIndex).toMap());
                    result.put("message", "Inserted scene " + normalizedPosition
                        + " scene " + referenceSceneIndex + ".");
                    return result;
                } finally {
                    if (markerApplied) {
                        restoreSceneMarker(marker, finalName, operation);
                    }
                }
            }
        });
    }

    public Map<String, Object> moveScene(int sceneIndex, int destinationIndex) throws BitwigApiException {
        final String operation = "moveScene";
        logger.info("BitwigApiFacade: Moving scene " + sceneIndex + " to " + destinationIndex);

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            synchronized (sceneOperationLock) {
                ParameterValidator.validateSceneIndex(destinationIndex, operation);
                SceneBankFacade.SceneSnapshot before = requireSceneSnapshot(
                    operation,
                    snapshot -> snapshot.scene(sceneIndex) != null
                        && snapshot.scene(destinationIndex) != null,
                    "the source and destination scenes to become addressable"
                );
                if (sceneIndex == destinationIndex) {
                    return Map.of(
                        "action", "scene_moved",
                        "source_scene_index", sceneIndex,
                        "destination_scene_index", destinationIndex,
                        "message", "Scene " + sceneIndex + " is already at the destination index."
                    );
                }

                String originalName = before.scene(sceneIndex).name();
                String marker = "__bitwig_mcp_move_" + UUID.randomUUID();
                boolean markerApplied = false;
                try {
                    Scene markedSource = requireSceneByIndex(sceneIndex, operation);
                    runSceneCommand(operation, () -> markedSource.name().set(marker));
                    requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.scene(sceneIndex) != null
                            && marker.equals(snapshot.scene(sceneIndex).name()),
                        "the moved scene identity marker to be applied"
                    );
                    markerApplied = true;

                    Scene sourceForMove = requireSceneByIndex(sceneIndex, operation);
                    Scene destination = requireSceneByIndex(destinationIndex, operation);
                    long revision = sceneBankFacade.revision();
                    runSceneCommand(
                        operation,
                        () -> destination.replaceInsertionPoint().moveSlotsOrScenes(sourceForMove)
                    );
                    requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.scene(destinationIndex) != null
                            && marker.equals(snapshot.scene(destinationIndex).name()),
                        "scene " + sceneIndex + " to reach index " + destinationIndex,
                        revision
                    );

                    Scene movedScene = requireSceneByIndex(destinationIndex, operation);
                    runSceneCommand(operation, () -> movedScene.name().set(originalName));
                    requireSceneSnapshot(
                        operation,
                        snapshot -> snapshot.scene(destinationIndex) != null
                            && originalName.equals(snapshot.scene(destinationIndex).name()),
                        "the moved scene name to be restored"
                    );
                    markerApplied = false;

                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("action", "scene_moved");
                    result.put("source_scene_index", sceneIndex);
                    result.put("destination_scene_index", destinationIndex);
                    result.put("message", "Moved scene " + sceneIndex + " to " + destinationIndex + ".");
                    return result;
                } finally {
                    if (markerApplied) {
                        restoreSceneMarker(marker, originalName, operation);
                    }
                }
            }
        });
    }

    private String normalizeSceneInsertPosition(String position, String operation) {
        String normalized = position == null ? "after" : position.trim().toLowerCase();
        if (!normalized.equals("before") && !normalized.equals("after")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "position must be one of: before, after",
                Map.of("position", position)
            );
        }
        return normalized;
    }

    private void restoreSceneMarker(String marker, String restoredName, String operation) {
        try {
            SceneBankFacade.SceneSnapshot snapshot = requireSceneSnapshot(
                operation,
                current -> current.scenes().stream().anyMatch(scene -> marker.equals(scene.name())),
                "the temporarily marked scene to become addressable"
            );
            SceneBankFacade.SceneState marked = snapshot.scenes().stream()
                .filter(scene -> marker.equals(scene.name()))
                .findFirst()
                .orElse(null);
            if (marked == null) {
                return;
            }
            Scene scene = requireSceneByIndex(marked.index(), operation);
            runSceneCommand(operation, () -> scene.name().set(restoredName));
            requireSceneSnapshot(
                operation,
                current -> current.scene(marked.index()) != null
                    && restoredName.equals(current.scene(marked.index()).name()),
                "the temporary scene marker to be removed"
            );
        } catch (RuntimeException cleanupFailure) {
            logger.error("BitwigApiFacade: Failed to restore temporary scene marker", cleanupFailure);
        }
    }

    public Map<String, Object> applyLauncherArrangement(List<Map<String, Object>> scenes) throws BitwigApiException {
        final String operation = "applyLauncherArrangement";
        logger.info("BitwigApiFacade: Applying launcher arrangement");

        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            if (scenes == null || scenes.isEmpty()) {
                throw new BitwigApiException(ErrorCode.MISSING_REQUIRED_PARAMETER, operation, "scenes must contain at least one scene");
            }

            List<Map<String, Object>> sceneResults = new ArrayList<>();
            int clipCount = 0;
            int noteCount = 0;

            for (Map<String, Object> sceneSpec : scenes) {
                int sceneIndex = requireInteger(sceneSpec, "scene_index", operation);
                ParameterValidator.validateSceneIndex(sceneIndex, operation);
                String sceneName = optionalString(sceneSpec, "scene_name", operation);

                List<Map<String, Object>> clipSpecs = requireObjectList(sceneSpec, "clips", operation);
                if (clipSpecs.isEmpty()) {
                    throw new BitwigApiException(
                        ErrorCode.MISSING_REQUIRED_PARAMETER,
                        operation,
                        "clips must contain at least one clip",
                        Map.of("scene_index", sceneIndex)
                    );
                }

                List<Map<String, Object>> clipResults = new ArrayList<>();
                boolean sceneNameApplied = false;
                for (Map<String, Object> clipSpec : clipSpecs) {
                    int lengthInBeats = optionalInteger(clipSpec, "length_in_beats", operation, 4);
                    ParameterValidator.validatePositiveCount(lengthInBeats, "length_in_beats", operation);
                    String writeMode = normalizeLauncherWriteMode(
                        optionalString(clipSpec, "write_mode", operation), operation);

                    NoteClipTarget target = targetFromArrangementClip(clipSpec, sceneIndex, sceneName, operation);
                    Map<String, Object> clipResult = prepareLauncherClipForWrite(
                        target, lengthInBeats, writeMode, operation);
                    if (!sceneNameApplied && sceneName != null) {
                        applySceneName(sceneIndex, sceneName, operation);
                        sceneNameApplied = true;
                    }

                    int channel = optionalInteger(clipSpec, "channel", operation, 0);
                    ParameterValidator.validateMidiChannel(channel, operation);
                    double stepSizeBeats = optionalDouble(clipSpec, "step_size_beats", operation, 0.25);
                    ParameterValidator.validatePositiveDuration(stepSizeBeats, "step_size_beats", operation);

                    int writtenNotes = writeLauncherClipNotes(
                        target,
                        channel,
                        stepSizeBeats,
                        requireObjectList(clipSpec, "notes", operation),
                        operation
                    );

                    Map<String, Object> clipSummary = new LinkedHashMap<>(clipResult);
                    clipSummary.put("notes_written", writtenNotes);
                    clipResults.add(clipSummary);
                    clipCount++;
                    noteCount += writtenNotes;
                }

                Map<String, Object> sceneResult = new LinkedHashMap<>();
                sceneResult.put("scene_index", sceneIndex);
                sceneResult.put("scene_name", sceneName);
                sceneResult.put("clips", clipResults);
                sceneResults.add(sceneResult);
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("action", "launcher_arrangement_applied");
            result.put("scenes", sceneResults);
            result.put("scene_count", sceneResults.size());
            result.put("clip_count", clipCount);
            result.put("note_count", noteCount);
            result.put("message", "Applied " + sceneResults.size() + " scene(s), " + clipCount
                + " clip(s), and " + noteCount + " note(s).");
            return result;
        });
    }

    private String normalizeLauncherWriteMode(String writeMode, String operation) {
        String normalized = writeMode == null ? "replace" : writeMode.trim().toLowerCase();
        if (!normalized.equals("replace") && !normalized.equals("merge")) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER,
                operation,
                "write_mode must be one of: replace, merge",
                Map.of("write_mode", writeMode)
            );
        }
        return normalized;
    }

    private Map<String, Object> prepareLauncherClipForWrite(
            NoteClipTarget target, int lengthInBeats, String writeMode, String operation) {
        ResolvedLauncherClip resolved = resolveLauncherClipSlot(target, operation);
        ClipLauncherSlot slot = resolved.slot();
        boolean hadContent = slot.hasContent().get();

        if ("replace".equals(writeMode) && hadContent) {
            runLauncherSlotCommandAndAwait(
                slot, slot::deleteObject, false, resolved, operation, "launcher clip deletion");
        }
        if ("replace".equals(writeMode) || !hadContent) {
            runLauncherSlotCommandAndAwait(
                slot, () -> slot.createEmptyClip(lengthInBeats), true, resolved, operation,
                "launcher clip creation");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("action", hadContent
            ? ("replace".equals(writeMode) ? "launcher_clip_replaced" : "launcher_clip_reused")
            : "launcher_clip_created");
        result.put("target", toNoteClipTarget(resolved).toMap());
        result.put("write_mode", writeMode);
        result.put("replaced_existing", hadContent && "replace".equals(writeMode));
        result.put("length_in_beats", lengthInBeats);
        result.put("selection_changed", false);
        return result;
    }

    private void runLauncherSlotCommandAndAwait(
            ClipLauncherSlot slot,
            Runnable command,
            boolean expectedContent,
            ResolvedLauncherClip resolved,
            String operation,
            String expectedState) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        long deadlineNanos = System.nanoTime()
            + TimeUnit.MILLISECONDS.toNanos(Constants.LAUNCHER_SLOT_STATE_TIMEOUT_MS);
        AtomicReference<Runnable> poller = new AtomicReference<>();

        poller.set(() -> {
            try {
                if (slot.hasContent().get() == expectedContent) {
                    latch.countDown();
                } else if (System.nanoTime() >= deadlineNanos) {
                    failure.set(new BitwigApiException(
                        ErrorCode.BITWIG_TIMEOUT,
                        operation,
                        "Timed out waiting for " + expectedState + " at track "
                            + resolved.trackIndex() + ", scene " + resolved.sceneIndex(),
                        Map.of(
                            "track_index", resolved.trackIndex(),
                            "scene_index", resolved.sceneIndex(),
                            "expected_has_content", expectedContent
                        )
                    ));
                    latch.countDown();
                } else {
                    host.scheduleTask(poller.get(), Constants.LAUNCHER_SLOT_POLL_DELAY_MS);
                }
            } catch (RuntimeException e) {
                failure.set(e);
                latch.countDown();
            }
        });

        host.scheduleTask(() -> {
            try {
                command.run();
                host.requestFlush();
                host.scheduleTask(poller.get(), Constants.LAUNCHER_SLOT_POLL_DELAY_MS);
            } catch (RuntimeException e) {
                failure.set(e);
                latch.countDown();
            }
        }, 0);

        try {
            long waitMillis = Constants.LAUNCHER_SLOT_STATE_TIMEOUT_MS
                + Constants.LAUNCHER_CURSOR_SETTLE_TIMEOUT_MS;
            if (!latch.await(waitMillis, TimeUnit.MILLISECONDS)) {
                throw new BitwigApiException(
                    ErrorCode.BITWIG_TIMEOUT,
                    operation,
                    "Timed out while dispatching " + expectedState
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(
                ErrorCode.BITWIG_TIMEOUT,
                operation,
                "Interrupted while waiting for " + expectedState,
                e
            );
        }

        RuntimeException exception = failure.get();
        if (exception != null) {
            throw exception;
        }
    }

    private NoteClipTarget targetFromArrangementClip(
            Map<String, Object> clipSpec, int sceneIndex, String sceneName, String operation) {
        return new NoteClipTarget(
            optionalIntegerOrNull(clipSpec, "track_index", operation),
            optionalString(clipSpec, "track_name", operation),
            optionalString(clipSpec, "instrument_name", operation),
            sceneIndex,
            sceneName
        );
    }

    private int writeLauncherClipNotes(
            NoteClipTarget target,
            int channel,
            double stepSizeBeats,
            List<Map<String, Object>> notes,
            String operation) {
        if (notes.isEmpty()) {
            return 0;
        }

        Map<Integer, List<PreparedLauncherNote>> pages = new TreeMap<>();
        for (Map<String, Object> noteSpec : notes) {
            int step = requireInteger(noteSpec, "step", operation);
            int midiNote = requireInteger(noteSpec, "midi_note", operation);
            ParameterValidator.validateStep(step, "step", operation);
            ParameterValidator.validateMidiNote(midiNote, "midi_note", operation);
            double velocity = optionalDouble(noteSpec, "velocity", operation, 0.8);
            double duration = optionalDouble(noteSpec, "duration", operation, 1.0);
            ParameterValidator.validateNormalizedValue(velocity, "velocity", operation);
            ParameterValidator.validatePositiveDuration(duration, "duration", operation);

            int pageStart = (step / Constants.NOTE_GRID_WIDTH) * Constants.NOTE_GRID_WIDTH;
            pages.computeIfAbsent(pageStart, ignored -> new ArrayList<>()).add(
                new PreparedLauncherNote(step, midiNote, velocity, duration)
            );
        }

        ResolvedLauncherClip resolved = resolveLauncherClipSlot(target, operation);
        int written = 0;
        for (Map.Entry<Integer, List<PreparedLauncherNote>> page : pages.entrySet()) {
            NoteRange range = new NoteRange(
                page.getKey(), Constants.NOTE_GRID_WIDTH, 0, Constants.NOTE_GRID_HEIGHT, channel);
            written += runOnTargetedLauncherClip(resolved, operation, range, stepSizeBeats, clip -> {
                for (PreparedLauncherNote note : page.getValue()) {
                    clip.setStep(
                        channel,
                        note.step() - page.getKey(),
                        note.midiNote(),
                        normalizedVelocityToMidi(note.velocity()),
                        note.duration()
                    );
                }
                return page.getValue().size();
            });
        }
        return written;
    }

    private void applySceneName(int sceneIndex, String sceneName, String operation) {
        Scene scene = requireSceneByIndex(sceneIndex, operation);
        scene.name().set(sceneName);
    }

    private void validateGridCoordinate(int x, int y, NoteRange range, String operation) {
        if (x < 0 || x >= range.stepCount()) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "x must be between 0 and " + (range.stepCount() - 1) + ", got: " + x,
                Map.of("parameter", "x", "value", x, "max", range.stepCount() - 1)
            );
        }
        if (y < 0 || y >= range.keyCount()) {
            throw new BitwigApiException(
                ErrorCode.INVALID_RANGE,
                operation,
                "y must be between 0 and " + (range.keyCount() - 1) + ", got: " + y,
                Map.of("parameter", "y", "value", y, "max", range.keyCount() - 1)
            );
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> requireObjectList(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (!(value instanceof List<?> list)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be an array",
                Map.of("parameter", parameterName)
            );
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?>)) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_PARAMETER_TYPE,
                    operation,
                    parameterName + " items must be objects",
                    Map.of("parameter", parameterName)
                );
            }
            result.add((Map<String, Object>) item);
        }
        return result;
    }

    private int requireInteger(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName)
            );
        }
        return number.intValue();
    }

    private Integer optionalIntegerOrNull(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be an integer",
                Map.of("parameter", parameterName)
            );
        }
        return number.intValue();
    }

    private int optionalInteger(Map<String, Object> args, String parameterName, String operation, int defaultValue) {
        Integer value = optionalIntegerOrNull(args, parameterName, operation);
        return value == null ? defaultValue : value;
    }

    private double optionalDouble(Map<String, Object> args, String parameterName, String operation, double defaultValue) {
        Object value = args.get(parameterName);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Number number)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a number",
                Map.of("parameter", parameterName)
            );
        }
        return number.doubleValue();
    }

    private String optionalString(Map<String, Object> args, String parameterName, String operation) {
        Object value = args.get(parameterName);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new BitwigApiException(
                ErrorCode.INVALID_PARAMETER_TYPE,
                operation,
                parameterName + " must be a string",
                Map.of("parameter", parameterName)
            );
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Finds the first scene index with the given name (case-sensitive).
     * Returns -1 if not found.
     */
    public int findSceneByName(String sceneName) {
        return sceneBankFacade.findSceneByName(sceneName);
    }

    /**
     * Gets the name of the scene at the given index, or null if not present.
     */
    public String getSceneName(int index) {
        SceneBankFacade.SceneSnapshot snapshot = requireSceneSnapshot(
            "getSceneName",
            current -> current.scene(index) != null,
            "scene " + index + " to become addressable"
        );
        return snapshot.scene(index).name();
    }

    /**
     * Gets the number of scenes in the scene bank.
     */
    public int getSceneCount() {
        return requireStableSceneSnapshot("getSceneCount").count();
    }

    /**
     * Gets all scenes in the project with their details.
     *
     * @return A list of scene information maps containing index, name, and color
     */
    public List<Map<String, Object>> getAllScenesInfo() {
        logger.info("BitwigApiFacade: Getting all scenes info");
        return sceneBankFacade.getAllScenesInfo();
    }

    /**
     * Gets detailed clip slot information for a specific track and scene index.
     *
     * @param trackIndex The 0-based track index
     * @param trackName The name of the track
     * @param sceneIndex The 0-based scene index
     * @return Map containing detailed clip slot information
     */
    public Map<String, Object> getClipSlotDetails(int trackIndex, String trackName, int sceneIndex) {
        logger.info("BitwigApiFacade: Getting clip slot details for track " + trackIndex + " (" + trackName + ") at scene " + sceneIndex);

        Map<String, Object> slotInfo = new LinkedHashMap<>();

        try {
            // Get the track
            Track track = trackBank.getItemAt(trackIndex);
            if (!track.exists().get()) {
                return null; // Track doesn't exist
            }

            // Basic track information
            slotInfo.put("track_index", trackIndex);
            slotInfo.put("track_name", trackName);

            // Get the clip launcher slot at the scene index
            ClipLauncherSlotBank slotBank = track.clipLauncherSlotBank();
            if (sceneIndex >= slotBank.getSizeOfBank()) {
                // Scene index is beyond the available slots for this track
                return null;
            }

            ClipLauncherSlot slot = slotBank.getItemAt(sceneIndex);

            // Check if slot has content (marked as interested in constructor)
            boolean hasContent = slot.hasContent().get();
            slotInfo.put("has_content", hasContent);

            // Clip name (only if has content, marked as interested in constructor)
            String clipName = null;
            if (hasContent) {
                String name = slot.name().get();
                clipName = (name != null && name.trim().isEmpty()) ? null : name;
            }
            slotInfo.put("clip_name", clipName);

            // Clip color (only if has content, marked as interested in constructor)
            String clipColor = null;
            if (hasContent) {
                Color color = slot.color().get();
                if (color != null) {
                    clipColor = String.format("#%02X%02X%02X",
                        (int) (color.getRed() * 255),
                        (int) (color.getGreen() * 255),
                        (int) (color.getBlue() * 255));
                }
            }
            slotInfo.put("clip_color", clipColor);

            // Playback state flags (all properties marked as interested in constructor)
            slotInfo.put("is_playing", slot.isPlaying().get());
            slotInfo.put("is_recording", slot.isRecording().get());
            slotInfo.put("is_playback_queued", slot.isPlaybackQueued().get());
            slotInfo.put("is_recording_queued", slot.isRecordingQueued().get());
            slotInfo.put("is_stop_queued", slot.isStopQueued().get());

        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting clip slot details: " + e.getMessage());
            // Return basic structure with safe defaults
            slotInfo.put("track_index", trackIndex);
            slotInfo.put("track_name", trackName);
            slotInfo.put("has_content", false);
            slotInfo.put("clip_name", null);
            slotInfo.put("clip_color", null);
            slotInfo.put("is_playing", false);
            slotInfo.put("is_recording", false);
            slotInfo.put("is_playback_queued", false);
            slotInfo.put("is_recording_queued", false);
            slotInfo.put("is_stop_queued", false);
        }

        return slotInfo;
    }

    /**
     * Gets the current project name.
     *
     * @return The project name or "Unknown Project" if not available
     */
    public String getProjectName() {
        logger.info("BitwigApiFacade: Getting project name");
        String projectName = application.projectName().get();
        return projectName != null && !projectName.trim().isEmpty() ? projectName : Constants.DEFAULT_PROJECT_NAME;
    }

    public String requestProjectSave(String expectedProjectName) {
        return onActiveProject(expectedProjectName, "project_save", projectName -> {
            var action = application.getAction("Save");
            if (action == null) {
                throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, "project_save", "Bitwig Save action unavailable");
            }
            action.invoke();
            return projectName;
        });
    }

    public Map<String, Object> manageProject(String expectedProjectName, String command) {
        String operation = "project_manage";
        if (command.equals("activate_engine")) {
            return activateProjectEngine(expectedProjectName, operation);
        }
        return onActiveProject(expectedProjectName, operation, name -> {
            switch (command) {
                case "next" -> application.nextProject();
                case "previous" -> application.previousProject();
                case "new" -> invokeProjectUiAction(operation, "New", "NewProject", "new_project");
                case "open_dialog" -> invokeProjectUiAction(operation, "Open", "OpenProject", "open_project");
                case "save_as_dialog" -> invokeProjectUiAction(operation, "Save As", "SaveAs", "save_as");
                default -> throw unsupportedObjectAction(operation);
            }
            return Map.of("previous_project_name", name, "requested", true, "action", command);
        });
    }

    private Map<String, Object> activateProjectEngine(String project, String operation) {
        boolean activationRequested = onActiveProject(project, operation, name -> {
            if (application.hasActiveEngine().get()) return false;
            application.activateEngine();
            return true;
        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            if (onActiveProject(project, operation, name -> application.hasActiveEngine().get())) {
                return Map.of("action", "activate_engine", "project_name", project,
                    "audio_engine_active", true, "activation_requested", activationRequested);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation,
                    "Interrupted while verifying the audio engine");
            }
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, operation,
            "The audio engine did not become active. Check project_snapshot before retrying.");
    }

    private void invokeProjectUiAction(String operation, String... identifiers) {
        for (String identifier : identifiers) {
            var action = application.getAction(identifier);
            if (action != null) {
                action.invoke();
                return;
            }
        }
        throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation,
            "Bitwig does not expose the requested application action");
    }

    public boolean editProjectHistory(String expectedProjectName, boolean undo) {
        return onActiveProject(expectedProjectName, undo ? "project_undo" : "project_redo", projectName -> {
            if (undo) {
                if (!application.canUndo().get()) {
                    return false;
                }
                application.undo();
            } else {
                if (!application.canRedo().get()) {
                    return false;
                }
                application.redo();
            }
            return true;
        });
    }

    public record SynthVTrack(String name, String uuid, int index, int devices) {}

    public List<SynthVTrack> synthVTracks(String expectedProject) {
        return onActiveProject(expectedProject == null ? getProjectName() : expectedProject, "synthv_list", name -> {
            if (!isAudioEngineActive()) throw new IllegalStateException("Audio engine is inactive");
            List<SynthVTrack> result = new ArrayList<>();
            for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                var track = trackBank.getItemAt(i);
                if (!track.exists().get()) continue;
                var bank = trackDeviceBanks.get(i);
                int count = 0;
                for (int j = 0; j < bank.getSizeOfBank(); j++) {
                    var device = bank.getItemAt(j);
                    if (device.exists().get() && "Synthesizer V Studio 2 Plugin".equals(device.name().get())) count++;
                }
                if (count > 0) result.add(new SynthVTrack(track.name().get(), track.channelId().get(), i, count));
            }
            return List.copyOf(result);
        });
    }

    public MidiCopy.Payload selectedMidiForClipboard() {
        return onActiveProject(getProjectName(), "midi_copy_to_clipboard", name -> midiCopy.snapshot());
    }

    private String requireActiveProject(String expectedProjectName, String operation) {
        String projectName = application.projectName().get();
        if (projectName == null || projectName.isBlank()) {
            throw new BitwigApiException(ErrorCode.PROJECT_NOT_LOADED, operation, "No active project");
        }
        if (!expectedProjectName.equals(projectName)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                "Active project does not match project_name");
        }
        return projectName;
    }

    private <T> T onActiveProject(String expectedProjectName, String operation, Function<String, T> action) {
        var task = new FutureTask<>(() -> action.apply(requireActiveProject(expectedProjectName, operation)));
        host.scheduleTask(task, 0);
        try {
            return task.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof BitwigApiException apiError) {
                throw apiError;
            }
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation, "Bitwig project action failed", e.getCause());
        } catch (TimeoutException e) {
            task.cancel(false);
            throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, operation, "Timed out waiting for the project action");
        } catch (InterruptedException e) {
            task.cancel(false);
            Thread.currentThread().interrupt();
            throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation, "Interrupted while waiting for the project action");
        }
    }

    /**
     * Checks if the audio engine is currently active.
     *
     * @return true if the audio engine is active, false otherwise
     */
    public boolean isAudioEngineActive() {
        logger.info("BitwigApiFacade: Checking audio engine status");
        return application.hasActiveEngine().get();
    }

    /**
     * Formats seconds into a time string in the format MM:SS.mmm or HH:MM:SS.mmm
     * @param seconds The time in seconds
     * @return Formatted time string with milliseconds
     */
    private String formatTimeString(double seconds) {
        try {
            int totalSeconds = (int) Math.floor(seconds);
            int hours = totalSeconds / 3600;
            int minutes = (totalSeconds % 3600) / 60;
            int secs = totalSeconds % 60;

            // Calculate milliseconds from the fractional part
            int milliseconds = (int) Math.round((seconds - Math.floor(seconds)) * 1000);

            // Handle edge case where rounding gives us 1000ms
            if (milliseconds >= 1000) {
                milliseconds = 0;
                secs += 1;
                if (secs >= 60) {
                    secs = 0;
                    minutes += 1;
                    if (minutes >= 60) {
                        minutes = 0;
                        hours += 1;
                    }
                }
            }

            if (hours > 0) {
                return String.format("%d:%02d:%02d.%03d", hours, minutes, secs, milliseconds);
            } else {
                return String.format("%d:%02d.%03d", minutes, secs, milliseconds);
            }
        } catch (Exception e) {
            return Constants.DEFAULT_TIME_STRING;
        }
    }

    public synchronized Map<String, Object> launcherNoteModulation(LauncherNoteModulation request, String operation) {
        ResolvedLauncherClip resolved = resolveLauncherClip(request.target(), operation);
        Parameter destination;
        if (request.deviceIndex() == null) {
            destination = request.parameter().equals("volume") ? resolved.track().volume() : resolved.track().pan();
        } else {
            ResolvedDevice target = resolveDevice(resolved.trackIndex(), null, request.deviceIndex(), null, operation);
            destination = runOnTargetedDevice(target.track(), target.device(), operation, () -> {
                RemoteControl remote = targetedDeviceParameterBank.getParameter(request.remoteIndex());
                if (!remote.exists().get()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The device remote control does not exist");
                }
                return remote;
            });
        }
        int step = request.step();
        int pageStart = step / Constants.NOTE_GRID_WIDTH * Constants.NOTE_GRID_WIDTH;
        NoteRange range = new NoteRange(pageStart, Constants.NOTE_GRID_WIDTH, 0, Constants.NOTE_GRID_HEIGHT, request.channel());
        return runOnTargetedLauncherClip(resolved, operation, range, request.stepSize(), clip -> {
            NoteStep note = requireNoteOn(clip.getStep(request.channel(), step - pageStart, request.pitch()),
                operation, step, request.pitch());
            double current = note.modulation(destination);
            if (request.amount() != null) {
                requireActiveProject(request.projectName(), operation);
                note.setModulation(destination, request.amount());
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("track_index", resolved.trackIndex());
            result.put("scene_index", resolved.sceneIndex());
            result.put("step", step);
            result.put("channel", request.channel());
            result.put("midi_note", request.pitch());
            result.put("parameter", request.parameter());
            if (request.deviceIndex() != null) {
                result.put("device_index", request.deviceIndex());
                result.put("remote_index", request.remoteIndex());
            }
            result.put("amount", current);
            result.put("requested", request.amount() != null);
            return result;
        });
    }

    public Map<String, Object> launcherPlayback(int trackIndex, String projectName, String operation) {
        return onActiveProject(projectName == null ? getProjectName() : projectName, operation, name -> {
            Track track = resolveTrack(trackIndex, null, null, operation).track();
            if (projectName != null) {
                track.returnToArrangement();
                return Map.of("track_index", trackIndex, "requested", true);
            }
            ClipLauncherSlotBank slots = track.clipLauncherSlotBank();
            List<Map<String, Object>> activeSlots = new ArrayList<>();
            for (int index = 0; index < slots.getSizeOfBank(); index++) {
                ClipLauncherSlot slot = slots.getItemAt(index);
                boolean playing = slot.isPlaying().get();
                boolean queued = slot.isPlaybackQueued().get();
                boolean recording = slot.isRecording().get();
                boolean recordingQueued = slot.isRecordingQueued().get();
                boolean stopQueued = slot.isStopQueued().get();
                if (playing || queued || recording || recordingQueued || stopQueued) {
                    activeSlots.add(Map.of("scene_index", index, "name", slot.name().get(), "playing", playing,
                        "playback_queued", queued, "recording", recording, "recording_queued", recordingQueued,
                        "stop_queued", stopQueued));
                }
            }
            return Map.of("track_index", trackIndex, "launcher_active", track.isLauncherActive().get(),
                "return_to_arrangement_queued", track.isQueuedForReturnToArrangement().get(), "slots", activeSlots);
        });
    }

    public Map<String, Object> drumMachine(DrumMachineRequest request) {
        String operation = DrumMachineRequest.OPERATION;
        if (request.action() instanceof DrumMachineRequest.Insert) {
            return onActiveProject(request.projectName(), operation, name -> {
                Track track = resolveTrack(request.trackIndex(), null, null, operation).track();
                track.endOfDeviceChainInsertionPoint().insertBitwigDevice(BitwigDrumPads.DEVICE_ID);
                return Map.of("track_index", request.trackIndex(), "requested", true);
            });
        }
        ResolvedDevice target = resolveDevice(request.trackIndex(), null, request.deviceIndex(), null, operation);
        Runnable prepare = () -> {
            if (!targetedDeviceCursor.hasDrumPads().get()) {
                throw BitwigDrumPads.invalid("The target device has no Drum Machine pads");
            }
            targetedDrumPads.alignToNoteZero();
        };
        return runOnTargetedDevice(target.track(), target.device(), operation, prepare, () -> {
            if (request.projectName() != null) requireActiveProject(request.projectName(), operation);
            if (!targetedDeviceCursor.hasDrumPads().get()) {
                throw BitwigDrumPads.invalid("The target device has no Drum Machine pads");
            }
            if (request.action() instanceof DrumMachineRequest.LoadSample load && load.trackName() != null
                    && !load.trackName().equals(target.track().name().get()))
                throw BitwigDrumPads.invalid("The destination track does not match track_name");
            if (request.action() instanceof DrumMachineRequest.LoadSample load && load.guard() != null)
                load.guard().run();
            return targetedDrumPads.execute(request);
        });
    }

    public Map<String, Object> readModulationSources(int trackIndex, int deviceIndex, String operation) {
        ResolvedDevice target = resolveDevice(trackIndex, null, deviceIndex, null, operation);
        return runOnTargetedDevice(target.track(), target.device(), operation, () -> {
            List<Map<String, Object>> sources = new ArrayList<>();
            int total = targetedModulationSources.itemCount().get();
            for (int index = 0; index < Math.min(total, targetedModulationSources.getSizeOfBank()); index++) {
                ModulationSource source = targetedModulationSources.getItemAt(index);
                if (source.exists().get()) {
                    sources.add(Map.of("source_index", index, "name", source.name().get(),
                        "mapped", source.isMapped().get(), "output", source.outputValue().get()));
                }
            }
            return Map.of("track_index", trackIndex, "device_index", deviceIndex, "sources", sources, "source_count", total);
        });
    }

    public Map<String, Object> insertModulator(String project, int trackIndex, int deviceIndex, UUID id, String operation) {
        return onActiveProject(project, operation, name -> {
            Device device = resolveDevice(trackIndex, null, deviceIndex, null, operation).device();
            device.modulatorInsertionPoint().insertBitwigDevice(id);
            return Map.of("track_index", trackIndex, "device_index", deviceIndex, "requested", true);
        });
    }

    public record PresetSlot(String name, String type, String preset) {}
    public record PresetTarget(String project, String channel, int position, String track, String type,
                               List<PresetSlot> chain, int index, boolean replace) {}

    public PresetTarget selectedPresetTarget(PresetTarget expected, String path) {
        String op = "audition_load";
        return onActiveProject(expected == null ? getProjectName() : expected.project(), op, project -> {
            if (!application.hasActiveEngine().get())
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, "オーディオエンジンを有効にしてください。");
            try {
                if (expected == null) return presetTarget.read(project);
                presetTarget.load(expected, path);
                return expected;
            } catch (IllegalStateException e) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, e.getMessage());
            }
        });
    }

    private Track insertionTrack(int index, Object expectedName, String operation) {
        Track track = resolveTrack(index, null, null, operation).track();
        if (track.position().get() != index || track.isGroup().get() || track.channelId().get().isBlank()
                || !track.name().get().equals(expectedName)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                "Track bank and arranger target must match a non-group track");
        }
        return track;
    }

    public Map<String, Object> selectTrack(String project, int index) {
        String op = "track_select";
        String id = onActiveProject(project, op, name -> {
            Track track = resolveTrack(index, null, null, op).track();
            String channel = track.channelId().get();
            if (channel.isBlank()) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, op, "Missing channel ID");
            track.selectInEditor();
            return channel;
        });
        return awaitTrack(project, index, id, op, track -> id.equals(cursorTrack.channelId().get())
            ? Map.of("track_index", index, "track_name", track.name().get(), "verified", true) : null);
    }

    private Map<String, Object> awaitTrack(String project, int index, String channel, String op,
            Function<Track, Map<String, Object>> read) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        do {
            try {
                Thread.sleep(40);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, op, "Interrupted during verification");
            }
            var result = onActiveProject(project, op, name -> {
                Track track = resolveTrack(index, null, null, op).track();
                if (!channel.equals(track.channelId().get()))
                    throw new BitwigApiException(ErrorCode.OPERATION_FAILED, op, "Track changed during verification");
                return read.apply(track);
            });
            if (result != null) return result;
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, op,
            "Track change not confirmed. Read back the target and check automation before retrying.");
    }

    public Map<String, Object> insertFm4AtCursorStart(String project, int trackIndex,
            java.util.function.IntFunction<Map<String, Object>> readChains, String operation) {
        return insertAtCursor(project, trackIndex, "bitwig", FM4_ID.toString(), "FM-4", true, true, readChains, operation);
    }

    public synchronized Map<String, Object> insertAtCursor(String project, int trackIndex, String format, String id,
            String expectedName, boolean atStart, boolean requireEmpty,
            java.util.function.IntFunction<Map<String, Object>> readChains, String operation) {
        onActiveProject(project, operation, name -> name);
        Map<String, Object> before = readChains.apply(trackIndex);
        if (!(before.get("devices") instanceof List<?> devices) || Boolean.TRUE.equals(before.get("truncated"))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The target chain could not be read in full");
        }
        if (requireEmpty && !devices.isEmpty()) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Select an empty instrument track");
        }
        int index = atStart ? 0 : devices.size();
        String channel = onActiveProject(project, operation, name -> {
            Track track = insertionTrack(trackIndex, before.get("track_name"), operation);
            boolean selected = track.channelId().get().equals(cursorTrack.channelId().get());
            if (requireEmpty && (!selected || !"Instrument".equalsIgnoreCase(track.trackType().get()))) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Select an empty instrument track");
            }
            InsertionPoint point = requireEmpty ? (atStart ? cursorChainStart : cursorChainEnd)
                : (atStart ? track.startOfDeviceChainInsertionPoint() : track.endOfDeviceChainInsertionPoint());
            switch (format) {
                case "bitwig" -> point.insertBitwigDevice(UUID.fromString(id));
                case "vst3" -> point.insertVST3Device(id);
                case "clap" -> point.insertCLAPDevice(id);
                case "vst2" -> point.insertVST2Device(Integer.parseInt(id));
                default -> throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Unknown device format");
            }
            return track.channelId().get();
        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        do {
            Map<String, Object> chain = readChains.apply(trackIndex);
            if (chain.get("devices") instanceof List<?> ordered && ordered.size() == devices.size() + 1
                    && ordered.get(index) instanceof Map<?, ?> device
                    && device.get("name") instanceof String name && expectedName.equalsIgnoreCase(name)) {
                // Inserting the first instrument can rename an unnamed track. Wait for the
                // controller bank to catch up, keeping the channel ID pinned across that rename.
                boolean ready = onActiveProject(project, operation, current -> {
                    Track target = resolveTrack(trackIndex, null, null, operation).track();
                    if (!channel.equals(target.channelId().get()) || target.position().get() != trackIndex
                            || Boolean.TRUE.equals(chain.get("truncated"))) {
                        throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation, "Target changed during insertion");
                    }
                    return target.name().get().equals(chain.get("track_name"));
                });
                if (ready) return Map.of("track_index", trackIndex, "device_index", index, "device_name", name,
                    "verified", true, "chain", chain);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation, "Interrupted while verifying the device");
            }
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, operation,
            "The expected device was not confirmed in the target chain. Inspect device_chain_list before retrying.");
    }

    public Map<String, Object> insertUtility(String project, int trackIndex, String utility, String operation) {
        return onActiveProject(project, operation, name -> {
            Track track = resolveTrack(trackIndex, null, null, operation).track();
            UUID id = switch (utility) {
                case "tool" -> TOOL_ID;
                case "tuner" -> TUNER_ID;
                case "sampler" -> SAMPLER_ID;
                default -> throw unsupportedObjectAction(operation);
            };
            track.endOfDeviceChainInsertionPoint().insertBitwigDevice(id);
            return Map.of("track_index", trackIndex, "utility", utility, "requested", true);
        });
    }

    public Map<String, Object> readTuner(int trackIndex, int deviceIndex, String operation) {
        ResolvedDevice target = resolveDevice(trackIndex, null, deviceIndex, null, operation);
        return runOnTargetedDevice(target.track(), target.device(), operation, () -> {
            if (!targetedTunerOutput.exists().get()) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Select a Tuner device with an active audio engine");
            }
            double pitch = targetedTunerOutput.pitchHz().get();
            double confidence = targetedTunerOutput.confidence().get();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("track_index", trackIndex);
            result.put("device_index", deviceIndex);
            result.put("confidence", Double.isFinite(confidence) ? confidence : null);
            boolean detected = Double.isFinite(pitch) && pitch > 0 && confidence > 0;
            result.put("detected", detected);
            if (detected) {
                result.put("pitch_hz", pitch);
                result.put("pitch_semitones", targetedTunerOutput.pitchSemitones().get());
                result.put("note", targetedTunerOutput.detectedNote().get());
                result.put("error_cents", targetedTunerOutput.errorCents().get());
            }
            return result;
        });
    }

    public Map<String, Object> sendTrackMidi(String projectName, int trackIndex, int status, int data1, int data2,
            String operation) {
        return onActiveProject(projectName, operation, name -> {
            Track track = resolveTrack(trackIndex, null, null, operation).track();
            track.sendMidi(status, data1, data2);
            return Map.of("project_name", name, "track_index", trackIndex, "requested", true);
        });
    }

    public Map<String, Object> changeTrack(ProjectObjectChange request) {
        String operation = ProjectObjectChange.TRACK;
        if (request.action() instanceof TrackLevel change) {
            int index = request.trackIndex();
            Function<Track, Parameter> parameter = switch (change.control()) {
                case "volume" -> Track::volume;
                case "pan" -> Track::pan;
                default -> throw unsupportedObjectAction(operation);
            };
            String id = onActiveProject(request.projectName(), operation, name -> {
                Track track = resolveTrack(index, null, null, operation).track();
                String channel = track.channelId().get();
                if (channel.isBlank()) throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Missing channel ID");
                parameter.apply(track).setImmediately(change.value());
                return channel;
            });
            return awaitTrack(request.projectName(), index, id, operation, track -> {
                Parameter p = parameter.apply(track);
                double actual = p.value().get();
                if (!Double.isFinite(actual) || Math.abs(actual - change.value()) > 1e-5) return null;
                return Map.of("project_name", request.projectName(), "track_index", index, "requested", true,
                    "verified", true, "parameter", change.control(), "value", actual, "display_value", p.displayedValue().get());
            });
        }
        return onActiveProject(request.projectName(), operation, name -> {
            Track track = resolveTrack(request.trackIndex(), null, null, operation).track();
            switch (request.action()) {
                case TrackName rename -> track.setName(rename.name());
                case TrackSwitch change -> {
                    switch (change.control()) {
                        case "mute" -> track.mute().set(change.enabled());
                        case "solo" -> track.solo().set(change.enabled());
                        case "arm" -> track.arm().set(change.enabled());
                        default -> throw unsupportedObjectAction(operation);
                    }
                }
                case TrackStructural change -> {
                    if (change.duplicate()) {
                        track.duplicateObject();
                    } else {
                        track.deleteObject();
                    }
                }
                default -> throw unsupportedObjectAction(operation);
            }
            return Map.of("project_name", name, "track_index", request.trackIndex(), "requested", true);
        });
    }

    public Map<String, Object> manageDevice(ProjectObjectChange request) {
        String operation = ProjectObjectChange.DEVICE;
        if (request.action() instanceof DevicePreset preset) {
            return onActiveProject(request.projectName(), operation, name -> {
                Device device = resolveDevice(request.trackIndex(), null, preset.deviceIndex(), null, operation).device();
                device.replaceDeviceInsertionPoint().insertFile(preset.path());
                return Map.of("project_name", name, "track_index", request.trackIndex(),
                    "device_index", preset.deviceIndex(), "requested", true);
            });
        }
        if (request.action() instanceof DeviceResource resource) {
            ResolvedDevice target = resolveDevice(request.trackIndex(), null, resource.deviceIndex(), null, operation);
            return runOnTargetedDevice(target.track(), target.device(), operation, () -> {
                String name = requireActiveProject(request.projectName(), operation);
                boolean supportsResource = targetedDeviceCursor.hasResource().get();
                if (resource.path() == null) {
                    return Map.of("project_name", name, "track_index", request.trackIndex(), "device_index",
                        resource.deviceIndex(), "has_resource_slot", supportsResource,
                        "sample_name", targetedDeviceCursor.sampleName().get());
                }
                if (!supportsResource) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "The target device has no resource slot");
                }
                targetedDeviceCursor.resourceInsertionPoint().insertFile(resource.path());
                return Map.of("project_name", name, "track_index", request.trackIndex(),
                    "device_index", resource.deviceIndex(), "requested", true);
            });
        }
        if (request.action() instanceof DevicePage page) {
            requireActiveProject(request.projectName(), operation);
            ResolvedDevice resolved = resolveDevice(request.trackIndex(), null, page.deviceIndex(), null, operation);
            return runOnTargetedDevice(resolved.track(), resolved.device(), operation, () -> {
                String name = requireActiveProject(request.projectName(), operation);
                CursorRemoteControlsPage controls = (CursorRemoteControlsPage) targetedDeviceParameterBank;
                if (page.pageIndex() >= controls.pageCount().get()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "page_index is out of range");
                }
                controls.selectedPageIndex().set(page.pageIndex());
                return Map.of("project_name", name, "track_index", request.trackIndex(),
                    "device_index", page.deviceIndex(), "page_index", page.pageIndex(), "requested", true);
            });
        }
        return onActiveProject(request.projectName(), operation, name -> {
            int index = switch (request.action()) {
                case DeviceEnable enable -> enable.deviceIndex();
                case DeviceDelete delete -> delete.deviceIndex();
                case DeviceMove move -> move.deviceIndex();
                default -> throw unsupportedObjectAction(operation);
            };
            Device device = resolveDevice(request.trackIndex(), null, index, null, operation).device();
            switch (request.action()) {
                case DeviceEnable enable -> device.isEnabled().set(enable.enabled());
                case DeviceDelete ignored -> device.deleteObject();
                case DeviceMove move -> {
                    Device anchor = resolveDevice(request.trackIndex(), null, move.anchorIndex(), null, operation).device();
                    InsertionPoint point = move.before() ? anchor.beforeDeviceInsertionPoint() : anchor.afterDeviceInsertionPoint();
                    point.moveDevices(device);
                }
                default -> throw unsupportedObjectAction(operation);
            }
            return Map.of("project_name", name, "track_index", request.trackIndex(),
                "device_index", index, "requested", true);
        });
    }

    public Map<String, Object> manageLauncherClip(ProjectObjectChange request) {
        String operation = ProjectObjectChange.LAUNCHER;
        if (request.action() instanceof LauncherQuantize quantize) {
            return changeLauncherProperties(request, quantize.sceneIndex(),
                clip -> clip.quantize(quantize.amount(), quantize.gridBeats()));
        }
        if (request.action() instanceof LauncherRename rename) {
            return changeLauncherProperties(request, rename.sceneIndex(), clip -> clip.setName(rename.name()));
        }
        if (request.action() instanceof LauncherLoop loop) {
            return changeLauncherProperties(request, loop.sceneIndex(), clip -> {
                if (loop.start() != null) {
                    clip.getLoopStart().setRaw(loop.start());
                    clip.getLoopLength().setRaw(loop.duration());
                }
                if (loop.enabled() != null) {
                    clip.isLoopEnabled().set(loop.enabled());
                }
            });
        }
        return onActiveProject(request.projectName(), operation, name -> {
            if (request.action() instanceof LauncherCopy copy) {
                ResolvedLauncherClip source = workflowSlot(request.trackIndex(), copy.sceneIndex());
                ResolvedLauncherClip target = workflowSlot(copy.targetTrack(), copy.targetScene());
                if (!source.slot().hasContent().get() || target.slot().hasContent().get()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                        "The source slot must contain a clip and the destination must be empty");
                }
                if (copy.move()) {
                    source.slot().moveTo(target.slot());
                } else {
                    target.slot().copyFrom(source.slot());
                }
                return Map.of("project_name", name, "requested", true);
            }
            if (request.action() instanceof LauncherAction change) {
                ResolvedLauncherClip target = workflowSlot(request.trackIndex(), change.sceneIndex());
                switch (change.command()) {
                    case "duplicate_content", "clear_steps" -> {
                        if (!target.slot().hasContent().get()) {
                            throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, operation, "Launcher slot is empty");
                        }
                        if (change.command().equals("duplicate_content")) target.slot().duplicateContent();
                        else target.slot().clearSteps();
                    }
                    case "record" -> {
                        if (target.slot().hasContent().get()) {
                            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                                "Recording requires an empty Launcher slot");
                        }
                        target.slot().record();
                    }
                    case "stop" -> {
                        if (!target.slot().isPlaying().get() && !target.slot().isRecording().get()
                                && !target.slot().isRecordingQueued().get()) {
                            return Map.of("project_name", name, "requested", false);
                        }
                        target.track().stop();
                    }
                    case "delete" -> {
                        if (!target.slot().hasContent().get()) {
                            return Map.of("project_name", name, "requested", false);
                        }
                        target.slot().deleteObject();
                    }
                    default -> throw unsupportedObjectAction(operation);
                }
                return Map.of("project_name", name, "requested", true);
            }
            throw unsupportedObjectAction(operation);
        });
    }

    private Map<String, Object> changeLauncherProperties(ProjectObjectChange request, int scene,
                                                         java.util.function.Consumer<Clip> change) {
        String operation = ProjectObjectChange.LAUNCHER;
        requireActiveProject(request.projectName(), operation);
        ResolvedLauncherClip target = workflowSlot(request.trackIndex(), scene);
        return runOnTargetedLauncherClip(target, operation, new NoteRange(0, 1, 0, 128, 0), 0.25, clip -> {
            String name = requireActiveProject(request.projectName(), operation);
            change.accept(clip);
            return Map.of("project_name", name, "track_index", request.trackIndex(), "scene_index", scene, "requested", true);
        });
    }

    private ResolvedLauncherClip workflowSlot(int track, int scene) {
        return resolveLauncherClipSlot(new NoteClipTarget(track, null, scene, null), ProjectObjectChange.LAUNCHER);
    }

    private static BitwigApiException unsupportedObjectAction(String operation) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, "Unsupported action");
    }

    public Map<String, Object> changeTransport(TransportChange change) {
        return onActiveProject(change.projectName(), TransportChange.OPERATION, name -> {
            switch (change.action()) {
                case TransportChange.Seek seek -> transport.setPosition(seek.beat());
                case TransportChange.Loop loop -> {
                    if (loop.startBeat() != null) {
                        transport.arrangerLoopStart().setRaw(loop.startBeat());
                        transport.arrangerLoopDuration().setRaw(loop.lengthBeats());
                    }
                    if (loop.enabled() != null) {
                        transport.isArrangerLoopEnabled().set(loop.enabled());
                    }
                }
                case TransportChange.Metronome metronome -> transport.isMetronomeEnabled().set(metronome.enabled());
                case TransportChange.Punch punch -> {
                    if (punch.in() != null) {
                        transport.isPunchInEnabled().set(punch.in());
                    }
                    if (punch.out() != null) {
                        transport.isPunchOutEnabled().set(punch.out());
                    }
                }
                case TransportChange.Record record -> {
                    transport.isArrangerRecordEnabled().set(record.enabled());
                    if (record.enabled() && !transport.isPlaying().get()) {
                        transport.play();
                    }
                }
            }
            return Map.of("project_name", name, "requested", true);
        });
    }

    /**
     * Gets the current transport status information.
     *
     * @return A map containing transport status data
     */
    private static Parameter observeScaleParameter(Parameter parameter) {
        parameter.markInterested();
        parameter.displayedValue().markInterested();
        parameter.discreteValueNames().markInterested();
        parameter.discreteValueCount().markInterested();
        return parameter;
    }

    public Map<String, Object> setGlobalScale(String expectedProject, String root, String scale) {
        String operation = "transport_set_global_scale";
        return onActiveProject(expectedProject, operation, project -> {
            int rootIndex = scaleChoice(globalRootKey, root, "root_note", operation);
            int scaleIndex = scaleChoice(globalScale, scale, "scale_type", operation);
            if (rootIndex >= 0) {
                globalRootKey.value().set(rootIndex, globalRootKey.discreteValueCount().get());
            }
            if (scaleIndex >= 0) {
                globalScale.value().set(scaleIndex, globalScale.discreteValueCount().get());
            }
            return Map.of("project_name", project, "requested", true);
        });
    }

    private static int scaleChoice(Parameter parameter, String requested, String field, String operation) {
        if (requested == null) {
            return -1;
        }
        String[] names = parameter.discreteValueNames().get();
        int count = parameter.discreteValueCount().get();
        if (names == null || names.length == 0 || names.length != count) {
            throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, operation, "Bitwig has not reported the choices for " + field);
        }
        for (int i = 0; i < names.length; i++) {
            if (requested.equalsIgnoreCase(names[i])) {
                return i;
            }
        }
        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
            field + " must be one of: " + String.join(", ", names));
    }

    public Map<String, String> getGlobalScale() {
        if (Constants.DEFAULT_PROJECT_NAME.equals(getProjectName())) {
            return null;
        }
        String root = globalRootKey.displayedValue().get();
        String scale = globalScale.displayedValue().get();
        if (root == null || root.isBlank() || scale == null || scale.isBlank()) {
            return null;
        }
        return Map.of("root_note", root, "scale_type", scale);
    }

    public java.util.Map<String, Object> getTransportStatus() {
        logger.info("BitwigApiFacade: Getting transport status");
        java.util.Map<String, Object> transportMap = new java.util.LinkedHashMap<>();

        try {
            transportMap.put("playing", transport.isPlaying().get());
            transportMap.put("recording", transport.isArrangerRecordEnabled().get());
            transportMap.put("loop_active", transport.isArrangerLoopEnabled().get());
            transportMap.put("loop_start_beat", transport.arrangerLoopStart().get());
            transportMap.put("loop_duration_beats", transport.arrangerLoopDuration().get());
            transportMap.put("punch_in", transport.isPunchInEnabled().get());
            transportMap.put("punch_out", transport.isPunchOutEnabled().get());
            transportMap.put("metronome_active", transport.isMetronomeEnabled().get());
            transportMap.put("current_tempo", transport.tempo().getRaw());
            transportMap.put("time_signature", transport.timeSignature().get());

            // Format position as Bitwig-style beat string
            double positionInBeats = transport.getPosition().get();
            transportMap.put("current_beat", positionInBeats);
            String beatStr = formatBitwigBeatPosition(positionInBeats);
            transportMap.put("current_beat_str", beatStr);

            // Get time string using playPositionInSeconds
            double positionInSeconds = transport.playPositionInSeconds().get();
            String timeStr = formatTimeString(positionInSeconds);
            transportMap.put("current_time_str", timeStr);
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Unable to get complete transport status: " + e.getMessage());
            // Provide default values if API calls fail
            transportMap.put("playing", false);
            transportMap.put("recording", false);
            transportMap.put("loop_active", false);
            transportMap.put("metronome_active", false);
            transportMap.put("current_tempo", 120.0);
            transportMap.put("time_signature", "4/4");
            transportMap.put("current_beat_str", Constants.DEFAULT_BEAT_POSITION);
            transportMap.put("current_time_str", Constants.DEFAULT_TIME_STRING);
        }

        return transportMap;
    }

    /**
     * Formats a position in beats to Bitwig-style format: measures.beats.sixteenths:ticks
     * Example: 1.1.1:0 = measure 1, beat 1, sixteenth 1, tick 0
     */
    private String formatBitwigBeatPosition(double positionInBeats) {
        try {
            // Assume 4/4 time signature for calculation
            int beatsPerMeasure = Constants.BEATS_PER_MEASURE;
            int sixteenthsPerBeat = Constants.SIXTEENTHS_PER_BEAT;
            int ticksPerSixteenth = Constants.TICKS_PER_SIXTEENTH; // Common MIDI resolution

            // Convert beats to total ticks
            int totalTicks = (int) Math.round(positionInBeats * sixteenthsPerBeat * ticksPerSixteenth);

            // Calculate measures (1-based)
            int measures = (totalTicks / (beatsPerMeasure * sixteenthsPerBeat * ticksPerSixteenth)) + 1;
            int remainingTicks = totalTicks % (beatsPerMeasure * sixteenthsPerBeat * ticksPerSixteenth);

            // Calculate beats within measure (1-based)
            int beats = (remainingTicks / (sixteenthsPerBeat * ticksPerSixteenth)) + 1;
            remainingTicks = remainingTicks % (sixteenthsPerBeat * ticksPerSixteenth);

            // Calculate sixteenths within beat (1-based)
            int sixteenths = (remainingTicks / ticksPerSixteenth) + 1;
            int ticks = remainingTicks % ticksPerSixteenth;

            return String.format("%d.%d.%d:%d", measures, beats, sixteenths, ticks);
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error formatting beat position: " + e.getMessage());
            return Constants.DEFAULT_BEAT_POSITION;
        }
    }

    /**
     * Gets the project parameters from the project's remote controls page.
     * Only returns parameters where exists() is true.
     *
     * @return A list of ParameterInfo objects representing the existing project parameters
     */
    public List<ParameterInfo> getProjectParameters() {
        logger.info("BitwigApiFacade: Getting project parameters");
        List<ParameterInfo> parameters = new ArrayList<>();

        for (int i = 0; i < projectParameterBank.getParameterCount(); i++) {
            RemoteControl parameter = projectParameterBank.getParameter(i);
            boolean exists = parameter.exists().get();

            if (exists) {
                String name = parameter.name().get();
                double value = parameter.value().get();
                String displayValue = parameter.displayedValue().get();

                // Handle null or empty names
                if (name != null && name.trim().isEmpty()) {
                    name = null;
                }

                parameters.add(new ParameterInfo(i, name, value, displayValue));
            }
        }

        logger.info("BitwigApiFacade: Retrieved " + parameters.size() + " existing project parameters");
        return parameters;
    }

    /** Use cursor position, not a name lookup: multiple tracks can share a title. */
    public int selectedInstrumentIndex() {
        if (!cursorTrack.exists().get() || cursorTrack.isGroup().get()) return -1;
        String type = cursorTrack.trackType().get();
        return "instrument".equalsIgnoreCase(type) || "hybrid".equalsIgnoreCase(type)
            ? cursorTrack.position().get() : -1;
    }

    /**
     * Gets information about the currently selected track.
     *
     * @return A map containing selected track information, or null if no track is selected
     */
    public Map<String, Object> getSelectedTrackInfo() {
        logger.info("BitwigApiFacade: Getting selected track information");

        if (!cursorTrack.exists().get()) {
            logger.info("BitwigApiFacade: No track selected");
            return null;
        }

        Map<String, Object> trackInfo = new LinkedHashMap<>();

        try {
            // Get track index by finding it in the track bank using helper method
            String trackName = cursorTrack.name().get();
            int trackIndex = getTrackIndexByName(trackName);

            trackInfo.put("index", trackIndex);
            trackInfo.put("name", trackName);
            trackInfo.put("type", cursorTrack.trackType().get().toLowerCase());
            trackInfo.put("is_group", cursorTrack.isGroup().get());
            trackInfo.put("muted", cursorTrack.mute().get());
            trackInfo.put("soloed", cursorTrack.solo().get());
            trackInfo.put("armed", cursorTrack.arm().get());

            logger.info("BitwigApiFacade: Retrieved selected track info: " + trackName);
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting selected track info: " + e.getMessage());
            return null;
        }

        return trackInfo;
    }

    /**
     * Gets information about the currently selected device including track context, device info, and parameters.
     *
     * @return A map containing selected device information, or null if no device is selected
     */
    public Map<String, Object> getSelectedDeviceInfo() {
        logger.info("BitwigApiFacade: Getting selected device information");

        if (!cursorDevice.exists().get()) {
            logger.info("BitwigApiFacade: No device selected");
            return null;
        }

        Map<String, Object> deviceInfo = new LinkedHashMap<>();

        try {
            // Get track information where the device is located
            String trackName = cursorTrack.name().get();
            int trackIndex = getTrackIndexByName(trackName);

            deviceInfo.put("track_name", trackName);
            deviceInfo.put("track_index", trackIndex);

            // Get device position/index in the device chain
            // Note: Bitwig API doesn't directly expose device index in chain, so we use 0 as default
            // This could be enhanced in the future with more complex logic to determine actual position
            deviceInfo.put("index", 0);

            // Get device name and bypass status
            deviceInfo.put("name", cursorDevice.name().get());
            deviceInfo.put("bypassed", !cursorDevice.isEnabled().get());

            // Get device parameters
            List<Map<String, Object>> parametersArray = new ArrayList<>();
            for (ParameterInfo p : getSelectedDeviceParameters()) {
                    Map<String, Object> paramMap = new LinkedHashMap<>();
                    paramMap.put("index", p.index());
                    paramMap.put("name", p.name());
                    paramMap.put("value", p.value());
                    paramMap.put("display_value", p.display_value());
                    parametersArray.add(paramMap);
                            }
            deviceInfo.put("parameters", parametersArray);

            logger.info("BitwigApiFacade: Retrieved selected device info: " + cursorDevice.name().get());
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting selected device info: " + e.getMessage());
            return null;
        }

        return deviceInfo;
    }

    /**
     * Gets a list of all tracks in the project with summary information.
     *
     * @param typeFilter Optional filter by track type (e.g., "audio", "instrument", "group", "effect", "master")
     * @return A list of track information maps
     */
    public List<Map<String, Object>> getAllTracksInfo(String typeFilter) {
        logger.info("BitwigApiFacade: Getting all tracks info" + (typeFilter != null ? " filtered by type: " + typeFilter : ""));
        List<Map<String, Object>> tracksInfo = new ArrayList<>();

        try {
            // Get selected track name for comparison
            String selectedTrackName = null;
            if (cursorTrack.exists().get()) {
                selectedTrackName = cursorTrack.name().get();
            }

            // Create parent track mapping to determine parent group indices
            Map<String, Integer> parentGroupMapping = buildParentGroupMapping();

            for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                Track track = trackBank.getItemAt(i);
                if (!track.exists().get()) {
                    continue; // Skip non-existent tracks
                }

                Map<String, Object> trackInfo = new LinkedHashMap<>();

                // Basic track properties
                trackInfo.put("index", i);
                String trackName = track.name().get();
                trackInfo.put("name", trackName);

                String trackType = track.trackType().get().toLowerCase();
                trackInfo.put("type", trackType);

                // Apply type filter if specified
                if (typeFilter != null && !typeFilter.toLowerCase().equals(trackType)) {
                    continue;
                }

                trackInfo.put("is_group", track.isGroup().get());

                // Get parent group index from mapping
                trackInfo.put("parent_group_index", parentGroupMapping.get(trackName));

                // Get track activation status
                trackInfo.put("activated", track.isActivated().get());

                // Get track color and convert to RGB format
                trackInfo.put("color", formatTrackColor(track.color().get()));

                // Check if this track is selected
                boolean isSelected = selectedTrackName != null && selectedTrackName.equals(trackName);
                trackInfo.put("is_selected", isSelected);

                tracksInfo.add(trackInfo);
            }

            logger.info("BitwigApiFacade: Retrieved " + tracksInfo.size() + " tracks");
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting tracks info: " + e.getMessage());
        }

        return tracksInfo;
    }

    /**
     * Gets device information for a specific track by index.
     *
     * @param trackIndex The index of the track to get devices from
     * @return A list of device information maps
     */
    private List<Map<String, Object>> getTrackDevices(int trackIndex) {
        List<Map<String, Object>> devices = new ArrayList<>();

        try {
            // Use the pre-existing device bank for this track that was created in the constructor
            // and already has its properties marked as interested
            if (trackIndex < 0 || trackIndex >= trackDeviceBanks.size()) {
                logger.warn("BitwigApiFacade: Invalid track index for devices: " + trackIndex);
                return devices;
            }

            DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
            Track track = trackBank.getItemAt(trackIndex);

            // Create device info for each existing device
            for (int i = 0; i < deviceBank.getSizeOfBank(); i++) {
                Device device = deviceBank.getItemAt(i);

                // Check if device exists - this should work since markInterested() was called in constructor
                if (!device.exists().get()) {
                    continue;
                }

                Map<String, Object> deviceInfo = new LinkedHashMap<>();
                deviceInfo.put("index", i);

                // Get device name
                String deviceName = device.name().get();
                deviceInfo.put("name", deviceName);

                // Get device type
                String deviceType = device.deviceType().get();
                deviceInfo.put("type", deviceType);

                // Get device enabled status (bypassed = !enabled)
                boolean isEnabled = device.isEnabled().get();
                deviceInfo.put("bypassed", !isEnabled);

                devices.add(deviceInfo);
            }

            logger.info("BitwigApiFacade: Found " + devices.size() + " devices on track: " + track.name().get());

        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting devices for track index " + trackIndex + ": " + e.getMessage());
        }

        return devices;
    }

    /**
     * Builds a mapping of track names to their parent group track indices.
     * This creates parent track objects for each track to determine hierarchy.
     *
     * @return A map where keys are track names and values are parent group indices (null if no parent)
     */
    private Map<String, Integer> buildParentGroupMapping() {
        Map<String, Integer> parentMapping = new LinkedHashMap<>();

        try {
            for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                Track track = trackBank.getItemAt(i);
                if (!track.exists().get()) {
                    continue;
                }

                String trackName = track.name().get();
                Integer parentGroupIndex = null;

                try {
                    // Create parent track object to check for parent group
                    Track parentTrack = track.createParentTrack(0, 0);
                    if (parentTrack != null && parentTrack.exists().get()) {
                        String parentName = parentTrack.name().get();

                        // Find the index of the parent track in our track bank
                        for (int j = 0; j < trackBank.getSizeOfBank(); j++) {
                            Track candidateParent = trackBank.getItemAt(j);
                            if (candidateParent.exists().get() &&
                                candidateParent.isGroup().get() &&
                                parentName.equals(candidateParent.name().get())) {
                                parentGroupIndex = j;
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    logger.warn("BitwigApiFacade: Error determining parent for track " + trackName + ": " + e.getMessage());
                }

                parentMapping.put(trackName, parentGroupIndex);
            }
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error building parent group mapping: " + e.getMessage());
        }

        return parentMapping;
    }

    /**
     * Gets detailed information about a track by absolute project index.
     */
    public Map<String, Object> getTrackDetailsByIndex(int index) throws BitwigApiException {
        final String operation = "get_track_details";
        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            if (index < 0 || index >= trackBank.getSizeOfBank()) {
                throw new BitwigApiException(
                    ErrorCode.INVALID_RANGE,
                    operation,
                    "Track index must be between 0 and " + (trackBank.getSizeOfBank() - 1) + ", got: " + index,
                    Map.of("index", index, "max_index", trackBank.getSizeOfBank() - 1)
                );
            }
            Track track = trackBank.getItemAt(index);
            if (!track.exists().get()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "Track at index " + index + " does not exist", Map.of("index", index));
            }
            return buildDetailedTrackInfo(track, index);
        });
    }

    /**
     * Gets detailed information about a track by exact name (case-sensitive).
     */
    public Map<String, Object> getTrackDetailsByName(String trackName) throws BitwigApiException {
        final String operation = "get_track_details";
        return BitwigMcpErrorHandler.executeWithErrorHandling(operation, () -> {
            ParameterValidator.validateNotEmpty(trackName, "track_name", operation);
            int index = findTrackIndexByName(trackName);
            return getTrackDetailsByIndex(index);
        });
    }

    /**
     * Gets detailed information about the currently selected track, or null if none.
     */
    public Map<String, Object> getSelectedTrackDetails() {
        try {
            if (!cursorTrack.exists().get()) {
                return null;
            }
            String name = cursorTrack.name().get();
            // Find index in current bank for consistency
            int index = -1;
            for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                Track t = trackBank.getItemAt(i);
                if (t.exists().get() && name.equals(t.name().get())) {
                    index = i;
                    break;
                }
            }
            // If not found in bank, attempt to build from cursor directly
            if (index >= 0) {
                return buildDetailedTrackInfo(trackBank.getItemAt(index), index);
            } else {
                // Build minimal from cursor and enrich where possible
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("index", -1);
                info.put("name", name);
                info.put("type", cursorTrack.trackType().get().toLowerCase());
                info.put("is_group", cursorTrack.isGroup().get());
                info.put("parent_group_index", null);
                info.put("activated", true);
                info.put("color", Constants.DEFAULT_COLOR);
                info.put("is_selected", true);
                info.put("devices", List.of());
                info.put("volume", cursorTrack.volume().value().get());
                info.put("volume_str", safeDisplay(cursorTrack.volume().displayedValue().get()));
                info.put("pan", cursorTrack.pan().value().get());
                info.put("pan_str", safeDisplay(cursorTrack.pan().displayedValue().get()));
                info.put("muted", cursorTrack.mute().get());
                info.put("soloed", cursorTrack.solo().get());
                info.put("armed", cursorTrack.arm().get());
                info.put("monitor_enabled", cursorTrack.isMonitoring().get());
                String mode = cursorTrack.monitorMode().get();
                boolean cursorAuto = mode != null && mode.toLowerCase().contains("auto");
                info.put("auto_monitor_enabled", cursorAuto);
                info.put("sends", List.of());
                info.put("clips", List.of());
                return info;
            }
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting selected track details: " + e.getMessage());
            return null;
        }
    }

    private String safeDisplay(String value) {
        return value != null ? value : "";
    }

    record BankChannel(String id,String type,String name) {}
    private List<BankChannel> layout() {
        var result=new ArrayList<BankChannel>();
        for(int i=0;i<trackBank.getSizeOfBank();i++) {
            Track t=trackBank.getItemAt(i);
            if(!t.exists().get()) continue;
            MixSession.require(result.size()==i,"Track bank is changing");
            result.add(new BankChannel(t.channelId().get(),t.trackType().get().toLowerCase(java.util.Locale.ROOT),t.name().get()));
        }
        return result;
    }

    List<BankChannel> batchLayout(String project) {
        return onActiveProject(project,"track_batch_create",name->layout());
    }

    void appendInstrument(String project,List<BankChannel> before,int position) {
        onActiveProject(project,"track_batch_create",name->{
            MixSession.require(!synthWriteBlocked() && before.equals(layout()) && before.size()<trackBank.getSizeOfBank(),
                "Track layout changed, full bank or transport busy");
            application.createInstrumentTrack(position);
            return true;
        });
    }

    public Map<String,Object> mixerInspect(String project, List<Integer> indices, boolean devices, boolean sends) {
        return onActiveProject(project, "mixer_inspect", active -> {
            var rows = new ArrayList<Map<String,Object>>();
            int size = trackBank.getSizeOfBank();
            for (int i = 0; i < (indices.isEmpty() ? size : indices.size()); i++) {
                int index = indices.isEmpty() ? i : indices.get(i);
                if (index >= size || !trackBank.getItemAt(index).exists().get()) {
                    if (indices.isEmpty()) continue;
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, "mixer_inspect", "Missing track " + index);
                }
                Track track = trackBank.getItemAt(index);
                var row = new LinkedHashMap<String,Object>();
                row.put("index", index);
                row.put("name", track.name().get());
                row.put("type", track.trackType().get().toLowerCase(java.util.Locale.ROOT));
                row.put("activated", track.isActivated().get());
                if (devices) row.put("devices", getTrackDevices(index));
                addMixerFields(row, track, index, sends);
                rows.add(row);
            }
            return Map.of("project_name",active,"tracks",rows,"track_count",rows.size(),"bank_size",size);
        });
    }

    private void addMixerFields(Map<String,Object> trackInfo, Track track, int index, boolean includeSends) {
        // Channel parameters
        trackInfo.put("volume", track.volume().value().get());
        trackInfo.put("volume_str", safeDisplay(track.volume().displayedValue().get()));
        trackInfo.put("pan", track.pan().value().get());
        trackInfo.put("pan_str", safeDisplay(track.pan().displayedValue().get()));
        trackInfo.put("muted", track.mute().get());
        trackInfo.put("soloed", track.solo().get());
        trackInfo.put("armed", track.arm().get());
        // Monitoring (properties marked as interested in constructor)
        boolean monitoring = track.isMonitoring().get();
        String mode = track.monitorMode().get();
        boolean autoMon = mode != null && mode.toLowerCase().contains("auto");
        trackInfo.put("monitor_enabled", monitoring);
        trackInfo.put("auto_monitor_enabled", autoMon);

        if (!includeSends) return;
        List<Map<String, Object>> sends = new ArrayList<>();
        try {
            SendBank sendBank = track.sendBank();
            int sendCount = sendBank.getSizeOfBank();
            for (int i = 0; i < sendCount; i++) {
                Send send = sendBank.getItemAt(i);
                Map<String, Object> sendMap = new LinkedHashMap<>();
                sendMap.put("name", send.name().get());
                sendMap.put("volume", send.value().get());
                sendMap.put("volume_str", safeDisplay(send.displayedValue().get()));
                sendMap.put("activated", send.isEnabled().get());
                sends.add(sendMap);
            }
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error reading sends for track " + index + ": " + e.getMessage());
        }
        trackInfo.put("sends", sends);

    }

    /**
     * Builds a detailed track info map including base fields, device summaries, channel params,
     * sends and clip launcher slots.
     */
    private Map<String, Object> buildDetailedTrackInfo(Track track, int index) {
        Map<String, Object> trackInfo = new LinkedHashMap<>();
        try {
            // Basic fields similar to getAllTracksInfo
            trackInfo.put("index", index);
            String trackName = track.name().get();
            trackInfo.put("name", trackName);
            String trackType = track.trackType().get().toLowerCase();
            trackInfo.put("type", trackType);
            trackInfo.put("is_group", track.isGroup().get());
            Map<String, Integer> parentMap = buildParentGroupMapping();
            trackInfo.put("parent_group_index", parentMap.get(trackName));
            trackInfo.put("activated", track.isActivated().get());
            trackInfo.put("color", formatTrackColor(track.color().get()));
            // Selected state
            boolean isSelected = cursorTrack.exists().get() && trackName.equals(cursorTrack.name().get());
            trackInfo.put("is_selected", isSelected);
            // Devices
            trackInfo.put("devices", getTrackDevices(index));

            addMixerFields(trackInfo, track, index, true);

            // Clips
            List<Map<String, Object>> clips = new ArrayList<>();
            try {
                ClipLauncherSlotBank slotBank = track.clipLauncherSlotBank();
                int slots = slotBank.getSizeOfBank();
                for (int s = 0; s < slots; s++) {
                    ClipLauncherSlot slot = slotBank.getItemAt(s);
                    Map<String, Object> slotMap = new LinkedHashMap<>();
                    slotMap.put("slot_index", s);
                    // Scene name from scene bank facade
                    String sceneName = getSceneName(s);
                    slotMap.put("scene_name", sceneName);
                    boolean hasContent = false;
                    try { hasContent = slot.hasContent().get(); } catch (Exception ignored) {}
                    slotMap.put("has_content", hasContent);

                    // Clip name from slot name value if available
                    String clipName = null;
                    try {
                        clipName = slot.name().get();
                        if (clipName != null && clipName.trim().isEmpty()) clipName = null;
                    } catch (Exception ignored) {}
                    slotMap.put("clip_name", clipName);
                    try {
                        Color c = slot.color().get();
                        slotMap.put("clip_color", c != null ? formatTrackColor(c) : null);
                    } catch (Exception e) {
                        slotMap.put("clip_color", null);
                    }
                    // Removed unsupported length / is_looping fields

                    // Playback state flags
                    try { slotMap.put("is_playing", slot.isPlaying().get()); } catch (Exception e) { slotMap.put("is_playing", null); }
                    try { slotMap.put("is_recording", slot.isRecording().get()); } catch (Exception e) { slotMap.put("is_recording", null); }
                    try { slotMap.put("is_playback_queued", slot.isPlaybackQueued().get()); } catch (Exception e) { slotMap.put("is_playback_queued", null); }

                    clips.add(slotMap);
                }
            } catch (Exception e) {
                logger.warn("BitwigApiFacade: Error reading clip slots for track " + trackName + ": " + e.getMessage());
            }
            trackInfo.put("clips", clips);
        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error building detailed track info: " + e.getMessage());
        }
        return trackInfo;
    }

    /**
     * Formats a ColorValue object into an RGB string format.
     */
    private String formatTrackColor(Color colorValue) {
        try {
            return String.format("rgb(%d,%d,%d)",
                (int) (colorValue.getRed() * 255),
                (int) (colorValue.getGreen() * 255),
                (int) (colorValue.getBlue() * 255));

        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error formatting track color: " + e.getMessage());
            return Constants.DEFAULT_COLOR; // Default gray fallback
        }
    }

    /**
     * Gets detailed device information for a specific track identified by index, name, or selected track.
     *
     * @param trackIndex The 0-based track index (optional)
     * @param trackName The exact track name (optional)
     * @param getSelected Whether to get devices for the selected track (optional)
     * @return List of device summary objects with detailed information
     * @throws BitwigApiException if the track is not found or API access fails
     */
    public List<Map<String, Object>> getDevicesOnTrack(Integer trackIndex, String trackName, Boolean getSelected)
            throws BitwigApiException {
        final String operation = "getDevicesOnTrack";

        try {
            Track targetTrack = null;
            int resolvedTrackIndex = -1;

            // Resolve target track based on parameters
            if (trackIndex != null) {
                // Track by index
                if (trackIndex < 0 || trackIndex >= trackBank.getSizeOfBank()) {
                    throw new BitwigApiException(ErrorCode.INVALID_RANGE, operation,
                        "Track index " + trackIndex + " is out of range [0, " + (trackBank.getSizeOfBank() - 1) + "]");
                }

                targetTrack = trackBank.getItemAt(trackIndex);
                if (!targetTrack.exists().get()) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                        "Track at index " + trackIndex + " does not exist");
                }
                resolvedTrackIndex = trackIndex;

            } else if (trackName != null) {
                // Track by name - find exact match
                for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                    Track track = trackBank.getItemAt(i);
                    if (track.exists().get() && trackName.equals(track.name().get())) {
                        targetTrack = track;
                        resolvedTrackIndex = i;
                        break;
                    }
                }

                if (targetTrack == null) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                        "No track found with name '" + trackName + "'");
                }

            } else if (Boolean.TRUE.equals(getSelected)) {
                // Use selected track (cursor track)
                if (!cursorTrack.exists().get()) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                        "No track is currently selected");
                }

                // Find the index of the cursor track in the track bank
                String selectedTrackName = cursorTrack.name().get();
                for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                    Track track = trackBank.getItemAt(i);
                    if (track.exists().get() && selectedTrackName.equals(track.name().get())) {
                        targetTrack = track;
                        resolvedTrackIndex = i;
                        break;
                    }
                }

                if (targetTrack == null) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                        "Selected track not found in track bank");
                }
            }

            if (targetTrack == null) {
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                    "No valid track identifier provided");
            }

            // Get devices for the resolved track
            return getDetailedTrackDevices(resolvedTrackIndex, targetTrack);

        } catch (BitwigApiException e) {
            throw e;
        } catch (Exception e) {
            logger.error("BitwigApiFacade: Unexpected error in " + operation + ": " + e.getMessage());
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                "Failed to get devices for track: " + e.getMessage());
        }
    }

    /**
     * Gets detailed device information for a specific track with enhanced device details.
     *
     * @param trackIndex The resolved track index
     * @param track The target track object
     * @return List of detailed device information maps
     */
    private List<Map<String, Object>> getDetailedTrackDevices(int trackIndex, Track track) {
        List<Map<String, Object>> devices = new ArrayList<>();

        try {
            // Use the pre-existing device bank for this track
            if (trackIndex < 0 || trackIndex >= trackDeviceBanks.size()) {
                logger.warn("BitwigApiFacade: Invalid track index for devices: " + trackIndex);
                return devices;
            }

            DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);

            // Get cursor device info for selection comparison (only if we have a selected track and device)
            String selectedDeviceName = null;
            boolean isSelectedTrack = cursorTrack.exists().get() && track.name().get().equals(cursorTrack.name().get());
            if (isSelectedTrack && cursorDevice.exists().get()) {
                selectedDeviceName = cursorDevice.name().get();
            }

            // Iterate through device bank with proper enumeration
            for (int i = 0; i < deviceBank.getSizeOfBank(); i++) {
                Device device = deviceBank.getItemAt(i);

                // Check if device exists
                if (!device.exists().get()) {
                    continue;
                }

                Map<String, Object> deviceInfo = new LinkedHashMap<>();
                deviceInfo.put("index", i);

                // Get device name
                String deviceName = device.name().get();
                deviceInfo.put("name", deviceName);

                // Get and map device type
                String rawDeviceType = device.deviceType().get();
                String mappedType = mapDeviceType(rawDeviceType);
                deviceInfo.put("type", mappedType);

                // Get device bypassed status (bypassed = !enabled)
                boolean isEnabled = device.isEnabled().get();
                deviceInfo.put("bypassed", !isEnabled);

                // Determine if this device is selected
                boolean isDeviceSelected = false;
                if (isSelectedTrack && selectedDeviceName != null) {
                    // Use name matching for device selection comparison
                    isDeviceSelected = deviceName.equals(selectedDeviceName);
                }
                deviceInfo.put("is_selected", isDeviceSelected);

                // Optional UI state fields - only include if available
                // Per story requirements, omit these fields if not available from API
                // deviceInfo.put("is_expanded", null);  // Omitted - not available from Controller API
                // deviceInfo.put("is_window_open", null);  // Omitted - not available from Controller API

                devices.add(deviceInfo);
            }

            logger.info("BitwigApiFacade: Found " + devices.size() + " devices on track: " + track.name().get());

        } catch (Exception e) {
            logger.warn("BitwigApiFacade: Error getting detailed devices for track index " + trackIndex + ": " + e.getMessage());
        }

        return devices;
    }

    /**
     * Maps Bitwig device types to standardized type names.
     *
     * @param rawDeviceType The raw device type from Bitwig API
     * @return Mapped device type: "Instrument", "AudioFX", "NoteFX", or "Unknown"
     */
    private String mapDeviceType(String rawDeviceType) {
        if (rawDeviceType == null) {
            return "Unknown";
        }

        String lowerType = rawDeviceType.toLowerCase();

        if (lowerType.contains("instrument")) {
            return "Instrument";
        } else if (lowerType.contains("note") || lowerType.contains("midi")) {
            return "NoteFX";
        } else if (lowerType.contains("audio") || lowerType.contains("effect") || lowerType.contains("fx")) {
            return "AudioFX";
        } else {
            return "Unknown";
        }
    }

    /**
     * Gets detailed device information including remote controls and pages.
     *
     * @param trackIndex The track index (nullable)
     * @param trackName The track name (nullable)
     * @param deviceIndex The device index (nullable)
     * @param deviceName The device name (nullable)
     * @param getForSelectedDevice Whether to get selected device (nullable)
     * @return DeviceDetailsResult containing complete device information
     * @throws BitwigApiException if device/track not found or parameters invalid
     */
    public io.github.march7.bitwigmcp.features.DeviceController.DeviceDetailsResult getDeviceDetails(
            Integer trackIndex, String trackName, Integer deviceIndex, String deviceName, Boolean getForSelectedDevice)
            throws BitwigApiException {
        final String operation = "getDeviceDetails";

        try {
            // Determine operation mode
            boolean isSelectedDeviceMode = Boolean.TRUE.equals(getForSelectedDevice) ||
                (trackIndex == null && trackName == null && deviceIndex == null && deviceName == null);

            if (isSelectedDeviceMode) {
                return getSelectedDeviceDetails();
            } else {
                return getTargetDeviceDetails(trackIndex, trackName, deviceIndex, deviceName);
            }

        } catch (BitwigApiException e) {
            throw e;
        } catch (Exception e) {
            logger.error("BitwigApiFacade: Unexpected error in " + operation + ": " + e.getMessage());
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                "Failed to get device details: " + e.getMessage());
        }
    }

    /**
     * Gets details for the currently selected device.
     */
    private io.github.march7.bitwigmcp.features.DeviceController.DeviceDetailsResult getSelectedDeviceDetails()
            throws BitwigApiException {
        final String operation = "getSelectedDeviceDetails";

        // Check if device is selected
        if (!cursorDevice.exists().get()) {
            throw new BitwigApiException(ErrorCode.DEVICE_NOT_SELECTED, operation,
                "No device is currently selected");
        }

        // Check if cursor track exists
        if (!cursorTrack.exists().get()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                "No track is currently selected");
        }

        // Get track index directly from cursor track position
        int resolvedTrackIndex = cursorTrack.position().get();
        String selectedTrackName = cursorTrack.name().get();

        // Verify the position is within our track bank range
        if (resolvedTrackIndex < 0 || resolvedTrackIndex >= trackBank.getSizeOfBank()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                "Selected track position " + resolvedTrackIndex + " is outside track bank range [0, " + (trackBank.getSizeOfBank() - 1) + "]");
        }

        // Get device basic properties
        String deviceName = cursorDevice.name().get();
        String rawDeviceType = cursorDevice.deviceType().get();
        String mappedType = mapDeviceType(rawDeviceType);
        boolean isEnabled = cursorDevice.isEnabled().get();
        boolean isBypassed = !isEnabled;

        // Find device index by comparing with devices in the track
        int deviceIndex = findDeviceIndexInTrack(resolvedTrackIndex, deviceName);

        // Get remote controls for the currently selected page
        List<ParameterInfo> remoteControls = getDeviceRemoteControlsFromCursor();

        return new io.github.march7.bitwigmcp.features.DeviceController.DeviceDetailsResult(
            resolvedTrackIndex,
            selectedTrackName,
            deviceIndex,
            deviceName,
            mappedType,
            isBypassed,
            true, // is_selected = true since this is the selected device
            remoteControls
        );
    }

    /**
     * Gets details for a device specified by track and device identifiers.
     */
    private io.github.march7.bitwigmcp.features.DeviceController.DeviceDetailsResult getTargetDeviceDetails(
            Integer trackIndex, String trackName, Integer deviceIndex, String deviceName)
            throws BitwigApiException {
        final String operation = "getTargetDeviceDetails";

        // Resolve target track
        Track targetTrack;
        int resolvedTrackIndex;

        if (trackIndex != null) {
            if (trackIndex < 0 || trackIndex >= trackBank.getSizeOfBank()) {
                throw new BitwigApiException(ErrorCode.INVALID_RANGE, operation,
                    "Track index " + trackIndex + " is out of range [0, " + (trackBank.getSizeOfBank() - 1) + "]");
            }
            Optional<Track> trackOpt = findTrackByIndex(trackIndex);
            if (trackOpt.isEmpty()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                    "Track at index " + trackIndex + " does not exist");
            }
            targetTrack = trackOpt.get();
            resolvedTrackIndex = trackIndex;
        } else if (trackName != null) {
            Optional<Track> trackOpt = findTrackByName(trackName);
            if (trackOpt.isEmpty()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation,
                    "No track found with name '" + trackName + "'");
            }
            targetTrack = trackOpt.get();
            resolvedTrackIndex = getTrackIndexByName(trackName);
        } else {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                "Either trackIndex or trackName must be provided");
        }

        // Resolve target device
        DeviceBank deviceBank = trackDeviceBanks.get(resolvedTrackIndex);
        Device targetDevice = null;
        int resolvedDeviceIndex = -1;

        if (deviceIndex != null) {
            if (deviceIndex < 0 || deviceIndex >= deviceBank.getSizeOfBank()) {
                throw new BitwigApiException(ErrorCode.INVALID_RANGE, operation,
                    "Device index " + deviceIndex + " is out of range [0, " + (deviceBank.getSizeOfBank() - 1) + "]");
            }
            targetDevice = deviceBank.getItemAt(deviceIndex);
            if (!targetDevice.exists().get()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, operation,
                    "Device at index " + deviceIndex + " does not exist on track");
            }
            resolvedDeviceIndex = deviceIndex;
        } else if (deviceName != null) {
            for (int i = 0; i < deviceBank.getSizeOfBank(); i++) {
                Device device = deviceBank.getItemAt(i);
                if (device.exists().get() && deviceName.equals(device.name().get())) {
                    targetDevice = device;
                    resolvedDeviceIndex = i;
                    break;
                }
            }
            if (targetDevice == null) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, operation,
                    "No device found with name '" + deviceName + "' on track");
            }
        } else {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation,
                "Either deviceIndex or deviceName must be provided");
        }

        // Get device basic properties
        String actualDeviceName = targetDevice.name().get();
        String rawDeviceType = targetDevice.deviceType().get();
        String mappedType = mapDeviceType(rawDeviceType);
        boolean isEnabled = targetDevice.isEnabled().get();
        boolean isBypassed = !isEnabled;

        // Determine if this device is selected by comparing with cursor device
        boolean isSelected = isDeviceSelectedComparison(resolvedTrackIndex, targetTrack.name().get(),
                                                       resolvedDeviceIndex, actualDeviceName);

        List<ParameterInfo> remoteControls = runOnTargetedDevice(
            targetTrack,
            targetDevice,
            operation,
            () -> readRemoteControls(targetedDeviceParameterBank)
        );

        return new io.github.march7.bitwigmcp.features.DeviceController.DeviceDetailsResult(
            resolvedTrackIndex,
            targetTrack.name().get(),
            resolvedDeviceIndex,
            actualDeviceName,
            mappedType,
            isBypassed,
            isSelected,
            remoteControls
        );
    }

    /**
     * Gets remote controls from the cursor device (selected device).
     *
     * This directly returns the existing device parameters since they represent
     * the same data (remote controls for the currently selected page).
     */
    private List<ParameterInfo> getDeviceRemoteControlsFromCursor() {
        // Direct access to selected device parameters - no conversion needed
        return getSelectedDeviceParameters();
    }

    /**
     * Finds the index of a device in a track by comparing names.
     */
    private int findDeviceIndexInTrack(int trackIndex, String deviceName) {
        if (trackIndex < 0 || trackIndex >= trackDeviceBanks.size()) {
            return -1;
        }

        DeviceBank deviceBank = trackDeviceBanks.get(trackIndex);
        for (int i = 0; i < deviceBank.getSizeOfBank(); i++) {
            Device device = deviceBank.getItemAt(i);
            if (device.exists().get() && deviceName.equals(device.name().get())) {
                return i;
            }
        }
        return -1; // Not found
    }

    /**
     * Determines if a device is selected by comparing with cursor device.
     */
    private boolean isDeviceSelectedComparison(int trackIndex, String trackName, int deviceIndex, String deviceName) {
        // Check if cursor device exists
        if (!cursorDevice.exists().get() || !cursorTrack.exists().get()) {
            return false;
        }

        // Compare track
        String selectedTrackName = cursorTrack.name().get();
        if (!trackName.equals(selectedTrackName)) {
            return false;
        }

        // Compare device name
        String selectedDeviceName = cursorDevice.name().get();
        return deviceName.equals(selectedDeviceName);
    }

    // Controller thread only. A single cursor meter avoids subscribing to every track.
    private String rollChannel;
    private int rollKey;
    private long rollGeneration;

    private void releaseRollNote() {
        if (rollChannel == null) return;
        for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
            Track row = trackBank.getItemAt(i);
            if (row.exists().get() && rollChannel.equals(row.channelId().get())) {
                row.stopNote(rollKey, 0);
                break;
            }
        }
        rollChannel = null;
    }

    public Map<String, Object> previewRollNote(String project, int index, String title, int key) {
        String op = "arrangement_preview_note";
        return onActiveProject(project, op, ignored -> {
            releaseRollNote();
            if (key < 0) return Map.of("released", true);
            SynthEdits.require(op, isAudioEngineActive() && !transport.isArrangerRecordEnabled().get()
                && auditionChannel == null && index >= 0 && index < trackBank.getSizeOfBank()
                && cursorTrack.exists().get() && cursorTrack.position().get() == index,
                "録音を解除し、対象トラックを選択してください");
            Track track = trackBank.getItemAt(index);
            String channel = track.channelId().get();
            SynthEdits.require(op, track.exists().get() && channel != null && !channel.isBlank()
                && channel.equals(cursorTrack.channelId().get()) && title.equals(track.name().get())
                && track.isActivated().get() && !track.mute().get(), "試聴先のトラックを確認できません");
            long generation = ++rollGeneration;
            rollChannel = channel;
            rollKey = key;
            try {
                track.startNote(key, 96);
                host.scheduleTask(() -> {
                    if (rollGeneration == generation) releaseRollNote();
                }, 450);
            } catch (RuntimeException failure) {
                releaseRollNote();
                throw failure;
            }
            return Map.of("midi_note", key);
        });
    }

    private String auditionChannel;
    private int auditionPeak;

    Map<String, Object> auditionSynth(String product, SynthEdits.Address a, List<String> names,
            int note, int velocity, int durationMs) {
        String op = product.toLowerCase(java.util.Locale.ROOT) + "_audition";
        var released = new CompletableFuture<Integer>();
        onActiveProject(a.project(), op, project -> {
            SynthEdits.require(op, !synthWriteBlocked() && isAudioEngineActive(),
                "Stop playback and recording, disable automation writing and activate the engine");
            var target = resolveDevice(a.track(), null, a.device(), null, op);
            Track track = target.track();
            for (int i = 0; i < names.size(); i++) {
                Track row = trackBank.getItemAt(i);
                SynthEdits.require(op, row.exists().get() && names.get(i).equals(row.name().get()),
                    "Controller and arranger tracks do not match");
            }
            // The controller bank reports the product name even when the arranger shows the preset title.
            SynthEdits.require(op, track.isActivated().get() && !track.mute().get()
                && target.device().isEnabled().get() && product.equalsIgnoreCase(target.device().name().get()),
                "Expected active " + product + " on an unmuted track");
            for (int i = 0; i < a.device(); i++) {
                Device device = trackDeviceBanks.get(a.track()).getItemAt(i);
                SynthEdits.require(op, !device.isEnabled().get() || "Note Effect".equalsIgnoreCase(device.deviceType().get()),
                    "Another device may intercept the note before " + product);
            }
            String channel = track.channelId().get();
            SynthEdits.require(op, channel != null && !channel.isBlank() && auditionChannel == null,
                "Channel unavailable or another audition is active");
            auditionChannel = channel;
            auditionPeak = channel.equals(cursorTrack.channelId().get()) ? 0 : -1;
            Runnable stop = () -> {
                try {
                    // Follow the original channel if a track was moved during the note.
                    for (int i = 0; i < trackBank.getSizeOfBank(); i++) {
                        Track row = trackBank.getItemAt(i);
                        if (row.exists().get() && channel.equals(row.channelId().get())) {
                            row.stopNote(note, 0);
                            released.complete(auditionPeak);
                            return;
                        }
                    }
                    released.completeExceptionally(new IllegalStateException("Audition track disappeared"));
                } catch (RuntimeException error) {
                    released.completeExceptionally(error);
                } finally {
                    auditionChannel = null;
                }
            };
            try {
                track.startNote(note, velocity);
                host.scheduleTask(stop, durationMs);
            } catch (RuntimeException error) {
                stop.run();
                throw error;
            }
            return true;
        });
        // The release is scheduled independently of the MCP connection.
        try {
            int peak = released.get(durationMs + 5000L, TimeUnit.MILLISECONDS);
            var result = new LinkedHashMap<String, Object>();
            result.put("status", "note_off_sent");
            result.put("track_index", a.track());
            result.put("device_index", a.device());
            result.put("note", note);
            result.put("velocity", velocity);
            result.put("duration_ms", durationMs);
            if (peak >= 0) result.put("track_meter_peak", peak);
            return result;
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new BitwigApiException(ErrorCode.OPERATION_FAILED, op, "Could not confirm note release", e);
        }
    }

    Map<String,Double> mixSwitches(String project,int index,String expected,Map<String,Double> changes) {
        return onActiveProject(project,"mix",name->{
            Track t=resolveTrack(index,null,null,"mix").track();
            MixSession.require(expected.equals(t.name().get()),"Controller and arranger track names differ");
            if(!changes.isEmpty()) {
                MixSession.require(!synthWriteBlocked(),"Stop transport first");
                if(changes.containsKey("solo")) t.solo().set(changes.get("solo")==1);
                if(changes.containsKey("arm")) t.arm().set(changes.get("arm")==1);
            }
            return Map.of("solo",t.solo().get()?1.:0.,"arm",t.arm().get()?1.:0.);
        });
    }

    public boolean synthWriteBlocked() {
        return transport.isPlaying().get() || transport.isArrangerRecordEnabled().get()
            || transport.isArrangerAutomationWriteEnabled().get() || transport.isClipLauncherAutomationWriteEnabled().get();
    }
}
