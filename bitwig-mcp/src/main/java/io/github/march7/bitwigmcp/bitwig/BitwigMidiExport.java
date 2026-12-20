package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.MidiExportRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.MidiExportRequest.OPERATION;

/** Reuses Bitwig's project and clip SMF serializers. */
final class BitwigMidiExport {
    static Map<String, Object> export(BitwigArrangementReader reader, MidiExportRequest request) {
        byte[] data = reader.readProject(OPERATION, (project, clipType, groupType) -> {
            ClassLoader loader = project.getClass().getClassLoader();
            Class<?> exporter = loader.loadClass("cSI");
            Class<?> midiType = loader.loadClass("kLv");
            Object midi;
            if (request.trackIndex() == null) {
                Object document = invoke(project, "getTarget");
                Class<?> formatType = loader.loadClass("tfD");
                Object format = formatType.getField("EsT").get(null);
                midi = midiType.getConstructor(formatType, int.class, int.class).newInstance(format, 960, 0);
                exporter.getMethod("DkT", loader.loadClass("com.bitwig.flt.document.core.master.DGJ"), midiType)
                    .invoke(null, document, midi);
            } else {
                List<Object> tracks = new ArrayList<>();
                collectArrangerTracks(invoke(project, "getTrackGroup"), groupType, tracks);
                if (request.trackIndex() >= tracks.size()) {
                    throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
                }
                Object track = invoke(tracks.get(request.trackIndex()), "asTrack");
                List<?> clips = asList(invoke(invoke(track, "clipTimeline"), "getEvents")).stream()
                    .filter(clipType::isInstance).toList();
                if (request.clipIndex() >= clips.size()) {
                    throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "Arranger note clip was not found");
                }
                midi = exporter.getMethod("DkT", loader.loadClass("hwt"))
                    .invoke(null, invoke(clips.get(request.clipIndex()), "getTarget"));
            }
            if (midi == null || asList(invoke(midi, "fab")).isEmpty()) {
                throw new BitwigApiException(ErrorCode.RESOURCE_UNAVAILABLE, OPERATION, "No MIDI data to export");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            invoke(midi, "DkT", new Class<?>[]{OutputStream.class}, buffer);
            return buffer.toByteArray();
        });

        try (OutputStream output = Files.newOutputStream(request.outputPath(), StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            output.write(data);
        } catch (IOException error) {
            throw new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, "Could not write the new MIDI file", error);
        }
        return Map.of("output_path", request.outputPath().toString(), "bytes", data.length,
            "scope", request.trackIndex() == null ? "project" : "clip");
    }
}
