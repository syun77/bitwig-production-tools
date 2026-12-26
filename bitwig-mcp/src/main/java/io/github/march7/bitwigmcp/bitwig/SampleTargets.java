package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.*;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class SampleTargets {
    private SampleTargets() {}

    // The controller bank and arranger can number grouped tracks differently.
    public record Selection(String project, String name, int position, int bank) {}
    public static Selection selection(BitwigApiFacade api) {
        int position = api.selectedInstrumentIndex();
        var info = api.getSelectedTrackInfo();
        if (position < 0 || info == null) throw invalid("楽器またはハイブリッドトラックを選択してください。");
        String name = (String) info.get("name");
        int bank = -1;
        for (int i = 0; i < api.getTrackBankSize(); i++) {
            if (!name.equals(api.getTrackNameByIndex(i))) continue;
            if (bank >= 0) throw invalid("同名のトラックが複数あります。");
            bank = i;
        }
        if (bank < 0) throw invalid("選択トラックを特定できません。");
        return new Selection(api.getProjectName(), name, position, bank);
    }

    public static Map<String,Object> read(BitwigArrangementReader reader, BitwigApiFacade api) {
        Selection selected = selection(api);
        var devices = reader.readProject("sample_targets", (project, notes, group) -> {
            Object document = invoke(project, "getTarget");
            if (!selected.project().equals(invoke(document, "wAo"))) throw invalid("プロジェクトが変わりました。");
            var tracks = new ArrayList<Object>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            int index = -1;
            for (int i = 0; i < tracks.size(); i++) {
                if (!selected.name().equals(invoke(tracks.get(i), "getTitle"))) continue;
                if (index >= 0) throw invalid("同名のトラックが複数あります。");
                index = i;
            }
            if (index < 0) throw invalid("アレンジャーのトラックを特定できません。");
            Object track = tracks.get(index);
            List<?> chain = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
            String identity = identity(document, track, chain);
            var result = new ArrayList<Map<String,Object>>();
            for (int d = 0; d < chain.size(); d++) {
                Object device = chain.get(d);
                boolean drum = BitwigSamplerSlices.drumGrid(device) != null;
                if (!drum && BitwigSamplerSlices.component(device) == null) continue;
                var entry = new LinkedHashMap<String,Object>();
                entry.put("device_index", d);
                entry.put("device_name", Objects.toString(invoke(device,"getDisplayName"),""));
                entry.put("track_index", index);
                entry.put("chain_id", identity);
                if (drum) {
                    var pads = new HashMap<Integer,Map<String,Object>>();
                    for (int note = 0; note < 128; note++) {
                        Object pad = BitwigSamplerSlices.drumPadChain(device, note);
                        if (pad == null) continue;
                        var slot = new LinkedHashMap<String,Object>();
                        pads.put(note, slot);
                        if (!(Boolean) invoke(pad, "hasDeviceChain")) continue;
                        List<?> children = asList(invoke(invoke(pad,"getDeviceChain"),"getDevices"));
                        int sampler = -1;
                        for (int i = 0; i < children.size(); i++) {
                            if (BitwigSamplerSlices.component(children.get(i)) == null) continue;
                            if (sampler >= 0) { sampler = -1; break; }
                            sampler = i;
                        }
                        if (sampler >= 0 && single(children.get(sampler), slot)) {
                            slot.put("sampler_index", sampler);
                            slot.put("pad_id", deviceIds(children));
                        }
                    }
                    entry.put("pads", pads);
                } else if (!single(device, entry)) continue;
                result.add(entry);
            }
            return result;
        });
        var targets = new ArrayList<Map<String,Object>>();
        for (var entry : devices) {
            if (!(entry.remove("pads") instanceof Map<?,?> pads)) {
                entry.put("target","sampler");
                targets.add(entry);
                continue;
            }
            var list = api.drumMachine(new DrumMachineRequest(selected.project(), selected.bank(),
                (Integer) entry.get("device_index"), new DrumMachineRequest.ListPads(null)));
            var occupied = new HashMap<Integer,String>();
            for (Object item : (List<?>)list.get("pads")) {
                var pad = (Map<?,?>)item;
                occupied.put((Integer)pad.get("note"), Objects.toString(pad.get("name"), ""));
            }
            for (int note = 0; note < 128; note++) {
                var row = new LinkedHashMap<>(entry);
                row.put("note", note);
                if (occupied.containsKey(note)) {
                    if (!(pads.get(note) instanceof Map<?,?> slot) || !slot.containsKey("sampler_index")) continue;
                    slot.forEach((k,v) -> row.put((String)k,v));
                    row.put("target","pad_sampler");
                    row.put("pad_name",occupied.get(note));
                } else {
                    if (pads.containsKey(note)) continue;
                    row.put("target","drum_pad");
                    row.put("track_index",selected.bank());
                }
                targets.add(row);
            }
        }
        if (!selected.equals(selection(api))) throw invalid("選択が変わりました。");
        return Map.of("project_name",selected.project(),"track_name",selected.name(),"targets",targets);
    }

    static String identity(Object document, Object track, List<?> chain) throws ReflectiveOperationException {
        return System.identityHashCode(document) + "/" + System.identityHashCode(invoke(track,"getTarget"))
            + "/" + deviceIds(chain);
    }

    static String deviceIds(List<?> chain) throws ReflectiveOperationException {
        var ids = new StringJoiner(",");
        for (Object device : chain) ids.add(Integer.toString(System.identityHashCode(invoke(device,"getTarget"))));
        return ids.toString();
    }

    private static boolean single(Object device, Map<String,Object> result) throws ReflectiveOperationException {
        Object resource = BitwigSamplerSlices.component(device);
        Object sampler = invoke(invoke(resource, "getTarget"), "jUb");
        if (sampler == null) return true;
        if (!device.getClass().getClassLoader().loadClass("Jfh").isInstance(sampler)) return false;
        Object sample = invoke(sampler,"im2");
        if (sample == null) return true;
        String path = BitwigDrumPadSample.samplePath(sample);
        if (path == null) return false;
        result.put("sample_path", path);
        return true;
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, "sample_targets", message);
    }
}
