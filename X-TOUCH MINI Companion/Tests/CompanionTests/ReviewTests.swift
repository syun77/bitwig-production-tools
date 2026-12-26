import AVFoundation
import XCTest

@testable import Companion

final class ReviewTests: XCTestCase {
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
    XCTAssertFalse(Review.upper.prefix(5).contains(where: r.isLit))
    XCTAssertEqual(r.rings[1], 127)
    r.press(88)
    r.pendingLoad = r.current
    r.select(1, audition: false)
    XCTAssertNil(r.pendingLoad)
    XCTAssertEqual(r.reference, 0)
    XCTAssertEqual(r.alternate, 1)
    r.press(89)
    XCTAssertFalse(r.inserting)
    r.turn(1, 4)
    for (note, decision) in [(90, 3), (40, 1), (41, 2)] {
      r.press(note)
      XCTAssertEqual(r.rating.decision, decision)
      XCTAssertTrue(r.isLit(note))
      XCTAssertEqual(r.rating.stars, 4)
    }
    XCTAssertEqual(r.rating.decision, 2)
    r.press(87)
    XCTAssertEqual(r.rating.decision, 1)
    r.turn(5, 120)
    XCTAssertEqual(r.length, 1)
    let restored = Review(store: store)
    XCTAssertEqual(restored.ratings["preset:a"]?.stars, 5)
    XCTAssertEqual(restored.ratings["sample:/test/b.wav"]?.stars, 4)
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
    XCTAssertTrue(review.isLit(89))
    review.turn(0, -1)
    review.turn(1, 1)
    review.press(90)
    review.press(91)
    XCTAssertEqual(review.index, 1)
    XCTAssertTrue(review.ratings.isEmpty)
    await fulfillment(of: [done], timeout: 2)
    XCTAssertFalse(review.isLit(89))
    XCTAssertEqual(review.receipt, "ok")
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
  }
}
