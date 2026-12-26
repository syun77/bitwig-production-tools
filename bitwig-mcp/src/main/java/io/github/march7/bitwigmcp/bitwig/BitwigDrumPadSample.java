package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class BitwigDrumPadSample {
    public static final String OPERATION = "drum_pad_sample";

    public record Guard(String chain, String pad, String path, Runnable checkSelection) {}

    /** A null note addresses the main-chain Sampler directly. */
    public record Request(int track, int device, Integer note, int samplerIndex, String projectName, Path replacement,
                          String trackName, boolean replace, boolean dryRun, Guard guard) {
        public Request(int track, int device, Integer note, int samplerIndex, String projectName, Path replacement,
                       String trackName, boolean replace, boolean dryRun) {
            this(track, device, note, samplerIndex, projectName, replacement, trackName, replace, dryRun, null);
        }
        public Request(int track, int device, int note, int samplerIndex, String projectName, Path replacement) {
            this(track, device, note, samplerIndex, projectName, replacement, null, true, false);
        }
    }

    static Map<String, Object> execute(BitwigArrangementReader reader, Request request) {
        Path replacement = request.replacement();
        if (replacement != null && (!replacement.isAbsolute() || !Files.isRegularFile(replacement))) {
            throw invalid("sample_path must name an existing local file by absolute path");
        }
        return reader.readProject(OPERATION, (project, noteClass, groupClass) -> {
            var document = invoke(project, "getTarget");
            if (replacement != null && !request.projectName().equals(invoke(document, "wAo"))) {
                throw invalid("The active project name does not match project_name");
            }

            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
            if (request.track() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at track_index");
            }
            Object track = tracks.get(request.track());
            if (request.trackName() != null && !request.trackName().equals(invoke(track, "getTitle")))
                throw invalid("The arranger track does not match track_name");
            List<?> devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
            if (request.device() >= devices.size()) throw invalid("No main-chain device at device_index");
            Object device = devices.get(request.device());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("track_index", request.track());
            result.put("device_index", request.device());
            if (request.note() != null) {
                Object pad = BitwigSamplerSlices.drumPadChain(device, request.note());
                if (pad == null || !(Boolean) invoke(pad, "hasDeviceChain"))
                    throw invalid("The addressed Drum Machine pad has no device chain");
                List<?> children = asList(invoke(invoke(pad, "getDeviceChain"), "getDevices"));
                if (request.samplerIndex() >= children.size()) throw invalid("No device at sampler_index on the pad");
                if (request.guard() != null && !SampleTargets.deviceIds(children).equals(request.guard().pad()))
                    throw invalid("パッド内の構成が変わりました。");
                device = children.get(request.samplerIndex());
                result.put("note", request.note());
                result.put("sampler_index", request.samplerIndex());
            }
            Object resource = BitwigSamplerSlices.component(device);
            if (resource == null) throw invalid("The target must be a Sampler");
            Object sampler = invoke(invoke(resource, "getTarget"), "jUb");
            ClassLoader loader = project.getClass().getClassLoader();
            boolean allowEmpty = request.trackName() != null && replacement != null;
            if (sampler != null && !loader.loadClass("Jfh").isInstance(sampler))
                throw invalid("The target must be a Single Sampler");
            Object sample = sampler == null ? null : invoke(sampler, "im2");
            if (sample == null && !allowEmpty) throw invalid("The target Sampler has no sample to read or replace");
            if (sample != null && replacement != null && !request.replace())
                throw invalid("Sampler already contains a sample. Set replace=true to replace it.");
            String previous = samplePath(sample);
            if (request.guard() != null) {
                Guard guard = request.guard();
                if (!SampleTargets.identity(document, track, devices).equals(guard.chain())
                        || !java.util.Objects.equals(previous, guard.path()))
                    throw invalid("挿入先または素材が変わりました。");
                guard.checkSelection().run();
            }
            Class<?> samplerType = loader.loadClass("Jfh");
            var resourceWrapper = loader.loadClass("com.bitwig.flt.document.api.document.ApiSingleSampleResource")
                .getConstructor(samplerType);
            Object single = sample == null ? null : resourceWrapper.newInstance(sampler);
            if (replacement != null) {
                Object factory = invoke(project, "getFactory");
                Object reference = invoke(factory, "createSampleReferenceForLocalFile",
                    new Class<?>[]{File.class}, replacement.toFile());
                double duration = reference == null ? 0 : doubleValue(invoke(reference, "getDurationInSeconds"));
                if (!Double.isFinite(duration) || duration <= 0) {
                    throw invalid("Bitwig could not read the replacement as a nonempty sample");
                }
                Class<?> referenceType = loader.loadClass("com.bitwig.extension.api.project.file.SampleReference");
                if (request.trackName() != null) {
                    result.put("previous_sample_path", previous);
                    result.put("source_duration_seconds", duration);
                    result.put("changed", false);
                }
                if (sample == null) {
                    if (request.dryRun()) return result;
                    single = modifyProject(project, () -> invoke(resource, "loadSample",
                        new Class<?>[]{referenceType, boolean.class}, reference, false));
                } else {
                    double oldDuration = doubleValue(invoke(invoke(sample, "wAo"), "MFM"));
                    var preserved = settings(single, sampler);
                    double start = doubleValue(preserved.get("sample_start"));
                    double end = adjustedEnd(doubleValue(preserved.get("sample_end")), oldDuration, duration);
                    double loopStart = doubleValue(preserved.get("loop_start"));
                    double loopEnd = adjustedEnd(doubleValue(preserved.get("loop_end")), oldDuration, duration);
                    if (start >= end || end > duration + 1e-5 || loopStart > loopEnd || loopEnd > duration + 1e-5) {
                        throw invalid("The replacement is shorter than the Sampler's explicit playback or loop range");
                    }
                    Object loopMode = invoke(sampler, "htE");
                    if (request.dryRun()) return result;
                    single = modifyProject(project, () -> {
                        Object loaded = invoke(resource, "loadSample", new Class<?>[]{referenceType, boolean.class},
                            reference, false);
                        invoke(loaded, "setRootKey", new Class<?>[]{int.class}, preserved.get("root_key"));
                        set(loaded, "setKeyTrack", doubleValue(preserved.get("key_track")));
                        set(loaded, "setGain", doubleValue(preserved.get("gain")));
                        set(loaded, "setDetune", doubleValue(preserved.get("detune")));
                        set(loaded, "setSampleStart", start);
                        set(loaded, "setSampleEnd", end);
                        set(loaded, "setLoopStart", loopStart);
                        set(loaded, "setLoopEnd", loopEnd);
                        set(loaded, "setLoopCrossfade", doubleValue(preserved.get("loop_crossfade")));
                        Object currentSampler = invoke(loaded, "getTarget");
                        invoke(currentSampler, "DkT", new Class<?>[]{loader.loadClass("b1o")}, loopMode);
                        return loaded;
                    });
                }
                sampler = invoke(single, "getTarget");
                sample = invoke(sampler, "im2");
                result.put("previous_sample_path", previous);
            }
            result.put("sampler_settings", settings(single, sampler));
            String current = samplePath(sample);
            result.put("sample_path", current);
            result.put("sample_name", current == null ? null : Path.of(current).getFileName().toString());
            result.put("changed", !java.util.Objects.equals(previous, current));
            return result;
        });
    }

    private static Map<String, Object> settings(Object resource, Object sampler) throws ReflectiveOperationException {
        return Map.of("root_key", invoke(resource, "getRootKey"),
            "key_track", invoke(resource, "getKeyTrack"), "gain", invoke(resource, "getGain"),
            "detune", invoke(resource, "getDetune"), "sample_start", invoke(resource, "getSampleStart"),
            "sample_end", invoke(resource, "getSampleEnd"), "loop_start", invoke(resource, "getLoopStart"),
            "loop_end", invoke(resource, "getLoopEnd"), "loop_crossfade", invoke(resource, "getLoopCrossfade"),
            "loop_mode", ((Enum<?>) invoke(sampler, "htE")).name());
    }

    private static double adjustedEnd(double end, double oldDuration, double duration) {
        return Math.abs(end - oldDuration) < 1e-5 ? duration : end;
    }

    private static void set(Object target, String method, double value) throws ReflectiveOperationException {
        invoke(target, method, new Class<?>[]{double.class}, value);
    }

    static String samplePath(Object sample) throws ReflectiveOperationException {
        Object reference = sample == null ? null : invoke(sample, "wAo");
        File file = reference == null ? null : (File) invoke(reference, "xFN");
        return file == null ? null : file.toPath().toAbsolutePath().normalize().toString();
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
