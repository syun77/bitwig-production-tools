package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.stream.Stream;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

public final class Polymer {
    public static final String ID = "8f58138b-03aa-4e9d-83bd-a038c99a4ed5";

    private Polymer() {}

    // Grid module controls are absent from the outer device's Yy1 paths.
    private static void addControls(Object device, ClassLoader loader, Map<String, BitwigNativeParameter> parameters)
            throws ReflectiveOperationException {
        var seen = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        parameters.values().forEach(p -> seen.add(p.atom()));
        Class<?> decimal = loader.loadClass("lZW");
        Class<?> toggle = loader.loadClass("uRE");
        Class<?> indexed = loader.loadClass("FSb");
        try (Stream<?> stream = (Stream<?>) invoke(invoke(device, "SoY"), "RXB")) {
            var pages = stream.toList();
            for (int page = 0; page < pages.size(); page++) {
                for (int slot = 0; slot < 8; slot++) {
                    Object control = invoke(pages.get(page), "frz", new Class<?>[]{int.class}, slot);
                    if (control == null) continue;
                    Object atom = invoke(control, "xFN");
                    if (atom == null || !seen.add(atom)) continue;
                    String label = (String) invoke(control, "Daj");
                    if (label.isEmpty()) label = String.valueOf(invoke(invoke(control, "gfE"), "get"));
                    String path = "REMOTE/" + page + "/" + slot + "/" + label;
                    var parameter = BitwigNativeParameter.fromAtom(atom, decimal, toggle);
                    if (parameter == null && indexed.isInstance(atom))
                        parameter = NativeDeviceParameters.indexedParameter(atom);
                    if (parameter != null) parameters.put(path, parameter);
                }
            }
        }
    }

    static final String OP = "polymer_patch";
    private static final String CORE = "com.bitwig.flt.document.core.master.device.";
    private static final Map<String,String> OSC = Map.of(
        "Scrawl","9c1aa872-f271-4bd6-9f0d-37157399569c",
        "Pulse","10c3be1f-ceb4-4bbc-bf35-af11285e58e0",
        "Union","df0a08cc-68b4-4fb2-a662-05cb09745e37",
        "Wavetable","19749bf6-0974-4356-9bce-6ab3b5a1af04",
        "Sine","ca05aebd-ecaf-4d57-b0f6-c04ce81674c4",
        "Swarm","faea6af4-72db-42c6-adac-0f74d8ebdbbf",
        "Sawtooth","4ae6d37a-5412-4691-aa8b-261e94e60c59",
        "Triangle","9ab5d37c-f1ae-47a0-b85d-0f5b7c4fdb90",
        "Phase-1","44da1c7d-5fef-4d7a-9b1c-739324a59a97");
    private static final Map<String,String> FILTER = Map.of(
        "Low-pass","9747205f-2450-42da-89be-200b149b967b",
        "Low-pass MG","a72eb152-884e-4bf0-bd22-d21e49fd3466",
        "Low-pass LD","85ca7753-049a-419a-bb37-d8c358b10932",
        "XP","6cccc56b-cd93-435d-bae0-4d10c35c387a",
        "SVF","2ddd3d4f-04b9-4ad5-a6f7-08e01df14c0f",
        "Comb","b84241c5-b8b7-403f-8422-8195cf6d3478");

    record Patch(List<Map<String,Object>> modules, Map<String,Object> sources,
                 Map<String,BitwigNativeParameter> parameters) {
        List<Map<String,Object>> routes() throws ReflectiveOperationException {
            var paths = new IdentityHashMap<Object,String>();
            parameters.forEach((path,p) -> paths.put(p.atom(),path));
            var routes = new ArrayList<Map<String,Object>>();
            for (var entry : sources.entrySet()) {
                for (Object route : asList(invoke(entry.getValue(),"fsT"))) {
                    String path = paths.get(invoke(invoke(route,"sKf"),"Pc"));
                    if (path != null) routes.add(Map.of("source",entry.getKey(),"target",path,
                        "amount",invoke(route,"acJ"),"enabled",invoke(route,"JnO")));
                }
            }
            return routes;
        }
    }

    static Patch read(Object device, ClassLoader loader, Map<String,BitwigNativeParameter> parameters)
            throws ReflectiveOperationException {
        addControls(device,loader,parameters);
        var paths = new IdentityHashMap<Object,String>();
        parameters.forEach((path,p) -> paths.put(p.atom(),path));
        var sources = new LinkedHashMap<String,Object>();
        var modules = new ArrayList<Map<String,Object>>();
        Class<?> source = loader.loadClass(CORE + "Nbf");
        Class<?> decimal = loader.loadClass("lZW");
        Class<?> toggle = loader.loadClass("uRE");
        Class<?> indexed = loader.loadClass("FSb");
        for (boolean mod : List.of(false,true)) {
            Object grid = invoke(device,mod ? "BcB" : "BQx");
            if (grid == null) continue;
            List<?> units = asList(invoke(grid,"RXB"));
            for (int i=0; i<units.size(); i++) {
                Object module = units.get(i);
                String name = String.valueOf(invoke(module,"B1k"));
                String prefix = (mod ? "MOD/" : "GRID/") + i + "/" + name;
                var controls = new LinkedHashMap<String,String>();
                try (Stream<?> stream = (Stream<?>) invoke(module,"TJI")) {
                    for (Object atom : stream.toList()) {
                        if (source.isInstance(atom)) {
                            sources.put(prefix + "/" + invoke(atom,"aA_"),atom);
                            continue;
                        }
                        String path = paths.get(atom);
                        if (path == null) {
                            var p = BitwigNativeParameter.fromAtom(atom,decimal,toggle);
                            if (p == null && indexed.isInstance(atom)) p = NativeDeviceParameters.indexedParameter(atom);
                            if (p == null) continue;
                            path = prefix + "/" + invoke(atom,"aA_");
                            parameters.put(path,p);
                            paths.put(atom,path);
                        }
                        controls.put(String.valueOf(invoke(atom,"aA_")),path);
                    }
                }
                var row = new LinkedHashMap<String,Object>();
                row.put("module",prefix);
                row.put("controls",controls);
                String id = invoke(invoke(module,"aMd"),"Daj").toString();
                if (!mod && OSC.containsValue(id)) row.put("choices",new TreeSet<>(OSC.keySet()));
                if (!mod && FILTER.containsValue(id)) row.put("choices",new TreeSet<>(FILTER.keySet()));
                if (OSC.get("Wavetable").equals(id)) {
                    Object atom = waveAtom(module,loader);
                    if (atom!=null) {
                        row.put("wavetable",waveInfo(atom));
                        for (var mode : WaveMode.values()) {
                            row.put(mode.action,mode.current(atom));
                            row.put(mode.action+"_choices",mode.choices);
                        }
                    }
                }
                modules.add(row);
            }
        }
        // FM-4 collects its own nested controls in Fm4Patch.
        if (ID.equals(invoke(device,"DkT").toString())) {
            for (var slot : BitwigNestedChains.singleSlots(device,loader)) {
                if (!"POST_FX".equals(slot.component())) continue;
                Object chain = invoke(slot.raw(),"Hcz");
                if (chain == null) continue;
                List<?> effects = asList(invoke(chain,"fsT"));
                for (int i=0; i<effects.size(); i++) {
                    Object effect = effects.get(i);
                    if (!loader.loadClass(CORE+"ahC").isInstance(effect)) continue;
                    String prefix = "FX/"+i+"/"+invoke(effect,"DkT");
                    var controls = new LinkedHashMap<String,String>();
                    for (var entry : NativeDeviceParameters.parameters(effect,loader).entrySet()) {
                        var parameter = entry.getValue();
                        String path = paths.computeIfAbsent(parameter.atom(), k -> prefix+"/"+entry.getKey());
                        parameters.putIfAbsent(path,parameter);
                        controls.put(entry.getKey(),path);
                    }
                    modules.add(Map.of("module",prefix,"name",invoke(effect,"aG_"),"controls",controls));
                }
            }
        }
        return new Patch(modules,sources,parameters);
    }

    static Map<String,Object> edit(BitwigArrangementReader reader, String projectName, int track, int index,
            String action, String source, String target, double amount) {
        if ("convert_to_grid".equals(action)) return convert(reader,projectName,track,index);
        return reader.readProject(OP,(project,noteType,group) -> {
            BitwigFm4.requireProject(project,projectName,OP);
            if ("grid_add_oscillator".equals(action))
                return addOscillator(project,device(project,group,track,index,POLY_GRID),source,target);
            Object device = device(project,group,track,index,ID);
            return editDevice(project,device,action,source,target,amount);
        });
    }

    static boolean isScrawl(Object unit) throws ReflectiveOperationException {
        return OSC.get("Scrawl").equals(moduleId(unit));
    }

    static Object child(Object project,Class<?> group,int track,int index,int layer) throws ReflectiveOperationException {
        Object parent=device(project,group,track,index,PhasePatch.LAYER);
        var loader=project.getClass().getClassLoader();
        var slots=asList(invoke(PhasePatch.layers(parent,loader),"JN"));
        if (layer<0 || layer>=slots.size()) throw invalid("No such instrument layer");
        Object chain=invoke(slots.get(layer),"Hcz");
        var devices=chain==null ? List.of() : asList(invoke(chain,"fsT"));
        if (devices.isEmpty() || !loader.loadClass(CORE+"ahC").isInstance(devices.getFirst())
                || !ID.equals(invoke(devices.getFirst(),"DkT").toString()))
            throw invalid("Expected Polymer first in the specified layer");
        return devices.getFirst();
    }

    static Map<String,Object> layer(BitwigArrangementReader reader,String projectName,int track,int index,int layer,
            String action,Map<String,?> values,String source,String target,double amount) {
        return reader.readProject("polymer_layer",(project,note,group)->{
            BitwigFm4.requireProject(project,projectName,"polymer_layer");
            Object child=child(project,group,track,index,layer);
            var loader=project.getClass().getClassLoader();
            Map<String,Object> result;
            if ("list".equals(action) || "set".equals(action)) {
                var params=NativeDeviceParameters.parameters(child,loader);
                var patch=read(child,loader,params);
                result=NativeDeviceParameters.apply(project,track,index,child,loader,params,patch,values,false,false);
            } else if ("modulator".equals(action)) {
                String uuid=switch(source) {
                    case "adsr" -> "fad02a39-b88e-48da-9c54-8413ae396264";
                    case "lfo" -> "ad947004-f1d3-40a1-bd15-3ec721ee7c65";
                    default -> throw invalid("Choose adsr or lfo");
                };
                result=PhasePatch.appendModulator(project,child,loader,uuid);
            } else {
                result=editDevice(project,child,action,source,target,amount);
            }
            var response=new LinkedHashMap<>(result);
            response.put("layer_index",layer);
            return response;
        });
    }

    private static Map<String,Object> editDevice(Object project,Object device,String action,String source,
            String target,double amount) throws ReflectiveOperationException {
        ClassLoader loader = project.getClass().getClassLoader();
        for (var mode : WaveMode.values()) {
            if (mode.action.equals(action)) {
                Object atom = selectedWave(device,source,loader);
                String value = mode.validate(target);
                if (!mode.current(atom).equals(value)) {
                    Class<?> type = loader.loadClass(mode.type);
                    Object choice = type.getMethod("valueOf",String.class).invoke(null,value.toUpperCase(Locale.ROOT));
                    modifyProject(project,() -> {
                        invoke(atom,"DkT",new Class<?>[]{type},choice);
                        return null;
                    });
                }
                if (!mode.current(atom).equals(value)) throw failed("Wavetable mode readback mismatch");
                return Map.of("module",source,action,value,"verified",true);
            }
        }
        if ("wavetable".equals(action)) return loadWave(project,device,source,target,loader);
        if ("swap".equals(action)) return swap(project,device,source,target,loader);
        if (!"route".equals(action)) throw invalid("Unknown action");
        var patch = read(device,loader,NativeDeviceParameters.parameters(device,loader));
        return route(project,loader,patch,source,target,amount);
    }

    static Map<String,Object> route(Object project, ClassLoader loader, Patch patch, String source,
            String target, double amount) throws ReflectiveOperationException {
        Object from = patch.sources.get(source);
        var to = patch.parameters.get(target);
        if (from == null || to == null || to.toggle() || to.labels()!=null || !Double.isFinite(amount)
                || (to.integer() && !target.matches("CONTENTS/NUMERATOR_[1-4]")) || target.startsWith("LAYER/")
                || Math.abs(amount) > (target.equals("CONTENTS/F1FREQ") ? 96 : PhaseStack.limit(target)>0 ? PhaseStack.limit(target) :
                    target.matches("CONTENTS/OP[1-4]_RATIO") ? to.maximum()-to.minimum() : 1))
            throw invalid("Use a listed source, decimal child target and valid depth");
        if (amount != 0) checkRoute(patch.modules,patch.routes(),source,target);
        if (NativeDeviceParameters.automated(to.atom())) throw invalid("Target has automation");
        Object existing = BitwigFm4Modulation.route(from,to.atom());
        if (amount != 0 || existing != null) {
            modifyProject(project,() -> {
                if (amount == 0) invoke(from,"DkT",new Class<?>[]{loader.loadClass("com.bitwig.flt.document.core.master.oS")},existing);
                else {
                    invoke(from,"DkT",new Class<?>[]{loader.loadClass("IJo"),double.class},to.atom(),amount);
                    if (existing!=null && !Boolean.TRUE.equals(invoke(existing,"JnO")))
                        invoke(existing,"DkT",new Class<?>[]{boolean.class},true);
                }
                return null;
            });
        }
        Object route = BitwigFm4Modulation.route(from,to.atom());
        if (amount == 0 ? route != null : route == null || !Boolean.TRUE.equals(invoke(route,"JnO"))
                || Math.abs(doubleValue(invoke(route,"acJ"))-amount)>1e-6) throw failed("Route readback mismatch");
        return Map.of("source",source,"target",target,"amount",amount,"verified",true);
    }

    // A modulator control can have a REMOTE path, so compare owners, not path prefixes.
    static void checkRoute(List<Map<String,Object>> modules, List<Map<String,Object>> routes,
            String source, String target) {
        var owners = new HashMap<Object,String>();
        for (var m : modules) {
            String owner = (String)m.get("module");
            for (Object path : ((Map<?,?>)m.get("controls")).values()) owners.put(path,owner);
        }
        String first = owners.get(target);
        if (first == null) return;
        var reached = new HashSet<String>();
        reached.add(first);
        boolean changed;
        do {
            changed = false;
            for (var route : routes) {
                String from = (String)route.get("source");
                String to = owners.get(route.get("target"));
                if (to != null && reached.contains(from.substring(0,from.lastIndexOf('/'))))
                    changed |= reached.add(to);
            }
        } while (changed);
        if (reached.contains(source.substring(0,source.lastIndexOf('/'))))
            throw invalid("Modulation feedback is not supported");
    }

    static Object device(Object project, Class<?> group, int track, int index, String expected)
            throws ReflectiveOperationException {
        var tracks = new ArrayList<Object>();
        collectArrangerTracks(invoke(project,"getTrackGroup"),group,tracks);
        if (track < 0 || track >= tracks.size()) throw invalid("No such track");
        var devices = asList(invoke(invoke(tracks.get(track),"deviceChain"),"getDevices"));
        if (index < 0 || index >= devices.size()) throw invalid("No such device");
        Object device = invoke(devices.get(index),"getTarget");
        ClassLoader loader = project.getClass().getClassLoader();
        if (!loader.loadClass(CORE+"ahC").isInstance(device) || expected!=null && !expected.equals(invoke(device,"DkT").toString()))
            throw invalid("Unexpected native device at target");
        return device;
    }

    private static Object waveAtom(Object module, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> type = loader.loadClass("XL1");
        try (Stream<?> atoms = (Stream<?>) invoke(module,"TJI")) {
            return atoms.filter(type::isInstance).findFirst().orElse(null);
        }
    }

    private static Map<String,Object> waveInfo(Object atom) throws ReflectiveOperationException {
        Object handle = invoke(atom,"yOu");
        if (handle==null || invoke(handle,"CX")==null) return Map.of();
        Object file = invoke(invoke(handle,"CX"),"gfE");
        if (file==null) return Map.of();
        return Map.of("file",Objects.toString(invoke(file,"xFN"),""),"frame_size",invoke(file,"x3Z"),
            "frames",invoke(file,"vfK"));
    }

    static File waveFile(String path) {
        File file = new File(path);
        String lower = file.getName().toLowerCase(Locale.ROOT);
        if (!file.isAbsolute() || !(lower.endsWith(".wt") || lower.endsWith(".wav")) ||
                !file.isFile() || file.length()==0 || file.length()>64*1024*1024)
            throw invalid("Use an absolute local .wt or wavetable .wav path up to 64 MiB");
        return file;
    }

    enum WaveMode {
        UNISON("unison_model","oJ","sKf","flat","pyramid","prime"),
        PHASE("phase_mode","rGw","rSO","diffused","original","aligned");

        final String action, type, getter;
        final List<String> choices;

        WaveMode(String action,String type,String getter,String... choices) {
            this.action=action;
            this.type=type;
            this.getter=getter;
            this.choices=List.of(choices);
        }

        String validate(String input) {
            String value=input.toLowerCase(Locale.ROOT);
            if (!choices.contains(value)) throw invalid("Choose "+action+" from "+choices);
            return value;
        }

        String current(Object atom) throws ReflectiveOperationException {
            return ((Enum<?>)invoke(atom,getter)).name().toLowerCase(Locale.ROOT);
        }
    }

    private static Object selectedWave(Object device,String source,ClassLoader loader)
            throws ReflectiveOperationException {
        var modules = asList(invoke(invoke(device,"BQx"),"RXB"));
        int i = 0;
        while (i<modules.size() && !source.equals("GRID/"+i+"/Wavetable")) i++;
        if (i==modules.size() || !OSC.get("Wavetable").equals(invoke(invoke(modules.get(i),"aMd"),"Daj").toString()))
            throw invalid("List first and select the Wavetable oscillator");
        Object atom = waveAtom(modules.get(i),loader);
        if (atom==null) throw invalid("Missing wavetable resource");
        return atom;
    }

    static Map<String,Object> loadWave(Object project,Object device,String source,String target,ClassLoader loader)
            throws ReflectiveOperationException {
        File file = waveFile(target);
        Object atom = selectedWave(device,source,loader);
        Class<?> path = loader.loadClass("com.bitwig.base.io.rkz");
        Class<?> wave = loader.loadClass("com.bitwig.flt.document.core.master.LzH");
        Object resource = wave.getMethod("DkT",path).invoke(null,path.getConstructor(File.class).newInstance(file));
        Object handle = loader.loadClass("czB").getMethod("DkT",wave).invoke(null,resource);
        modifyProject(project,() -> {
            invoke(atom,"DkT",new Class<?>[]{loader.loadClass("frA")},handle);
            return null;
        });
        var info = waveInfo(atom);
        if (!file.getPath().equals(info.get("file"))) throw failed("Inspect wavetable after file mismatch");
        return Map.of("module",source,"wavetable",info,"verified",true);
    }

    private static final String POLY_GRID = "a33bba66-8cd4-4f89-aee5-68bf67f70a54";

    private static Map<String,Object> convert(BitwigArrangementReader reader,String name,int track,int index) {
        Object document = reader.readProject(OP,(project,noteType,group) -> {
            BitwigFm4.requireProject(project,name,OP);
            Object device = device(project,group,track,index,ID);
            ClassLoader loader = project.getClass().getClassLoader();
            Class<?> menu = loader.loadClass("PID");
            var actions = new ArrayList<Runnable>();
            Object visitor = Proxy.newProxyInstance(loader,new Class<?>[]{menu},(proxy,method,args) -> {
                if ("addAction".equals(method.getName()) && "Poly Grid".equals(args[1])
                        && Boolean.TRUE.equals(loader.loadClass("FiK").getMethod("getBoolValue").invoke(args[2])))
                    actions.add((Runnable)args[3]);
                return null;
            });
            invoke(device,"DkT",new Class<?>[]{menu},visitor);
            if (actions.size()!=1) throw invalid("No unique enabled Convert to Poly Grid action");
            actions.getFirst().run();
            return invoke(project,"getTarget");
        });
        long deadline = System.nanoTime()+5_000_000_000L;
        do {
            boolean converted = reader.readProject(OP,(project,noteType,group) -> {
                BitwigFm4.requireProject(project,name,OP);
                if (document!=invoke(project,"getTarget")) throw invalid("Project switched");
                try { device(project,group,track,index,POLY_GRID); return true; }
                catch (BitwigApiException pending) { return false; }
            });
            if (converted) return Map.of("device_name","Poly Grid","device_index",index,"track_index",track,"verified",true);
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        } while (System.nanoTime()<deadline);
        throw failed("Conversion not verified. Inspect device_chain_list before retrying");
    }

    static UUID replacement(String currentId, String target) {
        var choices = OSC.containsValue(currentId) ? OSC : FILTER.containsValue(currentId) ? FILTER : Map.<String,String>of();
        if (!choices.containsKey(target)) throw invalid("Choose a compatible Polymer oscillator or filter");
        return UUID.fromString(choices.get(target));
    }

    private static final String MIXER = "839e96da-cda4-45ce-b5a1-e0a40a176968";

    static List<?> ports(Object module, String method) throws ReflectiveOperationException {
        try (Stream<?> stream = (Stream<?>)invoke(module,method)) {
            return stream.toList();
        }
    }

    private static String moduleId(Object module) throws ReflectiveOperationException {
        return invoke(invoke(module,"aMd"),"Daj").toString();
    }

    // Bitwig's Alt-insert operation keeps the current cable on one mixer input.
    private static Map<String,Object> addOscillator(Object project,Object device,String source,String target)
            throws ReflectiveOperationException {
        if (!"Sawtooth".equals(target)) throw invalid("Only Sawtooth is supported");
        Object grid = invoke(device,"BQx");
        var units = asList(invoke(grid,"RXB"));
        int i=0;
        while (i<units.size() && !source.equals("GRID/"+i+"/"+invoke(units.get(i),"B1k"))) i++;
        if (i==units.size() || !FILTER.containsValue(moduleId(units.get(i))))
            throw invalid("Use the filter module path from before conversion");
        Object filter=units.get(i);
        Object input=null;
        for (Object port : ports(filter,"OWB"))
            if ("IN".equals(invoke(port,"aA_"))) input=port;
        if (input==null || invoke(input,"GuS")==null) throw invalid("Expected a connected filter IN");
        Object previous=invoke(input,"GuS");
        for (Object unit : units)
            if (ports(unit,"zXc").contains(previous) && MIXER.equals(moduleId(unit)))
                throw invalid("Filter already receives a Mixer");
        var loader=project.getClass().getClassLoader();
        var type=loader.loadClass(CORE+"QGB");
        var factory=type.getMethod("MFM",UUID.class);
        Object osc=factory.invoke(null,UUID.fromString(OSC.get(target)));
        Object mixer=factory.invoke(null,UUID.fromString(MIXER));
        if (!OSC.get(target).equals(moduleId(osc)) || !MIXER.equals(moduleId(mixer)))
            throw invalid("Required modules unavailable");
        Object port=input;
        modifyProject(project,()->{
            invoke(grid,"DkT",new Class<?>[]{type,type,type,loader.loadClass(CORE+"vAl"),int.class,int.class},
                osc,mixer,filter,port,invoke(filter,"gDu"),invoke(filter,"Daj"));
            return null;
        });
        boolean original=false,added=false;
        var outputs=ports(osc,"zXc");
        for (Object in : ports(mixer,"OWB")) {
            Object cable=invoke(in,"GuS");
            original |= cable==previous;
            added |= cable!=null && outputs.contains(cable);
        }
        if (!original || !added || !ports(mixer,"zXc").contains(invoke(input,"GuS")))
            throw failed("Check Grid connections before retrying");
        var updated=asList(invoke(grid,"RXB"));
        return Map.of("oscillator","GRID/"+updated.indexOf(osc)+"/"+target,
            "mixer","GRID/"+updated.indexOf(mixer)+"/Mixer","filter",source,"verified",true);
    }

    private static Map<String,Object> swap(Object project,Object device,String source,String target,ClassLoader loader)
            throws ReflectiveOperationException {
        Object grid = invoke(device,"BQx");
        var modules = asList(invoke(grid,"RXB"));
        int i = 0;
        while (i < modules.size() && !source.equals("GRID/"+i+"/"+invoke(modules.get(i),"B1k"))) i++;
        if (i == modules.size()) throw invalid("Module changed. List Polymer again");
        Object old = modules.get(i);
        Object id = invoke(invoke(old,"aMd"),"Daj");
        UUID next = replacement(id.toString(),target);
        if (!next.equals(id)) {
            try (Stream<?> stream = (Stream<?>) invoke(old,"TJI")) {
                Class<?> parameter = loader.loadClass("IJo");
                for (Object atom : stream.toList())
                    if (parameter.isInstance(atom) && NativeDeviceParameters.automated(atom))
                        throw invalid("Module has automation");
            }
            Class<?> type = loader.loadClass(CORE+"QGB");
            Object module = type.getMethod("MFM",UUID.class).invoke(null,next);
            if (!next.equals(invoke(invoke(module,"aMd"),"Daj"))) throw invalid("Unavailable module");
            modifyProject(project,() -> {
                invoke(grid,"DkT",new Class<?>[]{type,type,boolean.class,loader.loadClass("com.bitwig.base.async.yef")},
                    old,module,true,null);
                return null;
            });
        }
        var updated = asList(invoke(grid,"RXB"));
        if (i>=updated.size() || !next.equals(invoke(invoke(updated.get(i),"aMd"),"Daj")))
            throw failed("Module readback mismatch. Inspect before retrying");
        return Map.of("module","GRID/"+i+"/"+target,"changed",!next.equals(id),"verified",true);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,message);
    }

    private static BitwigApiException failed(String message) {
        return new BitwigApiException(ErrorCode.OPERATION_FAILED,OP,message);
    }
}
