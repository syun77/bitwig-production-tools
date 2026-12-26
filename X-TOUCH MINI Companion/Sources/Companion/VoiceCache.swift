import Foundation
import SQLite3

/// Saved preset parameters only. Never store live device settings here.
final class VoiceCache {
  static let version = 1
  static let database = URL.homeDirectory.appending(path: ".bitwig-mcp/preset-index.sqlite3")
  private var db: OpaquePointer?
  private let copy = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

  init(database: URL = VoiceCache.database) throws {
    guard sqlite3_open_v2(database.path, &db, SQLITE_OPEN_READWRITE, nil) == SQLITE_OK else {
      sqlite3_close(db)
      db = nil
      throw CocoaError(.fileReadUnknown)
    }
    sqlite3_busy_timeout(db, 5000)
    try run(
      """
      CREATE TABLE IF NOT EXISTS preset_voicings(
        preset_id TEXT PRIMARY KEY, plugin TEXT NOT NULL, path TEXT NOT NULL,
        stamp TEXT NOT NULL, analyzer_version INTEGER NOT NULL,
        mode TEXT NOT NULL, voices INTEGER, glide INTEGER, detail TEXT NOT NULL,
        analyzed_at INTEGER NOT NULL)
      """)
  }
  deinit { sqlite3_close(db) }

  static func stamp(_ path: String) -> String? {
    var info = stat()
    guard stat(path, &info) == 0 else { return nil }
    return "\(info.st_size)/\(info.st_mtimespec.tv_sec * 1_000_000_000 + info.st_mtimespec.tv_nsec)"
  }

  private func run(_ sql: String, _ args: [String?] = [], row: ((OpaquePointer) -> Void)? = nil)
    throws
  {
    var query: OpaquePointer?
    defer { sqlite3_finalize(query) }
    guard sqlite3_prepare_v2(db, sql, -1, &query, nil) == SQLITE_OK, let query else {
      throw failure
    }
    for (i, value) in args.enumerated() {
      guard sqlite3_bind_text(query, Int32(i + 1), value, -1, copy) == SQLITE_OK else {
        throw failure
      }
    }
    switch sqlite3_step(query) {
    case SQLITE_DONE: break
    case SQLITE_ROW: row?(query)
    default: throw failure
    }
  }

  private var failure: NSError {
    NSError(
      domain: "VoiceCache", code: Int(sqlite3_errcode(db)),
      userInfo: [NSLocalizedDescriptionKey: String(cString: sqlite3_errmsg(db))])
  }

  // Fast path for saved presets with a matching preview revision. M1 uses its
  // native ID and is resolved by preset_search before checking this cache.
  func preview(
    _ id: String, plugin: String, revision: String, name: String,
    library: URL = URL.homeDirectory.appending(path: "Documents/Bitwig Studio/Library/Presets")
  ) throws -> Voicing? {
    var path: String?
    try run(
      """
      SELECT v.path FROM preset_voicings v
      JOIN presets p ON p.relative = substr(v.path,length(?)+2) AND p.plugin=v.plugin
      JOIN preset_previews r ON r.source=p.relative AND r.version=p.stamp
      WHERE v.preset_id=? AND v.plugin=? AND v.analyzer_version=?
      AND json_extract(r.preview,'$.revision')=?
      """, [library.path, id, plugin, String(Self.version), revision]
    ) { q in
      path = String(cString: sqlite3_column_text(q, 0))
    }
    guard let path, path.hasPrefix(library.path + "/"), path.hasSuffix("/" + name + ".bwpreset"),
      let stamp = Self.stamp(path)
    else { return nil }
    return try lookup(id, plugin: plugin, path: path, stamp: stamp)
  }

  func lookup(_ id: String, plugin: String, path: String, stamp: String) throws -> Voicing? {
    var result: Voicing?
    try run(
      """
      SELECT mode,voices,glide,detail FROM preset_voicings
      WHERE preset_id=? AND plugin=? AND path=? AND stamp=? AND analyzer_version=?
      """, [id, plugin, path, stamp, String(Self.version)]
    ) { q in
      guard let mode = Voicing.Mode(rawValue: String(cString: sqlite3_column_text(q, 0))) else {
        return
      }
      result = Voicing(
        mode: mode,
        voices: sqlite3_column_type(q, 1) == SQLITE_NULL ? nil : Int(sqlite3_column_int(q, 1)),
        glide: sqlite3_column_type(q, 2) == SQLITE_NULL ? nil : sqlite3_column_int(q, 2) != 0,
        detail: String(cString: sqlite3_column_text(q, 3)))
    }
    return result
  }

  func save(_ voice: Voicing, id: String, plugin: String, path: String, stamp: String) throws {
    guard Self.stamp(path) == stamp else { throw CocoaError(.fileReadUnknown) }
    try run(
      """
      INSERT OR REPLACE INTO preset_voicings
      (preset_id,plugin,path,stamp,analyzer_version,mode,voices,glide,detail,analyzed_at)
      VALUES(?,?,?,?,?,?,?,?,?,strftime('%s','now'))
      """,
      [
        id, plugin, path, stamp, String(Self.version), voice.mode.rawValue,
        voice.voices.map(String.init), voice.glide.map { $0 ? "1" : "0" }, voice.detail,
      ])
  }
}
