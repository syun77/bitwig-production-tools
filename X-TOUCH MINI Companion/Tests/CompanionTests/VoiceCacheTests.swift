import Foundation
import SQLite3
import XCTest

@testable import Companion

final class VoiceCacheTests: XCTestCase {
  func testCacheTracksPresetAndPreviewRevision() throws {
    let root = URL.temporaryDirectory.appending(path: UUID().uuidString)
    try FileManager.default.createDirectory(
      at: root.appending(path: "Hive"), withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let preset = root.appending(path: "Hive/Keys.bwpreset")
    try Data([1]).write(to: preset)
    let file = root.appending(path: "index.sqlite3")
    var db: OpaquePointer?
    XCTAssertEqual(sqlite3_open(file.path, &db), SQLITE_OK)
    defer { sqlite3_close(db) }
    XCTAssertEqual(
      sqlite3_exec(
        db,
        """
        CREATE TABLE presets(relative TEXT PRIMARY KEY,plugin TEXT,stamp TEXT);
        INSERT INTO presets VALUES('Hive/Keys.bwpreset','Hive','stamp');
        CREATE TABLE preset_previews(source TEXT PRIMARY KEY,version TEXT, preview TEXT);
        INSERT INTO preset_previews VALUES('Hive/Keys.bwpreset','stamp','{"revision":"r1"}');
        """, nil, nil, nil), SQLITE_OK)
    let cache = try VoiceCache(database: file)
    let token = try XCTUnwrap(VoiceCache.stamp(preset.path))
    func preview(_ revision: String = "r1") throws -> Voicing? {
      try cache.preview("id", plugin: "Hive", revision: revision, name: "Keys", library: root)
    }
    for voice in [
      Voicing.unknown("unknown"),
      Voicing.read("Hive", ["Mode": "poly", "Voices": "8", "Glide": "0"]),
    ] {
      try cache.save(voice, id: "id", plugin: "Hive", path: preset.path, stamp: token)
      XCTAssertEqual(try preview(), voice)
      XCTAssertNil(try preview("r2"))
    }
    XCTAssertEqual(
      sqlite3_exec(db, "UPDATE preset_voicings SET analyzer_version=0", nil, nil, nil), SQLITE_OK)
    XCTAssertNil(try preview())
    try cache.save(.unknown("test"), id: "id", plugin: "Hive", path: preset.path, stamp: token)
    try Data([1, 2]).write(to: preset)
    XCTAssertNil(try preview())
    XCTAssertThrowsError(
      try cache.save(.unknown("test"), id: "id", plugin: "Hive", path: preset.path, stamp: token))
  }
}
