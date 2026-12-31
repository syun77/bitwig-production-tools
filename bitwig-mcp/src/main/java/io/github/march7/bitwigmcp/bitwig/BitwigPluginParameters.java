package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class BitwigPluginParameters {
    public static final String OPERATION = "plugin_parameters";
    private static final int MAX_FORMATTED_CHOICES = 64;
    private static final Pattern FORMATTED_NUMBER = Pattern.compile(
        "^[+−-]?(?:[0-9]+(?:[.,][0-9]+)?|∞)\\s*([\\p{L}%°µμ].*?)$");
    private static final String CORE_DEVICE = "com.bitwig.flt.document.core.master.device.";

    static Map<String, Object> execute(BitwigArrangementReader reader, int trackIndex, int deviceIndex,
            String path, Double value, List<Double> displayValues) {
        Result result = reader.readProject(OPERATION, (project, note, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            if (trackIndex >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            List<?> devices = asList(invoke(invoke(tracks.get(trackIndex), "deviceChain"), "getDevices"));
            if (deviceIndex >= devices.size()) {
                throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, OPERATION, "No main-chain device at that index");
            }
            Object device = invoke(devices.get(deviceIndex), "getTarget");
            ClassLoader loader = project.getClass().getClassLoader();
            if (!isPlugin(loader, device)) {
                throw invalid("The device is not an external plug-in");
            }

            Class<?> atomType = loader.loadClass(CORE_DEVICE + "VLT");
            var wrapper = loader.loadClass("com.bitwig.flt.document.api.document.ApiPluginDeviceParameterAtom")
                .getConstructor(atomType);
            if (path != null) {
                Object atom = parameter(device, path);
                if (!atomType.isInstance(atom)) {
                    throw invalid("Unknown plug-in parameter path. List parameters first.");
                }
                Object parameter = wrapper.newInstance(atom);
                if (value != null) {
                    if (Dens8Bridge.reserved(Objects.toString(invoke(atom, "aG_"), "").trim()))
                        throw invalid("Use the dedicated DENS8 view or route tools");
                    modifyProject(project, () -> {
                        invoke(parameter, "setValue", new Class<?>[]{Double.class}, value);
                        return null;
                    });
                }
                Map<String, Object> row = snapshot(path, atom, parameter);
                return new Result(List.of(row), detail(row, atom, displayValues));
            }

            List<Map<String, Object>> parameters = new ArrayList<>();
            for (String candidate : paths(device)) {
                Object atom = parameter(device, candidate);
                if (atomType.isInstance(atom)) {
                    parameters.add(snapshot(candidate, atom, wrapper.newInstance(atom)));
                }
            }
            return new Result(parameters, null);
        });
        // Format responses arrive from Bitwig's plug-in host. Never wait on the document thread.
        if (result.detail() != null) {
            result.detail().complete();
        }
        return Map.of("track_index", trackIndex, "device_index", deviceIndex, "parameters", result.parameters());
    }

    static boolean isPlugin(ClassLoader loader, Object device) throws ClassNotFoundException {
        return loader.loadClass(CORE_DEVICE + "KBo").isInstance(device);
    }

    static String[] paths(Object device) throws ReflectiveOperationException {
        return (String[]) invoke(device, "ELQ");
    }

    static Object parameter(Object device, String path) throws ReflectiveOperationException {
        return invoke(device, "EsT", new Class<?>[]{String.class}, path);
    }

    private static Map<String, Object> snapshot(String path, Object atom, Object parameter)
            throws ReflectiveOperationException {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("parameter", path);
        result.put("name", Objects.toString(invoke(atom, "aG_"), path));
        result.put("value", invoke(parameter, "getValue"));
        return result;
    }

    private static Detail detail(Map<String, Object> row, Object atom, List<Double> displayValues)
            throws ReflectiveOperationException {
        int count = (Integer) invoke(atom, "zgE");
        String[] labels = (String[]) invoke(atom, "PxU");
        boolean canFormat = Boolean.TRUE.equals(invoke(atom, "jUb"));
        var requested = new LinkedHashMap<Double, CompletableFuture<String>>();
        List<Choice> choices = new ArrayList<>();
        if (count > 0) {
            row.put("choice_count", count);
        }
        if (count >= 2 && count <= MAX_FORMATTED_CHOICES) {
            for (int index = 0; index < count; index++) {
                double value = (double) index / (count - 1);
                String label = labels != null && labels.length == count ? labels[index] : null;
                choices.add(new Choice(value, label));
                if (label == null || label.isBlank()) {
                    requestFormat(atom, value, canFormat, requested);
                }
            }
        }
        double current = ((Number) row.get("value")).doubleValue();
        requestFormat(atom, current, canFormat, requested);
        for (double value : displayValues) {
            requestFormat(atom, value, canFormat, requested);
        }
        return new Detail(row, current, choices, displayValues, requested);
    }

    private static void requestFormat(Object atom, double value, boolean canFormat,
            Map<Double, CompletableFuture<String>> requested) throws ReflectiveOperationException {
        if (canFormat && !requested.containsKey(value)) {
            var response = (CompletionStage<?>) invoke(atom, "JnO", new Class<?>[]{double.class}, value);
            requested.put(value, response.handle((text, failure) ->
                failure == null && text instanceof String display && !display.isBlank() ? display : null)
                .toCompletableFuture());
        }
    }

    private record Result(List<Map<String, Object>> parameters, Detail detail) {}
    private record Choice(double value, String label) {}

    private record Detail(Map<String, Object> row, double current, List<Choice> choices, List<Double> values,
            Map<Double, CompletableFuture<String>> requested) {
        private void complete() {
            try {
                CompletableFuture.allOf(requested.values().toArray(CompletableFuture[]::new)).get(2, TimeUnit.SECONDS);
            } catch (TimeoutException | ExecutionException ignored) {
                // Return the formats Bitwig did confirm within the budget.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String display = display(current);
            if (display != null) {
                row.put("display_value", display);
                var match = FORMATTED_NUMBER.matcher(display.strip());
                if (match.matches()) {
                    row.put("unit", match.group(1).strip());
                }
            }
            if (!choices.isEmpty()) {
                row.put("choices", choices.stream().map(choice -> formatted(choice.value(),
                    choice.label() == null || choice.label().isBlank() ? display(choice.value()) : choice.label())).toList());
            }
            if (!values.isEmpty()) {
                row.put("display_values", values.stream().map(value -> formatted(value, display(value))).toList());
            }
        }

        private String display(double value) {
            CompletableFuture<String> result = requested.get(value);
            return result == null ? null : result.getNow(null);
        }

        private static Map<String, Object> formatted(double value, String display) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", value);
            if (display != null) item.put("display_value", display);
            return item;
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
