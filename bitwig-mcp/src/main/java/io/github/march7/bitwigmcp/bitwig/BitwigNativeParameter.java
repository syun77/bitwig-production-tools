package io.github.march7.bitwigmcp.bitwig;

import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

record BitwigNativeParameter(Object atom, boolean toggle, double minimum, double maximum, Map<Integer, String> labels, boolean integer) {
    BitwigNativeParameter(Object atom, boolean toggle, double min, double max, Map<Integer,String> labels) {
        this(atom,toggle,min,max,labels,false);
    }
    BitwigNativeParameter(Object atom, boolean toggle, double minimum, double maximum) {
        this(atom, toggle, minimum, maximum, null);
    }

    boolean accepts(double value) {
        return Double.isFinite(value) && value >= minimum && value <= maximum
            && (labels == null || (value == Math.rint(value) && labels.containsKey((int) value)))
            && (!integer || value == Math.rint(value))
            && (!toggle || value == 0 || value == 1);
    }

    double value() throws ReflectiveOperationException {
        if (integer) return doubleValue(invoke(atom,"xcC"));
        if (labels != null) return doubleValue(invoke(atom, "Daj"));
        Object raw = invoke(atom, "acJ");
        return toggle ? (Boolean.TRUE.equals(raw) ? 1 : 0) : doubleValue(raw);
    }

    void set(double value, Class<?> editSourceType, Object editSource) throws ReflectiveOperationException {
        if (value == value()) return;
        if (integer) {
            invoke(atom,"EsT",new Class<?>[]{int.class,int.class,atom.getClass().getClassLoader().loadClass("dOl")},
                (int)value(),(int)value,null);
        } else if (labels != null) {
            invoke(atom, "PxU", new Class<?>[]{int.class}, (int) value);
        } else if (toggle) {
            invoke(atom, "gfE", new Class<?>[]{boolean.class}, value == 1);
        } else {
            invoke(atom, "DkT", new Class<?>[]{double.class, editSourceType}, value, editSource);
        }
    }

    Map<String, Object> snapshot(String path) throws ReflectiveOperationException {
        if (labels != null) return Map.of("parameter", path, "type", "indexed", "value", value(),
            "minimum", minimum, "maximum", maximum, "labels", labels, "display_value", invoke(atom, "Zab"));
        return Map.of("parameter", path, "type", integer ? "integer" : toggle ? "toggle" : "decimal", "value", value(),
            "minimum", minimum, "maximum", maximum, "display_value", invoke(atom, "Zab"));
    }

    static Map<String, BitwigNativeParameter> read(Object device, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> decimalType = loader.loadClass("lZW");
        Class<?> toggleType = loader.loadClass("uRE");
        Map<String, BitwigNativeParameter> parameters = new LinkedHashMap<>();
        for (String path : (String[]) invoke(device, "Yy1")) {
            Object atom = invoke(device, "lmR", new Class<?>[]{String.class}, path);
            var parameter = fromAtom(atom, decimalType, toggleType);
            if (parameter != null) parameters.put(path, parameter);
        }
        return parameters;
    }

    static BitwigNativeParameter fromAtom(Object atom, Class<?> decimalType, Class<?> toggleType)
            throws ReflectiveOperationException {
        if (decimalType.isInstance(atom)) {
            Object definition = invoke(atom, "qNx");
            return new BitwigNativeParameter(atom, false,
                doubleValue(invoke(definition, "CX")), doubleValue(invoke(definition, "JnO")));
        } else if (toggleType.isInstance(atom)) {
            return new BitwigNativeParameter(atom, true, 0, 1);
        }
        return null;
    }
}
