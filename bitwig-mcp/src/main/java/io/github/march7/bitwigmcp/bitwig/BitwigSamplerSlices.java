package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest;
import io.github.march7.bitwigmcp.common.data.SamplerSliceRequest.Mode;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;

/** Adapter for the live Sliced Sampler document model in Bitwig 6.2 Beta 3. */
final class BitwigSamplerSlices {
    private static final double POSITION_EPSILON = 1e-7;
    private static final String PROJECT_API = "com.bitwig.extension.api.project.";

    private record Target(Object sampler, String trackName, String deviceName) {}
    private record Slice(Object model, Double manualPosition, double start, double end, boolean active) {}

    static Map<String, Object> execute(BitwigArrangementReader reader, SamplerSliceRequest request) {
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
                    Object grid = invoke(invoke(invoke(device, "getTarget"), "Snn"), "fab");
                    if (loader.loadClass("r2X").isInstance(grid)) {
                        Object pad = invoke(grid, "DkT", new Class<?>[]{int.class}, step.chainIndex());
                        Object chainModel = invoke(pad, "gDu");
                        Class<?> nativeChain = loader.loadClass("com.bitwig.flt.document.core.master.device.TjD");
                        nested = chainModel == null ? null
                            : loader.loadClass("com.bitwig.flt.document.api.document.ApiNestedDeviceChain")
                                .getConstructor(nativeChain).newInstance(chainModel);
                    } else {
                        nested = null;
                    }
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
        if (!loader.loadClass("OjM").isInstance(sampler)) {
            throw invalid(request, "The target device must contain a sample in Sliced Sampler mode");
        }
        return new Target(sampler, (String) invoke(track, "getTitle"),
            name == null || name.isBlank() ? "Sampler" : name);
    }

    private static Object component(Object device) throws ReflectiveOperationException {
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
