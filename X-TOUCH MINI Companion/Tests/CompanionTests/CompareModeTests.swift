import XCTest

@testable import Companion

final class CompareModeTests: XCTestCase {
  private func clip(_ index: Int, _ start: Double) -> ClipSelection.Clip {
    let n = ClipSelection.Clip.Note(
      contentBeat: 0.5, durationBeats: 1, velocity: 1, midiNote: 60, muted: nil)
    return .init(
      index: index, name: "Part", startBeat: start, durationBeats: 4,
      contentStartBeat: nil, loop: nil, notes: [n], contentNoteCount: 1, contentRef: "shared")
  }
  private func selection(_ tracks: [ClipSelection.Track]) -> ClipSelection {
    .init(document: "doc", excluded: 0, unmatched: 0, tracks: tracks, truncated: false)
  }
  @MainActor
  func testSingleClipZoomAndTransport() async throws {
    let model = CompareModel()
    try model.apply(
      selection([.init(index: 0, name: "Keys", clips: [clip(0, 12)])]), preserving: false)
    XCTAssertTrue(model.ready)
    XCTAssertFalse(model.comparing)
    XCTAssertNil(model.focus)
    XCTAssertEqual(model.soloNotes.map(\.start), [480])
    model.receiveTransport(playing: true, tick: 12 * 960 + 480)
    XCTAssertEqual(model.playhead, 480)
    model.press(32)
    model.press(33)
    XCTAssertFalse(model.changesOnly)
    model.press(40)
    XCTAssertEqual(model.soloNotes.map(\.start), [12 * 960 + 480])
    model.turn(2, 1)
    let before = model.detailRange
    model.turn(1, 1)
    XCTAssertGreaterThan(model.detailRange.lowerBound, before.lowerBound)
    XCTAssertNil(model.jumpTarget(1))
    try model.apply(selection([]), preserving: false)
    XCTAssertFalse(model.ready)
    XCTAssertTrue(model.soloNotes.isEmpty)
  }
  func testTrackGapsAndDistinctLanes() throws {
    let a = ClipSelection.Track(index: 2, name: "Keys", clips: [clip(0, 4), clip(1, 16)])
    let b = ClipSelection.Track(index: 5, name: "Keys", clips: [clip(0, 16)])
    let alone = try selection([a]).rows(byTrack: true)
    XCTAssertEqual(alone.count, 1)
    XCTAssertEqual(alone[0].notes.map(\.start), [4320, 15840])
    XCTAssertEqual(alone[0].length, 19200)
    let both = try selection([a, b]).rows(byTrack: true)
    XCTAssertEqual(both.map(\.track), [2, 5])
    XCTAssertEqual(NoteDifference(both[0].notes, both[1].notes).stops, [4320])
    let blank = try selection([.init(index: 1, name: "Empty", clips: [])]).rows(byTrack: true)
    XCTAssertEqual(blank.count, 1)
    XCTAssertTrue(blank[0].notes.isEmpty)
  }
  func testRejectClipOnlyServer() async throws {
    do {
      _ = try await ClipSelection.readTracks { _, args in
        XCTAssertEqual(args["selected_tracks"] as? Bool, true)
        return ["scope": "clips"]
      }
      XCTFail("Clip results must not stand in for selected tracks")
    } catch is MCPFailure {}
  }
}

extension CompareModeTests {
  @MainActor func testGhostCapturesCurrentB() throws {
    let model = CompareModel()
    let pair = selection([.init(index: 3, name: "Keys", clips: [clip(0, 0), clip(1, 4)])])
    try model.apply(pair, preserving: false)
    let snapshot = try XCTUnwrap(model.ghostSource)
    XCTAssertEqual(snapshot.row.index, 1)
    model.press(32)
    XCTAssertEqual(model.ghostSource?.row.index, 0)
    XCTAssertEqual(snapshot.row.start, 3840)
    model.close()
    XCTAssertNil(model.ghostSource)
  }
}
