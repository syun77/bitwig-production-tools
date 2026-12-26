package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;

public final class BitwigPresetAudition {
    public static final String OPERATION = "preset_audition";
    private static final int MEASUREMENT_VERSION = 2;
    private static final JsonMapper JSON = JsonMapper.shared();
    private final BitwigArrangementReader reader;
    private final BitwigPresetExport presets;
    private final BitwigApiFacade facade;
    private Job latest;

    public record Item(Path preset, double startBeat, double endBeat, double noteOffSeconds, Path existingWav,
                       Path legacyPreset, VelocityRecipe velocityComparison) {}
    public record VelocityRecipe(int midiNote, int weakVelocity, int strongVelocity, double weakStartSeconds,
                                 double strongStartSeconds, double noteDurationSeconds) {}
    public record Request(String project, String renderRevision, Path cache, int pilotCount, int sampleRate,
                          double maxPeakDbfs, List<Item> items, int settleMs) {
        public Request(String project, String renderRevision, Path cache, int pilotCount, int sampleRate,
                       double maxPeakDbfs, List<Item> items) {
            this(project, renderRevision, cache, pilotCount, sampleRate, maxPeakDbfs, items, 0);
        }
    }
    private record Plan(Item item, PresetRenderDigest digest, String fingerprint, Path record, Path wav) {}
    record Entry(String fingerprint, String source, String presetSha256, String wavSha256, String wav,
                 String renderRevision, double startBeat, double endBeat, double noteOffSeconds,
                 int measurementVersion, PresetWavMeasurements measurements, String presetAudioSha256,
                 VelocityRecipe velocityRecipe, PresetWavMeasurements.VelocityComparison velocityComparison) {}
    public record Result(String source, String status, String phase, String record, String detail,
                         PresetWavMeasurements.VelocityComparison velocityComparison) {}

    public BitwigPresetAudition(BitwigArrangementReader reader, BitwigPresetExport presets, BitwigApiFacade facade) {
        this.reader = reader;
        this.presets = presets;
        this.facade = facade;
    }

    public interface Listener {
        void ready(Path preset, PresetPreview preview) throws Exception;
    }

    public Map<String, Object> start(Request request) {
        return start(request, null);
    }

    public synchronized Map<String, Object> start(Request request, Listener listener) {
        if (latest != null && latest.state.equals("running")) throw invalid("A preset audition is already running");
        var job = new Job(request.items().size());
        latest = job;
        Thread.ofVirtual().name("Bitwig MCP preset audition").start(() -> run(request, job, listener));
        return job.report(0);
    }

    public synchronized Map<String, Object> status(String id, int offset, boolean cancel) {
        if (latest == null || !latest.id.equals(id)) throw invalid("Unknown audition job_id");
        if (cancel && latest.state.equals("running")) latest.cancel = true;
        return latest.report(offset);
    }

    private void run(Request request, Job job, Listener listener) {
        try {
            Path cache = Files.createDirectories(request.cache()).toRealPath();
            List<Plan> renders = new ArrayList<>();
            job.phase = "cache";
            for (Item item : request.items()) {
                if (job.cancel) break;
                // Keep the original preset_audition layout. ID-driven jobs isolate identical filenames.
                Path directory = listener == null ? cache : Files.createDirectories(cache.resolve(token(item.preset().toString())));
                Plan plan = plan(request, directory, item);
                if (reuse(request, plan)) {
                    completed(job, plan, "reused", listener);
                } else if (item.existingWav() != null && !Files.exists(plan.record, LinkOption.NOFOLLOW_LINKS)) {
                    adopt(request, plan);
                    completed(job, plan, "imported", listener);
                } else {
                    renders.add(plan);
                }
            }
            if (!renders.isEmpty() && !job.cancel) {
                presets.acquireScratch();
                try {
                    if (!facade.isAudioEngineActive()) throw invalid("Enable the scratch project's audio engine");
                    var target = presets.target(request.project(), 0, true);
                    for (int index = 0; index < renders.size() && !job.cancel; index++) {
                        job.phase = index < request.pilotCount() ? "pilot" : "render";
                        Plan plan = renders.get(index);
                        try {
                            render(request, target, plan);
                            completed(job, plan, "rendered", listener);
                        } catch (Exception error) {
                            job.add(plan, "failed", message(error), null);
                            throw error;
                        }
                    }
                } finally {
                    presets.releaseScratch();
                }
            }
            job.state = job.cancel ? "cancelled" : "completed";
        } catch (Exception | LinkageError error) {
            job.error = message(error);
            job.state = "failed";
        }
    }

    private static Plan plan(Request request, Path cache, Item item) throws IOException {
        PresetRenderDigest digest = PresetRenderDigest.read(item.preset());
        String name = item.preset().getFileName().toString();
        String fingerprint = fingerprint("bitwig-stem-v2", request, item, digest.renderKey());
        String base = token(name);
        return new Plan(item, digest, fingerprint, cache.resolve(base + ".json"),
            cache.resolve(base + "-" + fingerprint + ".wav"));
    }

    private static String fingerprint(String version, Request request, Item item, String presetKey) {
        return token(JSON.writeValueAsString(List.of(version, item.preset().getFileName().toString(), presetKey,
            request.project(), request.renderRevision(), request.sampleRate(), item.startBeat(), item.endBeat())));
    }

    private static boolean reuse(Request request, Plan plan) throws IOException {
        if (!Files.isRegularFile(plan.record, LinkOption.NOFOLLOW_LINKS)) return false;
        Entry entry;
        Path wav;
        try {
            entry = JSON.readValue(Files.readString(plan.record), Entry.class);
            if (entry == null || entry.wav == null || entry.presetSha256 == null) return false;
            wav = Path.of(entry.wav);
        } catch (RuntimeException malformed) {
            return false;
        }
        if (!plan.wav.getParent().equals(wav.getParent())
                || !wav.getFileName().toString().matches(plan.record.getFileName().toString().substring(0, 64)
                    + "-[0-9a-f]{64}\\.wav")
                || !Files.isRegularFile(wav, LinkOption.NOFOLLOW_LINKS)) return false;

        boolean sameRender = plan.fingerprint.equals(entry.fingerprint);
        if (!sameRender && !matchesLegacy(request, plan, entry, wav)) return false;
        String wavDigest = digest(wav);
        if (!wavDigest.equals(entry.wavSha256)) return false;
        var measurements = entry.measurements;
        boolean remeasure = measurements == null || entry.measurementVersion != MEASUREMENT_VERSION
            || entry.noteOffSeconds != plan.item.noteOffSeconds();
        boolean compareAgain = !java.util.Objects.equals(entry.velocityRecipe(), plan.item.velocityComparison())
            || (plan.item.velocityComparison() != null && entry.velocityComparison() == null);
        if (remeasure) measurements = measure(request, plan, wav);
        else validate(request, measurements);

        PresetRenderDigest current = checkedPreset(plan);
        if (remeasure || compareAgain || !sameRender || !current.fileSha256().equals(entry.presetSha256)
                || !plan.item.preset().toString().equals(entry.source)) {
            writeEntry(request, plan, wav, wavDigest, current, measurements);
        }
        return true;
    }

    private static boolean matchesLegacy(Request request, Plan plan, Entry entry, Path wav) throws IOException {
        String legacy = fingerprint("bitwig-stem-v1", request, plan.item, entry.presetSha256);
        String base = token(plan.item.preset().getFileName().toString());
        if (!legacy.equals(entry.fingerprint) || !wav.getFileName().toString().equals(base + "-" + legacy + ".wav")) {
            return false;
        }
        if (plan.digest.fileSha256().equals(entry.presetSha256)) return true;
        Path previous = plan.item.legacyPreset();
        if (previous == null || plan.digest.audioSha256() == null) return false;
        PresetRenderDigest snapshot = PresetRenderDigest.read(previous);
        return snapshot.fileSha256().equals(entry.presetSha256)
            && plan.digest.audioSha256().equals(snapshot.audioSha256());
    }

    private static void adopt(Request request, Plan plan) throws IOException {
        Path wav = plan.item.existingWav();
        if (!Files.isRegularFile(wav, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing WAV: " + wav);
        Path temporary = Files.createTempFile(plan.wav.getParent(), ".import-", ".wav");
        try {
            Files.copy(wav, temporary, StandardCopyOption.REPLACE_EXISTING);
            save(request, plan, temporary, measure(request, plan, temporary));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void render(Request request, BitwigPresetExport.Target target, Plan plan) throws Exception {
        Path staging = Files.createTempDirectory(plan.wav.getParent(), ".audition-");
        try {
            Object device = presets.loadBitwigPreset(target, plan.item.preset());
            Path wav;
            PresetWavMeasurements measurements;
            try {
                waitForInstrument(target, device);
                // A plug-in may still restart its processing after exposing parameters.
                if (request.settleMs() > 0) Thread.sleep(request.settleMs());
                Map<String, Object> result = BitwigAudioExport.export(reader,
                    new AudioExportRequest(request.project(), true, staging.resolve("stems"),
                        plan.item.startBeat(), plan.item.endBeat()), target, device);
                List<Path> stems = ((List<?>) result.get("files")).stream()
                    .map(file -> Path.of((String) file))
                    .filter(path -> !List.of("Master.wav", "Returns.wav").contains(path.getFileName().toString()))
                    .toList();
                if (stems.size() != 1) throw new IOException("Expected exactly one instrument stem");
                wav = stems.getFirst();
                measurements = measure(request, plan, wav);
            } finally {
                presets.remove(target, device);
            }
            save(request, plan, wav, measurements);
        } finally {
            Path stems = staging.resolve("stems");
            if (Files.isDirectory(stems)) {
                try (var paths = Files.walk(stems)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                }
            }
            try (var paths = Files.list(staging)) {
                // The native exporter keeps a staging directory when the engine has not finished.
                if (paths.findAny().isEmpty()) Files.deleteIfExists(staging);
            }
        }
    }

    private void waitForInstrument(BitwigPresetExport.Target target, Object device) throws Exception {
        for (int attempt = 0; attempt < 50; attempt++) {
            boolean ready = reader.readProject(OPERATION, (project, note, group) -> {
                if (target.document() != invoke(project, "getTarget")) throw invalid("The active project changed");
                var loader = device.getClass().getClassLoader();
                if (BitwigPluginParameters.isPlugin(loader, device)) {
                    return BitwigPluginParameters.paths(device).length > 0;
                }
                if (loader.loadClass("com.bitwig.flt.document.core.master.device.ahC").isInstance(device)
                        && invoke(device, "LmQ") instanceof Enum<?> type && type.name().equals("NOTE_TO_AUDIO")) {
                    return true;
                }
                throw invalid("Use a .bwpreset containing one native or external instrument");
            });
            if (ready) return;
            Thread.sleep(100);
        }
        throw new IOException("The external plug-in did not expose its parameters after loading");
    }

    private static PresetWavMeasurements measure(Request request, Plan plan, Path wav) throws IOException {
        var measurements = PresetWavMeasurements.read(wav, plan.item.noteOffSeconds());
        validate(request, measurements);
        return measurements;
    }

    private static void validate(Request request, PresetWavMeasurements measurements) throws IOException {
        if (measurements.bitDepth() != 24 || measurements.sampleRate() != request.sampleRate()
                || measurements.peakDbfs() < -70 || measurements.peakDbfs() > request.maxPeakDbfs()) {
            throw new IOException("WAV failed sample rate, 24-bit PCM or peak validation: " + measurements.peakDbfs() + " dBFS");
        }
    }

    private static void save(Request request, Plan plan, Path source, PresetWavMeasurements measurements)
            throws IOException {
        PresetRenderDigest current = checkedPreset(plan);
        String wavDigest = digest(source);
        Files.move(source, plan.wav, StandardCopyOption.ATOMIC_MOVE);
        writeEntry(request, plan, plan.wav, wavDigest, current, measurements);
    }

    private static PresetRenderDigest checkedPreset(Plan plan) throws IOException {
        PresetRenderDigest current = PresetRenderDigest.read(plan.item.preset());
        if (!plan.digest.renderKey().equals(current.renderKey())) {
            throw new IOException("Preset sound changed during the audition: " + plan.item.preset());
        }
        return current;
    }

    private static void writeEntry(Request request, Plan plan, Path wav, String wavDigest,
            PresetRenderDigest current, PresetWavMeasurements measurements) throws IOException {
        var entry = new Entry(plan.fingerprint, plan.item.preset().toString(), current.fileSha256(), wavDigest,
            wav.toString(), request.renderRevision(), plan.item.startBeat(), plan.item.endBeat(),
            plan.item.noteOffSeconds(), MEASUREMENT_VERSION, measurements, current.audioSha256(),
            plan.item.velocityComparison(), plan.item.velocityComparison() == null ? null
                : PresetWavMeasurements.compare(wav, plan.item.velocityComparison()));
        Path temporary = Files.createTempFile(plan.record.getParent(), ".measurement-", ".json");
        try {
            Files.writeString(temporary, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(entry));
            Files.move(temporary, plan.record, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String token(String value) {
        var hash = PresetRenderDigest.sha256();
        hash.update(value.getBytes(StandardCharsets.UTF_8));
        return PresetRenderDigest.hex(hash);
    }

    public static String digest(Path path) throws IOException {
        try (var stream = new DigestInputStream(Files.newInputStream(path), PresetRenderDigest.sha256())) {
            stream.transferTo(OutputStream.nullOutputStream());
            return PresetRenderDigest.hex(stream.getMessageDigest());
        }
    }

    private static void completed(Job job, Plan plan, String status, Listener listener) throws Exception {
        Entry entry = listener != null || plan.item.velocityComparison() != null
            ? JSON.readValue(Files.readString(plan.record), Entry.class) : null;
        if (listener != null) {
            var preview = new PresetPreview(entry.wav(), PresetPreview.stamp(Path.of(entry.wav())), entry.wavSha256(),
                entry.renderRevision(), entry.noteOffSeconds(), "audition", entry.measurements());
            listener.ready(plan.item.preset(), preview);
        }
        job.add(plan, status, "", entry == null ? null : entry.velocityComparison());
    }

    private static String message(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }

    private static final class Job {
        private final String id = UUID.randomUUID().toString();
        private final int total;
        private final List<Result> results = new ArrayList<>();
        private final Map<String, Integer> counts = new LinkedHashMap<>(
            Map.of("reused", 0, "imported", 0, "rendered", 0, "failed", 0));
        private volatile String state = "running";
        private volatile String phase = "cache";
        private volatile boolean cancel;
        private volatile String error = "";

        private Job(int total) {
            this.total = total;
        }

        synchronized void add(Plan plan, String status, String detail,
                PresetWavMeasurements.VelocityComparison comparison) {
            counts.merge(status, 1, Integer::sum);
            results.add(new Result(plan.item.preset().toString(), status, phase, plan.record.toString(), detail, comparison));
        }

        synchronized Map<String, Object> report(int offset) {
            int from = Math.min(offset, results.size());
            int end = Math.min(from + 50, results.size());
            return Map.of("job_id", id, "state", state, "phase", phase, "total", total, "counts", Map.copyOf(counts),
                "error", error, "cancel_requested", cancel, "next_offset", end,
                "results", List.copyOf(results.subList(from, end)));
        }
    }
}
