import XCTest
@testable import Companion

final class RollEditorTests: XCTestCase {
  private func fixture(_ empty: Bool = false) -> Fields {
    let notes: [Fields] = empty ? [] : [
      ["note_index": 1, "channel": 2, "content_beat": 0.125, "duration_beats": 0.5,
       "midi_note": 60, "velocity": 0.75],
      ["note_index": 0, "channel": 2, "content_beat": 1, "duration_beats": 1,
       "midi_note": 60, "velocity": 0.65]]
    let item: Fields = ["index": 4, "start_beat": 16, "duration_beats": 4, "notes": notes,
      "content_note_count": notes.count]
    let row: Fields = ["index": 3, "name": "Keys", "clips": [item]]
    return ["document": "abc", "excluded": 0, "unmatched": 0, "truncated": false,
      "tracks": [row], "edit_revision": "rev", "edit_target": "event", "edit_track": 3, "edit_clip": 4]
  }

  func testCurveAndTargets() async throws {
    var data = fixture()
    let row = (data["tracks"] as! [Fields])[0]
    var other = row
    other["index"] = 5
    data["tracks"] = [row, other]
    data["edit_options"] = [3, 5].map { i -> Fields in
      ["edit_track": i, "edit_clip": 4, "edit_target": "target-\(i)",
       "edit_revision": "rev-\(i)", "edit_expression": true]
    }
    let options = try EditorClip.choices(data)
    XCTAssertEqual(options.map(\.track), [3, 5])
    XCTAssertFalse(EditorClip.matches(data, revision: "rev"))
    XCTAssertTrue(EditorClip.matches(data, revision: "rev-5"))
    var curve = try await RollCurve.read(options[1], index: 1, kind: .pan) { tool, args in
      XCTAssertEqual(tool, "arrangement_event_expression")
      XCTAssertEqual(args["expected_revision"] as? String, "rev-5")
      XCTAssertNil(args["points"])
      return ["event_index": 1, "track_index": 5, "expression": "pan", "points": [Fields](), "curve_revision": "v"]
    }
    XCTAssertNil(curve.replacement)
    curve.place(x: 1.1, y: -0.1, width: 368)
    curve.place(x: 0, y: 1, width: 368)
    curve.place(x: 0, y: 0.5, width: 368)
    XCTAssertEqual(curve.points, [.init(beat: 0, value: 0), .init(beat: 0.5, value: 100)])
    XCTAssertEqual(curve.replacement?["expected_curve"] as? String, "v")
    curve.place(x: 0.99, y: 0, width: 368, erase: true)
    XCTAssertEqual(curve.points.count, 1)
    curve.points.append(.init(beat: 1, value: 0))
    XCTAssertNil(curve.replacement)
  }

  func testEmptyClipAndBounds() throws {
    let clip = try EditorClip(fixture(true))
    XCTAssertEqual(clip.position(at: 19 * 960), 3)
    XCTAssertEqual(clip.followOrigin(beat: 1, origin: 0, width: 2), 0)
    XCTAssertEqual(clip.followOrigin(beat: 2, origin: 0, width: 2), 1.76, accuracy: 1e-8)
    XCTAssertEqual(clip.followOrigin(beat: 3.9, origin: 0, width: 2), 2)
    XCTAssertEqual(clip.followOrigin(beat: 0, origin: 2, width: 2), 0)
    XCTAssertNil(clip.position(at: 20 * 960))
    var n = EditorNote(index: nil, beat: 3.75, length: 0.25, key: 127, channel: 0)
    let args = try XCTUnwrap(clip.edit(n))
    XCTAssertEqual(args["action"] as? String, "add")
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    XCTAssertEqual((args["note"] as? Fields)?["content_beat"] as? Double, 3.75)
    XCTAssertNil(clip.edit(n, delete: true))
    n.length += 0.1
    XCTAssertNil(clip.edit(n))
  }

  func testSortedNotesUseOriginalIndexAndMinimalPatch() throws {
    let clip = try EditorClip(fixture())
    var n = clip.notes[0]
    XCTAssertNil(clip.edit(n))
    XCTAssertEqual(clip.edit(n, delete: true)?["note_index"] as? Int, 1)
    n.length = 0.875
    let args = try XCTUnwrap(clip.edit(n))
    XCTAssertEqual(args["note_index"] as? Int, 1)
    XCTAssertEqual(args["note"] as? [String: Double], ["duration_beats": 0.875])
    n.length = 1
    XCTAssertNil(clip.edit(n))
    n.key = 61
    XCTAssertTrue(clip.valid(n))
  }

  func testFailClosedAndSnap() throws {
    for field in ["edit_revision", "edit_target", "edit_track", "edit_clip"] {
      var data = fixture()
      data.removeValue(forKey: field)
      XCTAssertThrowsError(try EditorClip(data))
    }
    var data = fixture()
    data["unmatched"] = 1
    XCTAssertThrowsError(try EditorClip(data))
    XCTAssertEqual(RollSnap.sixteenth.snap(-0.21), -0.25)
    XCTAssertEqual(RollSnap.triplet.snap(0.65), 2.0 / 3, accuracy: 1e-8)
  }
}

extension RollEditorTests {
  func testGroupMoveAndCopy() throws {
    let clip = try EditorClip(fixture())
    var moved = clip.notes
    for i in moved.indices { moved[i].beat += 1 }
    let args = try XCTUnwrap(clip.request(RollChanges(notes: moved)))
    XCTAssertEqual(args["action"] as? String, "batch")
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1, 0])
    XCTAssertNil(clip.request(RollChanges(notes: moved, copying: true)))
    for i in moved.indices { moved[i].key += 1 }
    let copy = try XCTUnwrap(clip.request(RollChanges(notes: moved, copying: true)))
    XCTAssertEqual((copy["edits"] as? [Fields])?.compactMap { $0["action"] as? String }, ["copy", "copy"])
  }

  func testVelocitySelectionAndErase() throws {
    let clip = try EditorClip(fixture())
    let change = RollChanges(notes: [clip.notes[0].adjusted(velocity: 1.5)], retained: Set(clip.notes.map(\.location)))
    XCTAssertEqual(clip.request(change)?["note"] as? [String: Double], ["velocity": 1])
    XCTAssertEqual(change.selection(in: clip), [0, 1])
    let deletes = try XCTUnwrap(clip.request(RollChanges(deleted: [1, 0]))?["edits"] as? [Fields])
    XCTAssertEqual(deletes.compactMap { $0["note_index"] as? Int }, [0, 1])
    let diagonal = CGPoint(x: 10, y: 10)
    XCTAssertTrue(RollStroke.crosses(CGRect(x: 4, y: 4, width: 2, height: 2), from: .zero, to: diagonal))
    XCTAssertFalse(RollStroke.crosses(CGRect(x: 1, y: 8, width: 2, height: 2), from: .zero, to: diagonal))
  }

  func testBrushInterpolatesAndRepaints() {
    var brush = RollBrush(snap: .free)
    brush.paint(beat: 0, key: 60, length: 0.875)
    brush.paint(beat: 1, key: 63, length: 0.875)
    XCTAssertEqual(brush.cells[1]?.key, 61)
    XCTAssertEqual(brush.cells[3]?.length, 0.125)
    brush.paint(beat: 0, key: 66, length: 0.875)
    XCTAssertEqual(brush.cells.count, 4)
    XCTAssertEqual(brush.cells[1]?.key, 65)
  }
}

extension RollEditorTests {
  func testLoopCoordinatesAndBounds() throws {
    var data = fixture(true)
    var tracks = data["tracks"] as! [Fields]
    var clips = tracks[0]["clips"] as! [Fields]
    clips[0]["loop"] = ["start_beat": 2, "duration_beats": 1]
    clips[0]["content_start_beat"] = 2
    tracks[0]["clips"] = clips
    data["tracks"] = tracks
    XCTAssertThrowsError(try EditorClip(data))
    data["edit_loop_start"] = 2.0
    data["edit_loop_length"] = 1.0
    let clip = try EditorClip(data)
    XCTAssertTrue(clip.looping)
    XCTAssertNil(clip.position(at: 16 * 960 - 1))
    XCTAssertEqual(clip.position(at: 16 * 960), 0)
    XCTAssertEqual(clip.position(at: 17 * 960), 0)
    XCTAssertEqual(clip.position(at: 19 * 960 + 480), 0.5)
    XCTAssertNil(clip.position(at: 20 * 960))
    XCTAssertEqual(clip.length, 1)
    var note = EditorNote(index: nil, beat: 0.75, length: 0.25, key: 60, channel: 0)
    let patch = try XCTUnwrap(clip.edit(note)?["note"] as? Fields)
    XCTAssertEqual(patch["content_beat"] as? Double, 2.75)
    note.length += 0.125
    XCTAssertNil(clip.edit(note))
    data["edit_loop_start"] = 1.0
    XCTAssertThrowsError(try EditorClip(data))
  }

  func testGhostAlignmentsAndIdentity() throws {
    let target = try EditorClip(fixture())
    let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: fixture()))
    let original = try selection.rows()[0]
    XCTAssertFalse(RollGhost(document: "doc", contentRef: nil, row: original).available(for: target))
    let track = ClipSelection.Track(index: 7, name: "Reference", clips: [])
    let row = RollClip(track: track, clips: [original], end: 24000)
    let ghost = RollGhost(document: target.document, contentRef: nil, row: row)
    XCTAssertTrue(ghost.available(for: target))
    XCTAssertEqual(ghost.offset(for: target, absolute: true), -16)
    XCTAssertEqual(ghost.offset(for: target, absolute: false), 0)
    XCTAssertFalse(RollGhost(document: "other", contentRef: nil, row: row).available(for: target))
  }

  @MainActor func testRollKnobsDoNotWrite() {
    let model = RollEditor()
    model.turn(3, 2)
    model.turn(4, -1)
    model.turn(5, 60)
    model.turn(6, 1)
    model.turn(7, -12)
    XCTAssertEqual(model.zoom, 112)
    XCTAssertEqual(model.snap, .eighth)
    XCTAssertEqual(model.inputVelocity, 127)
    XCTAssertEqual(model.lastLength, 1)
    XCTAssertEqual(model.ghostOpacity, 0)
    model.dragging = true
    model.turn(5, -10)
    XCTAssertEqual(model.inputVelocity, 127)
    XCTAssertFalse(model.busy)
  }
}

extension RollEditorTests {
  func testSplitAndLeftTrim() throws {
    let clip = try EditorClip(fixture())
    let note = clip.notes[0]
    let pieces = note.split(at: 0.375)
    XCTAssertEqual(pieces.count, 2)
    XCTAssertEqual(pieces[0].end, pieces[1].beat)
    XCTAssertEqual(pieces[1].end, note.end)
    let request = try XCTUnwrap(clip.request(RollChanges(notes: pieces)))
    let edits = try XCTUnwrap(request["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["action"] as? String }, ["update", "copy"])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1, 1])
    XCTAssertTrue(note.split(at: note.end).isEmpty)
    XCTAssertEqual(note.trimmedLeft(by: 0.25).end, note.end)
    XCTAssertNil(clip.edit(note.trimmedLeft(by: -1)))
    XCTAssertNil(clip.edit(note.trimmedLeft(by: note.length)))
  }

  func testMutePasteAndMovementBounds() throws {
    let clip = try EditorClip(fixture())
    var note = clip.notes[1]
    note.muted = true
    XCTAssertEqual(clip.edit(note)?["note"] as? [String: Bool], ["muted": true])
    XCTAssertNil(clip.edit(note.shifted(by: 0, semitones: 68)))
    XCTAssertNil(clip.edit(note.shifted(by: 3)))
    let pasted = EditorNote(index: nil, beat: 2, length: 1, key: 61, channel: 2,
      muted: true, velocity: 0.7, releaseVelocity: 0.4)
    let patch = try XCTUnwrap(clip.edit(pasted)?["note"] as? Fields)
    XCTAssertEqual(patch["release_velocity"] as? Double, 0.4)
    XCTAssertEqual(patch["muted"] as? Bool, true)
    XCTAssertEqual(patch["channel"] as? Int, 2)
  }
}

extension RollEditorTests {
  func testPhraseTransforms() throws {
    let clip = try EditorClip(fixture())
    var chord = clip.notes[0]
    chord.key = 67
    let input = [clip.notes[0], chord, clip.notes[1]]
    func apply(_ tool: RollTransform) -> [EditorNote] {
      RollSettings(tool: tool).transform(input, snap: .sixteenth)
    }
    XCTAssertEqual(apply(.legato).map(\.length), [0.875, 0.875, 1])
    XCTAssertEqual(apply(.quantize).map(\.beat), [0.25, 0.25, 1])
    XCTAssertEqual(apply(.invert).map(\.key), [67, 60, 67])
    XCTAssertEqual(apply(.reverse).map(\.beat), [1.5, 1.5, 0.125])
    XCTAssertEqual(apply(.stretch).map(\.beat), [0.125, 0.125, 0.5625])
    XCTAssertEqual(apply(.stretch).map(\.length), [0.25, 0.25, 0.5])
    var options = RollSettings(tool: .stretch, scaleLengths: false)
    XCTAssertEqual(options.transform(input, snap: .free).map(\.length), input.map(\.length))
    options = RollSettings(tool: .quantize, strength: 0.5)
    XCTAssertEqual(options.transform(input, snap: .sixteenth)[0].beat, 0.1875)
  }

  func testChopBatchAndBounds() throws {
    let clip = try EditorClip(fixture())
    let preview = RollPreview(clip: clip, selected: [1], settings: .init(tool: .chop, divisions: 3), snap: .free)
    XCTAssertNil(preview.issue)
    XCTAssertEqual(preview.change.notes.count, 3)
    XCTAssertEqual(preview.change.notes.last!.end, clip.notes[0].end, accuracy: 1e-8)
    let edits = try XCTUnwrap(clip.request(preview.change)?["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["action"] as? String }, ["update", "copy", "copy"])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1, 1, 1])
    for options in [RollSettings(tool: .stretch, factor: 4),
                    RollSettings(tool: .stretch, factor: 0.25, scaleLengths: false),
                    RollSettings(tool: .chop, divisions: 33)] {
      XCTAssertTrue(RollPreview(clip: clip, selected: [0,1], settings: options, snap: .free).issue != nil)
    }
  }
}

extension RollEditorTests {
  func testStrum() throws {
    let base = try EditorClip(fixture()).notes[0]
    let notes = [base.shifted(by: 0, semitones: 7), base, base.shifted(by: 1)]
    var settings = RollSettings(tool: .strum, interval: 60)
    let up = settings.transform(notes, snap: .free)
    XCTAssertEqual(up.map(\.beat), [0.1875, 0.125, 1.125])
    XCTAssertEqual(up.map(\.end), notes.map(\.end))
    settings.descending = true
    settings.keepEnds = false
    let down = settings.transform(notes, snap: .free)
    XCTAssertEqual(down.map(\.beat), [0.125, 0.1875, 1.125])
    XCTAssertEqual(down.map(\.length), notes.map(\.length))
  }

  func testHumanize() throws {
    let notes = (0..<8).map { EditorNote(index: $0, beat: Double($0) / 2, length: 0.5, key: 60, channel: 0) }
    var settings = RollSettings(tool: .humanize, seed: 12)
    let result = settings.transform(notes, snap: .free, limit: 4)
    XCTAssertEqual(result, settings.transform(notes, snap: .free, limit: 4))
    XCTAssertTrue(result[0].beat >= 0 && result[7].end <= 4)
    for (a, b) in zip(result, result.dropFirst()) { XCTAssertTrue(a.end <= b.beat + 1e-6) }
    settings.velocityVariation = 0
    let fixed = settings.transform(notes, snap: .free, limit: 4)
    XCTAssertEqual(fixed.map(\.beat), result.map(\.beat))
    XCTAssertEqual(fixed.map(\.length), result.map(\.length))
    XCTAssertEqual(fixed.map(\.velocity), notes.map(\.velocity))
    settings.seed = 13
    XCTAssertFalse(fixed == settings.transform(notes, snap: .free, limit: 4))
    settings.timing = 0
    settings.lengthVariation = 0
    XCTAssertEqual(notes, settings.transform(notes, snap: .free, limit: 4))
  }

  func testLevelAndDuration() throws {
    let clip = try EditorClip(fixture())
    let flat = RollSettings(tool: .velocity, spread: 0).transform(clip.notes, snap: .free)
    XCTAssertEqual(flat[0].velocity, 0.7, accuracy: 1e-8)
    XCTAssertEqual(flat[1].velocity, 0.7, accuracy: 1e-8)
    let loud = RollSettings(tool: .velocity, velocityOffset: 127).transform(clip.notes, snap: .free)
    XCTAssertEqual(loud.map(\.velocity), [1, 1])
    let length = RollSettings(tool: .duration, durationPercent: 50, durationOffset: 120)
    let short = length.transform(clip.notes, snap: .free)
    XCTAssertEqual(short.map(\.length), [0.375, 0.625])
    XCTAssertEqual(short.map(\.beat), clip.notes.map(\.beat))
    for offset in [-480, 480] {
      let settings = RollSettings(tool: .duration, durationPercent: 100, durationOffset: offset)
      XCTAssertTrue(RollPreview(clip: clip, selected: [1], settings: settings, snap: .free).issue != nil)
    }
  }
}

extension RollEditorTests {
  func testStampAndScale() throws {
    let scale = try XCTUnwrap(CompareScale(snapshot: ["global_scale": ["root_note":"C","scale_type":"Major"]]))
    XCTAssertEqual(scale.nearest(61), 60)
    XCTAssertEqual(RollStamp.triad.keys(root: 62, scale: scale), [62,65,69])
    XCTAssertEqual(RollStamp.seventh.keys(root: 71, scale: scale), [71,74,77,81])
    XCTAssertEqual(RollStamp.add9.keys(root: 60, scale: nil), [60,64,67,74])
    XCTAssertTrue(RollStamp.triad.keys(root: 60, scale: nil).isEmpty)
    var brush = RollBrush(snap: .sixteenth, scale: scale)
    brush.paint(beat: 0, key: 60, length: 4)
    brush.paint(beat: 1, key: 64, length: 4)
    XCTAssertTrue(brush.cells.values.allSatisfy { scale.contains($0.key) })
    let clip = try EditorClip(fixture(true))
    let high = RollStamp.major.keys(root: 125, scale: nil).map {
      EditorNote(index: nil, beat: 0, length: 1, key: $0, channel: 0)
    }
    XCTAssertNil(clip.request(RollChanges(notes: high)))
  }

  func testVoicingAndAnalysis() throws {
    let notes = [60,64,67].map { EditorNote(index: nil, beat: 0, length: 1, key: $0, channel: 0) }
    let up = RollSettings(tool: .voicing).transform(notes, snap: .free)
    XCTAssertEqual(up.map(\.key), [72,64,67])
    XCTAssertEqual(CompareChords(editorNotes: up, mode: .simultaneous).name(at: 0), "C/E")
    XCTAssertEqual(RollSettings(tool: .voicing, inversions: -1).voiced(up), notes)
    var muted = notes
    muted[0].muted = true
    XCTAssertNil(CompareChords(editorNotes: muted, mode: .beat).name(at: 0))
    let scale = try XCTUnwrap(CompareScale(snapshot: ["global_scale": ["root_note":"D","scale_type":"Major"]]))
    let snapped = RollSettings(tool: .scaleSnap, scale: scale).transform(notes, snap: .free)
    XCTAssertEqual(snapped.map(\.key), [59,64,67])
  }
}

extension RollEditorTests {
  func testRangeAndScrub() throws {
    let clip = try EditorClip(fixture())
    XCTAssertEqual(clip.timeRange(1.9, 0.24, snap: .sixteenth), 0.25..<2)
    XCTAssertEqual(clip.timeRange(-1, 50, snap: .quarter), 0..<4)
    XCTAssertNil(clip.timeRange(1.01, 1.02, snap: .sixteenth))
    XCTAssertEqual(clip.scrub(at: 0.125, near: 65)?.index, 1)
    XCTAssertNil(clip.scrub(at: 0.625, near: 60))
    XCTAssertEqual(clip.scrub(at: 1, near: 60)?.index, 0)
  }

  @MainActor func testLoopRejectsRecordingAndStaleSelection() async throws {
    let clip = try EditorClip(fixture())
    for recording in [true, false] {
      var calls = [String]()
      do {
        _ = try await RollLoop.perform(clip: clip, selection: 0..<1, restoring: nil) { name, _ in
          calls.append(name)
          if name == "project_snapshot" {
            return ["project_name":"Test","transport":["recording":recording,"playing":false,
              "loop_start_beat":0.0,"loop_duration_beats":4.0,"loop_active":false]]
          }
          return ["document":clip.document,"edit_revision":"other"]
        }
        XCTFail("Unsafe loop operation")
      } catch is MCPFailure {}
      XCTAssertEqual(calls, recording ? ["project_snapshot"] : ["project_snapshot","arrangement_selected_note_clips"])
    }
  }
}

extension RollEditorTests {
  @MainActor func testLoopPreservesExternalChanges() async throws {
    let clip = try EditorClip(fixture())
    let prior = RollLoop(document: clip.document, range: 16..<18, original: 0..<8, wasEnabled: false)
    var writes = 0
    do {
      _ = try await RollLoop.perform(clip: clip, selection: nil, restoring: prior) { name, _ in
        if name == "project_snapshot" {
          return ["project_name":"Test","transport":["recording":false,"playing":true,
            "loop_start_beat":16.0,"loop_duration_beats":3.0,"loop_active":true]]
        }
        if name != "arrangement_selected_note_clips" { writes += 1 }
        return ["document":clip.document,"edit_revision":clip.revision]
      }
      XCTFail("External loop overwritten")
    } catch RollLoop.Conflict.changed {}
    XCTAssertEqual(writes, 0)
  }
}

extension RollEditorTests {
  func testArpeggioPatterns() throws {
    let chord = [67, 60, 64].enumerated().map { i, key in
      EditorNote(index: i, beat: 0.125, length: 2, key: key, channel: i,
        muted: i == 1, velocity: 0.4, releaseVelocity: 0.25)
    }
    var settings = RollSettings(tool: .arpeggio, gate: 100)
    for (direction, expected) in [
      (ArpDirection.up, [60,64,67,60,64,67]), (.down, [67,64,60,67,64,60]),
      (.upDown, [60,64,67,64,60,64]), (.downUp, [67,64,60,64,67,64])
    ] {
      settings.direction = direction
      let notes = settings.transform(chord, snap: .triplet)
      XCTAssertEqual(notes.map(\.key), expected)
      XCTAssertEqual(notes.last!.end, 2.125, accuracy: 1e-8)
      XCTAssertEqual(notes.compactMap(\.index).count, 3)
      XCTAssertEqual(notes.compactMap(\.copyFrom).count, 3)
      for note in notes {
        XCTAssertEqual(note.channel, note.index ?? note.copyFrom!)
        XCTAssertEqual(note.muted, note.key == 60)
        XCTAssertEqual(note.releaseVelocity, 0.25)
        XCTAssertEqual(note.velocity, 0.4)
      }
    }
    settings.direction = .up
    settings.octaves = 2
    settings.gate = 50
    let notes = settings.transform(chord, snap: .free)
    XCTAssertEqual(notes.map(\.key), [60,64,67,72,76,79,60,64])
    XCTAssertEqual(notes[3].length, 0.125)
    let next = EditorNote(index: 3, beat: 0.925, length: 0.5, key: 61, channel: 0)
    let phrase = settings.transform(chord + [next], snap: .sixteenth)
    XCTAssertEqual(phrase[3].end, next.beat, accuracy: 1e-8)
    XCTAssertEqual(phrase[4].key, 61)
    let openChord = [chord[1], chord[0].shifted(by: 0, semitones: 12)]
    let ascending = settings.transform(openChord, snap: .eighth)
    XCTAssertEqual(ascending.map(\.key), [60,72,79,91])
    var long = next
    long.length = 32768
    XCTAssertTrue(settings.transform([long], snap: .thirtySecond).isEmpty)
  }

  func testArpeggioBatchGuards() throws {
    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    notes[1]["content_beat"] = 0.125
    notes[1]["duration_beats"] = 0.5
    notes[1]["midi_note"] = 72
    item["notes"] = notes
    row["clips"] = [item]
    data["tracks"] = [row]
    let clip = try EditorClip(data)
    func preview(_ snap: RollSnap, selected: Set<Int> = [0,1]) -> RollPreview {
      RollPreview(clip: clip, selected: selected, settings: .init(tool: .arpeggio, octaves: 2), snap: snap)
    }
    XCTAssertTrue(preview(.quarter).issue != nil)
    XCTAssertTrue(preview(.sixteenth, selected: [1]).issue != nil)
    let result = preview(.thirtySecond)
    XCTAssertNil(result.issue)
    XCTAssertTrue(result.change.selectResult)
    let args = try XCTUnwrap(clip.request(result.change))
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    XCTAssertEqual(args["action"] as? String, "batch")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["action"] as? String }, ["update","update","copy","copy"])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1,0,1,0])
  }
}

extension RollEditorTests {
  func testSwingTiming() throws {
    let base = EditorNote(index: 0, beat: 0, length: 0.25, key: 60, channel: 1,
      muted: true, velocity: 0.4, releaseVelocity: 0.3)
    let phrase = [base, base.shifted(by: 0.25), base.shifted(by: 0.25, semitones: 4)]
    var settings = RollSettings(tool: .swing, swing: 60)
    let swung = settings.transform(phrase, snap: .sixteenth)
    XCTAssertEqual(swung[0].end, 0.3, accuracy: 1e-9)
    XCTAssertEqual(swung[1].beat, swung[0].end)
    XCTAssertEqual(swung[1].end, 0.5, accuracy: 1e-9)
    XCTAssertEqual(swung[2].beat, swung[1].beat)
    XCTAssertEqual(swung[1].channel, 1)
    XCTAssertTrue(swung[1].muted)
    XCTAssertEqual(swung[1].velocity, 0.4)
    XCTAssertEqual(swung[1].releaseVelocity, 0.3)
    XCTAssertEqual(settings.transform(phrase, snap: .free), swung)
    settings.swing = 50
    XCTAssertEqual(settings.transform(phrase, snap: .sixteenth), phrase)
    settings.swing = 100.0 / 3
    settings.fromSelection = true
    let shifted = phrase.map { $0.shifted(by: 0.125) }
    let early = settings.transform(shifted, snap: .sixteenth)
    XCTAssertEqual(early[0].beat, 0.125)
    XCTAssertEqual(early[1].beat, 0.125 + 1.0 / 6, accuracy: 1e-9)
    XCTAssertEqual(early[1].end, 0.625, accuracy: 1e-9)
    for snap in RollSnap.allCases {
      let timing = RollSwing(step: snap.patternStep, percent: 75)
      XCTAssertEqual(timing.warp(1000 * timing.pair), 1000 * timing.pair, accuracy: 1e-9)
      XCTAssertEqual(timing.warp(0.5 * timing.step), 0.75 * timing.step, accuracy: 1e-9)
    }
  }

  func testSwingGuards() throws {
    let clip = try EditorClip(fixture())
    let settings = RollSettings(tool: .swing, swing: 60)
    let preview = RollPreview(clip: clip, selected: [0,1], settings: settings, snap: .quarter)
    XCTAssertNil(preview.issue)
    let request = try XCTUnwrap(clip.request(preview.change))
    XCTAssertEqual(request["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(request["edits"] as? [Fields])
    XCTAssertEqual(edits.count, 2)
    for edit in edits {
      let patch = try XCTUnwrap(edit["note"] as? Fields)
      XCTAssertTrue(Set(patch.keys).isSubset(of: ["content_beat","duration_beats"]))
    }
    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    notes[0]["duration_beats"] = 0.875
    item["notes"] = notes
    row["clips"] = [item]
    data["tracks"] = [row]
    let touching = try EditorClip(data)
    let invalid = RollPreview(clip: touching, selected: [1], settings: settings, snap: .quarter)
    XCTAssertTrue(invalid.issue != nil)
    XCTAssertNil(touching.request(invalid.change))
    let valid = RollPreview(clip: touching, selected: [0,1], settings: settings, snap: .quarter)
    XCTAssertNil(valid.issue)
    XCTAssertEqual(try XCTUnwrap(valid.swingGuide).first, 1.2, accuracy: 1e-9)
    item["duration_beats"] = 2.0
    row["clips"] = [item]
    data["tracks"] = [row]
    let bounded = try EditorClip(data)
    let outside = RollPreview(clip: bounded, selected: [0,1],
      settings: .init(tool: .swing, swing: 75, fromSelection: true), snap: .quarter)
    XCTAssertTrue(outside.issue != nil)
    XCTAssertNil(bounded.request(outside.change))
    XCTAssertEqual(try XCTUnwrap(outside.swingGuide).first, 1.625, accuracy: 1e-9)
  }

  func testSwingArpeggio() throws {
    var note = EditorNote(index: 0, beat: 0.125, length: 1.25, key: 60, channel: 0)
    var settings = RollSettings(tool: .arpeggio, gate: 50, swing: 60)
    let notes = settings.transform([note], snap: .sixteenth)
    XCTAssertEqual(notes.count, 5)
    XCTAssertEqual(notes[1].beat, 0.425, accuracy: 1e-9)
    XCTAssertEqual(notes[0].length, 0.15, accuracy: 1e-9)
    XCTAssertEqual(notes[1].length, 0.1, accuracy: 1e-9)
    XCTAssertEqual(notes[4].beat, 1.125)
    XCTAssertEqual(notes[4].length, 0.125)
    note.length = 0.26
    settings.gate = 100
    let partial = settings.transform([note], snap: .sixteenth)
    XCTAssertEqual(partial.count, 2)
    XCTAssertEqual(partial.last!.end, note.end, accuracy: 1e-9)
    note.length = 2
    settings.swing = 200.0 / 3
    let triplets = settings.transform([note], snap: .triplet)
    XCTAssertEqual(triplets[1].beat, note.beat + 4.0 / 9, accuracy: 1e-9)
    XCTAssertEqual(triplets.last!.end, note.end, accuracy: 1e-9)
  }
}

extension RollEditorTests {
  private var selectionNotes: [EditorNote] {
    [
      EditorNote(index: 4, beat: 1, length: 0.5, key: 72, channel: 2, velocity: 0.5),
      EditorNote(index: 1, beat: 0, length: 1, key: 60, channel: 1, velocity: 0.9),
      EditorNote(index: 3, beat: 1, length: 1, key: 61, channel: 1, muted: true),
      EditorNote(index: 2, beat: 0, length: 0.5001, key: 67, channel: 2, velocity: 0.5001),
      EditorNote(index: 5, beat: 1, length: 0.25, key: 72, channel: 3),
      EditorNote(index: 0, beat: 2, length: 1, key: 60, channel: 1)
    ]
  }

  func testSelectionAttributes() throws {
    let notes = selectionNotes
    func same(_ attribute: RollSelection.Attribute) -> Set<Int> {
      RollSelection.same(attribute).indices(in: notes, selected: [4])
    }
    XCTAssertEqual(same(.pitch), [4,5])
    XCTAssertEqual(same(.name), [0,1,4,5])
    XCTAssertEqual(same(.length), [2,4])
    XCTAssertEqual(same(.channel), [2,4])
    XCTAssertEqual(same(.velocity), [2,4])
    XCTAssertEqual(RollSelection.same(.pitch).indices(in: notes, selected: [1,4]), [0,1,4,5])
    XCTAssertEqual(RollSelection.invert.indices(in: notes, selected: [1,4]), [0,2,3,5])
    XCTAssertEqual(RollSelection.all.indices(in: notes, selected: []), Set(0...5))
    XCTAssertTrue(RollSelection.clear.indices(in: notes, selected: [1]).isEmpty)
  }

  func testSelectionFilters() throws {
    let notes = selectionNotes
    let scale = try XCTUnwrap(CompareScale(snapshot: ["global_scale": ["root_note":"C","scale_type":"Major"]]))
    XCTAssertEqual(RollSelection.range.indices(in: notes, selected: [], range: 1..<2), [3,4,5])
    XCTAssertEqual(RollSelection.range.indices(in: notes, selected: [], range: 0.5..<1), [])
    XCTAssertEqual(RollSelection.highest.indices(in: notes, selected: []), [2,4,5,0])
    XCTAssertEqual(RollSelection.lowest.indices(in: notes, selected: []), [1,3,0])
    XCTAssertEqual(RollSelection.highest.indices(in: notes, selected: [1,3,4]), [1,4])
    XCTAssertEqual(RollSelection.alternate.indices(in: notes, selected: []), [3,4,5])
    XCTAssertEqual(RollSelection.alternate.indices(in: notes, selected: [0,3,4]), [0])
    XCTAssertEqual(RollSelection.muted.indices(in: notes, selected: []), [3])
    XCTAssertEqual(RollSelection.outsideScale.indices(in: notes, selected: [], scale: scale), [3])
    XCTAssertTrue(RollSelection.outsideScale.indices(in: notes, selected: [2,4], scale: scale).isEmpty)
    XCTAssertEqual(RollSelection.outsideScale.indices(in: notes, selected: [2]), [2])
  }
}

extension RollEditorTests {
  func testNoteProperties() throws {
    let notes = selectionNotes
    let hints = RollProperties.hints(notes)
    XCTAssertEqual(hints[.start], "0")
    XCTAssertEqual(hints[.key], "60")
    XCTAssertEqual(hints[.length], "混在")
    XCTAssertEqual(hints[.channel], "混在")
    XCTAssertEqual(hints[.release], "—")
    XCTAssertEqual(RollProperties().applying(to: notes), notes)
    var input = RollProperties()
    input[.key] = "72"
    input[.start] = "120"
    input[.key] = ""
    XCTAssertEqual(input.text, [.start:"120"])
    let properties = RollProperties(text: [.key:"63", .start:"120", .length:"", .channel:"16",
      .release:"0", .velocity:"127"], mute: .off)
    let changed = properties.applying(to: notes)
    for (before, after) in zip(notes, changed) {
      XCTAssertEqual(after.index, before.index)
      XCTAssertEqual(after.key, before.key + 3)
      XCTAssertEqual(after.beat, before.beat + 0.125)
      XCTAssertEqual(after.length, before.length)
      XCTAssertEqual(after.channel, 15)
      XCTAssertEqual(after.velocity, 1)
      XCTAssertEqual(after.releaseVelocity, 0)
      XCTAssertFalse(after.muted)
    }
  }

  func testPropertyGuards() throws {
    let clip = try EditorClip(fixture())
    func preview(_ field: RollProperties.Field, _ text: String) -> RollPreview {
      RollPreview(clip: clip, selected: [0,1],
        settings: .init(tool: .properties, properties: .init(text: [field:text])), snap: .quarter)
    }
    for field in RollProperties.Field.allCases {
      for value in ["abc", "1.5", "-1", String(field.bounds.upperBound + 1)] {
        let p = preview(field, value)
        XCTAssertTrue(p.issue != nil)
        XCTAssertEqual(p.change.notes, clip.notes)
      }
    }
    XCTAssertTrue(preview(.channel, "0").issue != nil)
    XCTAssertTrue(preview(.velocity, "0").issue != nil)
    XCTAssertTrue(preview(.length, "900").issue != nil)
    XCTAssertTrue(preview(.start, "3600").issue != nil)
    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    notes[1]["content_beat"] = 0.125
    notes[1]["channel"] = 1
    func combined(_ field: RollProperties.Field, _ value: String) throws -> RollPreview {
      item["notes"] = notes
      row["clips"] = [item]
      data["tracks"] = [row]
      return RollPreview(clip: try EditorClip(data), selected: [0,1],
        settings: .init(tool: .properties, properties: .init(text: [field:value])), snap: .free)
    }
    let conflict = try combined(.channel, "3")
    XCTAssertTrue(conflict.issue != nil)
    notes[1]["midi_note"] = 72
    let overflow = try combined(.key, "120")
    XCTAssertTrue(overflow.issue != nil)
  }

  func testPropertyPatches() throws {
    let clip = try EditorClip(fixture())
    let properties = RollProperties(text: [.channel:"1", .release:"25"], mute: .on)
    let preview = RollPreview(clip: clip, selected: [0,1],
      settings: .init(tool: .properties, properties: properties), snap: .quarter)
    XCTAssertNil(preview.issue)
    let args = try XCTUnwrap(clip.request(preview.change))
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.count, 2)
    for edit in edits {
      let patch = try XCTUnwrap(edit["note"] as? Fields)
      XCTAssertEqual(Set(patch.keys), ["release_velocity", "channel", "muted"])
      XCTAssertEqual(patch["release_velocity"] as? Double, 25.0 / 127)
      XCTAssertEqual(patch["channel"] as? Int, 0)
      XCTAssertEqual(patch["muted"] as? Bool, true)
    }
    let one = RollProperties(text: [.length:"123"]).applying(to: [clip.notes[0]])[0]
    let single = try XCTUnwrap(clip.edit(one)?["note"] as? Fields)
    XCTAssertEqual(single.count, 1)
    XCTAssertEqual(single["duration_beats"] as? Double, 123.0 / 960)
  }
}

extension RollEditorTests {
  func testGlueBatch() throws {
    let clip = try EditorClip(fixture())
    func preview(_ gap: Int) -> RollPreview {
      RollPreview(clip: clip, selected: [0,1], settings: .init(tool: .glue, gapTicks: gap), snap: .sixteenth)
    }
    XCTAssertTrue(preview(359).issue != nil)
    XCTAssertNil(clip.request(preview(359).change))
    let joined = preview(360)
    XCTAssertNil(joined.issue)
    XCTAssertEqual(joined.change.deleted, [0])
    XCTAssertEqual(joined.change.replaced, [0,1])
    XCTAssertEqual(joined.change.notes.count, 1)
    XCTAssertEqual(joined.change.notes[0].index, 1)
    XCTAssertEqual(joined.change.notes[0].beat, 0.125)
    XCTAssertEqual(joined.change.notes[0].end, 2)
    let args = try XCTUnwrap(clip.request(joined.change))
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    XCTAssertEqual(args["action"] as? String, "batch")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["action"] as? String }, ["delete","update"])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [0,1])
    let patch = try XCTUnwrap(edits.last?["note"] as? Fields)
    XCTAssertEqual(Set(patch.keys), ["duration_beats"])
    XCTAssertEqual(patch["duration_beats"] as? Double, 1.875)

    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var first = (item["notes"] as! [Fields])[0]
    first["note_index"] = 0
    first["duration_beats"] = 1.875
    item["notes"] = [first]
    item["content_note_count"] = 1
    row["clips"] = [item]
    data["tracks"] = [row]
    let updated = try EditorClip(data)
    XCTAssertEqual(joined.change.selection(in: updated), [0])
  }

  func testGlueProtectsUnselectedEvents() throws {
    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    var middle = notes[0]
    middle["note_index"] = 2
    middle["content_beat"] = 0.625
    middle["duration_beats"] = 0.375
    notes[0]["release_velocity"] = 0.1
    notes[1]["release_velocity"] = 0.85
    middle["velocity"] = 0.98
    notes.append(middle)
    item["notes"] = notes
    item["content_note_count"] = 3
    row["clips"] = [item]
    data["tracks"] = [row]
    let clip = try EditorClip(data)
    let blocked = RollPreview(clip: clip, selected: [0,1], settings: .init(tool: .glue, gapTicks: 960), snap: .free)
    XCTAssertTrue(blocked.issue != nil)
    XCTAssertTrue(blocked.change.deleted.isEmpty)
    XCTAssertNil(clip.request(blocked.change))
    let joined = RollPreview(clip: clip, selected: [0,1,2],
      settings: .init(tool: .glue, usePeakVelocity: true), snap: .eighth)
    XCTAssertNil(joined.issue)
    XCTAssertEqual(joined.change.deleted, [0,2])
    let edits = try XCTUnwrap(clip.request(joined.change)?["edits"] as? [Fields])
    let patch = try XCTUnwrap(edits.last?["note"] as? Fields)
    XCTAssertEqual(patch["velocity"] as? Double, 0.98)
    XCTAssertEqual(patch["release_velocity"] as? Double, 0.85)
    XCTAssertEqual(patch["duration_beats"] as? Double, 1.875)
  }

  func testGlueBoundaries() throws {
    let settings = RollSettings(tool: .glue, gapTicks: 960)
    let first = EditorNote(index: 0, beat: 0, length: 0.25, key: 60, channel: 0)
    var middle = first.shifted(by: 0.25)
    middle.index = 1
    var last = first.shifted(by: 0.5)
    last.index = 2
    let pair = [first, last]
    XCTAssertEqual(settings.transform(pair, snap: .free, unselected: [middle]), pair)
    middle.muted = true
    let sequence = [first, middle, last]
    XCTAssertEqual(settings.transform(sequence, snap: .quarter), sequence)
    middle.channel = 1
    XCTAssertEqual(settings.transform(pair, snap: .free, unselected: [middle]).count, 1)
    XCTAssertEqual(settings.transform([first,middle], snap: .free).count, 2)
    XCTAssertEqual(settings.transform([first, last.shifted(by: 0, semitones: 1)], snap: .free).count, 2)
  }

  func testGlueChords() throws {
    let a = EditorNote(index: 4, beat: 0, length: 0.25, key: 60, channel: 0, velocity: 0.4, releaseVelocity: 0.1)
    var b = EditorNote(index: 3, beat: 0.25, length: 0.25, key: 60, channel: 0, velocity: 0.9, releaseVelocity: 0.3)
    let c = EditorNote(index: 2, beat: 0.5, length: 0.25, key: 60, channel: 0, velocity: 0.5, releaseVelocity: 0.6)
    var top = a.shifted(by: 0, semitones: 7)
    top.index = 1
    var next = b.shifted(by: 0, semitones: 7)
    next.index = 0
    let notes = [c, next, a, b, top]
    var settings = RollSettings(tool: .glue)
    let joined = settings.transform(notes, snap: .eighth)
    XCTAssertEqual(joined.map(\.key), [60,67])
    XCTAssertEqual(joined.map(\.length), [0.75,0.5])
    XCTAssertEqual(joined[0].releaseVelocity, 0.6)
    XCTAssertEqual(joined[0].velocity, 0.4)
    settings.usePeakVelocity = true
    XCTAssertEqual(settings.transform(notes, snap: .eighth)[0].velocity, 0.9)
    b.beat += 0.001
    XCTAssertEqual(settings.transform([a,b], snap: .eighth).count, 2)
  }
}

extension RollEditorTests {
  func testVelocityCurveShapes() throws {
    for (shape, expected) in [(RollVelocityCurve.Shape.linear, 60.0), (.early, 75), (.late, 45), (.smooth, 60)] {
      var curve = RollVelocityCurve(start: 30, end: 90, shape: shape)
      XCTAssertEqual(curve.value(at: 0.5) * 127, expected, accuracy: 1e-9)
      XCTAssertEqual(curve.value(at: -1) * 127, 30, accuracy: 1e-9)
      XCTAssertEqual(curve.value(at: 2) * 127, 90, accuracy: 1e-9)
      let before = curve.value(at: 0.25)
      curve.reverse()
      XCTAssertEqual(curve.value(at: 0.75), before, accuracy: 1e-9)
      curve.reverse()
      XCTAssertEqual(curve.shape, shape)
    }
  }

  func testVelocityCurveMix() throws {
    let notes = selectionNotes
    var curve = RollVelocityCurve(start: 30, end: 110, mix: 0)
    XCTAssertEqual(curve.apply(notes), notes)
    curve.mix = 100
    var result = curve.apply(notes)
    for (i, note) in notes.enumerated() {
      XCTAssertEqual(result[i].velocity * 127, 30 + 40 * note.beat, accuracy: 1e-9)
      result[i].velocity = note.velocity
      XCTAssertEqual(result[i], note)
    }
    curve.mix = 50
    let blended = curve.apply(notes)
    for (i, note) in notes.enumerated() {
      XCTAssertEqual(blended[i].velocity, (note.velocity + (30 + 40 * note.beat) / 127) / 2, accuracy: 1e-9)
    }
    var offGrid = notes[0]
    offGrid.beat = 0.125
    curve.mix = 100
    XCTAssertEqual(curve.apply([notes[1],offGrid,notes[5]])[1].velocity * 127, 35, accuracy: 1e-9)
    XCTAssertEqual(curve.apply([notes[0],notes[2]]), [notes[0],notes[2]])
  }

  func testVelocityCurvePreview() throws {
    let clip = try EditorClip(fixture())
    let settings = RollSettings(tool: .ramp, curve: .init(start: 127, end: 1))
    let preview = RollPreview(clip: clip, selected: [0,1], settings: settings, snap: .quarter)
    XCTAssertEqual(preview.velocitySpan, 0.125...1.0)
    XCTAssertNil(preview.issue)
    XCTAssertTrue(preview.change.selectResult)
    let args = try XCTUnwrap(clip.request(preview.change))
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1,0])
    for (edit, expected) in zip(edits, [127.0,1]) {
      let patch = try XCTUnwrap(edit["note"] as? Fields)
      XCTAssertEqual(Set(patch.keys), ["velocity"])
      let value = try XCTUnwrap(patch["velocity"] as? Double)
      XCTAssertEqual(value * 127, expected, accuracy: 1e-9)
    }
    let single = RollPreview(clip: clip, selected: [1], settings: settings, snap: .quarter)
    XCTAssertTrue(single.issue != nil)
    XCTAssertNil(clip.request(single.change))
  }
}

extension RollEditorTests {
  func testPhraseRepeatTiming() throws {
    let notes = selectionNotes
    var repeats = RollRepeat(count: 3, period: .steps, steps: 2, semitones: -2, velocityDelta: -8)
    XCTAssertTrue(RollSettings(tool: .repeatPhrase, repeats: repeats).usesSnap)
    XCTAssertFalse(RollSettings(tool: .repeatPhrase).usesSnap)
    let result = repeats.copies(notes, snap: .triplet)
    XCTAssertEqual(result.count, notes.count * 3)
    for (i, copy) in result.enumerated() {
      let source = notes[i % notes.count]
      let pass = 1 + i / notes.count
      XCTAssertEqual(copy.index, source.index)
      XCTAssertEqual(copy.beat, source.beat + Double(pass) * 2 / 3, accuracy: 1e-9)
      XCTAssertEqual(copy.key, source.key - pass * 2)
      XCTAssertEqual(copy.velocity, source.velocity - Double(pass * 8) / 127, accuracy: 1e-9)
      XCTAssertEqual(copy.length, source.length)
      XCTAssertEqual(copy.channel, source.channel)
      XCTAssertEqual(copy.muted, source.muted)
      XCTAssertEqual(copy.releaseVelocity, source.releaseVelocity)
    }
    XCTAssertEqual(repeats.spacing(notes, snap: .free), 0.5)
    repeats.period = .range
    repeats.rangeLength = 1.75
    XCTAssertEqual(repeats.copies(notes, snap: .eighth).last!.beat, notes.last!.beat + 5.25)
    repeats.velocityDelta = 32
    XCTAssertEqual(repeats.copies(notes, snap: .eighth).last!.velocity, 1)
    repeats.velocityDelta = -32
    XCTAssertEqual(repeats.copies(notes, snap: .eighth)[notes.count * 2].velocity, 1.0 / 127)
  }

  func testPhraseRepeatBatch() throws {
    let clip = try EditorClip(fixture())
    let preview = RollPreview(clip: clip, selected: [0,1], settings: .init(tool: .repeatPhrase), snap: .quarter)
    XCTAssertNil(preview.issue)
    XCTAssertEqual(preview.repeatSpacing, 1.875)
    XCTAssertTrue(preview.change.replaced.isEmpty)
    XCTAssertTrue(preview.change.selectResult)
    XCTAssertEqual(preview.change.notes.map(\.beat), [2,2.875])
    let args = try XCTUnwrap(clip.request(preview.change))
    XCTAssertEqual(args["action"] as? String, "batch")
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.compactMap { $0["note_index"] as? Int }, [1,0])
    for edit in edits {
      XCTAssertEqual(edit["action"] as? String, "copy")
      let patch = try XCTUnwrap(edit["note"] as? Fields)
      XCTAssertEqual(Set(patch.keys), ["content_beat"])
    }
    var data = fixture()
    var row = (data["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    let copies = notes.map { note -> Fields in
      var copy = note
      copy["note_index"] = (note["note_index"] as! Int) + 2
      copy["content_beat"] = (note["content_beat"] as! NSNumber).doubleValue + 1.875
      return copy
    }
    notes += copies
    item["notes"] = notes
    item["content_note_count"] = notes.count
    row["clips"] = [item]
    data["tracks"] = [row]
    let updated = try EditorClip(data)
    XCTAssertEqual(preview.change.selection(in: updated), [2,3])
  }

  func testPhraseRepeatBounds() throws {
    let clip = try EditorClip(fixture())
    func preview(_ repeats: RollRepeat, selected: Set<Int> = [1]) -> RollPreview {
      RollPreview(clip: clip, selected: selected, settings: .init(tool: .repeatPhrase, repeats: repeats),
        snap: .sixteenth, chordMode: .simultaneous)
    }
    XCTAssertTrue(preview(.init(period: .range)).issue != nil)
    XCTAssertTrue(preview(.init(count: 2), selected: [0,1]).issue != nil)
    XCTAssertTrue(preview(.init(period: .steps, steps: 1)).issue != nil)
    XCTAssertTrue(preview(.init()).issue != nil)
    XCTAssertNil(preview(.init(semitones: 2)).issue)
    XCTAssertTrue(preview(.init(count: 6, semitones: 12)).issue != nil)
    XCTAssertTrue(preview(.init(count: 6, semitones: -12)).issue != nil)
    let huge = Array(repeating: clip.notes[0], count: 607)
    XCTAssertTrue(RollRepeat(count: 32).copies(huge, snap: .eighth).isEmpty)
  }
}

extension RollEditorTests {
  func testStepDraft() throws {
    let clip = try EditorClip(fixture(true))
    var draft = RollStep(clip: clip, start: 0.125)
    try draft.perform(.play([60,64,67]), in: clip, snap: .sixteenth, velocity: 90)
    try draft.perform(.extend, in: clip, snap: .eighth, velocity: 60)
    XCTAssertEqual(draft.notes.map(\.length), [0.75,0.75,0.75])
    XCTAssertEqual(draft.notes[0].velocity, 90.0 / 127)
    try draft.perform(.rest, in: clip, snap: .quarter, velocity: 60)
    XCTAssertThrowsError(try draft.perform(.extend, in: clip, snap: .free, velocity: 60))
    XCTAssertEqual(draft.cursor, 1.875)
    try draft.perform(.play([60]), in: clip, snap: .free, velocity: 72)
    XCTAssertEqual(draft.notes.last!.beat, 1.875)
    let args = try XCTUnwrap(clip.request(draft.change))
    XCTAssertEqual(args["expected_revision"] as? String, "rev")
    let edits = try XCTUnwrap(args["edits"] as? [Fields])
    XCTAssertEqual(edits.count, 4)
    XCTAssertTrue(edits.allSatisfy { $0["action"] as? String == "add" })
    XCTAssertTrue(draft.change.selectResult)
    for cursor in [1.875,0.875,0.375,0.125] {
      try draft.perform(.back, in: clip, snap: .triplet, velocity: 100)
      XCTAssertEqual(draft.cursor, cursor)
      if cursor == 0.375 { XCTAssertEqual(draft.notes.map(\.length), [0.25,0.25,0.25]) }
    }
    XCTAssertTrue(draft.notes.isEmpty)
    XCTAssertFalse(draft.canUndo)
  }

  func testStepProtection() throws {
    var input = fixture()
    var row = (input["tracks"] as! [Fields])[0]
    var item = (row["clips"] as! [Fields])[0]
    var notes = item["notes"] as! [Fields]
    notes[0]["channel"] = 0
    item["notes"] = notes
    row["clips"] = [item]
    input["tracks"] = [row]
    let clip = try EditorClip(input)
    var draft = RollStep(clip: clip, start: 0)
    for keys in [[60,64], [128], [], [64,64]] {
      XCTAssertThrowsError(try draft.perform(.play(keys), in: clip, snap: .quarter, velocity: 80))
      XCTAssertEqual(draft.cursor, 0)
      XCTAssertTrue(draft.notes.isEmpty)
    }
    try draft.perform(.play([60]), in: clip, snap: .thirtySecond, velocity: 100)
    XCTAssertThrowsError(try draft.perform(.extend, in: clip, snap: .eighth, velocity: 80))
    XCTAssertEqual(draft.notes.first?.length, 0.125)
    var data = fixture()
    data["edit_revision"] = "new"
    let changed = try EditorClip(data)
    XCTAssertThrowsError(try draft.perform(.rest, in: changed, snap: .eighth, velocity: 100))
    XCTAssertEqual(draft.cursor, 0.125)
  }

  func testStepTiming() throws {
    let clip = try EditorClip(fixture(true))
    var draft = RollStep(clip: clip, start: 0)
    for _ in 0..<12 {
      try draft.perform(.play([61]), in: clip, snap: .triplet, velocity: 100)
    }
    XCTAssertEqual(draft.cursor, 4)
    XCTAssertTrue(clip.valid(draft.change))
    XCTAssertThrowsError(try draft.perform(.rest, in: clip, snap: .free, velocity: 100))
    XCTAssertThrowsError(try draft.perform(.play([64]), in: clip, snap: .sixteenth, velocity: 100))
    XCTAssertEqual(draft.notes.count, 12)
    try draft.perform(.back, in: clip, snap: .quarter, velocity: 100)
    XCTAssertEqual(draft.notes.count, 11)
    XCTAssertEqual(draft.cursor, 11.0 / 3, accuracy: 1e-9)
  }
}
