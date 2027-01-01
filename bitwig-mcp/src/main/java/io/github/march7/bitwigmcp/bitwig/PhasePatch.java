package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;
import java.util.stream.Stream;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class PhasePatch {
    static final String POLYSYNTH = "a9ffacb5-33e9-4fc7-8621-b1af31e410ef";
    static final String PHASE = "252723bf-68a6-4ee6-81f8-95ba4d0fb467";
    static final String GRID = "a33bba66-8cd4-4f89-aee5-68bf67f70a54";
    static final String LAYER = "5024be2e-65d6-4d40-bbfe-8b2ea993c445";
    static final String CORE = "com.bitwig.flt.document.core.master.device.";
    static final Map<String,String> TYPES = Map.of(
        "Phase-1","44da1c7d-5fef-4d7a-9b1c-739324a59a97",
        "Wavetable","19749bf6-0974-4356-9bce-6ab3b5a1af04",
        "Attenuate","cfc56753-defc-4324-8a68-bf747ff45508",
        "Low-pass","9747205f-2450-42da-89be-200b149b967b",
        "XP","6cccc56b-cd93-435d-bae0-4d10c35c387a");

    static Object layers(Object parent,ClassLoader loader) throws ReflectiveOperationException {
        if (LAYER.equals(invoke(parent,"DkT").toString()))
            for (Object item : asList(invoke(invoke(parent,"Snn"),"Pc")))
                if (loader.loadClass(CORE+"cic").isInstance(item)) return item;
        throw invalid("Expected Instrument Layer");
    }

    static Object child(Object parent,ClassLoader loader,String id) throws ReflectiveOperationException {
        Object found = null;
        for (Object slot : asList(invoke(layers(parent,loader),"JN"))) {
            Object chain = invoke(slot,"Hcz");
            if (chain==null) continue;
            var devices = asList(invoke(chain,"fsT"));
            if (devices.isEmpty()) continue;
            Object first=devices.getFirst();
            if (loader.loadClass(CORE+"ahC").isInstance(first) && id.equals(invoke(first,"DkT").toString())) {
                if (found!=null) throw invalid("Multiple matching layers");
                found=first;
            }
        }
        if (found==null) throw invalid("Missing instrument in layer");
        return found;
    }

    static Map<String,Object> execute(BitwigArrangementReader reader,String op,String projectName,int track,
            int index,String action,Map<String,?> values,String source,String target,double amount) {
        return reader.readProject(op,(project,note,group)->{
            try {
                BitwigFm4.requireProject(project,projectName,op);
                var loader=project.getClass().getClassLoader();
                boolean grid="grid_patch".equals(op);
                String id=grid?GRID:PHASE;
                Object parent=Polymer.device(project,group,track,index,null);
                if ("polysynth_patch".equals(op)) {
                    if (!POLYSYNTH.equals(invoke(parent,"DkT").toString()))
                        throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,op,"Expected Polysynth");
                    return Fm4Patch.apply(project,parent,projectName,track,index,action,values,source,target,amount,op,null);
                }
                boolean layered=LAYER.equals(invoke(parent,"DkT").toString());
                if ("layer".equals(action)) {
                    Object model=layers(parent,loader);
                    int size=asList(invoke(model,"JN")).size();
                    if (!Integer.toString(size).equals(target) || size>=16) throw invalid("Expected next layer index");
                    Class<?> type=loader.loadClass(CORE+"TjD");
                    modifyProject(project,()->{
                        Object slot=type.getMethod("gNc").invoke(null);
                        invoke(model,"DkT",new Class<?>[]{type,int.class},slot,size);
                        return null;
                    });
                    if (asList(invoke(model,"JN")).size()!=size+1) throw invalid("Check layer creation");
                    return Map.of("verified",true,"component","LAYER/"+size);
                }
                Object device=layered?child(parent,loader,id):parent;
                if (!id.equals(invoke(device,"DkT").toString())) throw invalid("Unexpected instrument");
                if ("audio_rate".equals(action)) {
                    if (!layered || grid || !"Poly Grid".equals(source)) throw invalid("Use sibling Poly Grid");
                    Object oscillator=child(parent,loader,GRID);
                    Object selector=selectors(device,loader).get(target);
                    if (selector==null) throw invalid("Select an Audio Rate module path");
                    Object output=invoke(oscillator,"aUU");
                    if (output==null) throw invalid("No Poly Grid audio output");
                    if (selected(selector,loader)!=output) {
                        modifyProject(project,()->{
                            invoke(selector,"DkT",new Class<?>[]{loader.loadClass("ufA")},output);
                            return null;
                        });
                    }
                    if (selected(selector,loader)!=output) throw invalid("Inspect Audio Rate input");
                    return Map.of("verified",true,"source",source,"target",target);
                }
                if ("modulator".equals(action)) {
                    if (!Set.of("audio_rate","macro","adsr","random","stack_spread").contains(source) || !"append".equals(target))
                        throw invalid("Use stack_spread, audio_rate, random, macro or adsr and target append");
                    String uuid=switch(source) {
                        case "audio_rate" -> "8c3b21c1-8e3b-4b5a-89ca-d9c781bdb368";
                        case "random" -> "bf29a7b0-91dc-4851-8a94-c63f358f3cda";
                        case "stack_spread" -> "4b995d35-bd32-4891-b6db-9789a3295537";
                        case "macro" -> "fe2f9584-cc26-4aef-bb4c-c52299b5b77e";
                        default -> "fad02a39-b88e-48da-9c54-8413ae396264";
                    };
                    return appendModulator(project,device,loader,uuid);
                }
                if (grid && "add".equals(action)) return add(project,device,source,target,loader);
                if (grid && "connect".equals(action)) return connect(project,device,source,target,loader);
                if (grid && "wavetable".equals(action)) return Polymer.loadWave(project,device,source,target,loader);
                if (!Set.of("list","preview","set","route","mode","stack","polyphony").contains(action))
                    throw invalid("Unsupported action for this instrument");
                return Fm4Patch.apply(project,device,projectName,track,index,action,values,source,target,amount,op,layered?parent:null);
            } catch (BitwigApiException e) {
                throw new BitwigApiException(e.getErrorCode(),op,e.getMessage(),e);
            }
        });
    }

    private static Map<String,Object> selectors(Object device,ClassLoader loader) throws ReflectiveOperationException {
        var result=new LinkedHashMap<String,Object>();
        var rack=invoke(device,"BcB");
        if (rack==null) return result;
        var mods=asList(invoke(rack,"RXB"));
        for (int i=0;i<mods.size();i++) {
            Object m=mods.get(i);
            if (!"8c3b21c1-8e3b-4b5a-89ca-d9c781bdb368".equals(invoke(invoke(m,"aMd"),"Daj").toString())) continue;
            try(Stream<?> stream=(Stream<?>)invoke(m,"TJI")) {
                for(Object atom:stream.toList()) if (loader.loadClass("qzB").isInstance(atom))
                    result.put("MOD/"+i+"/"+invoke(m,"B1k"),invoke(atom,"xMX"));
            }
        }
        return result;
    }

    private static Object selected(Object selector,ClassLoader loader) throws ReflectiveOperationException {
        Object bus=invoke(selector,"QXe");
        if (!loader.loadClass("RlF").isInstance(bus)) return null;
        Object ref=invoke(bus,"pFC");
        return ref==null?null:invoke(ref,"rkv");
    }

    static void extend(Object device,ClassLoader loader,Polymer.Patch patch,Object container) throws ReflectiveOperationException {
        boolean polysynth = POLYSYNTH.equals(invoke(device,"DkT").toString());
        if (polysynth || PHASE.equals(invoke(device,"DkT").toString())) {
            try (Stream<?> atoms=(Stream<?>)invoke(device,"TJI")) {
                for(Object atom:atoms.toList()) {
                    if (!loader.loadClass("xWX").isInstance(atom)) continue;
                    String key=(String)invoke(atom,"aA_");
                    if (!key.matches(polysynth ? "OSC[12]_UNISON_VOICES" : "(NUMERATOR_|DENOMINATOR_|FORMANT)[1-4]")) continue;
                    Object def=invoke(atom,"UML");
                    patch.parameters().put("CONTENTS/"+key,new BitwigNativeParameter(atom,false,
                        doubleValue(invoke(def,"QXe")),doubleValue(invoke(def,"sKf")),null,true));
                }
            }
        }
        if (GRID.equals(invoke(device,"DkT").toString())) {
            var units=asList(invoke(invoke(device,"BQx"),"RXB"));
            for(int i=0;i<units.size();i++) {
                Object m=units.get(i);
                var row=patch.modules().get(i);
                row.remove("choices");
                var controls=new LinkedHashMap<Object,Object>((Map<?,?>)row.get("controls"));
                try(Stream<?> atoms=(Stream<?>)invoke(m,"TJI")) {
                    for(Object atom:atoms.toList()) {
                        if(!loader.loadClass("xWX").isInstance(atom)) continue;
                        String key=(String)invoke(atom,"aA_");
                        String path=row.get("module")+"/"+key;
                        Object def=invoke(atom,"UML");
                        patch.parameters().put(path,new BitwigNativeParameter(atom,false,
                            doubleValue(invoke(def,"QXe")),doubleValue(invoke(def,"sKf")),null,true));
                        controls.put(key,path);
                    }
                }
                row.put("controls",controls);
            }
        }
        if (container!=null) {
            var outer=Polymer.read(container,loader,NativeDeviceParameters.parameters(container,loader));
            outer.sources().forEach((k,v)->patch.sources().put("LAYER/"+k,v));
            for (var module:outer.modules()) {
                var controls=new LinkedHashMap<String,String>();
                for (var e:((Map<?,?>)module.get("controls")).entrySet()) {
                    String key="LAYER/"+e.getValue();
                    controls.put(e.getKey().toString(),key);
                    patch.parameters().put(key,outer.parameters().get(e.getValue()));
                }
                patch.modules().add(Map.of("module","LAYER/"+module.get("module"),"controls",controls));
            }
        }
    }

    static void describe(Object device,ClassLoader loader,Map<String,Object> result,Object container) throws ReflectiveOperationException {
        if (GRID.equals(invoke(device,"DkT").toString())) result.put("ports",ports(device).description());
        var audio=new LinkedHashMap<String,Object>();
        for(var e:selectors(device,loader).entrySet()) {
            Object src=selected(e.getValue(),loader);
            String name="unassigned or other";
            if (src!=null && loader.loadClass("ucJ").isInstance(src)) {
                Object instrument=invoke(src,"htE");
                if (instrument!=null && loader.loadClass(CORE+"ahC").isInstance(instrument)
                        && GRID.equals(invoke(instrument,"DkT").toString())) name="Poly Grid";
            }
            audio.put(e.getKey(),name);
        }
        result.put("audio_inputs",audio);
    }

    record Ports(Map<String,Object> inputs,Map<String,Object> outputs,Map<String,Object> description) {}

    static Ports ports(Object device) throws ReflectiveOperationException {
        var inputs=new LinkedHashMap<String,Object>();
        var outputs=new LinkedHashMap<String,Object>();
        var names=new IdentityHashMap<Object,String>();
        var units=asList(invoke(invoke(device,"BQx"),"RXB"));
        var positions=new LinkedHashMap<String,Object>();
        for(int i=0;i<units.size();i++) {
            var m=units.get(i);
            String prefix="GRID/"+i+"/"+invoke(m,"B1k");
            positions.put(prefix,List.of(invoke(m,"gDu"),invoke(m,"Daj")));
            for (var port : Polymer.ports(m,"OWB")) inputs.put(prefix+"/in/"+invoke(port,"aA_"),port);
            for (var port : Polymer.ports(m,"zXc")) {
                String key=prefix+"/out/"+invoke(port,"aA_");
                outputs.put(key,port);
                names.put(port,key);
            }
        }
        var cables=new LinkedHashMap<String,String>();
        for (var in : inputs.entrySet()) {
            Object from=invoke(in.getValue(),"GuS");
            if (from!=null) cables.put(in.getKey(),names.getOrDefault(from,"external"));
        }
        return new Ports(inputs,outputs,Map.of("inputs",inputs.keySet(),"outputs",outputs.keySet(),
            "positions",positions,"cables",cables,"available",TYPES.keySet()));
    }

    static Map<String,Object> add(Object project,Object device,String type,String xy,ClassLoader loader)
            throws ReflectiveOperationException {
        if (!TYPES.containsKey(type)||!xy.matches("[0-9]{1,2},[0-9]{1,2}")) throw invalid("Specify a listed type and x,y");
        int x=Integer.parseInt(xy.split(",")[0]),y=Integer.parseInt(xy.split(",")[1]);
        Object grid=invoke(device,"BQx");
        for (var m:asList(invoke(grid,"RXB")))
            if (doubleValue(invoke(m,"gDu"))==x && doubleValue(invoke(m,"Daj"))==y) throw invalid("Occupied position");
        Class<?> cls=loader.loadClass(CORE+"QGB");
        Object m=cls.getMethod("MFM",UUID.class).invoke(null,UUID.fromString(TYPES.get(type)));
        if (m==null || !TYPES.get(type).equals(invoke(invoke(m,"aMd"),"Daj").toString())) throw invalid("Missing module");
        modifyProject(project,()->{
            invoke(m,"FvL",new Class<?>[]{int.class},x);
            invoke(m,"kvM",new Class<?>[]{int.class},y);
            invoke(grid,"gDu",new Class<?>[]{loader.loadClass(CORE+"G3A")},m);
            return null;
        });
        int index=asList(invoke(grid,"RXB")).indexOf(m);
        if(index<0) throw invalid("Check module insertion");
        return Map.of("verified",true,"module","GRID/"+index+"/"+invoke(m,"B1k"));
    }

    static Map<String,Object> connect(Object project,Object device,String source,String target,ClassLoader loader)
            throws ReflectiveOperationException {
        var p=ports(device);
        Object from=p.outputs.get(source), to=p.inputs.get(target);
        if(from==null||to==null) throw invalid("Use a listed output and input");
        Map<String,Set<String>> edges=new HashMap<>();
        for(var in:p.inputs.entrySet()) {
            if (in.getKey().equals(target)) continue;
            Object port=invoke(in.getValue(),"GuS");
            for(var out:p.outputs.entrySet()) if (out.getValue()==port)
                edges.computeIfAbsent(out.getKey().split("/")[1],k->new HashSet<>()).add(in.getKey().split("/")[1]);
        }
        if (reaches(edges,target.split("/")[1],source.split("/")[1],new HashSet<>())) throw invalid("Grid feedback");
        if(invoke(to,"GuS")!=from) modifyProject(project,()->{
            invoke(to,"EsT",new Class<?>[]{loader.loadClass(CORE+"gME")},from);
            return null;
        });
        if(invoke(to,"GuS")!=from) throw invalid("Cable mismatch");
        return Map.of("verified",true,"source",source,"target",target);
    }

    static boolean reaches(Map<String,Set<String>> edges,String start,String end,Set<String> seen) {
        if(start.equals(end)) return true;
        if(!seen.add(start)) return false;
        for(String next:edges.getOrDefault(start,Set.of())) if(reaches(edges,next,end,seen)) return true;
        return false;
    }

    static Map<String,Object> appendModulator(Object project,Object device,ClassLoader loader,String uuid)
            throws ReflectiveOperationException {
        Object rack=invoke(device,"BcB");
        Object m=loader.loadClass(CORE+"dYH").getMethod("MFM",UUID.class).invoke(null,UUID.fromString(uuid));
        if (m==null) throw invalid("Missing modulator");
        int x=0;
        while(x<32 && invoke(rack,"gfE",new Class<?>[]{int.class,int.class},x,0)!=null) x++;
        if (x>=32) throw invalid("No free slot");
        int column=x;
        modifyProject(project,()->{
            invoke(m,"FvL",new Class<?>[]{int.class},column);
            invoke(m,"kvM",new Class<?>[]{int.class},0);
            invoke(rack,"gDu",new Class<?>[]{loader.loadClass(CORE+"G3A")},m);
            return null;
        });
        int pos=asList(invoke(rack,"RXB")).indexOf(m);
        if(pos<0) throw invalid("Check modulator");
        return Map.of("verified",true,"module","MOD/"+pos+"/"+invoke(m,"B1k"));
    }

    static BitwigApiException invalid(String reason) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,"phase4_patch",reason);
    }
}
