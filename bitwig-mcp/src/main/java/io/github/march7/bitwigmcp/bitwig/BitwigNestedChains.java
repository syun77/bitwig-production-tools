package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class BitwigNestedChains {
    static final String OPERATION = "device_chain_list";
    private static final String CORE = "com.bitwig.flt.document.core.master.device.";
    private static final String API = "com.bitwig.flt.document.api.document.";

    static Map<String, Object> read(BitwigArrangementReader reader, int trackIndex) {
        return reader.readProject(OPERATION, (project, note, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            if (trackIndex >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            Object track = tracks.get(trackIndex);
            Inventory inventory = new Inventory(project.getClass().getClassLoader(), 512);
            var devices = inventory.devices(invoke(track, "deviceChain"), List.of(), null, null, 0);
            return Map.of("track_index", trackIndex, "track_name", invoke(track, "getTitle"),
                "devices", devices, "truncated", inventory.truncated);
        });
    }

    record Slot(String component, Object raw) {}

    static List<Slot> singleSlots(Object device, ClassLoader loader) throws ReflectiveOperationException {
        if (!loader.loadClass(CORE + "ahC").isInstance(device)) return List.of();
        Object contents = invoke(device, "Snn");
        Class<?> chainType = loader.loadClass(CORE + "TjD");
        Class<?> containerType = loader.loadClass(CORE + "p3c");
        List<Slot> slots = new ArrayList<>();
        for (Object component : asList(invoke(contents, "Pc"))) {
            if (chainType.isInstance(component)) {
                slots.add(new Slot((String) invoke(component, "aA_"), component));
            } else if (containerType.isInstance(component)) {
                List<Object> contained = new ArrayList<>();
                invoke(component, "fab", new Class<?>[]{List.class}, contained);
                // Qbi.fab only reports populated slots. JN also includes empty FX bands.
                if (contained.isEmpty() && loader.loadClass(CORE+"Qbi").isInstance(component))
                    contained.addAll(asList(invoke(component,"JN")));
                if (!loader.loadClass(CORE + "cic").isInstance(component) && !loader.loadClass("sVf").isInstance(component)
                        && contained.size() == 1 && chainType.isInstance(contained.getFirst())) {
                    slots.add(new Slot((String) invoke(component, "aA_"), contained.getFirst()));
                }
            }
        }
        return slots;
    }

    private static final class Inventory {
        private final Class<?> nativeType;
        private final Class<?> chainType;
        private final Class<?> layersType;
        private final Class<?> drumType;
        private final java.lang.reflect.Constructor<?> chainWrapper;
        private int remaining;
        private boolean truncated;

        Inventory(ClassLoader loader, int limit) throws ReflectiveOperationException {
            nativeType = loader.loadClass(CORE + "ahC");
            chainType = loader.loadClass(CORE + "TjD");
            layersType = loader.loadClass(CORE + "cic");
            drumType = loader.loadClass("sVf");
            chainWrapper = loader.loadClass(API + "ApiNestedDeviceChain").getConstructor(chainType);
            remaining = limit;
        }

        List<Map<String, Object>> devices(Object chain, List<Map<String, Object>> parentPath, String component,
                Integer chainIndex, int depth) throws ReflectiveOperationException {
            List<Map<String, Object>> result = new ArrayList<>();
            List<?> devices = asList(invoke(chain, "getDevices"));
            for (int i = 0; i < devices.size(); i++) {
                if (remaining == 0 || depth > 16) {
                    truncated = true;
                    break;
                }
                remaining--;
                Object device = devices.get(i);
                List<Map<String, Object>> path = new ArrayList<>(parentPath);
                if (component != null) {
                    Map<String, Object> step = new LinkedHashMap<>();
                    step.put("component", component);
                    if (chainIndex != null) step.put("chain_index", chainIndex);
                    step.put("device_index", i);
                    path.add(step);
                }
                Object raw = invoke(device, "getTarget");
                String name = Objects.toString(invoke(device, "getDisplayName"), "");
                if (name.isBlank()) name = Objects.toString(invoke(raw, "aG_"), "");
                result.add(Map.of("device_index", i, "name", name,
                    "nested_path", path, "chains", chains(raw, path, depth)));
            }
            return result;
        }

        private List<Map<String, Object>> chains(Object device, List<Map<String, Object>> path, int depth)
                throws ReflectiveOperationException {
            List<Map<String, Object>> result = new ArrayList<>();
            if (!nativeType.isInstance(device)) return result;
            Object contents = invoke(device, "Snn");
            List<?> components = asList(invoke(contents, "Pc"));
            boolean sawDrum = false;
            for (Slot slot : singleSlots(device, device.getClass().getClassLoader())) {
                result.add(chain(slot.raw(), slot.component(), null, false, path, depth));
            }
            for (Object component : components) {
                if (layersType.isInstance(component) || drumType.isInstance(component)) {
                    boolean drum = drumType.isInstance(component);
                    sawDrum |= drum;
                    String id = drum ? "drum_pads" : Objects.toString(invoke(component, "aA_"), "");
                    addParallel(result, component, id, drum, path, depth);
                }
            }
            if (!sawDrum) {
                Object parallel = invoke(contents, "fab");
                if (drumType.isInstance(parallel)) addParallel(result, parallel, "drum_pads", true, path, depth);
            }
            return result;
        }

        private void addParallel(List<Map<String, Object>> result, Object model, String id, boolean drum,
                List<Map<String, Object>> path, int depth) throws ReflectiveOperationException {
            List<?> chains = asList(invoke(model, "JN"));
            for (int i = 0; i < chains.size(); i++) {
                Object child = chains.get(i);
                if (chainType.isInstance(child)) {
                    int index = drum ? ((Number) invoke(child, "Pc")).intValue() : i;
                    result.add(chain(child, id, index, drum, path, depth));
                }
            }
        }

        private Map<String, Object> chain(Object raw, String component, Integer index, boolean drum,
                List<Map<String, Object>> path, int depth) throws ReflectiveOperationException {
            Object chain = chainWrapper.newInstance(raw);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("component", component);
            result.put("name", Objects.toString(invoke(raw, "toString"), ""));
            if (index != null) result.put(drum ? "midi_note" : "chain_index", index);
            result.put("devices", (Boolean) invoke(chain, "hasDeviceChain")
                ? devices(invoke(chain, "getDeviceChain"), path, component, index, depth + 1) : List.of());
            return result;
        }
    }
}
