package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;
import java.util.stream.Stream;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;

final class ScrawlCurve {
    static final String OP = "polymer_curve";

    private static BitwigApiException invalid(String reason) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER,OP,reason);
    }

    static List<List<Double>> validate(List<?> rows) {
        if (rows.size()<2 || rows.size()>256) throw invalid("Supply 2 to 256 points");
        List<List<Double>> points=new ArrayList<>();
        double previous=-1;
        boolean jump=false;
        for (Object row:rows) {
            if (!(row instanceof List<?> pair) || (pair.size()!=2 && pair.size()!=3) ||
                !(pair.get(0) instanceof Number x) || !(pair.get(1) instanceof Number y))
                throw invalid("Expected [phase, amplitude] with optional bend");
            double bend=0;
            if (pair.size()==3) {
                if (!(pair.get(2) instanceof Number n) || !Double.isFinite(n.doubleValue()) || Math.abs(n.doubleValue())>1)
                    throw invalid("Bend must be in [-1,1]");
                bend=n.doubleValue();
            }
            double phase=x.doubleValue(), amplitude=y.doubleValue();
            if (!Double.isFinite(phase) || !Double.isFinite(amplitude) || phase<0 || phase>1 ||
                Math.abs(amplitude)>1 || phase<previous || (phase==previous && (jump || phase==0 || phase==1)))
                throw invalid("Order phases in [0,1], amplitude in [-1,1]. Two points may share an interior phase");
            jump=phase==previous;
            points.add(List.of(phase,amplitude,bend));
            previous=phase;
        }
        if (points.getFirst().getFirst()!=0) throw invalid("Start at phase 0");
        return points;
    }

    static Map<String,Object> run(BitwigArrangementReader reader,String projectName,int track,int device,
            Integer layer,String path,List<?> rows) {
        var points=rows==null ? null : validate(rows);
        return reader.readProject(OP,(project,note,group)->{
            BitwigFm4.requireProject(project,projectName,OP);
            ClassLoader loader=project.getClass().getClassLoader();
            Object synth=layer==null ? Polymer.device(project,group,track,device,Polymer.ID)
                : Polymer.child(project,group,track,device,layer);
            var units=asList(invoke(invoke(synth,"BQx"),"RXB"));
            for (int i=0;i<units.size();i++) {
                Object unit=units.get(i);
                if (!path.equals("GRID/"+i+"/"+invoke(unit,"B1k")) ||
                    !Polymer.isScrawl(unit)) continue;
                Class<?> curveType=loader.loadClass("CrA");
                try (Stream<?> stream=(Stream<?>)invoke(unit,"TJI")) {
                    for (Object atom:stream.toList())
                        if (curveType.isInstance(atom)) return apply(project,atom,path,points,loader);
                }
            }
            throw invalid("List the target and choose a Scrawl module");
        });
    }

    private static List<List<Double>> read(Object curve) throws ReflectiveOperationException {
        List<List<Double>> result=new ArrayList<>();
        for (Object p:asList(invoke(curve,"VbI")))
            result.add(List.of(doubleValue(invoke(p,"gDu")),2*doubleValue(invoke(p,"DkT"))-1,doubleValue(invoke(p,"gfE"))));
        return result;
    }

    private static Map<String,Object> apply(Object project,Object atom,String path,List<List<Double>> points,
            ClassLoader loader) throws ReflectiveOperationException {
        if (points!=null) {
            // Build detached data, then use the same change as Bitwig's curve paste.
            Object curve=invoke(invoke(atom,"xxZ"),"FU");
            invoke(curve,"hzB");
            var point=loader.loadClass("Ik");
            var make=point.getMethod("DkT",double.class,double.class,double.class);
            for (var p:points) {
                Object next=make.invoke(null,p.get(0),(p.get(1)+1)/2,p.get(2));
                invoke(curve,"DkT",new Class<?>[]{point},next);
            }
            verify(points,read(curve));
            modifyProject(project,()->{
                invoke(atom,"DkT",new Class<?>[]{loader.loadClass("QsY")},curve);
                return null;
            });
        }
        var actual=read(invoke(atom,"xxZ"));
        if (points!=null) verify(points,actual);
        return Map.of("module",path,"points",actual,"verified",points!=null);
    }

    private static void verify(List<List<Double>> expected,List<List<Double>> actual) {
        if (expected.size()!=actual.size()) throw invalid("Curve point count mismatch");
        for (int i=0;i<expected.size();i++)
            for (int j=0;j<3;j++)
                if (!(Math.abs(expected.get(i).get(j)-actual.get(i).get(j))<=1e-7))
                    throw invalid("Curve readback mismatch");
    }
}
