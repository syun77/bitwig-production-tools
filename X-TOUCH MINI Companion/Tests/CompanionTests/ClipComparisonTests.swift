import XCTest

@testable import Companion

final class ClipComparisonTests: XCTestCase {
  private func note(_ start: Int = 0, _ end: Int = 960, _ key: Int = 60, _ velocity: Int = 100)
    -> RollNote
  {
    RollNote(start: start, end: end, key: key, velocity: velocity)
  }

  func testDuplicatesMatchExactlyFirst() {
    let diff = NoteDifference([note(), note(0, 480), note()], [note(), note(0, 240, 60, 80)])
    XCTAssertEqual(diff.pairs.filter(\.common).count, 1)
    XCTAssertEqual(diff.stops, [0])
    XCTAssertEqual(diff.summary, "−1  長さ1  強弱1")
  }

  func testChordAndRest() {
    let diff = NoteDifference([note(), note(0, 960, 64)], [note(), note(0, 960, 67)])
    XCTAssertEqual(diff.summary, "−1  ＋1")
    XCTAssertEqual(diff.stops, [0])
    XCTAssertEqual(NoteDifference([note()], [note(480, 1440)]).stops, [0, 480])
    XCTAssertEqual(NoteDifference([note()], [note(0, 960, 60, 98)]).summary, "強弱1")
  }

  func testDecodeTrimLoopAndLimit() throws {
    let data = Data(
      """
      {"document":"test","excluded":1,"unmatched":0,"truncated":false,
       "tracks":[{"index":1,"name":"Keys","clips":[
         {"index":2,"start_beat":16,"duration_beats":3,"content_start_beat":0.5,
          "loop":{"start_beat":0,"duration_beats":2},"content_note_count":2,"notes":[
            {"content_beat":0.25,"duration_beats":1.75,"velocity":1,"midi_note":60},
            {"content_beat":1,"duration_beats":1,"velocity":1,"midi_note":67,"muted":true}]},
         {"index":0,"start_beat":0,"duration_beats":3,"content_note_count":2,"notes":[
            {"content_beat":0,"duration_beats":1.5,"velocity":1,"midi_note":60},
            {"content_beat":1.75,"duration_beats":1.25,"velocity":1,"midi_note":60}]}
       ]}]}
      """.utf8)
    let selection = try ClipSelection.decode(data)
    let rows = try selection.rows()
    XCTAssertEqual(rows.map(\.index), [0, 2])
    XCTAssertEqual(rows[1].notes, [note(0, 1440, 60, 127), note(1680, 2880, 60, 127)])
    XCTAssertTrue(NoteDifference(rows[0].notes, rows[1].notes).stops.isEmpty)
    XCTAssertEqual(
      NoteDifference(rows[0].notes, rows[1].notes.map { $0.moved(rows[1].start) }).stops.count, 4)
    var limit = 1
    let track = selection.tracks[0]
    XCTAssertThrowsError(try RollClip(track: track, clip: track.clips[0], remaining: &limit))
  }
}
