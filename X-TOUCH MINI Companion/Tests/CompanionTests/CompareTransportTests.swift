import XCTest

@testable import Companion

final class CompareTransportTests: XCTestCase {
  private func data(_ key: Int = 60, ref: String = "id") -> Fields {
    let note: Fields = ["content_beat": 0, "duration_beats": 1, "velocity": 0.7, "midi_note": key]
    let clip: Fields = [
      "index": 2, "content_ref": ref, "start_beat": 16, "duration_beats": 4,
      "content_note_count": 1, "notes": [note],
    ]
    let track: Fields = ["name": "Keys", "index": 3, "clips": [clip]]
    return [
      "document": "song", "excluded": 0, "unmatched": 0, "truncated": false, "tracks": [track],
    ]
  }
  private func selection() throws -> ClipSelection {
    try ClipSelection.decode(JSONSerialization.data(withJSONObject: data()))
  }

  func testPositionAndJump() throws {
    let clip = try selection().rows()[0]
    let p = try CompareTransport(snapshot: ["transport": ["playing": true, "current_beat": 16.5]])
    XCTAssertEqual(p.position(in: clip, absolute: false), 480)
    XCTAssertEqual(p.position(in: clip, absolute: true), 15840)
    XCTAssertEqual(CompareTransport.target(480, in: clip, absolute: false), 15840)
    XCTAssertEqual(CompareTransport.target(15840, in: clip, absolute: true), 15840)
    XCTAssertNil(CompareTransport.target(3840, in: clip, absolute: false))
    XCTAssertNil(CompareTransport.target(480, in: clip, absolute: true))
    XCTAssertNil(CompareTransport(playing: true, tick: 19200).position(in: clip, absolute: false))
  }
  func testWheelLimitsFastScrollAndReverses() {
    var wheel = WheelSteps()
    XCTAssertEqual(wheel.step(delta: 800, precise: true, time: 1), 1)
    XCTAssertEqual(wheel.step(delta: 100, precise: true, time: 1.01), 0)
    XCTAssertEqual(wheel.step(delta: -1, precise: false, time: 1.02), -1)
    XCTAssertEqual(wheel.step(delta: 15, precise: true, time: 2), 0)
    XCTAssertEqual(wheel.step(delta: 15, precise: true, time: 2.05), 1)
  }

  func testWheelPreservesPointer() {
    let view = RollViewport(extent: 1000...9000, zoom: 1)
    let center = view.anchoredCenter(in: 1000...9000, fraction: 0.75)
    XCTAssertEqual(view.range(center: center), 4000...8000)
    XCTAssertEqual(view.range(center: 1000), 1000...5000)
    XCTAssertEqual(view.range(center: 9000), 5000...9000)
  }
  func testPlaybackMessage() {
    XCTAssertEqual(Wire.command(Data("@5,1,253560".utf8)), [5, 1, 253560])
    XCTAssertNil(Wire.command(Data("@5,2,253560".utf8)))
    XCTAssertNil(Wire.command(Data("@2,1,253560".utf8)))
    XCTAssertNil(Wire.command(Data("@5,0,9223372036854775807".utf8)))
  }
  func testSeekAndProjectCheck() async throws {
    var writes = 0
    for doc in ["other", "song"] {
      do {
        try await CompareTransport.seek(tick: 15840, document: doc) { tool, args in
          if tool == "project_snapshot" {
            return ["project_name": "test", "transport": ["recording": false]]
          }
          if tool == "arrangement_selected_note_clips" { return ["document": "song"] }
          XCTAssertEqual(tool, "transport_control")
          XCTAssertEqual(args["action"] as? String, "seek")
          XCTAssertEqual(args["beat"] as? Double, 16.5)
          XCTAssertEqual(args["project_name"] as? String, "test")
          writes += 1
          return ["requested": true]
        }
        XCTAssertEqual(doc, "song")
      } catch { XCTAssertEqual(doc, "other") }
    }
    XCTAssertEqual(writes, 1)
  }
  @MainActor
  func testFollowSelectionAndColor() async throws {
    let model = CompareModel()
    var fields = data()
    var track = (fields["tracks"] as! [Fields])[0]
    var clip = (track["clips"] as! [Fields])[0]
    track["color_rgb"] = 0x123456
    clip["color_rgb"] = 0xFF0055
    track["clips"] = [clip]
    fields["tracks"] = [track]
    try await model.pollSelection { _, _ in fields }
    XCTAssertEqual(model.rows.first?.colorRgb, 0xFF0055)
    let decoded = try ClipSelection.decode(JSONSerialization.data(withJSONObject: fields))
    XCTAssertEqual(try decoded.rows(byTrack: true).first?.colorRgb, 0x123456)
    model.turn(2, 2)
    clip.removeValue(forKey: "color_rgb")
    track["clips"] = [clip]
    fields["tracks"] = [track]
    try await model.pollSelection { _, _ in fields }
    XCTAssertEqual(model.rows.first?.colorRgb, 0x123456)
    clip["color_rgb"] = 0
    track["clips"] = [clip]
    fields["tracks"] = [track]
    try await model.pollSelection { _, _ in fields }
    XCTAssertEqual(model.zoom, 2)
    XCTAssertEqual(model.rows.first?.colorRgb, 0)
    var second = clip
    second["index"] = 3
    track["clips"] = [clip, second]
    fields["tracks"] = [track]
    try await model.pollSelection { _, _ in fields }
    XCTAssertTrue(model.comparing)
    XCTAssertEqual(model.zoom, 0)
    fields["tracks"] = [Fields]()
    try await model.pollSelection { _, _ in fields }
    XCTAssertFalse(model.ready)
    XCTAssertTrue(model.soloNotes.isEmpty)
    try await model.pollSelection { _, _ in self.data(67, ref: "new") }
    XCTAssertEqual(model.soloNotes.first?.key, 67)
    XCTAssertNil(model.rows.first?.colorRgb)
  }

  @MainActor
  func testPinDuringReadDiscardsPreviousRequest() async throws {
    let model = CompareModel()
    try model.apply(selection(), preserving: false)
    try await model.pollSelection { _, _ in
      model.press(89)
      XCTAssertTrue(model.pinned)
      return self.data(63, ref: "new")
    }
    XCTAssertEqual(model.soloNotes.first?.key, 60)
    model.press(89)
    XCTAssertFalse(model.pinned)
    try await model.pollSelection { _, _ in self.data(63, ref: "new") }
    XCTAssertEqual(model.soloNotes.first?.key, 63)
  }

  @MainActor
  func testRetryPreservesPinAndClearsError() async throws {
    let model = CompareModel()
    model.press(89)
    XCTAssertFalse(model.pinned)
    let failure = MCPFailure(message: "offline")
    model.selectionFailed(failure)
    XCTAssertTrue(model.stale)
    XCTAssertFalse(model.message.contains("前回取得"))
    try await model.pollSelection { _, _ in self.data() }
    XCTAssertFalse(model.stale)
    model.press(89)
    model.selectionFailed(failure)
    XCTAssertTrue(model.message.contains("前回取得"))
    XCTAssertTrue(model.canTogglePin)
    try await model.pollSelection { _, _ in self.data() }
    XCTAssertTrue(model.pinned)
    XCTAssertFalse(model.stale)
    XCTAssertTrue(model.message.isEmpty)
    model.selectionFailed(failure)
    model.press(89)
    XCTAssertFalse(model.pinned)
    try await model.pollSelection { _, _ in self.data(65, ref: "other") }
    XCTAssertEqual(model.soloNotes.first?.key, 65)
    XCTAssertFalse(model.stale)
  }

  @MainActor
  func testTrackModeIgnoresPin() throws {
    let model = CompareModel()
    model.switchMode()
    defer { model.close() }
    model.selectionFailed(MCPFailure(message: "offline"))
    try model.apply(selection(), preserving: false)
    XCTAssertTrue(model.trackMode)
    model.press(89)
    XCTAssertFalse(model.pinned)
  }

  func testEditsAndLostSelection() async throws {
    let original = try selection()
    let edit = try await original.refreshed { _, _ in self.data(67) }
    XCTAssertEqual(try edit?.rows().first?.notes.first?.key, 67)
    let pinned = try await original.refreshed { tool, args in
      if tool == "arrangement_get_note_clips" {
        XCTAssertEqual(args["clip_index"] as? Int, 2)
        XCTAssertEqual(args["track_index"] as? Int, 3)
        return self.data(64)
      }
      var empty = self.data()
      empty["tracks"] = [Fields]()
      return empty
    }
    XCTAssertEqual(try pinned?.rows().first?.notes.first?.key, 64)
    let changed = try await original.refreshed { _, _ in ["document": "other"] }
    XCTAssertNil(changed)
    do {
      _ = try await original.refreshed { _, _ in self.data(62, ref: "different") }
      XCTFail("Replaced clip must not be accepted")
    } catch is MCPFailure {}
  }
}
