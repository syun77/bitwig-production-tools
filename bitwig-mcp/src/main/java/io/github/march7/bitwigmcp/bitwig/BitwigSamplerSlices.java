package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest.Mode;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;

/** Adapter for the live Sampler document model in Bitwig 6.2 Beta 3. */
final class BitwigSamplerSlices {
    private static final double POSITION_EPSILON = 1e-7;
    private static final String PROJECT_API = "com.bitwig.extension.api.project.";

    private record Target(Object sampler, String trackName, String deviceName) {}
    private record Slice(Object model, Double manualPosition, double start, double end, boolean active) {}

    static Map<String, Object> execute(BitwigArrangementReader reader, SamplerSliceRequest request) {
        if (request.action() instanceof SamplerSliceRequest.AveragePitch) {
            return averagePitch(reader, request);
        }
        return reader.readProject(request.operation(), (project, noteClipClass, groupClass) -> {
            Target target = target(project, groupClass, request);
            Object sampler = target.sampler();
            List<Slice> before = slices(sampler);
            Mode previousMode = mode(sampler);
            boolean editing = !(request.action() instanceof SamplerSliceRequest.Read);
            if (editing) {
                // The native sampler operations open and close their own named undo changes.
                apply(sampler, request, before, previousMode);
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("track_index", request.trackIndex());
            result.put("device_index", request.deviceIndex());
            result.put("track_name", target.trackName());
            result.put("device_name", target.deviceName());
            Mode currentMode = editing ? mode(sampler) : previousMode;
            List<Slice> current = editing ? slices(sampler) : before;
            result.put("mode", currentMode.name().toLowerCase(java.util.Locale.ROOT));
            result.put("divisions", invoke(sampler, "EFp"));
            result.put("slicing_start_seconds", invoke(sampler, "QXe"));
            result.put("slicing_end_seconds", invoke(sampler, "ulO"));
            result.put("sample_duration_seconds", sampleDuration(sampler));
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Slice slice : current) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("slice_index", rows.size());
                row.put("start_seconds", slice.start());
                row.put("end_seconds", slice.end());
                row.put("manual", slice.manualPosition() != null);
                if (slice.manualPosition() != null) {
                    row.put("position_seconds", slice.manualPosition());
                }
                row.put("active", slice.active());
                rows.add(row);
            }
            result.put("slices", rows);
            if (editing) {
                result.put("changed", currentMode != previousMode || !manualPositions(before).equals(manualPositions(current)));
            }
            return result;
        });
    }

    private static Target target(Object project, Class<?> groupType, SamplerSliceRequest request)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
        if (request.trackIndex() < 0 || request.trackIndex() >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, request.operation(), "Arranger track was not found");
        }
        Object track = tracks.get(request.trackIndex());
        Object chain = invoke(track, "deviceChain");
        List<?> devices = asList(invoke(chain, "getDevices"));
        if (request.deviceIndex() < 0 || request.deviceIndex() >= devices.size()) {
            throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, request.operation(), "Device was not found in the track's main chain");
        }
        Object device = devices.get(request.deviceIndex());
        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> chainType = loader.loadClass(PROJECT_API + "component.Chain");
        Class<?> chainsType = loader.loadClass(PROJECT_API + "component.Chains");
        Class<?> nativeType = loader.loadClass(PROJECT_API + "mixer.NativeDevice");
        for (var step : request.nestedPath()) {
            if (!nativeType.isInstance(device)) {
                throw invalid(request, "A nested path step must start at a native Bitwig container");
            }
            Object nested;
            try {
                if (step.component().equals("drum_pads") && step.chainIndex() != null && step.chainIndex() < 128) {
                    nested = drumPadChain(device, step.chainIndex());
                } else {
                    nested = invoke(device, "getComponent", new Class<?>[]{String.class, Class.class},
                        step.component(), step.chainIndex() == null ? chainType : chainsType);
                    if (nested != null && step.chainIndex() != null) {
                        nested = invoke(nested, "getChain", new Class<?>[]{int.class}, step.chainIndex());
                    }
                }
            } catch (ClassCastException | IndexOutOfBoundsException exception) {
                throw invalid(request, "Unknown nested chain: " + step.component());
            }
            if (nested == null || !(Boolean) invoke(nested, "hasDeviceChain")) {
                throw invalid(request, "Nested chain has no device chain: " + step.component());
            }
            List<?> children = asList(invoke(invoke(nested, "getDeviceChain"), "getDevices"));
            if (step.deviceIndex() >= children.size()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, request.operation(), "Nested device was not found");
            }
            device = children.get(step.deviceIndex());
        }
        String name = (String) invoke(device, "getDisplayName");
        Object resource = component(device);
        Object sampler = resource == null ? null : invoke(invoke(resource, "getTarget"), "jUb");
        boolean sliced = loader.loadClass("OjM").isInstance(sampler);
        if (request.action() instanceof SamplerSliceRequest.AveragePitch) {
            if (!sliced && !loader.loadClass("Jfh").isInstance(sampler)) {
                throw invalid(request, "The target must be a Single or Sliced Sampler");
            }
        } else if (!sliced) {
            throw invalid(request, "The target device must contain a sample in Sliced Sampler mode");
        }
        return new Target(sampler, (String) invoke(track, "getTitle"),
            name == null || name.isBlank() ? "Sampler" : name);
    }

    private static Map<String, Object> averagePitch(BitwigArrangementReader reader, SamplerSliceRequest request) {
        var pending = reader.readProject(request.operation(), (project, noteClipClass, groupClass) -> {
            Target target = target(project, groupClass, request);
            Object sample = invoke(target.sampler(), "im2");
            if (sample == null) {
                throw invalid(request, "The Sampler has no loaded sample");
            }
            Object reference = invoke(sample, "wAo");
            double duration = reference == null ? 0 : doubleValue(invoke(reference, "MFM"));
            if (!Double.isFinite(duration) || duration <= 0) {
                throw invalid(request, "The Sampler source file is missing or its duration is unavailable");
            }

            var file = (java.io.File) invoke(reference, "xFN");
            String sourcePath = file == null ? null : file.toPath().toAbsolutePath().normalize().toString();
            Object analysis = invoke(sample, "FU");
            var pitch = new CompletableFuture<Double>();
            if (analysis != null) {
                pitch.complete(meanPitch(analysis, duration));
            } else {
                // Use the same temporary pitch-analysis subscription as Sampler's native mean-pitch action.
                Object subscription = new Object();
                Class<?> needType = sample.getClass().getClassLoader()
                    .loadClass("com.bitwig.flt.document.core.master.UnR");
                Object pitchNeed = needType.getField("EsT").get(null);
                invoke(sample, "DkT", new Class<?>[]{Object.class, Set.class}, subscription, Set.of(pitchNeed));
                try {
                    var completion = (CompletionStage<?>) invoke(sample, "FvL");
                    completion.whenComplete((ignored, failure) -> {
                        try {
                            double value;
                            try {
                                value = failure == null ? meanPitch(invoke(sample, "FU"), duration) : -1;
                            } finally {
                                invoke(sample, "EsT", new Class<?>[]{Object.class}, subscription);
                            }
                            if (failure == null) {
                                pitch.complete(value);
                            } else {
                                pitch.completeExceptionally(failure);
                            }
                        } catch (ReflectiveOperationException | RuntimeException error) {
                            pitch.completeExceptionally(error);
                        }
                    });
                } catch (ReflectiveOperationException | RuntimeException error) {
                    invoke(sample, "EsT", new Class<?>[]{Object.class}, subscription);
                    throw error;
                }
            }
            return pitch.thenApply(value -> pitchResult(request, target, sourcePath, duration, value));
        });
        try {
            return pending.get(10, TimeUnit.SECONDS);
        } catch (TimeoutException exception) {
            throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, request.operation(),
                "Bitwig is still analyzing the sample. Try again shortly.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new BitwigApiException(ErrorCode.OPERATION_FAILED, request.operation(), "Pitch read was interrupted");
        } catch (ExecutionException exception) {
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, request.operation(),
                "Bitwig could not complete sample pitch analysis: " + exception.getCause());
        }
    }

    private static double meanPitch(Object analysis, double duration) throws ReflectiveOperationException {
        if (analysis == null) {
            return -1;
        }
        double[] confidence = (double[]) invoke(invoke(analysis, "xFN"), "MFM");
        double[] envelope = (double[]) invoke(invoke(analysis, "rkv"), "MFM");
        // The native mean also averages interpolated pitches. Require a non-silent
        // frame meeting Bitwig's pitch-slicing confidence threshold.
        for (int i = 0; i < Math.min(confidence.length, envelope.length); i++) {
            if (confidence[i] >= 0.35 && envelope[i] > 1e-8) {
                return doubleValue(invoke(analysis, "DkT",
                    new Class<?>[]{double.class, double.class}, 0.0, duration));
            }
        }
        return -1;
    }

    private static Map<String, Object> pitchResult(
            SamplerSliceRequest request, Target target, String sourcePath, double duration, double semitones) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("track_index", request.trackIndex());
        result.put("device_index", request.deviceIndex());
        result.put("track_name", target.trackName());
        result.put("device_name", target.deviceName());
        result.put("sample_duration_seconds", duration);
        if (sourcePath != null) result.put("source_path", sourcePath);
        boolean detected = Double.isFinite(semitones) && semitones >= 0;
        result.put("detected", detected);
        if (detected) {
            int midiNote = (int) Math.round(semitones);
            result.put("pitch_semitones", semitones);
            result.put("pitch_hz", 440 * Math.pow(2, (semitones - 69) / 12));
            result.put("midi_note", midiNote);
            result.put("error_cents", (semitones - midiNote) * 100);
        }
        return result;
    }

    static Object drumGrid(Object device) throws ReflectiveOperationException {
        ClassLoader loader = device.getClass().getClassLoader();
        if (!loader.loadClass(PROJECT_API + "mixer.NativeDevice").isInstance(device)) {
            return null;
        }
        Object grid = invoke(invoke(invoke(device, "getTarget"), "Snn"), "fab");
        if (!loader.loadClass("r2X").isInstance(grid)) {
            return null;
        }
        return grid;
    }

    static Object padModel(Object device, int note) throws ReflectiveOperationException {
        Object grid = drumGrid(device);
        if (grid == null || note < 0 || note > 127) return null;
        Object pad = invoke(grid, "DkT", new Class<?>[]{int.class}, note);
        return invoke(pad, "gDu");
    }

    static Object drumPadChain(Object device, int note) throws ReflectiveOperationException {
        Object chainModel = padModel(device, note);
        ClassLoader loader = device.getClass().getClassLoader();
        Class<?> nativeChain = loader.loadClass("com.bitwig.flt.document.core.master.device.TjD");
        return chainModel == null ? null
            : loader.loadClass("com.bitwig.flt.document.api.document.ApiNestedDeviceChain")
                .getConstructor(nativeChain).newInstance(chainModel);
    }

    static Object component(Object device) throws ReflectiveOperationException {
        ClassLoader loader = device.getClass().getClassLoader();
        if (!loader.loadClass(PROJECT_API + "mixer.NativeDevice").isInstance(device)) {
            return null;
        }
        Class<?> componentType = loader.loadClass(PROJECT_API + "component.SamplerResourceComponent");
        try {
            return invoke(device, "getComponent", new Class<?>[]{String.class, Class.class}, "SAMPLE", componentType);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    private static double sampleDuration(Object sampler) throws ReflectiveOperationException {
        Object reference = invoke(invoke(sampler, "im2"), "wAo");
        return doubleValue(invoke(reference, "MFM"));
    }

    private static List<Slice> slices(Object sampler) throws ReflectiveOperationException {
        List<?> entries = asList(invoke(sampler, "FvL"));
        int firstActive = ((Number) invoke(sampler, "VbI")).intValue();
        int lastActive = ((Number) invoke(sampler, "LSk")).intValue();
        List<Slice> slices = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Object model = entries.get(i);
            Object marker = invoke(model, "xFN");
            Double position = marker == null ? null : doubleValue(invoke(marker, "CX"));
            slices.add(new Slice(model, position, doubleValue(invoke(model, "gDu")),
                doubleValue(invoke(model, "gfE")), i >= firstActive && i <= lastActive));
        }
        return slices;
    }

    private static List<Double> manualPositions(List<Slice> slices) {
        return slices.stream().map(Slice::manualPosition).filter(java.util.Objects::nonNull).sorted().toList();
    }

    private static Mode mode(Object sampler) throws ReflectiveOperationException {
        String nativeName = ((Enum<?>) invoke(sampler, "kvM")).name();
        for (Mode mode : Mode.values()) {
            if (mode.modelName().equals(nativeName)) {
                return mode;
            }
        }
        throw new ReflectiveOperationException("Unrecognized Sliced Sampler mode: " + nativeName);
    }

    private static void apply(Object sampler, SamplerSliceRequest request, List<Slice> slices, Mode currentMode)
            throws ReflectiveOperationException {
        switch (request.action()) {
            case SamplerSliceRequest.Add add -> {
                checkDestination(sampler, request, slices, add.position());
                invoke(sampler, "pjD", new Class<?>[]{double.class}, add.position());
            }
            case SamplerSliceRequest.Move move -> {
                Slice slice = findManual(request, slices, move.position());
                if (!same(slice.manualPosition(), move.destination())) {
                    checkDestination(sampler, request, slices, move.destination());
                    invoke(sampler, "EsT", new Class<?>[]{slice.model().getClass(), double.class},
                        slice.model(), move.destination());
                }
            }
            case SamplerSliceRequest.Delete delete -> {
                Slice slice = findManual(request, slices, delete.position());
                invoke(sampler, "pjD", new Class<?>[]{slice.model().getClass()}, slice.model());
            }
            case SamplerSliceRequest.SetMode set -> {
                if (set.mode() != currentMode) {
                    Enum<?> nativeMode = (Enum<?>) invoke(sampler, "kvM");
                    Class<?> type = nativeMode.getDeclaringClass();
                    Object desired = type.getMethod("valueOf", String.class).invoke(null, set.mode().modelName());
                    invoke(sampler, "pjD", new Class<?>[]{type}, desired);
                }
            }
            case SamplerSliceRequest.Read ignored -> { }
            case SamplerSliceRequest.AveragePitch ignored -> throw new IllegalStateException("Expected a slice action");
        }
    }

    private static Slice findManual(SamplerSliceRequest request, List<Slice> slices, double position) {
        List<Slice> matches = slices.stream().filter(slice -> slice.manualPosition() != null
            && same(slice.manualPosition(), position)).toList();
        if (matches.size() != 1) {
            throw invalid(request, "position_seconds must match exactly one manual marker from sampler_get_slices");
        }
        return matches.getFirst();
    }

    private static void checkDestination(Object sampler, SamplerSliceRequest request, List<Slice> slices, double position)
            throws ReflectiveOperationException {
        if (position < 0 || position >= sampleDuration(sampler)) {
            throw invalid(request, "The marker must be inside the source sample, before its end");
        }
        if (slices.stream().anyMatch(slice -> slice.manualPosition() != null && same(slice.manualPosition(), position))) {
            throw invalid(request, "There is already a manual marker at that position");
        }
    }

    private static boolean same(double left, double right) {
        return Math.abs(left - right) <= POSITION_EPSILON;
    }

    private static BitwigApiException invalid(SamplerSliceRequest request, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, request.operation(), message);
    }
}
