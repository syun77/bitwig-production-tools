package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiImport;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import io.github.march7.bitwigmcp.common.data.AudioExportRequest;
import io.github.march7.bitwigmcp.common.data.TranscriptionRequest;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.common.data.TranscriptionRequest.*;

public final class BitwigTranscription {
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private BitwigTranscription() {}

    public static Map<String,Object> run(BitwigArrangementReader reader, TranscriptionRequest request) {
        if (!BUSY.compareAndSet(false, true)) throw invalid("A transcription is already running");
        try {
            Path home = Path.of(System.getProperty("user.home"), ".bitwig-mcp");
            Path cli = home.resolve("neuralnote");
            if (!Files.isRegularFile(cli) || !Files.isExecutable(cli))
                throw invalid("Install or link the NeuralNote CLI at " + cli);
            Path root = Files.createDirectories(home.resolve("transcriptions"));
            return execute(reader, request, cli, root);
        } catch (IOException error) {
            throw failure(error.getMessage());
        } finally {
            BUSY.set(false);
        }
    }

    static Map<String,Object> execute(BitwigArrangementReader reader, TranscriptionRequest request,
            Path cli, Path root) throws IOException {
        Plan plan = reader.readProject(OPERATION, (project, note, group) -> inspect(project, group, request));
        Path job = Files.createTempDirectory(root, "take-");
        Path wav = job.resolve("source.wav");
        Path mid = job.resolve(request.clipName() + ".mid");
        BitwigAudioExport.render(reader, new AudioExportRequest(request.project(), false, wav,
            plan.start(), plan.end()), null, null, (project, note, group) -> {
                plan.check(inspect(project, group, request));
                return plan.source();
            });

        MidiNoteFile midi = transcribe(cli, wav, mid, request.instrument(), plan.bpm(), plan.length());
        var insert = new ArrangementMidiImport(mid, plan.destinationIndex(), plan.start(), null, plan.length());
        var result = reader.readProject(OPERATION, (project, note, group) -> {
            plan.check(inspect(project, group, request));
            return insertMidiNotes(project, group, insert, midi);
        });

        boolean verified;
        try {
            var query = new ArrangementNoteQuery(ArrangementNoteQuery.Detail.SUMMARY,
                plan.destinationIndex(), null, null, 1);
            verified = reader.readNoteClips(query).tracks().stream()
                .filter(track -> track.name().equals(request.destination()))
                .flatMap(track -> track.clips().stream())
                .anyMatch(clip -> request.clipName().equals(clip.name())
                    && Math.abs(clip.startBeats() - plan.start()) < 0.00001
                    && Math.abs(clip.durationBeats() - plan.length()) < 0.00001
                    && clip.contentNoteCount() == midi.notes().size());
        } catch (RuntimeException error) {
            throw failure("Clip inserted but readback failed. Inspect destination before retrying. MIDI: " + mid);
        }
        if (!verified) throw failure("Clip inserted but readback differed. Inspect destination before retrying. MIDI: " + mid);
        var response = new LinkedHashMap<>(result);
        response.put("verified", true);
        response.put("source_track", request.source());
        response.put("bpm", plan.bpm());
        response.put("instrument", request.instrument());
        response.put("wav_path", wav.toString());
        response.put("midi_path", mid.toString());
        return response;
    }

    // Model references are identity tokens only outside the document thread.
    record Plan(Object document, Object source, Object destination, int destinationIndex,
                double bpm, TimeSignatureInfo meter, double start, double end) {
        double length() { return end - start; }

        void check(Plan other) {
            if (document != other.document || source != other.source || destination != other.destination
                    || destinationIndex != other.destinationIndex || bpm != other.bpm || !meter.equals(other.meter))
                throw invalid("Project, tracks, tempo or meter changed. No MIDI inserted");
        }
    }

    static Plan inspect(Object project, Class<?> group, TranscriptionRequest request)
            throws ReflectiveOperationException {
        Object doc = invoke(project, "getTarget");
        if (!request.project().equals(invoke(doc, "wAo"))) throw invalid("Project name does not match");
        var tracks = new ArrayList<>();
        collectArrangerTracks(invoke(project, "getTrackGroup"), group, tracks);
        var names = new ArrayList<String>();
        for (Object track : tracks) names.add(String.valueOf(invoke(track, "getTitle")));
        int from = resolve(names, request.source());
        int to = resolve(names, request.destination());
        if (group.isInstance(tracks.get(to))) throw invalid("Destination cannot be a group");
        Object destination = invoke(tracks.get(to), "asTrack");
        String type = ((Enum<?>) invoke(destination, "getTrackType")).name();
        if (!type.equals("INSTRUMENT") && !type.equals("HYBRID"))
            throw invalid("Destination must be an instrument or hybrid track");

        return plan(request, doc, invoke(tracks.get(from), "getTarget"), invoke(tracks.get(to), "getTarget"),
            to, readTimeSignature(project), BitwigArrangementAudio.tempoBpm(project),
            asList(invoke(invoke(destination, "clipTimeline"), "getEvents")));
    }

    static Plan plan(TranscriptionRequest request, Object doc, Object source, Object destination, int to,
            TimeSignatureInfo meter, double bpm, List<?> clips) throws ReflectiveOperationException {
        double beats = 4.0 * meter.numerator() / meter.denominator();
        double start = (request.firstBar() - 1) * beats;
        double end = request.lastBar() * beats;
        if (!Double.isFinite(bpm) || bpm < 20 || bpm > 300) throw invalid("NeuralNote requires 20–300 BPM");
        if ((end - start) * 60 / bpm > 120) throw invalid("Select a range of at most 120 seconds");
        for (Object clip : clips) {
            double time = doubleValue(invoke(clip, "getTime"));
            if (time < end && time + doubleValue(invoke(clip, "getDuration")) > start)
                throw invalid("Destination overlaps an existing clip");
        }
        return new Plan(doc, source, destination,
            to, bpm, meter, start, end);
    }

    static int resolve(List<String> names, String name) {
        int index = names.indexOf(name);
        if (index < 0 || index != names.lastIndexOf(name))
            throw invalid("Expected exactly one arranger track named " + name);
        return index;
    }

    static MidiNoteFile transcribe(Path cli, Path wav, Path mid, String instrument,
            double bpm, double beats) throws IOException {
        try (var file = new RandomAccessFile(wav.toFile(), "r")) {
            var wave = PresetWavMeasurements.Wave.read(file);
            if (Math.abs((double) wave.frames() / wave.rate() - beats * 60 / bpm) > .005)
                throw invalid("Rendered duration differs from the requested bars. Check tempo changes");
        }
        Path log = mid.resolveSibling("neuralnote.log");
        Process child = new ProcessBuilder(cli.toString(), "transcribe", wav.toString(),
            "--bpm", Double.toString(bpm), "--instrument", instrument, "--output", mid.toString())
            .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!child.waitFor(10, TimeUnit.MINUTES)) throw failure("NeuralNote timeout. See " + log);
            if (child.exitValue() != 0) throw failure("NeuralNote failed. Check instrument and model: " + log);
            if (!Files.isRegularFile(mid)) throw failure("NeuralNote returned no notes. See " + log);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw failure("Transcription interrupted");
        } finally {
            if (child.isAlive()) child.destroyForcibly();
        }
        MidiNoteFile midi = MidiNoteFile.read(mid);
        if (beats < Math.nextDown(midi.durationBeats())) throw invalid("MIDI exceeds requested range");
        return midi;
    }

    private static BitwigApiException failure(String message) {
        return new BitwigApiException(ErrorCode.BITWIG_API_ERROR, OPERATION, message);
    }
}
