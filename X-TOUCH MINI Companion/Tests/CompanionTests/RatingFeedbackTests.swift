import XCTest

@testable import Companion

final class RatingFeedbackTests: XCTestCase {
  func testOnlyNewStarsExpand() {
    let time = Date(timeIntervalSinceReferenceDate: 100)
    let next = time.addingTimeInterval(0.1)
    var feedback = RatingFeedback(selected: Rating(stars: 2))
    XCTAssertTrue(feedback.stars.allSatisfy { $0 == nil })
    feedback.changed(from: Rating(stars: 2), to: Rating(stars: 4), now: time)
    XCTAssertEqual(feedback.stars, [nil, nil, time, time, nil])
    feedback.changed(from: Rating(stars: 4), to: Rating(stars: 5), now: next)
    XCTAssertEqual(feedback.stars, [nil, nil, time, time, next])
    feedback.changed(from: Rating(stars: 5), to: Rating(stars: 2))
    XCTAssertTrue(feedback.stars.allSatisfy { $0 == nil })
  }

  func testSelectionAndIndependentGlows() throws {
    let match = try XCTUnwrap(Review.fits.firstIndex(of: "一致"))
    let ideal = try XCTUnwrap(Review.reasons.firstIndex(of: "理想的"))
    let time = Date(timeIntervalSinceReferenceDate: 100)
    let both = Rating(fit: match, reason: ideal)
    var feedback = RatingFeedback(selected: both, now: time)
    XCTAssertEqual(feedback.glow(for: 2), time)
    XCTAssertEqual(feedback.glow(for: 3), time)
    XCTAssertNil(feedback.glow(for: 1))
    let fitOnly = Rating(fit: match)
    feedback.changed(from: both, to: fitOnly)
    XCTAssertNil(feedback.glow(for: 3))
    XCTAssertEqual(feedback.glow(for: 2), time)
    let next = time.addingTimeInterval(1)
    feedback.changed(from: fitOnly, to: both, now: next)
    XCTAssertEqual(feedback.glow(for: 3), next)
    XCTAssertEqual(feedback.glow(for: 2), time)
    XCTAssertEqual(RatingGlow.strength(elapsed: 0), 0)
    XCTAssertEqual(RatingGlow.strength(elapsed: 0.08), 1)
    XCTAssertGreaterThan(RatingGlow.strength(elapsed: 0.25), 0)
    XCTAssertEqual(RatingGlow.strength(elapsed: 0.5), 0)
  }

  func testReviewSwitchAndRepeat() {
    let store = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? FileManager.default.removeItem(at: store) }
    let review = Review(store: store)
    review.items = ["a", "b"].map {
      Segment(
        name: $0, revision: "x", plugin: "Synth", id: $0, absolutePath: nil, startFrame: 0,
        endFrame: 1)
    }
    review.turn(1, 4)
    XCTAssertNotNil(review.feedback.stars[3])
    review.turn(1, -1)
    review.press(87)
    XCTAssertEqual(review.rating.stars, 3)
    XCTAssertNil(review.feedback.stars[3])
    review.turn(2, 3)
    review.turn(3, 7)
    XCTAssertNotNil(review.feedback.fit)
    XCTAssertNotNil(review.feedback.reason)
    review.select(1)
    XCTAssertNil(review.feedback.fit)
    XCTAssertNil(review.feedback.reason)
    review.select(0)
    XCTAssertNotNil(review.feedback.fit)
    XCTAssertNotNil(review.feedback.reason)
    XCTAssertTrue(review.feedback.stars.allSatisfy { $0 == nil })
  }
}
