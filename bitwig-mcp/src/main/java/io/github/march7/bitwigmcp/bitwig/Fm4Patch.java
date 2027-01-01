package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;
import java.util.stream.Stream;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class Fm4Patch {
    private static final String OP = "fm4_patch";
    private static final String CORE = "com.bitwig.flt.document.core.master.device.";

    static Map<String,Object> execute(BitwigArrangementReader reader, String projectName, int track,
            int index, String action, Map<String,?> values, String source, String target, double amount) {
        return reader.readProject(OP, (project, noteType, group) -> {
            try {
                return apply(project,BitwigFm4.device(project,group,track,index,OP),projectName,track,index,action,values,source,target,amount,OP,null);
            } catch (BitwigApiException error) {
                // Keep errors from shared parameter and routing code attached to the caller.
                if (OP.equals(error.getOperation())) throw error;
                throw new BitwigApiException(error.getErrorCode(),OP,error.getMessage(),error);
            }
        });
    }

    static Map<String,Object> apply(Object project, Object device, String projectName, int track,
            int index, String action, Map<String,?> values, String source, String target, double amount, String operation,Object container)
            throws ReflectiveOperationException {
        BitwigFm4.requireProject(project, projectName, operation);
        if (OP.equals(operation) && !"7a0a94df-3aa4-4bb5-8e24-2511999871ad".equals(invoke(device,"DkT").toString()))
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,"Expected FM-4");
        ClassLoader loader = project.getClass().getClassLoader();
        Object voices = invoke(device,"NEz");
        if ("stack".equals(action) || "polyphony".equals(action)) {
            boolean stack = "stack".equals(action);
            String get = stack ? "acJ" : "wAo";
            String set = stack ? "yAl" : "VbI";
            if (amount < 1 || amount > (stack ? 16 : 64) || amount != Math.rint(amount))
                throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,"Voice count out of range");
            if (doubleValue(invoke(voices,get)) != amount) {
                modifyProject(project, () -> {
                    invoke(voices,set,new Class<?>[]{int.class},(int)amount);
                    return null;
                });
            }
            if (doubleValue(invoke(voices,get)) != amount)
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED,OP,"Voice count readback mismatch");
            return Map.of(stack ? "voices" : "polyphony",(int)amount,"verified",true);
        }
        var parameters = NativeDeviceParameters.parameters(device,loader);
        var patch = Polymer.read(device,loader,parameters);
        Object grid = invoke(device,"BcB");
        List<?> mods = grid == null ? List.of() : asList(invoke(grid,"RXB"));
        for (int i=0; i<mods.size(); i++) {
            Object mod = mods.get(i);
            String name = "MOD/"+i+"/"+invoke(mod,"B1k");
            if (!Boolean.TRUE.equals(invoke(mod,"frz"))) continue;
            if ("mode".equals(action) && name.equals(source)) {
                boolean poly = amount == 1;
                if (!Boolean.valueOf(poly).equals(invoke(mod,"im2"))) {
                    modifyProject(project, () -> {
                        invoke(mod,"kvM",new Class<?>[]{boolean.class},poly);
                        return null;
                    });
                }
                if (!Boolean.valueOf(poly).equals(invoke(mod,"im2")))
                    throw new BitwigApiException(ErrorCode.OPERATION_FAILED,OP,"Poly mode mismatch");
                return Map.of("module",name,"polyphonic",poly,"verified",true);
            }
            for (var module : patch.modules())
                if (name.equals(module.get("module"))) module.put("polyphonic",invoke(mod,"im2"));
        }
        if ("mode".equals(action))
            throw new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,"Choose a module with polyphonic support");
        patch.sources().put("VOICE/STACK_SPREAD",invoke(voices,"Vgr"));
        try (Stream<?> stream = (Stream<?>)invoke(device,"TJI")) {
            for (Object atom : stream.toList()) {
                if (loader.loadClass(CORE+"Nbf").isInstance(atom))
                    patch.sources().put("CONTENTS/"+invoke(atom,"aA_"),atom);
            }
        }
        for (var slot : BitwigNestedChains.singleSlots(device,loader)) {
            String group = switch (slot.component()) {
                case "FX", "POST_FX", "EFFECT_CHAIN" -> "FX";
                case "NOTE_FX", "PRE_FX" -> "NOTE_FX";
                default -> null;
            };
            if (group == null) continue;
            Object chain = invoke(slot.raw(),"Hcz");
            if (chain == null) continue;
            List<?> fx = asList(invoke(chain,"fsT"));
            for (int i=0; i<fx.size(); i++) {
                Object child = fx.get(i);
                if (!loader.loadClass(CORE+"ahC").isInstance(child)) continue;
                String prefix = group+"/"+i+"/"+invoke(child,"DkT")+"/";
                NativeDeviceParameters.parameters(child,loader).forEach((k,v)->parameters.put(prefix+k,v));
                patch.modules().add(Map.of("module",prefix+invoke(child,"aG_"),"controls",Map.of()));
            }
        }
        if (!OP.equals(operation)) PhasePatch.extend(device,loader,patch,container);
        if ("route".equals(action)) return Polymer.route(project,loader,patch,source,target,amount);
        var result = NativeDeviceParameters.apply(project,track,index,device,loader,parameters,patch,values,false,"preview".equals(action));
        if (!OP.equals(operation) && !"polysynth_patch".equals(operation) && "list".equals(action)) PhasePatch.describe(device,loader,result,container);
        result.put("polyphony",invoke(voices,"wAo"));
        result.put("voices",invoke(voices,"acJ"));
        return result;
    }
}
