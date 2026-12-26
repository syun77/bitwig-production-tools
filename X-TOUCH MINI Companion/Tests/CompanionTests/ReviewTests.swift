import AVFoundation
import XCTest

@testable import Companion

final class ReviewTests: XCTestCase {
  func testHiddenRejections() {
    let store = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? FileManager.default.removeItem(at: store) }
    let r = Review(store: store)
    r.items = ["a", "b", "b", "c"].map {
      Segment(
        name: $0, revision: "r", plugin: "Test", id: $0, absolutePath: nil, startFrame: 0,
        endFrame: 5)
    }
    XCTAssertTrue(r.isLit(91))
    r.press(92)
    XCTAssertEqual(r.index, 0)
    r.select(1, audition: false)
    r.press(88)
    r.press(90)
    XCTAssertNil(r.reference)
    XCTAssertEqual(r.visibleIndices, [0, 3])
    XCTAssertEqual(r.index, 3)
    XCTAssertEqual(r.captions[0], "2/2")
    XCTAssertEqual(r.rings[0], 127)
    r.turn(0, -1)
    XCTAssertEqual(r.index, 0)
    r.press(85)
    XCTAssertEqual(r.index, 3)
    r.press(84)
    XCTAssertEqual(r.index, 0)
    r.turn(0, 1)
    r.press(90)
    XCTAssertEqual(r.index, 0)
    r.press(90)
    XCTAssertNil(r.current)
    XCTAssertTrue(r.visibleIndices.isEmpty)
    r.press(89)
    r.press(41)
    r.press(91)
    XCTAssertFalse(r.isLit(91))
    XCTAssertEqual(r.visibleIndices, [0, 1, 2, 3])
    XCTAssertEqual(r.rating.decision, 3)
    r.press(40)
    r.press(91)
    XCTAssertEqual(r.visibleIndices, [0])
  }

  func testPresetLightsWhenOpeningPanel() async throws {
    let items = ["a", "b"].map {
      Segment(
        name: $0, revision: "r", plugin: "Test", id: $0, absolutePath: nil, startFrame: 0,
        endFrame: 5)
    }
    let keys = try await AppliedItems.read(items, fixed: nil) { tool, _ in
      if tool == "project_snapshot" {
        return ["audio_engine_active": true, "selected_track": ["name": "Lead", "index": 1]]
      }
      XCTAssertEqual(tool, "device_chain_list")
      return ["track_name": "Lead", "truncated": false, "devices": [["name": "b"]]]
    }
    XCTAssertEqual(keys, ["preset:b"])
    XCTAssertFalse(InsertLight.off.lit(at: 0.25))
    XCTAssertTrue(InsertLight.blinking.lit(at: 0.99))
    XCTAssertFalse(InsertLight.blinking.lit(at: 1.0))
    XCTAssertTrue(InsertLight.blinking.lit(at: 2.0))
  }

  func testWire() {
    XCTAssertEqual(Array(Wire.frame("1,2")), [0, 0, 0, 3, 49, 44, 50])
    XCTAssertEqual(Wire.command(Data("@2,5,-2".utf8)), [2, 5, -2])
    XCTAssertNil(Wire.command(Data("@2,5,999".utf8)))
  }
  func testReview() throws {
    let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: dir) }
    let store = dir.appendingPathComponent("ratings.json")
    let url = dir.appendingPathComponent("manifest.json")
    let format = AVAudioFormat(standardFormatWithSampleRate: 44100, channels: 2)!
    do {
      let file = try AVAudioFile(
        forWriting: dir.appendingPathComponent("audition.wav"), settings: format.settings)
      let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 1000)!
      buffer.frameLength = 1000
      try file.write(from: buffer)
    }
    func load(_ end: Int) throws {
      try Data(
        """
        {"sample_rate":44100,"wav_path":"/test/audition.wav","segments":[
        {"name":"one","id":"a","start_frame":0,"end_frame":500},
        {"name":"two","absolute_path":"/test/b.wav","start_frame":500,"end_frame":\(end)}]}
        """.utf8
      ).write(to: url)
    }
    try load(1000)
    let r = Review(
      sendPreset: { _, _ in
        XCTFail("Unexpected INSERT")
        return ""
      }, store: store)
    try r.load(url)
    for note in [42, 43, 44, 86, 93, 94, 95] { r.press(note) }
    XCTAssertTrue(r.ratings.isEmpty)
    XCTAssertFalse(r.playing)
    XCTAssertEqual(r.rating.stars, 0)
    XCTAssertEqual(r.captions[1], "未評価")
    for symbols in ["★", "★★", "★★★", "★★★★", "★★★★★"] {
      r.turn(1, 1)
      XCTAssertEqual(r.captions[1], symbols)
    }
    r.turn(2, 2)
    r.turn(3, 3)
    r.turn(4, -10)
    XCTAssertEqual(Array(r.values.prefix(5)), [0, 5, 2, 3, 50])
    XCTAssertEqual(Array(r.captions.prefix(5)), ["1/2", "★★★★★", "部分一致", "硬すぎ", "50%"])
    XCTAssertFalse(Review.upper.prefix(5).contains { r.isLit($0, at: 1.75) })
    XCTAssertEqual(r.rings[1], 127)
    XCTAssertFalse(r.rating.dimsRow)
    r.press(40)
    XCTAssertFalse(r.rating.dimsRow)
    r.press(87)
    XCTAssertTrue(r.isLit(87))
    XCTAssertEqual(r.rating.decision, 1)
    r.play()
    XCTAssertTrue(r.playing)
    r.stop()
    r.press(91)
    XCTAssertFalse(r.hideRejected)
    r.press(88)
    r.pendingLoad = r.current
    r.select(1, audition: false)
    XCTAssertNil(r.pendingLoad)
    XCTAssertEqual(r.reference, 0)
    XCTAssertEqual(r.alternate, 1)
    XCTAssertEqual(Array(r.upperLabels[5...6]), ["単体再生", "単体停止"])
    r.press(43)
    XCTAssertTrue(r.playing)
    r.press(44)
    XCTAssertFalse(r.playing)
    r.press(89)
    XCTAssertFalse(r.inserting)
    r.turn(1, 4)
    for (note, decision) in [(90, 3), (40, 1), (41, 2)] {
      r.press(note)
      XCTAssertEqual(r.rating.decision, decision)
      XCTAssertEqual(r.rating.dimsRow, decision == 3)
      XCTAssertEqual(r.rating.isAccepted, decision == 2)
      XCTAssertTrue(r.isLit(note))
      XCTAssertEqual(r.rating.stars, 4)
    }
    XCTAssertEqual(r.rating.decision, 2)
    r.press(87)
    XCTAssertFalse(r.isLit(87))
    XCTAssertEqual(r.rating.decision, 2)
    XCTAssertTrue(r.rating.isAccepted)
    XCTAssertFalse(r.rating.dimsRow)
    r.turn(5, 120)
    XCTAssertEqual(r.length, 1)
    let restored = Review(store: store)
    XCTAssertEqual(restored.ratings["preset:a"]?.stars, 5)
    XCTAssertEqual(restored.ratings["sample:/test/b.wav"]?.stars, 4)
    XCTAssertEqual(restored.ratings["sample:/test/b.wav"]?.dimsRow, false)
    r.select(0, audition: false)
    r.press(90)
    try r.load(url)
    XCTAssertTrue(r.hideRejected)
    XCTAssertEqual(r.index, 1)
    XCTAssertFalse(r.repeatAudio)
    try load(1001)
    XCTAssertThrowsError(try r.load(url))
    XCTAssertEqual(r.index, 1)
  }

  @MainActor
  func testTopLeftInsertsCurrentPresetOnceWithoutRating() async {
    let done = expectation(description: "INSERT")
    let review = Review(
      sendPreset: { item, _ in
        XCTAssertEqual(item.id, "b")
        done.fulfill()
        return "ok"
      }, store: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
    review.items = ["a", "b"].map {
      Segment(
        name: $0, revision: "r", plugin: "Test", id: $0, absolutePath: nil, startFrame: 0,
        endFrame: 1)
    }
    review.select(1, audition: false)
    review.pendingLoad = review.current
    review.press(89)
    XCTAssertFalse(review.inserting)
    review.pendingLoad = nil
    review.press(89)
    review.press(89)
    XCTAssertEqual(review.insertLight(for: review.current), .blinking)
    review.turn(0, -1)
    review.turn(1, 1)
    review.press(90)
    review.press(91)
    XCTAssertEqual(review.index, 1)
    XCTAssertTrue(review.ratings.isEmpty)
    await fulfillment(of: [done], timeout: 2)
    XCTAssertTrue(review.isLit(89, at: 0.25))
    XCTAssertTrue(review.isLit(89, at: 1.75))
    XCTAssertEqual(review.receipt, "ok")
    review.select(0, audition: false)
    XCTAssertTrue(review.isLit(89, at: 0.25))
    XCTAssertFalse(review.isLit(89, at: 1.75))
    review.select(1, audition: false)
    XCTAssertEqual(review.insertLight(for: review.current), .applied)
    XCTAssertNil(review.receipt)
    review.press(88)
    XCTAssertEqual(review.reference, 1)
    XCTAssertTrue(review.ratings.isEmpty)
  }

  @MainActor
  func testInsertFailureReleasesPanel() async {
    let done = expectation(description: "Failure")
    let review = Review(
      sendPreset: { _, _ in
        done.fulfill()
        throw MCPFailure(message: "test error")
      }, store: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
    review.items = [
      Segment(
        name: "Test", revision: "r", plugin: "Test", id: "a",
        absolutePath: nil, startFrame: 0, endFrame: 1)
    ]
    review.insert(0)
    XCTAssertTrue(review.inserting)
    await fulfillment(of: [done], timeout: 2)
    XCTAssertFalse(review.inserting)
    XCTAssertTrue(review.insertError?.contains("test error") == true)
    XCTAssertEqual(review.insertLight(for: review.current), .blinking)
  }
}
