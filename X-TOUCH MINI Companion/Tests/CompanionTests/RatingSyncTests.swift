import XCTest

@testable import Companion

final class RatingSyncTests: XCTestCase {
  @MainActor func testRestartAndCoalescing() async throws {
    let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? FileManager.default.removeItem(at: file) }
    let key = "preset:" + UUID().uuidString
    var attempts: [Int] = []
    let first = RatingSync(file: file) { _, v in
      attempts.append(v.stars)
      throw URLError(.cannotConnectToHost)
    }
    first.update([key: Rating(stars: 1)])
    first.update([key: Rating(stars: 1), "sample:/a": Rating(stars: 5)])
    await first.flush()
    XCTAssertTrue(attempts.isEmpty)
    first.update([key: Rating(stars: 2)])
    first.update([key: Rating(stars: 4)])
    await first.flush()
    XCTAssertTrue(first.status.contains("再試行"))
    let restored = RatingSync(file: file) { _, v in attempts.append(v.stars) }
    restored.update([key: Rating(stars: 4)])
    await restored.flush()
    await restored.flush()
    XCTAssertEqual(attempts, [4, 4])
    XCTAssertEqual(restored.status, "MCP 同期済み")
  }

  func testIdempotentGlobalFeedbackAndUndo() async throws {
    var writes: [Fields] = []
    var history: [Fields] = [["scope": "context", "rating": 2]]
    func call(_ args: Fields) async throws -> Fields {
      if args["action"] != nil { return ["events": history] }
      writes.append(args)
      history.insert(args.merging(["scope": "global"]) { a, _ in a }, at: 1)
      return ["saved": 1]
    }
    let v = Rating(stars: 4, fit: 3, reason: 7, decision: 2)
    try await PresetFeedback.sync("id", v, call: call)
    try await PresetFeedback.sync("id", v, call: call)
    XCTAssertEqual(writes.count, 1)
    XCTAssertEqual(writes.first?["reason"] as? String, "検索適合度：一致。理想的")
    try await PresetFeedback.sync("id", Rating(decision: 3), call: call)
    try await PresetFeedback.sync("id", Rating(), call: call)
    try await PresetFeedback.sync("id", Rating(), call: call)
    XCTAssertEqual(
      writes.compactMap { $0["decision"] as? String }, ["adopted", "clear", "rejected", "clear"])
  }
}
