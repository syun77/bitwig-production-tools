package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.TrackAutomation;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.common.data.TrackAutomation.OPERATION;

final class BitwigTrackAutomation {
    static Map<String, Object> execute(BitwigArrangementReader reader, TrackAutomation request) {
        return access(reader,request,null);
    }

    static Map<String,Object> access(BitwigArrangementReader reader,TrackAutomation request,AutomationBatch batch) {
        return reader.readProject(OPERATION, (project, noteType, groupType) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
            if (request.track() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "No arranger track at that index");
            }
            Object track = tracks.get(request.track());
            ClassLoader loader = project.getClass().getClassLoader();
            Object atom;
            boolean discrete;
            if (request.deviceIndex() == null) {
                Object mixer = invoke(track, "mixer");
                String getter = switch (request.parameter()) {
                    case "volume" -> "getVolume";
                    case "mute" -> "getMute";
                    default -> "getPan";
                };
                atom = invoke(invoke(mixer, getter), "getTarget");
                discrete = getter.equals("getMute");
            } else {
                List<?> devices = asList(invoke(invoke(track, "deviceChain"), "getDevices"));
                if (request.deviceIndex() >= devices.size()) {
                    throw invalid("No main-chain device at that index");
                }
                Object device = invoke(devices.get(request.deviceIndex()), "getTarget");
                Class<?> decimal = loader.loadClass("lZW");
                Class<?> pluginParameter = loader.loadClass("com.bitwig.flt.document.core.master.device.VLT");
                Class<?> toggle = loader.loadClass("uRE");
                Class<?> indexed = loader.loadClass("FSb");
                boolean isPlugin = BitwigPluginParameters.isPlugin(loader, device);
                var extra = new java.util.LinkedHashMap<String,BitwigNativeParameter>();
                boolean listing = request.action().equals("list_parameters");
                String key = request.parameter();
                if ((listing || key.startsWith("REMOTE/") || key.startsWith("GRID/"))
                        && loader.loadClass("com.bitwig.flt.document.core.master.device.ahC").isInstance(device)
                        && Polymer.ID.equals(invoke(device, "DkT").toString())) {
                    var controls = NativeDeviceParameters.parameters(device, loader);
                    Polymer.read(device, loader, controls);
                    controls.forEach((path,p) -> {
                        if (path.startsWith("REMOTE/") || path.startsWith("GRID/")) extra.put(path,p);
                    });
                }
                if (listing) {
                    List<String> parameters = new ArrayList<>();
                    for (String path : (String[]) invoke(device, "Yy1")) {
                        Object parameter = invoke(device, "lmR", new Class<?>[]{String.class}, path);
                        if (decimal.isInstance(parameter) || pluginParameter.isInstance(parameter)
                                || toggle.isInstance(parameter) || indexed.isInstance(parameter)) {
                            parameters.add(path);
                        }
                    }
                    parameters.addAll(extra.keySet());
                    if (isPlugin) {
                        for (String path : BitwigPluginParameters.paths(device)) {
                            if (!parameters.contains(path) && pluginParameter.isInstance(BitwigPluginParameters.parameter(device, path))) {
                                parameters.add(path);
                            }
                        }
                    }
                    return Map.of("track_index", request.track(), "device_index", request.deviceIndex(),
                        "parameters", parameters);
                }
                atom = extra.containsKey(key) ? extra.get(key).atom()
                    : invoke(device, "lmR", new Class<?>[]{String.class}, key);
                if (atom == null && isPlugin) {
                    atom = BitwigPluginParameters.parameter(device, request.parameter());
                    if(atom==null && batch!=null) {
                        var scan=SynthParameters.readExternal(project,groupType,MixSession.text(batch.args(),"project_name"),
                            request.track(),request.deviceIndex(),OPERATION,null);
                        String path=scan.uniquePath(request.parameter());
                        if(path==null || Dens8Bridge.reserved(scan.raw().get(path).name()))
                            throw invalid("Missing, reserved or ambiguous parameter name");
                        atom=BitwigPluginParameters.parameter(device,path);
                    }
                }
                discrete = toggle.isInstance(atom) || indexed.isInstance(atom);
                if (!decimal.isInstance(atom) && !pluginParameter.isInstance(atom) && !discrete) {
                    throw invalid("Unknown automatable device parameter path");
                }
            }
            var lane = new Lane(atom, loader, discrete);
            if(batch!=null) return batch.perform(project,track,lane,request);
            if (!request.action().equals("list")) {
                modifyProject(project, () -> {
                    lane.edit(request, invoke(track, "getTarget"));
                    return null;
                });
            }
            return Map.of("track_index", request.track(), "parameter", request.parameter(), "points", lane.read(request));
        });
    }

    record Lane(Object atom, ClassLoader loader, boolean discrete) {
        private Object lane() throws ReflectiveOperationException {
            return invoke(atom, "xgN");
        }

        private Object points(Object lane) throws ReflectiveOperationException {
            return invoke(invoke(lane, "eGv"), "Vgr");
        }

        private List<?> events(Object points) throws ReflectiveOperationException {
            return asList(invoke(points, "MFM"));
        }

        double canonicalBeat(double beat) throws ReflectiveOperationException {
            return doubleValue(loader.loadClass("YO").getMethod("gfE", double.class).invoke(null, beat));
        }

        private Object at(Object points, double beat) throws ReflectiveOperationException {
            for (Object point : events(points)) {
                if (Math.abs(doubleValue(invoke(point, "jRZ")) - beat) <= 1e-7) {
                    return point;
                }
            }
            return null;
        }

        List<Map<String, Object>> read(TrackAutomation request) throws ReflectiveOperationException {
            return readPoints(request.action().equals("list") && request.beat() != null
                ? canonicalBeat(request.beat()) : null);
        }

        List<Map<String,Object>> readPoints(Double beat) throws ReflectiveOperationException {
            Object lane = lane();
            if (lane == null) return List.of();
            Object policy = policy(lane);
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object point : events(points(lane))) {
                double position = doubleValue(invoke(point, "jRZ"));
                if (beat == null || Math.abs(position - beat) <= 1e-7) {
                    result.add(Map.of("beat", position, "value", normalizedValue(policy, point),
                        "shape", discrete ? "hold" : ((Enum<?>) invoke(point, "gDu")).name().toLowerCase(java.util.Locale.ROOT),
                        "curvature", discrete ? 0.0 : doubleValue(invoke(point, "ep_"))));
                }
            }
            return result;
        }

        private Object policy(Object lane) throws ReflectiveOperationException {
            return invoke(invoke(lane, "jRZ"), "JN");
        }

        private double normalizedValue(Object policy, Object point) throws ReflectiveOperationException {
            return doubleValue(invoke(policy, "DkT", new Class<?>[]{loader.loadClass("qgG")}, point));
        }

        Object ensureLane(Object track) throws ReflectiveOperationException {
            Object current=lane();
            if(current!=null) return current;
            invoke(atom, "rLo");
            return invoke(track, "EsT", new Class<?>[]{loader.loadClass("PPv")}, atom);
        }

        void edit(TrackAutomation request, Object track) throws ReflectiveOperationException {
            if (discrete && ("linear".equals(request.shape()) || (request.curvature() != null && request.curvature() != 0))) {
                throw invalid("Discrete parameters support hold points without curvature");
            }
            Object lane = lane();
            Object points = lane == null ? null : points(lane);
            double source = canonicalBeat(request.beat());
            double destination = request.destinationBeat() == null ? source : canonicalBeat(request.destinationBeat());
            Object current = points == null ? null : at(points, source);
            boolean add = request.action().equals("add");
            if (add != (current == null)) {
                throw invalid(add ? "An automation point already exists at beat" : "No automation point at beat");
            }
            if (destination != source && points != null && at(points, destination) != null) {
                throw invalid("The destination already contains an automation point");
            }
            if (lane == null) {
                lane = ensureLane(track);
                points = points(lane);
                // The host can seed a new lane at beat zero.
                current = at(points, source);
            }
            Class<?> eventType = loader.loadClass("yse");
            if (request.action().equals("delete")) {
                invoke(points, "EsT", new Class<?>[]{eventType}, current);
                return;
            }
            Class<?> shapeType = loader.loadClass("xkV");
            Object shape = !discrete && request.shape() == null && current != null ? invoke(current, "gDu")
                : shapeType.getMethod("valueOf", String.class).invoke(null, (discrete || "hold".equals(request.shape())) ? "HOLD" : "LINEAR");
            double curvature = discrete ? 0 : request.curvature() == null
                ? current == null ? 0 : doubleValue(invoke(current, "ep_")) : request.curvature();
            Object policy = policy(lane);
            double value = request.value() == null ? normalizedValue(policy, current) : request.value();
            Object next = invoke(points, "DkT",
                new Class<?>[]{double.class, double.class, shapeType, double.class, loader.loadClass("GBN")},
                destination, value, shape, curvature, policy);
            if (current != null) {
                invoke(points, "EsT", new Class<?>[]{eventType}, current);
            }
            invoke(points, "gDu", new Class<?>[]{eventType}, next);
        }
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
