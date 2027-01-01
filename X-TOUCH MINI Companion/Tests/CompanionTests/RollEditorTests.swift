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
