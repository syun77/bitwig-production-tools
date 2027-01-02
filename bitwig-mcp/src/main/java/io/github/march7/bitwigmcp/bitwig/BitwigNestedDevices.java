package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigNestedDevices {
    private static final String CORE = "com.bitwig.flt.document.core.master.device.";

    static Map<String, Object> insert(BitwigArrangementReader reader, String projectName, int track,
            int parent, String component, UUID uuid, boolean atStart, NativePresetCatalog.Entry selected) {
        String operation = "device_nested_insert";
        var pending = reader.readProject(operation, (project, noteType, groupType) -> {
            BitwigFm4.requireProject(project, projectName, operation);
            Object chain = chain(project, groupType, track, parent, component, operation);
            ClassLoader loader = project.getClass().getClassLoader();
            Class<?> nativeType = loader.loadClass(CORE + "ahC");
            List<?> current = List.copyOf(asList(invoke(chain, "fsT")));
            for (Object member : current) {
                if (nativeType.isInstance(member) && uuid.equals(invoke(member, "DkT"))) {
                    throw invalid(operation, "That native device already exists in the target chain");
                }
            }
            File preset;
            if (selected==null) {
                Class<?> appClass = loader.loadClass("com.bitwig.flt.app.WRT");
                Object app = appClass.getMethod("frz").invoke(null);
                preset=(File)invoke(app,"DkT",new Class<?>[]{UUID.class},uuid);
            } else {
                preset=selected.file().toFile();
            }
            if (preset==null || !preset.isFile()) throw invalid(operation,"Missing installed preset for "+uuid);
            int index = atStart ? 0 : current.size();
            Class<?> pathType = loader.loadClass("com.bitwig.base.io.rkz");
            Object path = pathType.getConstructor(File.class).newInstance(preset);
            Object payload = loader.loadClass("gZj").getConstructor(pathType).newInstance(path);
            Class<?> pointType = loader.loadClass("com.bitwig.flt.document.core.iface.clipboard.device.DeviceChainInsertionPoint");
            Object point = pointType.getConstructor(loader.loadClass("FDD"), int.class, loader.loadClass("QZY"))
                .newInstance(chain, index, null);
            Class<?> optionsType = loader.loadClass("gSM");
            Class<?> modeType = loader.loadClass("aKn");
            Object defaults = optionsType.getField("DkT").get(null);
            Object options = invoke(defaults, "DkT", new Class<?>[]{modeType, boolean.class},
                modeType.getField("EsT").get(null), true);
            if (!Boolean.TRUE.equals(invoke(point, "DkT", new Class<?>[]{loader.loadClass("HAd"), optionsType,
                    loader.loadClass("com.bitwig.base.async.zJe")}, payload, options, null))) {
                throw invalid(operation, "Bitwig rejected insertion into this chain");
            }
            return new Pending(chain, current.size(), index);
        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            Map<String, Object> result = reader.readProject(operation, (project, noteType, groupType) -> {
                BitwigFm4.requireProject(project, projectName, operation);
                Object chain = chain(project, groupType, track, parent, component, operation);
                if (chain != pending.chain()) throw invalid(operation, "Target chain changed during insertion");
                List<?> devices = asList(invoke(chain, "fsT"));
                if (devices.size() == pending.count() + 1) {
                    Object candidate = devices.get(pending.index());
                    if (project.getClass().getClassLoader().loadClass(CORE + "ahC").isInstance(candidate)
                            && uuid.equals(invoke(candidate, "DkT"))
                            && (selected==null || NativePresetCatalog.same(selected.name(),(String)invoke(candidate,"aG_")))) {
                        return Map.of("preset",selected==null ? "default" : selected.name(),"verified", true, "track_index", track, "parent_device_index", parent,
                            "component", component, "device_index", pending.index(), "device_uuid", uuid.toString(),
                            "device_name", invoke(candidate, "aG_"));
                    }
                }
                return Map.of();
            });
            if (!result.isEmpty()) return result;
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, operation, "Interrupted while verifying insertion");
            }
        } while (System.nanoTime() < deadline);
        throw new BitwigApiException(ErrorCode.BITWIG_TIMEOUT, operation,
            "Insertion could not be verified. Inspect device_chain_list before retrying.");
    }

    static Map<String, Object> parameters(BitwigArrangementReader reader, String projectName, int track,
            int parent, String component, int deviceIndex, Map<String, Double> values) {
        String operation = "device_nested_parameters";
        return reader.readProject(operation, (project, noteType, groupType) -> {
            BitwigFm4.requireProject(project, projectName, operation);
            Object chain = chain(project, groupType, track, parent, component, operation);
            Object device = at(asList(invoke(chain, "fsT")), deviceIndex, ErrorCode.DEVICE_NOT_FOUND, operation);
            ClassLoader loader = project.getClass().getClassLoader();
            if (!loader.loadClass(CORE + "ahC").isInstance(device)) {
                throw invalid(operation, "The nested device must be a native Bitwig device");
            }
            var parameters = NativeDeviceParameters.parameters(device, loader);
            for (var entry : values.entrySet()) {
                var parameter = parameters.get(entry.getKey());
                if (parameter == null || !parameter.accepts(entry.getValue())) {
                    throw invalid(operation, "Unknown parameter or value outside its native range: " + entry.getKey());
                }
            }
            if (!values.isEmpty()) {
                Class<?> sourceType = loader.loadClass("com.bitwig.ramona.core.nFb");
                Object source = loader.loadClass("GGv").getField("DkT").get(null);
                modifyProject(project, () -> {
                    for (var entry : values.entrySet()) {
                        parameters.get(entry.getKey()).set(entry.getValue(), sourceType, source);
                    }
                    for (var entry : values.entrySet()) {
                        if (Math.abs(parameters.get(entry.getKey()).value() - entry.getValue()) > 1e-8) {
                            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                                "Bitwig did not store the requested base value: " + entry.getKey());
                        }
                    }
                    return null;
                });
            }
            List<Map<String, Object>> result = new ArrayList<>();
            for (var entry : parameters.entrySet()) {
                if (values.isEmpty() || values.containsKey(entry.getKey())) {
                    result.add(entry.getValue().snapshot(entry.getKey()));
                }
            }
            return Map.of("track_index", track, "parent_device_index", parent, "component", component,
                "device_index", deviceIndex, "device_uuid", invoke(device, "DkT").toString(), "parameters", result);
        });
    }

    private static Object chain(Object project, Class<?> groupType, int track, int parent, String component,
            String operation) throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
        Object trackApi = at(tracks, track, ErrorCode.TRACK_NOT_FOUND, operation);
        List<?> devices = asList(invoke(invoke(trackApi, "deviceChain"), "getDevices"));
        Object parentDevice = at(devices, parent, ErrorCode.DEVICE_NOT_FOUND, operation);
        if (component.matches("PAD/[0-9]{1,3}")) {
            int note = Integer.parseInt(component.substring(4));
            Object pad = BitwigSamplerSlices.padModel(parentDevice, note);
            if (pad == null || invoke(pad, "Hcz") == null)
                throw invalid(operation, "Expected a populated drum pad at PAD/0 through PAD/127");
            return invoke(pad, "Hcz");
        }
        Object device = invoke(parentDevice, "getTarget");
        if (component.matches("LAYER/[0-9]{1,2}")) {
            Object layers = PhasePatch.layers(device,project.getClass().getClassLoader());
            return invoke(at(asList(invoke(layers,"JN")),Integer.parseInt(component.substring(6)),
                ErrorCode.DEVICE_NOT_FOUND,operation),"Hcz");
        }
        var matches = BitwigNestedChains.singleSlots(device, project.getClass().getClassLoader()).stream()
            .filter(slot -> slot.component().equals(component)).toList();
        if (matches.size() != 1) throw invalid(operation, "Select a single-chain component from device_chain_list");
        Object chain = invoke(matches.getFirst().raw(), "Hcz");
        if (chain == null) throw invalid(operation, "The selected component has no device chain");
        return chain;
    }

    private static Object at(List<?> list, int index, ErrorCode code, String operation) {
        if (index >= list.size()) throw new BitwigApiException(code, operation, "Index was not found: " + index);
        return list.get(index);
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private record Pending(Object chain, int count, int index) {}
}
