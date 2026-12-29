import XCTest
@testable import Companion

final class CompareScaleTests: XCTestCase {
  func testScaleRows() throws {
    func scale(_ root: String, _ type: String) -> CompareScale? {
      CompareScale(snapshot: ["global_scale": ["root_note": root, "scale_type": type]])
    }
    let minor = try XCTUnwrap(scale("A", "Minor"))
    XCTAssertEqual((60...72).filter(minor.contains), [60, 62, 64, 65, 67, 69, 71, 72])
    let relativeMajor = try XCTUnwrap(scale("C", "Major"))
    XCTAssertNotEqual(relativeMajor, minor)
    XCTAssertEqual((48...72).filter(relativeMajor.isRoot), [48, 60, 72])
    XCTAssertEqual((48...72).filter(minor.isRoot), [57, 69])
    let major = try XCTUnwrap(scale("A", "Major"))
    XCTAssertTrue(major.contains(61))
    XCTAssertFalse(major.contains(60))
    XCTAssertEqual(scale("D♭", "Major"), scale("C#", "Major"))
    XCTAssertEqual(scale("F♯ / G♭", "Dorian"), scale("Gb", "Dorian"))
    XCTAssertNotEqual(scale("A", "Harmonic Minor"), minor)
    XCTAssertNil(scale("A", "Custom"))
    XCTAssertNil(CompareScale(snapshot: [:]))
  }
}
