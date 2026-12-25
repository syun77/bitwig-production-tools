package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigFm4Modulation {
    enum Source {
        VELOCITY("fm4_velocity", "expressions", "Velocity", "dcacb71b-0f1a-4493-8916-bd460eee71d5", "CONTENTS/VELOCITY"),
        ADSR("fm4_adsr", "envelopes", "ADSR", "fad02a39-b88e-48da-9c54-8413ae396264", "CONTENTS/EG");

        final String operation;
        final String collection;
        final String label;
        final String uuid;
        final String path;

        Source(String operation, String collection, String label, String uuid, String path) {
            this.operation = operation;
            this.collection = collection;
            this.label = label;
            this.uuid = uuid;
            this.path = path;
        }
    }

    private static final List<String> ENVELOPE_PARAMETERS = List.of("ATTACK", "DECAY", "SUSTAIN", "RELEASE", "DEPTH");
    private static final Class<?>[] PATH = {String.class};
    private static final String CORE = "com.bitwig.flt.document.core.master.";

    static Map<String, Object> execute(BitwigArrangementReader reader, Source kind, int track, int deviceIndex,
            Integer modulatorIndex, Integer operator, Double amount, Map<String, Double> envelopeValues, String projectName) {
        String operation = kind.operation;
        return reader.readProject(operation, (project, noteClass, groupClass) -> {
            BitwigFm4.requireProject(project, projectName, operation);
            Object device = BitwigFm4.device(project, groupClass, track, deviceIndex, operation);
            ClassLoader loader = project.getClass().getClassLoader();
            Object grid = invoke(device, "BcB");
            List<?> modulators = grid == null ? List.of() : asList(invoke(grid, "RXB"));
            Map<Integer, Object> sources = new LinkedHashMap<>();
            Map<Integer, Object> instances = new LinkedHashMap<>();
            for (int index = 0; index < modulators.size(); index++) {
                if (modulatorIndex != null && modulatorIndex != index) continue;
                Object modulator = modulators.get(index);
                Object definition = invoke(modulator, "aMd");
                if (definition != null && kind.uuid.equals(String.valueOf(invoke(definition, "Daj")))) {
                    Object source = invoke(modulator, "f_", PATH, kind.path);
                    if (!loader.loadClass(CORE + "device.Nbf").isInstance(source)) {
                        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                            "The " + kind.label + " modulation source is unavailable");
                    }
                    sources.put(index, source);
                    instances.put(index, modulator);
                }
            }

            if (modulatorIndex != null && sources.isEmpty()) {
                throw invalid(operation, "The selected modulator index does not match " + kind.label);
            }
            if ((amount != null || !envelopeValues.isEmpty()) && sources.size() != 1) {
                throw invalid(operation, sources.isEmpty()
                    ? "Insert the requested " + kind.label + " modulator with device_modulators first"
                    : "Specify modulator_index when there are multiple matching modulators");
            }
            if (!envelopeValues.isEmpty()) {
                Object instance = instances.values().iterator().next();
                var parameters = envelopeParameters(instance, loader);
                for (var change : envelopeValues.entrySet()) {
                    var parameter = parameters.get(change.getKey());
                    if (parameter == null || !parameter.accepts(change.getValue())) {
                        throw invalid(operation, "Unknown envelope parameter or value outside its native range: " + change.getKey());
                    }
                }
                Class<?> editSourceType = loader.loadClass("com.bitwig.ramona.core.nFb");
                Object editSource = loader.loadClass("GGv").getField("DkT").get(null);
                modifyProject(project, () -> {
                    for (var change : envelopeValues.entrySet()) {
                        parameters.get(change.getKey()).set(change.getValue(), editSourceType, editSource);
                    }
                    return null;
                });
            }
            if (amount != null) {
                Object source = sources.values().iterator().next();
                Object target = target(device, operator);
                Object mapping = route(source, target);
                if (amount != 0 || mapping != null) {
                    modifyProject(project, () -> {
                        if (amount == 0) {
                            invoke(source, "DkT", new Class<?>[]{loader.loadClass(CORE + "oS")}, mapping);
                        } else {
                            invoke(source, "DkT", new Class<?>[]{loader.loadClass("IJo"), double.class}, target, amount);
                            if (mapping != null && !Boolean.TRUE.equals(invoke(mapping, "JnO"))) {
                                invoke(mapping, "DkT", new Class<?>[]{boolean.class}, true);
                            }
                        }
                        return null;
                    });
                }
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            for (var entry : sources.entrySet()) {
                List<Map<String, Object>> routes = new ArrayList<>();
                for (int op = 1; op <= 4; op++) {
                    Object mapping = route(entry.getValue(), target(device, op));
                    if (mapping != null) {
                        routes.add(Map.of("operator", op, "parameter", path(op), "amount",
                            doubleValue(invoke(mapping, "acJ")), "enabled", invoke(mapping, "JnO")));
                    }
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("modulator_index", entry.getKey());
                row.put("source", kind.label);
                row.put("routes", routes);
                if (kind == Source.ADSR) {
                    List<Map<String, Object>> parameters = new ArrayList<>();
                    for (var parameter : envelopeParameters(instances.get(entry.getKey()), loader).entrySet()) {
                        parameters.add(parameter.getValue().snapshot(parameter.getKey()));
                    }
                    row.put("parameters", parameters);
                }
                rows.add(row);
            }
            return Map.of("track_index", track, "device_index", deviceIndex, kind.collection, rows);
        });
    }

    private static Object target(Object device, int operator) throws ReflectiveOperationException {
        return invoke(device, "lmR", PATH, path(operator));
    }

    private static String path(int operator) {
        return "CONTENTS/OP" + operator + "_MOD";
    }

    private static Object route(Object source, Object target) throws ReflectiveOperationException {
        for (Object mapping : asList(invoke(source, "fsT"))) {
            if (invoke(invoke(mapping, "sKf"), "Pc") == target) {
                return mapping;
            }
        }
        return null;
    }

    private static Map<String, BitwigNativeParameter> envelopeParameters(Object modulator, ClassLoader loader)
            throws ReflectiveOperationException {
        Map<String, BitwigNativeParameter> result = new LinkedHashMap<>();
        for (String name : ENVELOPE_PARAMETERS) {
            Object atom = invoke(modulator, "f_", PATH, "CONTENTS/" + name);
            if (loader.loadClass("lZW").isInstance(atom)) {
                Object definition = invoke(atom, "qNx");
                result.put(name, new BitwigNativeParameter(atom, false, doubleValue(invoke(definition, "CX")),
                    doubleValue(invoke(definition, "JnO"))));
            }
        }
        return result;
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
