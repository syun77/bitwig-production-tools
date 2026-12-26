package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.AudioExportRequest.OPERATION;

final class BitwigAudioExport {
    private record Render(CountDownLatch completion, List<Path> files) {}

    static Map<String, Object> export(BitwigArrangementReader reader, AudioExportRequest request) {
        return export(reader, request, null, null);
    }

    static Map<String, Object> export(BitwigArrangementReader reader, AudioExportRequest request,
            BitwigPresetExport.Target target, Object device) {
        return render(reader, request, target, device, null);
    }

    static synchronized Map<String,Object> render(BitwigArrangementReader reader, AudioExportRequest request,
            BitwigPresetExport.Target target, Object device, BitwigArrangementReader.ProjectMapper<Object> source) {
        Path output = request.output();
        if (Files.exists(output, java.nio.file.LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(output.getParent())) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION,
                "output_path must be new and its parent directory must exist");
        }
        Path staging = null;
        Render render = null;
        try {
            staging = Files.createTempDirectory(output.getParent(), ".bitwig-render-");
            Path directory = staging;
            render = reader.readProject(OPERATION, (project, noteType, groupType) -> begin(project, request, directory, target, device,
                source == null ? null : source.map(project, noteType, groupType)));
            if (!render.completion().await(45, TimeUnit.SECONDS)) {
                throw failure("Bitwig is still rendering to " + staging);
            }
            for (Path file : render.files()) {
                if (!Files.isRegularFile(file) || Files.size(file) <= 44) {
                    throw failure("Bitwig did not finish writing every requested WAV");
                }
            }
            List<String> files;
            if (request.stems()) {
                files = render.files().stream().map(staging::relativize).map(output::resolve).map(Path::toString).toList();
                Files.move(staging, output);
            } else {
                Files.move(render.files().getFirst(), output);
                files = List.of(output.toString());
            }
            return Map.of("format", "wav", "mode", request.stems() ? "stems" : "master",
                "start_beat", request.startBeat(), "end_beat", request.endBeat(), "files", files);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw failure("Interrupted while rendering to " + staging);
        } catch (IOException error) {
            throw failure("Audio export failed: " + error.getMessage());
        } finally {
            if (staging != null && (render == null || render.completion().getCount() == 0)) {
                deleteStaging(staging);
            }
        }
    }

    private static void deleteStaging(Path staging) {
        if (!Files.isDirectory(staging)) {
            return;
        }
        try (var paths = Files.walk(staging)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // The destination result stays intact if temporary-directory cleanup fails.
        }
    }

    private static Render begin(Object project, AudioExportRequest request, Path staging,
            BitwigPresetExport.Target target, Object device, Object sourceTrack)
            throws ReflectiveOperationException {
        Object doc = invoke(project, "getTarget");
        if ((target != null && target.document() != doc) || !request.projectName().equals(invoke(doc, "wAo"))) {
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, "Project name does not match");
        }
        if (target != null) BitwigPresetExport.requireOnlyDevice(target, device);
        Object unavailable = invoke(doc, "Hcz");
        if (unavailable != null || invoke(doc, "BQx") != null) {
            throw failure("Bitwig cannot start a new export: " + (unavailable == null ? "render in progress" : unavailable));
        }
        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> engine = loader.loadClass("ccj");
        Class<?> document = loader.loadClass("com.bitwig.flt.document.core.iface.WsE");
        Class<?> formatType = loader.loadClass("com.bitwig.flt.prefs.EKB");
        List<?> formats = List.of(formatType.getMethod("valueOf", String.class).invoke(null, "WAV"));
        Class<?> depthType = loader.loadClass("YDi");
        Object depth = engine.getMethod("DkT", int.class).invoke(null, 24);
        String[] destinations;
        Object channel = sourceTrack;
        if (!request.stems() && channel == null) {
            channel = invoke(invoke(invoke(project, "getTrackGroup"), "masterTrack"), "getTarget");
        }
        if (request.stems()) {
            destinations = (String[]) engine.getMethod("DkT", document, File.class).invoke(null, doc, staging.toFile());
        } else {
            destinations = (String[]) engine.getMethod("DkT", document, File.class, List.class).invoke(null, doc,
                staging.resolve("master.wav").toFile(), List.of(channel));
        }
        List<Path> files = asList(engine.getMethod("DkT", String[].class, List.class)
                .invoke(null, destinations, formats)).stream()
            .map(File.class::cast).map(File::toPath).map(Path::toAbsolutePath).map(Path::normalize).toList();
        if (files.isEmpty() || files.stream().anyMatch(path -> !path.startsWith(staging))) {
            throw failure("Bitwig did not provide safe WAV output paths");
        }
        if (request.stems()) {
            engine.getMethod("DkT", document, String[].class, List.class, double.class, double.class,
                    depthType, boolean.class, boolean.class)
                .invoke(null, doc, destinations, formats, request.startBeat(), request.endBeat(), depth, false, false);
        } else {
            Class<?> tapType = loader.loadClass("yI");
            Object postFader = tapType.getField("pjD").get(null);
            engine.getMethod("DkT", document, List.class, String[].class, List.class, double.class, double.class,
                    tapType, depthType, boolean.class, boolean.class)
                .invoke(null, doc, List.of(channel), destinations, formats, request.startBeat(), request.endBeat(),
                    postFader, depth, false, false);
        }
        Object operation = invoke(doc, "BQx");
        if (operation == null) {
            throw failure("Bitwig did not start the audio renderer");
        }
        return new Render((CountDownLatch) invoke(operation, "vrv"), files);
    }

    private static BitwigApiException failure(String reason) {
        return new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, reason);
    }
}
