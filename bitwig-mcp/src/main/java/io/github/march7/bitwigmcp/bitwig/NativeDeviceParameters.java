package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class NativeDeviceParameters {
    static final String OP = "native_device_parameters";

    static Map<String, Object> execute(BitwigArrangementReader reader, String projectName, int track, int index,
            Map<String, ?> values, boolean display) {
        return execute(reader,projectName,track,index,values,display,false);
    }

    static Map<String,Object> execute(BitwigArrangementReader reader,String projectName,int track,int index,
            Map<String,?> values,boolean display,boolean preview) {
        return execute(reader,projectName,track,index,values,display,preview,null);
    }

    static Map<String,Object> execute(BitwigArrangementReader reader,String projectName,int track,int index,
            Map<String,?> values,boolean display,boolean preview,String expectedName) {
        return execute(reader,projectName,track,index,values,display,preview,expectedName,false);
    }

    static Map<String,Object> execute(BitwigArrangementReader reader,String projectName,int track,int index,
            Map<String,?> values,boolean display,boolean preview,String expectedName,boolean polymer) {
        return reader.readProject(polymer ? "polymer_parameters" : OP, (project, noteType, group) -> {
            BitwigFm4.requireProject(project, projectName, OP);
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            if (track >= tracks.size()) throw invalid("No such arranger track");
            var devices = asList(invoke(invoke(track == -1 ? invoke(invoke(project,"getTrackGroup"),"masterTrack") : tracks.get(track), "deviceChain"), "getDevices"));
            if (index >= devices.size()) throw invalid("No such device");
            Object device = invoke(devices.get(index), "getTarget");
            ClassLoader loader = project.getClass().getClassLoader();
            if (!loader.loadClass("com.bitwig.flt.document.core.master.device.ahC").isInstance(device))
                throw invalid("Expected a native Bitwig device");
            if(expectedName!=null && !expectedName.equalsIgnoreCase((String)invoke(device,"aG_")))
                throw invalid("Device changed before write");
            if (polymer && !Polymer.ID.equals(invoke(device, "DkT").toString()))
                throw invalid("Expected a Polymer device");
            var parameters = parameters(device,loader);
            if (track == -1) {
                Object enabled = invoke(invoke(devices.get(index), "getEnabled"), "getTarget");
                parameters.put("DEVICE/ENABLED", new BitwigNativeParameter(enabled, true, 0, 1));
            }
            var patch = polymer ? Polymer.read(device,loader,parameters) : null;
            return apply(project,track,index,device,loader,parameters,patch,values,display,preview);
        });
    }

    static Map<String,Object> apply(Object project, int track, int index, Object device, ClassLoader loader,
            Map<String,BitwigNativeParameter> parameters, Polymer.Patch patch, Map<String,?> values,
            boolean display, boolean preview) throws ReflectiveOperationException {
        var edits = new LinkedHashMap<String, Double>();
        for (var entry : values.entrySet()) {
            String key = entry.getKey();
            var parameter = parameters.get(key);
            if (parameter == null) throw invalid("Unknown native parameter: " + key);
            if (automated(parameter.atom())) throw invalid("Automation exists on " + key);
            double value;
            if (patch != null && parameter.labels()!=null && entry.getValue() instanceof String label) {
                value = choice(parameter.labels(),label);
            } else if (entry.getValue() instanceof String raw) {
                if (parameter.integer()) throw invalid("Use an integer for "+key);
                if (parameter.toggle() || parameter.labels()!=null || raw.length()>64)
                    throw invalid("Use a numeric choice for "+key);
                String current=String.valueOf(invoke(parameter.atom(),"Zab"));
                value=parseInput(loader,parameter.atom(),ParameterUnits.input(raw,current));
            } else {
                value=MixSession.number(entry.getValue());
                if (display && !parameter.toggle() && parameter.labels() == null) {
                    value = parseDisplay(loader, parameter.atom(), key, value);
                }
            }
            if (!parameter.accepts(value)) throw invalid("Value outside native range: " + key);
            edits.put(key, value);
        }
        if (!preview && !edits.isEmpty()) {
            Class<?> sourceType = loader.loadClass("com.bitwig.ramona.core.nFb");
            Object source = loader.loadClass("GGv").getField("DkT").get(null);
            modifyProject(project, () -> {
                for (var edit : edits.entrySet())
                    parameters.get(edit.getKey()).set(edit.getValue(), sourceType, source);
                return null;
            });
        }
        var rows = new ArrayList<Map<String, Object>>();
        for (var entry : parameters.entrySet()) {
            String key = entry.getKey();
            if (!edits.isEmpty() && !edits.containsKey(key)) continue;
            var parameter = entry.getValue();
            var row = new LinkedHashMap<>(parameter.snapshot(key));
            row.put("automated", automated(parameter.atom()));
            if (edits.containsKey(key)) {
                row.put("requested",values.get(key));
                row.put("requested_native",edits.get(key));
            }
            if (!preview && edits.containsKey(key)) {
                double actual = parameter.value();
                if (!Double.isFinite(actual) || Math.abs(actual - edits.get(key)) > 1e-6)
                    throw new BitwigApiException(ErrorCode.OPERATION_FAILED, OP,
                        "Readback mismatch on " + key + ": " + actual + ". Inspect the device before retrying.");
            }
            rows.add(row);
        }
        var response = new LinkedHashMap<String,Object>(Map.of("track_index", track, "device_index", index, "device_name", invoke(device, "aG_"),
            "device_uuid", invoke(device, "DkT").toString(), "parameters", rows, "verified", !preview && !edits.isEmpty()));
        if (patch != null && edits.isEmpty()) {
            response.put("modules",patch.modules());
            response.put("sources",patch.sources().keySet());
            response.put("routes",patch.routes());
        }
        return response;
    }

    static Map<String,BitwigNativeParameter> parameters(Object device,ClassLoader loader) throws ReflectiveOperationException {
        var parameters = BitwigNativeParameter.read(device, loader);
        Class<?> indexed = loader.loadClass("FSb");
        for (String path : (String[]) invoke(device, "Yy1")) {
            if (parameters.containsKey(path)) continue;
            Object atom = invoke(device, "lmR", new Class<?>[]{String.class}, path);
            if (indexed.isInstance(atom)) {
                var parameter = indexedParameter(atom);
                if (parameter != null) parameters.put(path, parameter);
            }
        }
        return parameters;
    }

    static BitwigNativeParameter indexedParameter(Object atom) throws ReflectiveOperationException {
        // IDs need not be zero-based or consecutive (Delay-2 uses 1..16).
        var labels = new TreeMap<Integer,String>();
        for (Object choice : asList(invoke(invoke(atom, "apG"), "fab"))) {
            labels.put((Integer) invoke(choice, "DkT"), String.valueOf(invoke(choice, "gfE")));
        }
        return labels.isEmpty() ? null : new BitwigNativeParameter(atom, false,
            labels.firstKey(), labels.lastKey(), labels);
    }

    static int choice(Map<Integer,String> labels,String label) {
        var matches = labels.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(label)).toList();
        if (label.isBlank() || matches.size()!=1) throw invalid("Use a unique label or numeric choice ID");
        return matches.getFirst().getKey();
    }

    static boolean automated(Object atom) throws ReflectiveOperationException {
        Object lane = invoke(atom, "xgN");
        return lane != null && !asList(invoke(invoke(invoke(lane, "eGv"), "Vgr"), "MFM")).isEmpty();
    }

    // Use Bitwig's own parser so percentages and nonlinear time scales match the editor.
    private static double parseDisplay(ClassLoader loader, Object atom, String key, double number) throws ReflectiveOperationException {
        // Bitwig parses bare times as seconds even for pre-delay, whose UI uses ms.
        String input = java.math.BigDecimal.valueOf(number).toPlainString();
        if ("CONTENTS/PRE-DELAY".equals(key)) input += " ms";
        return parseInput(loader,atom,input);
    }

    private static double parseInput(ClassLoader loader,Object atom,String input) throws ReflectiveOperationException {
        Object definition=invoke(atom,"qNx");
        return doubleValue(loader.loadClass("Zu2").getMethod("DkT", String.class, loader.loadClass("WC"))
            .invoke(null, input, definition));
    }

    private static BitwigApiException invalid(String reason) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OP, reason);
    }
}
