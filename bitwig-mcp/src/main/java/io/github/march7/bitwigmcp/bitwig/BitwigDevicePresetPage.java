package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.RemotePageMapping;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigDevicePresetPage {
    private static final String CREATE = "device_preset_page_create";
    private static final String EDIT = "device_preset_page_edit";
    private static final String LIST = "device_preset_page_list";
    private static final String CORE = "com.bitwig.flt.document.core.master.";
    private static final Class<?>[] STRING = {String.class};
    private static final Class<?>[] SLOT = {int.class};

    static Map<String, Object> create(BitwigArrangementReader reader, int track, int deviceIndex,
            String projectName, String pageName, List<RemotePageMapping> mappings) {
        return write(reader, track, deviceIndex, projectName, pageName, mappings, false);
    }

    static Map<String, Object> edit(BitwigArrangementReader reader, int track, int deviceIndex,
            String projectName, String pageName, List<RemotePageMapping> mappings) {
        return write(reader, track, deviceIndex, projectName, pageName, mappings, true);
    }

    static Map<String, Object> list(BitwigArrangementReader reader, int track, int deviceIndex) {
        return reader.readProject(LIST, (project, noteType, groupType) -> {
            Context context = context(project, groupType, track, deviceIndex, LIST);
            Map<Object, Map<String, Object>> targets = new IdentityHashMap<>();
            for (Object device : context.nativeDevices()) {
                for (String path : (String[]) invoke(device, "Yy1")) {
                    Object parameter = invoke(device, "lmR", STRING, path);
                    if (parameter != null) {
                        Map<String, Object> details = new LinkedHashMap<>();
                        details.put("parameter", path);
                        if (device != context.owner()) {
                            details.put("target_device_uuid", invoke(device, "DkT").toString());
                            details.put("target_device_name", invoke(device, "aG_"));
                        }
                        targets.putIfAbsent(parameter, details);
                    }
                }
            }
            var rows = new ArrayList<Map<String, Object>>();
            for (Object page : context.pages()) {
                List<Map<String, Object>> slots = new ArrayList<>();
                for (int index = 0; index < 8; index++) {
                    Object control = invoke(page, "frz", SLOT, index);
                    Map<String, Object> slot = new LinkedHashMap<>();
                    slot.put("slot", index);
                    slot.put("assigned", control != null);
                    if (control != null) {
                        String label = (String) invoke(control, "Daj");
                        Object resolved = invoke(control, "xFN");
                        slot.put("label", label.isEmpty() ? String.valueOf(invoke(invoke(control, "gfE"), "get")) : label);
                        slot.putAll(targets.getOrDefault(resolved, Map.of()));
                    }
                    slots.add(slot);
                }
                rows.add(Map.of("page_name", invoke(page, "FU"), "editable", context.preset(page), "slots", slots));
            }
            return Map.of("track_index", track, "device_index", deviceIndex, "pages", rows);
        });
    }

    private static Map<String, Object> write(BitwigArrangementReader reader, int track, int deviceIndex,
            String projectName, String pageName, List<RemotePageMapping> mappings, boolean edit) {
        String operation = edit ? EDIT : CREATE;
        return reader.readProject(operation, (project, noteType, groupType) -> {
            BitwigFm4.requireProject(project, projectName, operation);
            Context context = context(project, groupType, track, deviceIndex, operation);
            List<Object> matches = new ArrayList<>();
            for (Object page : context.pages()) {
                if (pageName.equals(invoke(page, "FU")) && (!edit || context.preset(page))) matches.add(page);
            }
            if (edit && matches.size() != 1) throw invalid(operation, "Select one existing editable page by name");
            if (!edit && !matches.isEmpty()) throw invalid(operation, "A page with that name already exists");
            Object existingPage = edit ? matches.getFirst() : null;

            ClassLoader loader = context.loader();
            Class<?> targetClass = loader.loadClass("IJo");
            var reference = loader.loadClass(CORE + "bvU").getMethod("fab", targetClass);
            Class<?> mappedType = loader.loadClass("com.bitwig.flt.document.core.iface.Au2");
            var canMap = loader.loadClass(CORE + "device.LWQ").getMethod("DkT", loader.loadClass("qWX"));
            Map<RemotePageMapping, Object> targets = new LinkedHashMap<>();
            for (RemotePageMapping mapping : mappings) {
                Object targetDevice = context.owner();
                if (mapping.targetDeviceUuid() != null) {
                    List<Object> descendants = new ArrayList<>();
                    for (Object candidate : context.nativeDevices()) {
                        if (candidate != context.owner() && mapping.targetDeviceUuid().equals(invoke(candidate, "DkT"))) {
                            descendants.add(candidate);
                        }
                    }
                    if (descendants.size() != 1) throw invalid(operation, "The target UUID must identify one native descendant");
                    targetDevice = descendants.getFirst();
                }
                Object target = invoke(targetDevice, "lmR", STRING, mapping.parameter());
                if (!targetClass.isInstance(target)) throw invalid(operation, "Unknown parameter: " + mapping.parameter());
                if (edit && !Boolean.TRUE.equals(canMap.invoke(existingPage, target))) {
                    throw invalid(operation, "Parameter is unavailable to this page: " + mapping.parameter());
                }
                targets.put(mapping, target);
            }

            modifyProject(project, () -> {
                Object page = existingPage;
                if (!edit) {
                    page = invoke(context.presetPages(), "gDu");
                    invoke(page, "fab", STRING, pageName);
                }
                for (var entry : targets.entrySet()) {
                    RemotePageMapping mapping = entry.getKey();
                    Object target = entry.getValue();
                    if (!edit && !Boolean.TRUE.equals(canMap.invoke(page, target))) {
                        throw invalid(operation, "Parameter is unavailable to this page: " + mapping.parameter());
                    }
                    Object control = invoke(page, "frz", SLOT, mapping.slot());
                    if (control != null && invoke(control, "xFN") == target) {
                        if (!mapping.label().equals(invoke(control, "Daj"))) {
                            invoke(control, "EsT", STRING, mapping.label());
                        }
                    } else {
                        invoke(page, "DkT", new Class<?>[]{int.class, String.class, mappedType},
                            mapping.slot(), mapping.label(), reference.invoke(null, target));
                        control = invoke(page, "frz", SLOT, mapping.slot());
                    }
                    if (control == null || invoke(control, "xFN") != target || !mapping.label().equals(invoke(control, "Daj"))) {
                        throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, operation,
                            "Could not verify page slot " + mapping.slot());
                    }
                }
                return null;
            });
            return Map.of("track_index", track, "device_index", deviceIndex, "page_name", pageName,
                "mappings", mappings.stream().map(mapping -> Map.of("slot", mapping.slot(), "label", mapping.label(),
                    "parameter", mapping.parameter())).toList());
        });
    }

    private static Context context(Object project, Class<?> groupType, int track, int deviceIndex, String operation)
            throws ReflectiveOperationException {
        List<Object> tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
        if (track >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, operation, "No arranger track at that index");
        }
        List<?> devices = asList(invoke(invoke(tracks.get(track), "deviceChain"), "getDevices"));
        if (deviceIndex >= devices.size()) {
            throw new BitwigApiException(ErrorCode.DEVICE_NOT_FOUND, operation, "No main-chain device at that index");
        }
        Object owner = invoke(devices.get(deviceIndex), "getTarget");
        ClassLoader loader = project.getClass().getClassLoader();
        Class<?> nativeType = loader.loadClass(CORE + "device.ahC");
        if (!nativeType.isInstance(owner)) throw invalid(operation, "The page owner must be a native Bitwig device");

        Object model = invoke(owner, "SoY");
        List<?> pages;
        try (Stream<?> stream = (Stream<?>) invoke(model, "RXB")) {
            pages = stream.toList();
        }
        List<Object> nativeDevices = new ArrayList<>();
        nativeDevices.add(owner);
        Consumer<Object> addNative = item -> {
            if (nativeType.isInstance(item)) nativeDevices.add(item);
        };
        invoke(owner, "gDu", new Class<?>[]{Consumer.class}, addNative);
        return new Context(owner, invoke(model, "acJ"), pages, nativeDevices, loader);
    }

    private static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }

    private record Context(Object owner, Object presetPages, List<?> pages, List<Object> nativeDevices,
            ClassLoader loader) {
        boolean preset(Object page) throws ReflectiveOperationException {
            return invoke(page, "fab") == presetPages;
        }
    }
}
