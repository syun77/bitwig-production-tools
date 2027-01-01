package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class BitwigPresetExport {
    public static final String OPERATION = "plugin_preset_export";
    public static final String SAVE_OPERATION = "device_preset_save";
    private static final Set<String> EXTENSIONS = Set.of("vstpreset", "fxp", "h2p");
    private static final String DEVICE = "com.bitwig.flt.document.core.master.device.";
    private static final String ASYNC = "com.bitwig.base.async.";
    private static final int CALLBACK_TIMEOUT_SECONDS = 30;

    private final BitwigArrangementReader reader;
    private final Semaphore scratch = new Semaphore(1);
    private Job latest;

    public BitwigPresetExport(BitwigArrangementReader reader) {
        this.reader = reader;
    }

    public synchronized Map<String, Object> start(String projectName, int trackIndex, Path input, Path output) {
        if (latest != null && latest.state.equals("running")) {
            throw invalid("A preset export is already running");
        }
        if (!input.isAbsolute() || !output.isAbsolute()) {
            throw invalid("Both directory paths must be absolute");
        }

        if (!Files.isDirectory(input)) {
            throw invalid("input_directory must be an existing directory");
        }

        acquireScratch();
        try {
            Target target = target(projectName, trackIndex, false);
            var job = new Job();
            latest = job;
            Thread.ofVirtual().name("Bitwig MCP preset export").start(() -> {
                try {
                    run(job, target, input, output);
                } finally {
                    releaseScratch();
                }
            });
            return job.report(0);
        } catch (RuntimeException | Error failure) {
            releaseScratch();
            throw failure;
        }
    }

    public synchronized Map<String, Object> status(String id, int offset, boolean cancel) {
        if (latest == null || !latest.id.equals(id)) {
            throw invalid("Unknown preset export job_id");
        }
        if (cancel && latest.state.equals("running")) {
            latest.cancel = true;
        }
        return latest.report(offset);
    }

    public Map<String, Object> saveDevice(String projectName, int trackIndex, int deviceIndex, Path destination) {
        return saveDevice(projectName, trackIndex, deviceIndex, destination, null);
    }

    @FunctionalInterface
    interface CaptureGuard {
        void verify(Object project, Class<?> group) throws ReflectiveOperationException;
    }

    Map<String, Object> saveDevice(String projectName, int trackIndex, int deviceIndex, Path destination,
            CaptureGuard guard) {
        if (!destination.isAbsolute() || !extension(destination).equals("bwpreset")
                || !Files.isDirectory(destination.getParent())) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION,
                "output_path must be an absolute .bwpreset path in an existing directory");
        }
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION, "Destination exists");
        }

        try {
            var captured = new CompletableFuture<>();
            NativeExport api = reader.readProject(SAVE_OPERATION, (project, note, group) -> {
                Object document = invoke(project, "getTarget");
                if (!projectName.equals(invoke(document, "wAo"))) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION,
                        "The active project name does not match project_name");
                }
                List<Object> tracks = new ArrayList<>();
                collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
                if (trackIndex >= tracks.size()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION, "No arranger track at track_index");
                }
                Object chain = invoke(invoke(tracks.get(trackIndex), "deviceChain"), "getTarget");
                List<?> devices = devices(new Target(document, chain));
                if (deviceIndex >= devices.size()) {
                    throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION, "No main-chain device at device_index");
                }
                var nativeExport = new NativeExport(document.getClass().getClassLoader());
                if (guard != null) guard.verify(project, group);
                nativeExport.capture(devices.get(deviceIndex), captured);
                return nativeExport;
            });
            Object preset = await(captured, "capture the device state");
            if (guard != null) {
                reader.readProject(SAVE_OPERATION, (project, note, group) -> {
                    guard.verify(project, group);
                    return true;
                });
            }
            writePreset(api, preset, presetName(destination), destination, true);
            return Map.of("path", destination.toString(), "track_index", trackIndex,
                "device_index", deviceIndex, "embedded_samples_requested", true);
        } catch (BitwigApiException e) {
            throw e;
        } catch (FileAlreadyExistsException e) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, SAVE_OPERATION, "Destination exists");
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, SAVE_OPERATION, message(e));
        }
    }

    private void run(Job job, Target target, Path input, Path output) {
        try {
            Path sourceRoot = input.toRealPath();
            List<Path> sources;
            try (var paths = Files.walk(sourceRoot)) {
                sources = paths.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> EXTENSIONS.contains(extension(p))).sorted().toList();
            }
            job.total = sources.size();
            Path outputRoot = Files.createDirectories(output).toRealPath();
            if (sourceRoot.equals(outputRoot)) {
                throw invalid("Use a separate output directory");
            }
            var nativeExport = new NativeExport(target.document.getClass().getClassLoader());
            for (Path source : sources) {
                if (job.cancel) {
                    break;
                }
                Path relative = sourceRoot.relativize(source);
                // Keep the original extension to distinguish same-named presets in different formats.
                Path destination = outputRoot.resolve(relative + ".bwpreset");
                try {
                    Path parent = outputParent(outputRoot, relative.getParent());
                    destination = parent.resolve(destination.getFileName());
                    if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                        job.add(source, destination, "skipped", "Destination exists");
                        continue;
                    }
                    exportOne(target, nativeExport, source, destination);
                    job.add(source, destination, "saved", "");
                } catch (FileAlreadyExistsException e) {
                    job.add(source, destination, "skipped", "Destination exists");
                } catch (ExecutionException | IOException e) {
                    job.add(source, destination, "failed", message(e));
                } catch (Exception e) {
                    job.add(source, destination, "failed", message(e));
                    throw e;
                }
            }
            job.state = job.cancel ? "cancelled" : "completed";
        } catch (Exception e) {
            job.error = message(e);
            job.state = "failed";
        } catch (LinkageError e) {
            job.error = message(e);
            job.state = "failed";
        }
    }

    private void exportOne(Target target, NativeExport api, Path source, Path destination) throws Exception {
        Object path = api.checkedPresetPath(source);
        Object device = insert(target, api, path);

        try {
            if (!BitwigPluginParameters.isPlugin(api.loader, device)) {
                throw new IOException("The preset did not load as an external plug-in");
            }
            var captured = new CompletableFuture<>();
            onTarget(target, project -> {
                requireOnlyDevice(target, device);
                api.capture(device, captured);
                return true;
            });
            Object preset = await(captured, "capture the plug-in state");
            writePreset(api, preset, presetName(source), destination, false);
        } finally {
            remove(target, device);
        }
    }

    private static String presetName(Path path) {
        String filename = path.getFileName().toString();
        return filename.substring(0, filename.lastIndexOf('.'));
    }

    private static void writePreset(NativeExport api, Object preset, String name, Path destination, boolean embedSamples)
            throws ReflectiveOperationException, IOException {
        Path staging = Files.createTempDirectory(destination.getParent(), ".bitwig-preset-");
        Path file = staging.resolve(destination.getFileName());
        try {
            api.write(preset, name, file, embedSamples);
            if (!Files.isRegularFile(file) || Files.size(file) == 0) {
                throw new IOException("Bitwig did not write a preset");
            }
            Files.createLink(destination, file);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(staging);
        }
    }

    void acquireScratch() {
        if (!scratch.tryAcquire()) {
            throw invalid("Another preset job is using the scratch track");
        }
    }

    void releaseScratch() {
        scratch.release();
    }

    Target target(String projectName, int trackIndex, boolean singleTrack) {
        return reader.readProject(OPERATION, (project, note, group) -> {
            var document = invoke(project, "getTarget");
            if (!projectName.equals(invoke(document, "wAo"))) {
                throw invalid("The active project name does not match project_name");
            }
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            if (singleTrack && tracks.size() != 1) {
                throw invalid("Use a scratch project with exactly one arranger track");
            }
            if (trackIndex >= tracks.size()) {
                throw invalid("No arranger track at track_index");
            }
            Object chain = invoke(tracks.get(trackIndex), "deviceChain");
            Target scratch = new Target(document, invoke(chain, "getTarget"));
            requireEmpty(scratch);
            return scratch;
        });
    }

    record ChainEntry(String name,boolean enabled) {}

    Map<String,Object> restoreChain(String projectName,int track,Path directory,BitwigApiFacade facade) throws Exception {
        return restoreChain(projectName,track,directory,facade,null);
    }

    static ChainEntry[] checkChain(Path directory) throws Exception {
        Path marker=directory.resolve("chain.json");
        if (!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS) || Files.size(marker)>262144)
            throw invalid("Incomplete chain snapshot");
        ChainEntry[] entries=tools.jackson.databind.json.JsonMapper.shared().readValue(Files.readString(marker),ChainEntry[].class);
        for(var entry:entries) if(entry==null || entry.name()==null || entry.name().isBlank()) throw invalid("Missing device name");
        int count=entries.length;
        if(count<1 || count>64) throw invalid("Invalid device count");
        for(int i=0;i<count;i++) {
            Path path=directory.resolve("%03d.bwpreset".formatted(i));
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) || Files.size(path)==0)
                throw invalid("Missing device preset "+i);
        }
        return entries;
    }

    Map<String,Object> restoreChain(String projectName,int track,Path directory,BitwigApiFacade facade,Target expected) throws Exception {
        var entries=checkChain(directory);
        int count=entries.length;
        var paths=new ArrayList<Path>();
        for(int i=0;i<count;i++) paths.add(directory.resolve("%03d.bwpreset".formatted(i)));
        acquireScratch();
        try {
            var target=target(projectName,track,false);
            if(expected!=null && (target.document()!=expected.document() || target.chain()!=expected.chain()))
                throw invalid("Destination changed after preflight");
            var api=new NativeExport(target.document.getClass().getClassLoader());
            var loaded=new ArrayList<Object>();
            try {
                // Each native insertion is at index zero, so restore in reverse order.
                for(Path file:paths.reversed()) {
                    Object path=api.pathType.getConstructor(File.class).newInstance(file.toFile());
                    var inserted=new CompletableFuture<>();
                    onTarget(target,project->{
                        if(facade.synthWriteBlocked() || !devices(target).equals(loaded))
                            throw invalid("Track changed or transport busy");
                        api.insert(target.chain,path,inserted);
                        return true;
                    });
                    await(inserted,"restore device");
                    onTarget(target,project->{
                        var now=devices(target);
                        if(now.size()!=loaded.size()+1 || !now.subList(1,now.size()).equals(loaded))
                            throw invalid("Unexpected chain after insertion");
                        loaded.addFirst(now.getFirst());
                        return true;
                    });
                }
                reader.readProject(SAVE_OPERATION,(project,note,group)->{
                    var tracks=MixModel.tracks(project,group,projectName);
                    var chain=invoke(tracks.get(track),"deviceChain");
                    if(invoke(chain,"getTarget")!=target.chain || !devices(target).equals(loaded) || facade.synthWriteBlocked())
                        throw invalid("Destination changed during restore");
                    var wrappers=asList(invoke(chain,"getDevices"));
                    return modifyProject(project,()->{
                        for(int i=0;i<count;i++) {
                            Object device=wrappers.get(i);
                            invoke(device,"setDisplayName",new Class<?>[]{String.class},entries[i].name());
                            Object enabled=invoke(device,"getEnabled");
                            if(!Boolean.valueOf(entries[i].enabled()).equals(invoke(enabled,"getValue")))
                                invoke(enabled,"setValue",new Class<?>[]{Object.class},entries[i].enabled());
                            if(!entries[i].name().equals(invoke(device,"getDisplayName")) ||
                                    !Boolean.valueOf(entries[i].enabled()).equals(invoke(enabled,"getValue")))
                                throw invalid("Device name or enabled state mismatch");
                        }
                        return true;
                    });
                });
                return Map.of("track_index",track,"devices",loaded.size(),"order_verified",true);
            } catch(Exception failure) {
                boolean restored=onTarget(target,project->{
                    if(facade.synthWriteBlocked() || !devices(target).equals(loaded)) return false;
                    return modifyProject(project,()->{
                        for(Object device:loaded) invoke(target.chain,"DkT",new Class<?>[]{api.deviceType},device);
                        return devices(target).isEmpty();
                    });
                });
                throw invalid("Chain restore failed, empty track verified="+restored+"; "+failure);
            }
        } finally { releaseScratch(); }
    }

    Object loadBitwigPreset(Target target, Path source) throws Exception {
        var api = new NativeExport(target.document.getClass().getClassLoader());
        Object path = api.pathType.getConstructor(File.class).newInstance(source.toFile());
        return insert(target, api, path);
    }

    void remove(Target target, Object device) throws Exception {
        var api = new NativeExport(target.document.getClass().getClassLoader());
        onTarget(target, project -> {
            requireOnlyDevice(target, device);
            return modifyProject(project, () -> {
                invoke(target.chain, "DkT", new Class<?>[]{api.deviceType}, device);
                requireEmpty(target);
                return true;
            });
        });
    }

    private Object insert(Target target, NativeExport api, Object path) throws Exception {
        var inserted = new CompletableFuture<>();
        onTarget(target, project -> {
            requireEmpty(target);
            api.insert(target.chain, path, inserted);
            return true;
        });
        await(inserted, "load the preset");
        return onTarget(target, project -> {
            List<?> devices = devices(target);
            if (devices.size() != 1) {
                throw invalid("Expected exactly one newly loaded device on the scratch track");
            }
            return devices.getFirst();
        });
    }

    private <T> T onTarget(Target target, ProjectOperation<T> action) {
        return reader.readProject(OPERATION, (project, note, group) -> {
            if (target.document != invoke(project, "getTarget")) {
                throw invalid("The active project changed during export");
            }
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            for (Object track : tracks) {
                if (invoke(invoke(track, "deviceChain"), "getTarget") == target.chain) {
                    return action.apply(project);
                }
            }
            throw invalid("The scratch track is no longer in the project");
        });
    }

    private static List<?> devices(Target target) throws ReflectiveOperationException {
        // Read native device identities, which survive creation of new public API wrappers.
        return asList(invoke(target.chain, "fsT"));
    }

    private static void requireEmpty(Target target) throws ReflectiveOperationException {
        if (!devices(target).isEmpty()) {
            throw invalid("Use an empty arranger track as the scratch track");
        }
    }

    static void requireOnlyDevice(Target target, Object device) throws ReflectiveOperationException {
        List<?> devices = devices(target);
        if (devices.size() != 1 || devices.getFirst() != device) {
            throw invalid("The scratch track's devices changed during export");
        }
    }

    private static Object await(CompletableFuture<Object> future, String operation) throws Exception {
        try {
            return future.get(CALLBACK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new TimeoutException("Bitwig did not confirm it could " + operation + " within "
                + CALLBACK_TIMEOUT_SECONDS + " seconds");
        }
    }

    private static Path outputParent(Path root, Path relative) throws IOException {
        Path current = root;
        if (relative != null) {
            for (Path component : relative) {
                current = current.resolve(component);
                try {
                    Files.createDirectory(current);
                } catch (FileAlreadyExistsException e) {
                    if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Output subdirectory is not a regular directory: " + current, e);
                    }
                }
            }
        }
        return current;
    }

    private static String extension(Path source) {
        String file = source.getFileName().toString();
        int dot = file.lastIndexOf('.');
        return dot < 0 ? "" : file.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String message(Throwable e) {
        if (e.getCause() != null && (e instanceof ExecutionException || e instanceof ReflectiveOperationException)) {
            return message(e.getCause());
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }

    @FunctionalInterface
    private interface ProjectOperation<T> {
        T apply(Object project) throws ReflectiveOperationException;
    }

    record Target(Object document, Object chain) {}

    private static final class Job {
        private final String id = UUID.randomUUID().toString();
        private final List<Map<String, Object>> results = new ArrayList<>();
        private volatile String state = "running";
        private volatile boolean cancel;
        private volatile int total;
        private volatile String error = "";
        private int saved;
        private int skipped;
        private int failed;

        private synchronized void add(Path source, Path destination, String status, String detail) {
            results.add(Map.of("source", source.toString(), "destination", destination.toString(),
                "status", status, "detail", detail));
            switch (status) {
                case "saved" -> saved++;
                case "skipped" -> skipped++;
                case "failed" -> failed++;
                default -> throw new IllegalArgumentException(status);
            }
        }

        private synchronized Map<String, Object> report(int offset) {
            int from = Math.min(offset, results.size());
            int end = Math.min(from + 50, results.size());
            return Map.of("job_id", id, "state", state, "total", total,
                "saved", saved, "skipped", skipped, "failed", failed, "error", error,
                "cancel_requested", cancel, "next_offset", end,
                "results", List.copyOf(results.subList(from, end)));
        }
    }

    /** Bitwig Studio 6.2 Beta 3 native device insertion, plug-in snapshot and preset writer. */
    private static final class NativeExport {
        private final ClassLoader loader;
        private final Class<?> deviceType;
        private final Class<?> pathType;
        private final Class<?> insertOptions;
        private final Class<?> insertCallback;
        private final Class<?> snapshotCallback;

        private NativeExport(ClassLoader loader) throws ClassNotFoundException {
            this.loader = loader;
            deviceType = loader.loadClass(DEVICE + "Rlc");
            pathType = loader.loadClass("com.bitwig.base.io.rkz");
            insertOptions = loader.loadClass("gSM");
            insertCallback = loader.loadClass(ASYNC + "zJe");
            snapshotCallback = loader.loadClass(ASYNC + "yef");
        }

        // The normal drag-and-drop insert may show a notification without completing its callback
        // if the file is corrupt or Bitwig cannot find the plug-in. Check those cases before insertion.
        private Object checkedPresetPath(Path source) throws ReflectiveOperationException, IOException {
            Object path = pathType.getConstructor(File.class).newInstance(source.toFile());
            Class<?> formatType = loader.loadClass("Q3Z");
            Object format = invoke(path, "EsT");
            if (format == null) {
                throw new IOException("Bitwig does not recognize the preset format");
            }
            Class<?> readerType = loader.loadClass("oiX");
            Object fileReader = readerType.getMethod("DkT", formatType).invoke(null, format);
            if (fileReader == null) {
                throw new IOException("Bitwig has no reader for the preset format");
            }
            Object decoded;
            try {
                decoded = readerType.getMethod("pjD", pathType).invoke(fileReader, path);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof IOException cause) {
                    throw cause;
                }
                throw e;
            }
            if (decoded == null) {
                throw new IOException("Bitwig could not read the preset");
            }
            Class<?> application = loader.loadClass("dVp");
            boolean available = switch (extension(source)) {
                case "fxp" -> !asList(invoke(application.getMethod("jUb").invoke(null), "EsT",
                    new Class<?>[]{int.class}, invoke(decoded, "DkT"))).isEmpty();
                case "vstpreset" -> !asList(invoke(application.getMethod("rGm").invoke(null), "EsT",
                    new Class<?>[]{String.class}, invoke(decoded, "DkT"))).isEmpty();
                case "h2p" -> loader.loadClass("CB").getMethod("DkT", String.class,
                    loader.loadClass("com.bitwig.flt.device.m1I")).invoke(null, invoke(decoded, "DkT"), null) != null;
                default -> false;
            };
            if (!available) {
                throw new IOException("Bitwig has no compatible plug-in registered for this preset");
            }
            return path;
        }

        private void insert(Object chain, Object path, CompletableFuture<Object> result)
                throws ReflectiveOperationException {
            Object payload = loader.loadClass("gZj").getConstructor(pathType).newInstance(path);
            Class<?> insertionMode = loader.loadClass("aKn");
            Object defaults = insertOptions.getField("DkT").get(null);
            Object options = invoke(defaults, "DkT", new Class<?>[]{insertionMode, boolean.class},
                insertionMode.getField("EsT").get(null), true);
            var pointType = loader.loadClass(
                "com.bitwig.flt.document.core.iface.clipboard.device.DeviceChainInsertionPoint");
            Object point = pointType.getConstructor(loader.loadClass("FDD"), int.class, loader.loadClass("QZY"))
                .newInstance(chain, 0, null);
            invoke(point, "DkT", new Class<?>[]{loader.loadClass("HAd"), insertOptions, insertCallback},
                payload, options, callback(insertCallback, result));
        }

        private void capture(Object device, CompletableFuture<Object> result) throws ReflectiveOperationException {
            invoke(device, "DkT", new Class<?>[]{snapshotCallback}, callback(snapshotCallback, result));
        }

        private void write(Object preset, String name, Path destination, boolean embedSamples) throws ReflectiveOperationException, IOException {
            Class<?> metadataType = loader.loadClass("Rmy");
            Object metadata = invoke(preset, "gfE");
            metadataType.getMethod("DkT", String.class).invoke(metadata, name);

            Class<?> saveType = loader.loadClass("UI1");
            Class<?> taskType = loader.loadClass("HJJ");
            Class<?> contextType = loader.loadClass("KzQ");
            Object context = loader.loadClass("dVp").getMethod("EsT").invoke(null);
            Object task = saveType.getConstructor(contextType, loader.loadClass("sKH"), File.class,
                boolean.class, boolean.class).newInstance(context, preset, destination.toFile(), embedSamples, embedSamples);
            // Run the native task wrapper on the job thread so completion means all embedded state was written.
            var runner = loader.loadClass("DXd").getDeclaredConstructor(taskType);
            runner.setAccessible(true);
            ((Runnable) runner.newInstance(task)).run();
            var failure = saveType.getDeclaredField("MFM");
            failure.setAccessible(true);
            if (failure.get(task) instanceof Exception cause) {
                throw new IOException("Bitwig could not save the preset: " + message(cause), cause);
            }
        }

        private Object callback(Class<?> type, CompletableFuture<Object> result) {
            return Proxy.newProxyInstance(loader, new Class<?>[]{type}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "Bitwig MCP preset export callback";
                    case "taskCompleted": result.complete(Boolean.TRUE); break;
                    case "DkT":
                        if (args[0] instanceof Throwable failure) {
                            result.completeExceptionally(failure);
                        } else if (method.getParameterTypes()[0] == String.class) {
                            result.completeExceptionally(new IOException(String.valueOf(args[0])));
                        } else {
                            result.complete(args[0]);
                        }
                        break;
                    default: throw new UnsupportedOperationException(method.getName());
                }
                return null;
            });
        }
    }
}
