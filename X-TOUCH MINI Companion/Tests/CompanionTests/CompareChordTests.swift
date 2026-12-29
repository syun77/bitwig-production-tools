import XCTest

@testable import Companion

final class CompareChordTests: XCTestCase {
  private func n(_ key: Int, start: Int = 0, end: Int = 960) -> RollNote {
    .init(start: start, end: end, key: key, velocity: 100)
  }

  func testQualitiesAndInversions() {
    for (keys, name) in [
      ([60, 64, 67], "C"), ([52, 55, 60], "C/E"), ([57, 60, 64], "Am"),
      ([48, 52, 55, 58], "C7"), ([48, 52, 55, 59], "Cmaj7"), ([48, 52, 58], "C7"),
      ([48, 51, 54, 58], "Cm7♭5"), ([48, 51, 54, 57], "Cdim7"), ([48, 53, 55], "Csus4"),
      ([48, 52, 55, 58, 62], "C9"), ([48, 52, 55, 57], "C6"), ([45, 48, 52, 55], "Am7"),
    ] {
      XCTAssertEqual(CompareChords(notes: keys.map { n($0) }).name(at: 0), name)
    }
    XCTAssertTrue(CompareChords(notes: [n(48), n(60), n(67)]).spans.isEmpty)
    XCTAssertTrue(CompareChords(notes: [n(48), n(49), n(50)]).spans.isEmpty)
  }

  func testHeldTonesDuplicatesRestsAndReattack() {
    let notes = [
      n(48, end: 3000), n(55, end: 3000), n(64), n(64, start: 400, end: 800),
      n(64, start: 960, end: 1440), n(63, start: 1920, end: 2880),
    ]
    let timeline = CompareChords(notes: notes)
    XCTAssertEqual(
      timeline.spans,
      [.init(start: 0, end: 1440, name: "C"), .init(start: 1920, end: 2880, name: "Cm")])
    XCTAssertNil(timeline.name(at: 1440))
    XCTAssertEqual(timeline.name(at: 1920), "Cm")
    XCTAssertEqual(timeline.visible(in: 1000...2000).count, 2)
    XCTAssertNil(timeline.name(at: 2880))
  }

  func testBrokenNotesAndBeatEdges() {
    let notes = [
      n(60, end: 320), n(64, start: 320, end: 640), n(67, start: 640), n(69, start: 960, end: 1920),
    ]
    XCTAssertTrue(CompareChords(notes: notes).spans.isEmpty)
    XCTAssertEqual(
      CompareChords(notes: notes, mode: .beat).spans, [.init(start: 0, end: 960, name: "C")])
  }

  @MainActor func testAllSelectedLanesAndAlignment() async throws {
    func lane(_ i: Int, _ key: Int, at start: Double) -> ClipSelection.Track {
      let event = ClipSelection.Clip.Note(
        contentBeat: 0, durationBeats: 1, velocity: 1, midiNote: key, muted: nil)
      let clip = ClipSelection.Clip(
        index: 0, name: "Clip", startBeat: start, durationBeats: 2,
        contentStartBeat: nil, loop: nil, notes: [event], contentNoteCount: 1, contentRef: nil)
      return .init(index: i, name: "Part", clips: [clip])
    }
    let model = CompareModel()
    let rows = [lane(0, 60, at: 4), lane(1, 64, at: 4), lane(2, 67, at: 8)]
    try model.apply(
      .init(document: "one", excluded: 0, unmatched: 0, tracks: rows, truncated: false),
      preserving: false)
    XCTAssertEqual(model.chords.name(at: 0), "C")
    model.choose(2)
    model.press(33)
    XCTAssertEqual(model.chords.name(at: 0), "C")
    model.press(40)
    XCTAssertTrue(model.chords.spans.isEmpty)
    let edited = ClipSelection(
      document: "one", excluded: 0, unmatched: 0,
      tracks: [rows[0], rows[1], lane(2, 67, at: 4)], truncated: false)
    try model.apply(edited, preserving: true)
    XCTAssertEqual(model.chords.name(at: 3840), "C")
    let lanes = try edited.rows(byTrack: true)
    XCTAssertEqual(CompareChords(notes: lanes.flatMap(\.notes)).name(at: 3840), "C")
    model.press(36)
    XCTAssertEqual(model.chordMode, .beat)
    model.press(36)
    XCTAssertTrue(model.chords.spans.isEmpty)
    model.press(36)
    XCTAssertEqual(model.chords.name(at: 3840), "C")
  }
}
