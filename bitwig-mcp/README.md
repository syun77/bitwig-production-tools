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

Use `arrangement_get_cue_markers` to read section names and beats. Use `arrangement_get_audio_clips` to read audio clip bounds and source paths, optionally filtered by `track_index`.

1. Call `arrangement_split_audio_clip` with `track_index` and `split_beat` for each part boundary. The split must be inside one audio clip. Repeating at an existing audio boundary reports `changed: false`.
2. Call `arrangement_bounce_audio_in_place` with `track_index`, `start_beat`, and `end_beat`. These bounds must match one entire audio clip. A successful call returns `wav_path` for Bitwig's pre-FX bounce. A render timeout can leave a render in progress. Check the clip before retrying.
3. Transcribe the WAV with [NeuralNote CLI](../neuralnote-cli/README.md), using the project's BPM.
4. Call `arrangement_import_midi_notes` with `midi_path`, `track_index`, and `start_beat`. The MIDI path is absolute. Format 0 or 1 with PPQ timing is supported. The tool imports notes and rejects overlap by default. Supply `replace_clip_name` to replace only the matching note clip on that track and start beat. A shorter import retains the old clip span. Overlap with any other clip is rejected. Verify the result using `arrangement_get_note_clips`.

The arranger tools use internal APIs from Bitwig Studio 6.2 Beta 3. Verify them on an expendable project after upgrading Bitwig.

## Save a project

Call `project_snapshot` to get the active project's name, then call
`project_save` with `{"project_name":"My Project"}`. Bitwig invokes Save
only when the name matches the active project. The response field
`save_requested` confirms the invocation. A project's first save can open
Bitwig's save dialog.

## Undo and redo

Call `project_undo` or `project_redo` with `{"project_name":"My Project"}` to apply one history action. These operations affect Bitwig’s shared project history, including edits made in the GUI. A project with no corresponding history entry returns `changed: false`.
