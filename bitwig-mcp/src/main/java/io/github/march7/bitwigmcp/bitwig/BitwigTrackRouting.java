package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.TrackRoutingChange;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.TrackRoutingChange.OPERATION;

final class BitwigTrackRouting {
    static Map<String, Object> change(BitwigArrangementReader reader, TrackRoutingChange request) {
        return reader.readProject(OPERATION, (project, note, group) -> {
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
            Object target = track(tracks, group, request.trackIndex());
            return BitwigArrangementReader.modifyProject(project, () -> {
                ClassLoader loader = project.getClass().getClassLoader();
                String api = "com.bitwig.extension.api.project.";
                return switch (request.action()) {
                    case TrackRoutingChange.Send send -> {
                        Object mixer = invoke(target, "mixer");
                        if (send.sendIndex() >= ((Number) invoke(mixer, "getSendCount")).intValue()) {
                            throw invalid("send_index is outside the track's send list");
                        }
                        Object sendModel = invoke(mixer, "getSend", new Class<?>[]{int.class}, send.sendIndex());
                        Object amount = invoke(sendModel, "getAmount");
                        Class<?> unit = loader.loadClass(api + "parameter.Unit");
                        Object db = unit.getField("DECIBEL").get(null);
                        invoke(amount, "setValue", new Class<?>[]{double.class, unit}, send.gainDb(), db);
                        yield Map.of("track_index", request.trackIndex(), "send_index", send.sendIndex(),
                            "gain_db", invoke(amount, "getValue", new Class<?>[]{unit}, db));
                    }
                    case TrackRoutingChange.Input input -> {
                        Object source = track(tracks, group, input.sourceTrack());
                        Object route = invoke(source, input.preFader() ? "preFader" : "postFader");
                        Object selector = invoke(target, "sourceSelector");
                        invoke(selector, "setSource", new Class<?>[]{loader.loadClass(api + "routing.Source")}, route);
                        if (!route.equals(invoke(selector, "getSource"))) {
                            throw invalid("Bitwig rejected this source route");
                        }
                        yield Map.of("track_index", request.trackIndex(), "source_track_index", input.sourceTrack(),
                            "pre_fader", input.preFader());
                    }
                    case TrackRoutingChange.Output output -> {
                        Object destination = track(tracks, group, output.destinationTrack());
                        Object route = invoke(destination, "audioDestination");
                        Object selector = invoke(target, "destinationSelector");
                        invoke(selector, "setDestination", new Class<?>[]{loader.loadClass(api + "routing.Destination")}, route);
                        if (!route.equals(invoke(selector, "getDestination"))) {
                            throw invalid("Bitwig rejected this destination route");
                        }
                        yield Map.of("track_index", request.trackIndex(), "destination_track_index", output.destinationTrack());
                    }
                };
            });
        });
    }

    private static Object track(List<Object> tracks, Class<?> group, int index) throws ReflectiveOperationException {
        if (index < 0 || index >= tracks.size()) {
            throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
        }
        if (group.isInstance(tracks.get(index))) {
            throw invalid("Use an arranger track inside the group");
        }
        return invoke(tracks.get(index), "asTrack");
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
