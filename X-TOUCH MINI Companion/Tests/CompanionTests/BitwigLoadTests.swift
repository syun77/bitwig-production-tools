import SQLite3
import XCTest

@testable import Companion

final class BitwigLoadTests: XCTestCase {
  func testLookupOnlyAcceptsMatchingPreset() throws {
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let file = root.appendingPathComponent("index.sqlite3")
    var db: OpaquePointer?
    XCTAssertEqual(sqlite3_open(file.path, &db), SQLITE_OK)
    defer { sqlite3_close(db) }
    let hash = String(repeating: "a", count: 64)
    let sql = """
      CREATE TABLE presets(relative TEXT, stamp TEXT, plugin TEXT);
      CREATE TABLE preset_previews(source TEXT, version TEXT, preview TEXT);
      INSERT INTO presets VALUES ('Test/音色.bwpreset','1','Test');
      INSERT INTO preset_previews VALUES ('Test/音色.bwpreset','1','{"revision":"r","wavSha256":"\(hash)"}');
      """
    XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK)
    let id = BitwigLoad.presetID("Test/音色.bwpreset")
    XCTAssertEqual(BitwigLoad.presetID("abc"), "90015098-3cd2-3fb0-9696-3f7d28e17f72")
    func lookup(_ value: String?, _ revision: String = "r") -> URL? {
      let item = Segment(
        name: "音色", revision: revision, plugin: "Test", id: value, absolutePath: nil, startFrame: 0,
        endFrame: 10)
      return BitwigLoad.confirmation(item, database: file)
    }
    XCTAssertEqual(
      lookup(id)?.absoluteString, "http://127.0.0.1:61169/audition?id=\(id)&wav=\(hash)")
    XCTAssertNil(lookup(nil))
    XCTAssertNil(lookup("other"))
    XCTAssertNil(lookup(id, "changed"))
    XCTAssertEqual(sqlite3_exec(db, "UPDATE presets SET stamp='2'", nil, nil, nil), SQLITE_OK)
    XCTAssertNil(lookup(id))
  }
}
