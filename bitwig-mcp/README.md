# Bitwig MCP

[MCP extension by March7-code, release 0.20.0](https://github.com/March7-code/Bitwig-mcp/releases/tag/0.20.0), with local MIDI and audio arranger features. The repository contains the source and Gradle build files. Local changes are maintained in `src/`.

## Build and install

With JDK 21 and the Gradle Wrapper, run from this directory:

```sh
./gradlew test bwextension
```

The extension is written to `build/extensions/BitwigMCP.bwextension`. Back up any existing `BitwigMCP.bwextension` before installing. Run `./gradlew installDevExtension` to build and install it in Bitwig's Extensions directory, then restart Bitwig. Enable **March7-code → Bitwig MCP Server** in Settings → Controllers. The default endpoint is `http://localhost:61169/mcp`.

## Arranger workflow

Positions are zero-based quarter-note beats. In 4/4, bar 44 starts at beat 172. Track indices use the arranger's depth-first order, including group rows.

1. Call `arrangement_split_audio_clip` with `track_index` and `split_beat` for each part boundary. The split must be inside one audio clip. Repeating at an existing audio boundary reports `changed: false`.
2. Call `arrangement_bounce_audio_in_place` with `track_index`, `start_beat`, and `end_beat`. These bounds must match one entire audio clip. A successful call returns `wav_path` for Bitwig's pre-FX bounce. A render timeout can leave a render in progress. Check the clip before retrying.
3. Transcribe the WAV with [NeuralNote CLI](../neuralnote-cli/README.md), using the project's BPM.
4. Call `arrangement_import_midi_notes` with `midi_path`, `track_index`, and `start_beat`. The MIDI path is absolute. Format 0 or 1 with PPQ timing is supported. The tool imports notes and rejects overlap with existing arranger clips. Verify the result using `arrangement_get_note_clips`.

The arranger tools use internal APIs from Bitwig Studio 6.2 Beta 3. Verify them on an expendable project after upgrading Bitwig.
