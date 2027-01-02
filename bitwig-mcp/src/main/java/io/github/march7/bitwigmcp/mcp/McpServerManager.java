package io.github.march7.bitwigmcp.mcp;

import io.github.march7.bitwigmcp.mcp.tool.MsegCurveTool;
import io.github.march7.bitwigmcp.BitwigMcpExtensionDefinition;
import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetExport;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetAudition;
import io.github.march7.bitwigmcp.common.Logger;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.config.ConfigManager;
import io.github.march7.bitwigmcp.features.TransportController;
import io.github.march7.bitwigmcp.features.DeviceController;
import io.github.march7.bitwigmcp.features.ClipSceneController;
import io.github.march7.bitwigmcp.features.NoteController;
import io.github.march7.bitwigmcp.features.AutomationController;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.modelcontextprotocol.server.*;
import io.modelcontextprotocol.server.transport.*;
import org.eclipse.jetty.servlet.ServletHolder;
import io.github.march7.bitwigmcp.mcp.tool.ProjectSaveTool;
import io.github.march7.bitwigmcp.mcp.tool.ProjectLifecycleTool;
import io.github.march7.bitwigmcp.mcp.tool.ProjectObjectTool;
import io.github.march7.bitwigmcp.mcp.tool.ProjectHistoryTool;
import io.github.march7.bitwigmcp.mcp.tool.ProjectSnapshotTool;
import io.github.march7.bitwigmcp.mcp.tool.TrackRoutingTool;
import io.github.march7.bitwigmcp.mcp.tool.TrackAutomationTool;
import io.github.march7.bitwigmcp.mcp.tool.TransportTool;
import io.github.march7.bitwigmcp.mcp.tool.TransportControlTool;
import io.github.march7.bitwigmcp.mcp.tool.DeviceParamTool;
import io.github.march7.bitwigmcp.mcp.tool.UtilityDeviceTool;
import io.github.march7.bitwigmcp.mcp.tool.PhaseBassTool;
import io.github.march7.bitwigmcp.mcp.tool.PhaseStackTool;
import io.github.march7.bitwigmcp.mcp.tool.ProductionTool;
import io.github.march7.bitwigmcp.mcp.tool.MixTool;
import io.github.march7.bitwigmcp.mcp.tool.CompositionTool;
import io.github.march7.bitwigmcp.bitwig.Composition;
import io.github.march7.bitwigmcp.bitwig.MixSession;
import io.github.march7.bitwigmcp.mcp.tool.DrumMachineTool;
import io.github.march7.bitwigmcp.mcp.tool.BrowserInventoryTool;
import io.github.march7.bitwigmcp.mcp.tool.SampleIndexTool;
import io.github.march7.bitwigmcp.mcp.tool.SampleLoadTool;
import io.github.march7.bitwigmcp.features.samples.SampleIndex;
import io.github.march7.bitwigmcp.mcp.tool.ExternalDeviceTool;
import io.github.march7.bitwigmcp.mcp.tool.Phaz6Tool;
import io.github.march7.bitwigmcp.bitwig.BitwigPhaz6;
import io.github.march7.bitwigmcp.bitwig.BitwigDens8;
import io.github.march7.bitwigmcp.bitwig.BitwigMorph;
import io.github.march7.bitwigmcp.bitwig.PluginGuard;
import io.github.march7.bitwigmcp.mcp.tool.SynthTool;
import io.github.march7.bitwigmcp.bitwig.Phaz6Session;
import io.github.march7.bitwigmcp.mcp.tool.PresetExportTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetAuditionTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetDescriptionTool;
import io.github.march7.bitwigmcp.mcp.tool.Serum2PresetTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetLibraryTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetMidiTarget;
import io.github.march7.bitwigmcp.mcp.tool.PresetLoadTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetPreviewTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetRecommendationTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetAuditionBatchTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetRateTool;
import io.github.march7.bitwigmcp.mcp.tool.PresetPreferenceProfileTool;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.mcp.tool.SpirePresetTool;
import io.github.march7.bitwigmcp.mcp.tool.SpireFavoriteSyncTool;
import io.github.march7.bitwigmcp.mcp.tool.AutomationTool;
import io.github.march7.bitwigmcp.mcp.tool.ClipTool;
import io.github.march7.bitwigmcp.mcp.tool.ListTracksTool;
import io.github.march7.bitwigmcp.mcp.tool.GetTrackDetailsTool;
import io.github.march7.bitwigmcp.mcp.tool.GetDeviceDetailsTool;
import io.github.march7.bitwigmcp.mcp.tool.ListScenesTool;
import io.github.march7.bitwigmcp.mcp.tool.GetClipsInSceneTool;
import io.github.march7.bitwigmcp.mcp.tool.MidiCopyTool;
import io.github.march7.bitwigmcp.mcp.tool.SynthVTool;
import io.github.march7.bitwigmcp.mcp.tool.MidiExportTool;
import io.github.march7.bitwigmcp.mcp.tool.AudioExportTool;
import io.github.march7.bitwigmcp.mcp.tool.TranscriptionTool;
import io.github.march7.bitwigmcp.mcp.tool.NoteEventModulationTool;
import io.github.march7.bitwigmcp.mcp.tool.NoteTool;
import io.github.march7.bitwigmcp.mcp.tool.CreationTool;
import io.github.march7.bitwigmcp.mcp.tool.SamplerSliceTool;
import io.github.march7.bitwigmcp.mcp.tool.SceneManageTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangerClipTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangerExpressionTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementApplyLauncherScenesTool;
import io.github.march7.bitwigmcp.mcp.tool.InstrumentTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementAudioTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementInventoryTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementMidiEditTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementImportMidiTool;
import io.github.march7.bitwigmcp.mcp.tool.ArrangementNoteRangeTool;
import io.github.march7.bitwigmcp.mcp.tool.LauncherSceneHarmonyTool;
import io.modelcontextprotocol.spec.McpSchema;
import com.bitwig.extension.controller.api.ControllerHost;

/**
 * Manages the MCP server for the Bitwig MCP extension.
 * Responsible for configuring and managing the MCP HTTP servlet
 * that uses the Server-Sent Events (SSE) transport with the MCP Java SDK.
 *
 * This implementation:
 * - Sets up the MCP Java SDK with SSE transport
 * - Implements standard MCP ping functionality
 * - Registers the project, transport, arrangement, and editing tools
 * - Configures the appropriate error handling
 * - Provides logging for MCP requests and responses
 * - Registers the MCP servlet with the provided ServletContextHandler
 */
public class McpServerManager {
    private final Logger logger;
    private final BitwigMcpExtensionDefinition extensionDefinition;
    private final ControllerHost controllerHost;

    private ServletHolder auditionServlet;

    public int copySelectedMidi() throws java.io.IOException, InterruptedException {
        return MidiCopyTool.copySelected(bitwigApiFacade);
    }

    public ServletHolder auditionServlet() { return auditionServlet; }

    private HttpServletStreamableServerTransportProvider transportProvider;

    // Reusable controllers - initialized once during first start
    private BitwigApiFacade bitwigApiFacade;
    private TransportController transportController;
    private DeviceController deviceController;
    private ClipSceneController clipSceneController;
    private NoteController noteController;
    private AutomationController automationController;
    private ArrangementController arrangementController;
    private Phaz6Session phaz6;
    private BitwigDens8 dens8;
    private BitwigMorph morph;
    private PluginGuard pluginGuard;
    private io.github.march7.bitwigmcp.bitwig.Production production;
    private Composition composition;
    private MixSession mixSession;
    private BitwigPresetExport presetExport;
    private BitwigPresetAudition presetAudition;

    /**
     * Creates a new McpServerManager instance.
     *
     * @param logger             The logger to use for logging server events
     * @param configManager      The configuration manager (kept for API compatibility)
     * @param extensionDefinition The extension definition to get version information
     */
    public McpServerManager(Logger logger, ConfigManager configManager, BitwigMcpExtensionDefinition extensionDefinition) {
        this(logger, configManager, extensionDefinition, null);
    }

    /**
     * Creates a new McpServerManager instance with a controller host.
     *
     * @param logger             The logger to use for logging server events
     * @param configManager      The configuration manager (kept for API compatibility)
     * @param extensionDefinition The extension definition to get version information
     * @param controllerHost     The Bitwig controller host, or null if not available
     */
    public McpServerManager(Logger logger, ConfigManager configManager, BitwigMcpExtensionDefinition extensionDefinition, ControllerHost controllerHost) {
        this.logger = logger;
        this.extensionDefinition = extensionDefinition;
        this.controllerHost = controllerHost;
    }

    /**
     * Gets the Bitwig controller host.
     *
     * @return The controller host
     * @throws IllegalStateException if the controller host is not available
     */
    public ControllerHost getHost() {
        if (controllerHost == null) {
            throw new IllegalStateException("Controller host is not available");
        }
        return controllerHost;
    }

    /**
     * Creates and returns the MCP servlet.
     * Configures the server with the SSE transport and registers
     * the standard ping functionality and available tools.
     *
     * @param endpointPath The endpoint path for the MCP servlet
     * @return The configured MCP servlet
     * @throws Exception if servlet creation fails
     */
    public ServletHolder createMcpServlet(String endpointPath) throws Exception {
        logger.info("McpServerManager: Creating MCP servlet for endpoint " + endpointPath);
        // 1. Instantiate HttpServletStreamableServerTransportProvider
        this.transportProvider = HttpServletStreamableServerTransportProvider
            .builder()
            .jsonMapper(McpJson.MAPPER)
            .mcpEndpoint(endpointPath)
            .build();
        logger.info("McpServerManager: Transport provider created");

        // 2. Configure the MCP server with tools
        // Note: Direct request/response logging with onRequest/onResponse methods is not
        // supported by the MCP Java SDK. The StatusTool implementation handles its own
        // logging. If more detailed logging is needed, we should investigate alternative
        // approaches with the MCP SDK.

        // Initialize controllers only once during first start to avoid Bitwig API restrictions
        if (bitwigApiFacade == null) {
            logger.info("McpServerManager: Initializing Bitwig API controllers");
            bitwigApiFacade = new BitwigApiFacade(getHost(), logger, extensionDefinition.isUsingBetaAPI());
            transportController = new TransportController(bitwigApiFacade, logger);
            deviceController = new DeviceController(bitwigApiFacade, logger);
            clipSceneController = new ClipSceneController(bitwigApiFacade, logger);
            noteController = new NoteController(bitwigApiFacade, logger);
            automationController = new AutomationController(bitwigApiFacade, logger);
            var arrangementReader = new BitwigArrangementReader(getHost(), logger, bitwigApiFacade::getSceneName);
            arrangementController = new ArrangementController(arrangementReader, logger);
            presetExport = new BitwigPresetExport(arrangementReader);
            mixSession = new MixSession(arrangementReader,bitwigApiFacade,presetExport);
            production = new io.github.march7.bitwigmcp.bitwig.Production(arrangementReader,bitwigApiFacade,PresetIndex.local(getHost().getClass().getClassLoader()),presetExport);
            composition = new Composition(arrangementReader,bitwigApiFacade,mixSession);
            phaz6 = new Phaz6Session(new BitwigPhaz6(arrangementReader, bitwigApiFacade, presetExport));
            dens8 = new BitwigDens8(arrangementReader, bitwigApiFacade);
            morph = new BitwigMorph(arrangementReader, bitwigApiFacade);
            pluginGuard = new PluginGuard(arrangementReader, bitwigApiFacade);
            presetAudition = new BitwigPresetAudition(arrangementReader, presetExport, bitwigApiFacade);
        } else {
            logger.info("McpServerManager: Reusing existing Bitwig API controllers");
        }

        // Create StructuredLogger for tools that have been migrated to unified error handling
        StructuredLogger structuredLogger = new StructuredLogger(logger, "MCP-Tools");

        var sampleIndex = SampleIndex.local();
        var presetIndex = PresetIndex.local(getHost().getClass().getClassLoader());
        var midiTarget = new PresetMidiTarget(bitwigApiFacade::selectedInstrumentIndex, arrangementController::presetNotes);
        auditionServlet = new ServletHolder(new AuditionServlet(bitwigApiFacade, presetIndex, getHost().getClass().getClassLoader()));
        var server = McpServer.sync(this.transportProvider)
            .serverInfo("Bitwig MCP", extensionDefinition.getVersion())
            .capabilities(McpSchema.ServerCapabilities.builder()
                .tools(true)
                .logging()
                .build())
            .tools(
                NoteEventModulationTool.specification(bitwigApiFacade, structuredLogger),
                TransportControlTool.launcherPlayback(bitwigApiFacade, structuredLogger),
                TransportControlTool.transport(bitwigApiFacade, arrangementController, structuredLogger),
                TransportControlTool.markers(arrangementController, structuredLogger),
                TransportControlTool.globalScale(bitwigApiFacade, structuredLogger),
                MidiCopyTool.specification(bitwigApiFacade, structuredLogger),
                MidiExportTool.specification(arrangementController, structuredLogger),
                AudioExportTool.specification(arrangementController, structuredLogger),
                TranscriptionTool.specification(arrangementController, bitwigApiFacade::isAudioEngineActive, structuredLogger),
                ArrangerClipTool.specification(arrangementController, structuredLogger),
                ArrangerClipTool.launcherAlias(arrangementController, structuredLogger),
                ArrangerClipTool.attributes(arrangementController, structuredLogger),
                ArrangerExpressionTool.specification(arrangementController, structuredLogger),
                TrackRoutingTool.specification(arrangementController, structuredLogger),
                TrackRoutingTool.grouping(arrangementController, structuredLogger),
                TrackAutomationTool.specification(arrangementController, structuredLogger),
                TrackAutomationTool.clips(arrangementController, structuredLogger),
                ProjectSnapshotTool.specification(this.extensionDefinition, bitwigApiFacade, structuredLogger),
                ProjectSaveTool.specification(bitwigApiFacade, structuredLogger),
                ProjectLifecycleTool.specification(bitwigApiFacade, arrangementController, structuredLogger),
                ProjectHistoryTool.specification(bitwigApiFacade, structuredLogger, true),
                ProjectHistoryTool.specification(bitwigApiFacade, structuredLogger, false),
                ArrangementInventoryTool.audio(arrangementController, structuredLogger),
                ArrangementInventoryTool.markers(arrangementController, structuredLogger),
                TransportTool.transportStartSpecification(transportController, structuredLogger),
                TransportTool.transportStopSpecification(transportController, structuredLogger),
                TransportTool.transportSetTempoSpecification(transportController, structuredLogger),
                TransportTool.transportSetTimeSignatureSpecification(transportController, structuredLogger),
                ClipTool.launchClipSpecification(clipSceneController, structuredLogger),
                DeviceParamTool.specification(bitwigApiFacade, structuredLogger),
                BrowserInventoryTool.browser(bitwigApiFacade, structuredLogger),
                SampleIndexTool.register(sampleIndex, arrangementController, bitwigApiFacade, structuredLogger),
                SampleIndexTool.locations(bitwigApiFacade, structuredLogger),
                SampleIndexTool.analyze(sampleIndex, structuredLogger),
                SampleIndexTool.search(sampleIndex, structuredLogger),
                SampleIndexTool.audition(sampleIndex, structuredLogger),
                SampleLoadTool.targets(bitwigApiFacade, arrangementController, structuredLogger),
                SampleLoadTool.specification(sampleIndex, bitwigApiFacade, arrangementController, structuredLogger),
                BrowserInventoryTool.chains(arrangementController, structuredLogger),
                DrumMachineTool.specification(bitwigApiFacade, structuredLogger),
                CompositionTool.spec("midi_validate", composition, mixSession, structuredLogger),
                CompositionTool.spec("midi_humanize", composition, mixSession, structuredLogger),
                CompositionTool.spec("arrangement_create_midi_clip", composition, mixSession, structuredLogger),
                CompositionTool.spec("arrangement_batch_create", composition, mixSession, structuredLogger),
                CompositionTool.spec("automation_batch_set", composition, mixSession, structuredLogger),
                CompositionTool.spec("automation_generate_curve", composition, mixSession, structuredLogger),
                CompositionTool.spec("automation_generate_lfo", composition, mixSession, structuredLogger),
                CompositionTool.spec("automation_copy", composition, mixSession, structuredLogger),
                CompositionTool.spec("automation_scale", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_inspect", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_plan", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_apply", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_revert", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_preset_select", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_generate_variations", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_analyze", composition, mixSession, structuredLogger),
                CompositionTool.spec("prism_audition", composition, mixSession, structuredLogger),
                CompositionTool.spec("mix_auto_balance", composition, mixSession, structuredLogger),
                MixTool.spec("synth_initialize", mixSession, structuredLogger),
                MixTool.spec("track_snapshot", mixSession, structuredLogger),
                MixTool.spec("track_restore", mixSession, structuredLogger),
                MixTool.spec("batch_plan", mixSession, structuredLogger),
                MixTool.spec("batch_apply", mixSession, structuredLogger),
                MixTool.spec("batch_revert", mixSession, structuredLogger),
                MixTool.spec("batch_ab", mixSession, structuredLogger),
                MixTool.spec("device_chain_save", mixSession, structuredLogger),
                MixTool.spec("device_chain_restore", mixSession, structuredLogger),
                MixTool.spec("sidechain_configure", mixSession, structuredLogger),
                MixTool.spec("mix_analyze", mixSession, structuredLogger),
                MixTool.spec("mix_balance", mixSession, structuredLogger),
                MixTool.spec("spectrum_analyze", mixSession, structuredLogger),
                MixTool.spec("stereo_analyze", mixSession, structuredLogger),
                ProductionTool.track(arrangementController,structuredLogger,false),
                ProductionTool.track(arrangementController,structuredLogger,true),
                ProductionTool.kit(sampleIndex,bitwigApiFacade,arrangementController,structuredLogger),
                UtilityDeviceTool.utility(bitwigApiFacade, structuredLogger),
                UtilityDeviceTool.nativePresetSearch(arrangementController, structuredLogger),
                UtilityDeviceTool.nestedInsert(arrangementController, structuredLogger),
                UtilityDeviceTool.nestedParameters(arrangementController, structuredLogger),
                UtilityDeviceTool.devicePresetPage(arrangementController, structuredLogger, false),
                UtilityDeviceTool.devicePresetPage(arrangementController, structuredLogger, true),
                UtilityDeviceTool.devicePresetPages(arrangementController, structuredLogger),
                UtilityDeviceTool.inventory(presetIndex, structuredLogger),
                UtilityDeviceTool.selectTrack(bitwigApiFacade, structuredLogger),
                UtilityDeviceTool.nativeParameters(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.mixerInspect(bitwigApiFacade, structuredLogger),
                UtilityDeviceTool.deviceInsert(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.polymerCurve(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.polymerLayer(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.polymerPatch(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.polymerInsert(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.polymerParameters(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.phase4Insert(bitwigApiFacade, arrangementController, structuredLogger),
                PhaseBassTool.specification(bitwigApiFacade, arrangementController, structuredLogger),
                PhaseStackTool.specification(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.phasePatch(bitwigApiFacade, arrangementController, structuredLogger,"phase4_patch"),
                UtilityDeviceTool.phasePatch(bitwigApiFacade, arrangementController, structuredLogger,"polysynth_patch"),
                UtilityDeviceTool.phasePatch(bitwigApiFacade, arrangementController, structuredLogger,"grid_patch"),
                UtilityDeviceTool.fm4Patch(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.fm4Insert(bitwigApiFacade, arrangementController, structuredLogger),
                UtilityDeviceTool.fm4Modulation(arrangementController, structuredLogger, false),
                UtilityDeviceTool.fm4Modulation(arrangementController, structuredLogger, true),
                UtilityDeviceTool.fm4Parameters(arrangementController, structuredLogger),
                UtilityDeviceTool.fm4Matrix(arrangementController, structuredLogger),
                UtilityDeviceTool.instances(arrangementController, structuredLogger),
                UtilityDeviceTool.modulators(bitwigApiFacade, structuredLogger),
                ExternalDeviceTool.parameters(arrangementController, structuredLogger),
                ExternalDeviceTool.status(pluginGuard, structuredLogger),
                ExternalDeviceTool.checkedSet(pluginGuard, structuredLogger),
                SynthTool.morph(morph, structuredLogger),
                SynthTool.plan(morph, structuredLogger),
                SynthTool.apply(morph, structuredLogger),
                SynthTool.audition(morph, structuredLogger),
                SynthTool.revert(morph, structuredLogger),
                SynthTool.preset(dens8, structuredLogger),
                SynthTool.dens8(dens8, structuredLogger),
                SynthTool.getView(dens8, structuredLogger),
                SynthTool.setView(dens8, structuredLogger),
                SynthTool.routes(dens8, structuredLogger),
                SynthTool.plan(dens8, structuredLogger),
                SynthTool.apply(dens8, structuredLogger),
                SynthTool.audition(dens8, structuredLogger),
                SynthTool.revert(dens8, structuredLogger),
                Phaz6Tool.inspect(phaz6, structuredLogger),
                Phaz6Tool.getView(phaz6, structuredLogger),
                Phaz6Tool.setView(phaz6, structuredLogger),
                Phaz6Tool.search(structuredLogger),
                Phaz6Tool.select(phaz6, structuredLogger),
                Phaz6Tool.restore(phaz6, structuredLogger),
                Phaz6Tool.plan(phaz6, structuredLogger),
                Phaz6Tool.apply(phaz6, structuredLogger),
                Phaz6Tool.revert(phaz6, structuredLogger),
                Phaz6Tool.audition(phaz6, structuredLogger),
                Phaz6Tool.save(phaz6, structuredLogger),
                ExternalDeviceTool.drumPadSample(arrangementController, structuredLogger),
                PresetExportTool.specification(presetExport, bitwigApiFacade, structuredLogger),
                PresetExportTool.saveSpecification(presetExport, bitwigApiFacade, structuredLogger),
                PresetAuditionTool.specification(presetAudition, structuredLogger),
                PresetDescriptionTool.specification(getHost().getClass().getClassLoader(), structuredLogger),
                SpirePresetTool.specification(structuredLogger),
                Serum2PresetTool.specification(structuredLogger),
                SpireFavoriteSyncTool.specification(getHost().getClass().getClassLoader(), structuredLogger),
                ExternalDeviceTool.midi(bitwigApiFacade, structuredLogger),
                AutomationTool.rampParameterSpecification(automationController, structuredLogger),
                GetDeviceDetailsTool.getDeviceDetailsSpecification(deviceController, structuredLogger),
                ListTracksTool.specification(bitwigApiFacade, structuredLogger),
                GetTrackDetailsTool.specification(bitwigApiFacade, structuredLogger),
                ListScenesTool.specification(bitwigApiFacade, structuredLogger),
                GetClipsInSceneTool.getClipsInSceneSpecification(clipSceneController, structuredLogger),
                SceneManageTool.specification(clipSceneController, structuredLogger),
                ArrangementApplyLauncherScenesTool.specification(clipSceneController, structuredLogger),
                ArrangementTool.selected(arrangementController, structuredLogger),
                ArrangementTool.specification(arrangementController, structuredLogger),
                ArrangementImportMidiTool.specification(arrangementController, structuredLogger),
                ArrangementMidiEditTool.preview(arrangementController, bitwigApiFacade, structuredLogger),
                ArrangementMidiEditTool.specification(arrangementController, structuredLogger),
                ArrangementAudioTool.split(arrangementController, structuredLogger),
                ArrangementAudioTool.bounce(arrangementController, structuredLogger),
                ArrangementNoteRangeTool.specification(arrangementController, structuredLogger),
                LauncherSceneHarmonyTool.specification(arrangementController, structuredLogger),
                CreationTool.createTrackSpecification(bitwigApiFacade, structuredLogger),
                CreationTool.createLauncherClipSpecification(bitwigApiFacade, structuredLogger),
                InstrumentTool.searchSpecification(bitwigApiFacade, structuredLogger),
                InstrumentTool.loadSpecification(bitwigApiFacade, structuredLogger),
                NoteTool.readSpecification(noteController, structuredLogger),
                NoteTool.addSpecification(noteController, structuredLogger),
                NoteTool.deleteSpecification(noteController, structuredLogger),
                NoteTool.updateSpecification(noteController, structuredLogger),
                NoteTool.velocitySpecification(noteController, structuredLogger)
            )
            .tools(io.github.march7.bitwigmcp.mcp.tool.FinishingTool.all(production,structuredLogger))
            .tools(SynthVTool.specifications(structuredLogger, bitwigApiFacade::synthVTracks))
            .tools(ArrangementAudioTool.material(arrangementController, structuredLogger))
            .tools(PresetLibraryTool.specifications(structuredLogger, presetIndex, midiTarget))
            .tools(PresetLoadTool.specification(presetIndex, bitwigApiFacade, structuredLogger))
            .tools(PresetRecommendationTool.specification(presetIndex, getHost().getClass().getClassLoader(), structuredLogger, midiTarget))
            .tools(PresetAuditionBatchTool.specification(presetIndex, getHost().getClass().getClassLoader(), structuredLogger, midiTarget))
            .tools(PresetRateTool.specification(presetIndex, structuredLogger))
            .tools(PresetPreferenceProfileTool.specification(presetIndex, structuredLogger))
            .tools(PresetPreviewTool.specification(presetIndex, presetAudition, structuredLogger))
            .tools(ProjectObjectTool.specifications(bitwigApiFacade, arrangementController, structuredLogger))
            .tools(SamplerSliceTool.specifications(arrangementController, structuredLogger))
            .tools(MsegCurveTool.specification(arrangementController, structuredLogger));
        if (extensionDefinition.isUsingBetaAPI()) {
            server.tools(BrowserInventoryTool.panel(bitwigApiFacade, structuredLogger));
        }
        server.build();
        logger.info("McpServerManager: MCP server built and tools registered");

        Thread.ofPlatform().daemon().name("Bitwig MCP preset index").priority(Thread.MIN_PRIORITY)
            .start(presetIndex::warmUp);

        // 4. Return the MCP servlet
        return new ServletHolder(this.transportProvider);
    }
}
