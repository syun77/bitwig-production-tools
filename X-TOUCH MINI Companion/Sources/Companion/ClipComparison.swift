import Foundation

struct ClipSelection: Decodable {
  struct Track: Decodable, Equatable {
    let index: Int
    let name: String
    let clips: [Clip]
    var colorRgb: Int? = nil
  }
  struct Clip: Decodable, Equatable {
    struct Loop: Decodable, Equatable { let startBeat, durationBeats: Double }
    struct Note: Decodable, Equatable {
      let contentBeat, durationBeats, velocity: Double
      let midiNote: Int
      let muted: Bool?
      var releaseVelocity: Double? = nil
      var noteIndex: Int? = nil, channel: Int? = nil
    }
    let index: Int
    let name: String?
    let startBeat, durationBeats: Double
    let contentStartBeat: Double?
    let loop: Loop?
    let notes: [Note]
    let contentNoteCount: Int
    let contentRef: String?
    var colorRgb: Int? = nil
  }
  let document: String
  let excluded, unmatched: Int
  let tracks: [Track]
  let truncated: Bool

  static func decode(_ data: Data) throws -> ClipSelection {
    let decoder = JSONDecoder()
    decoder.keyDecodingStrategy = .convertFromSnakeCase
    return try decoder.decode(Self.self, from: data)
  }

  static func read(byTrack: Bool, call: MCPCall) async throws -> Self {
    if byTrack { return try await readTracks(call: call) }
    let data = try await call("arrangement_selected_note_clips", [:])
    return try decode(JSONSerialization.data(withJSONObject: data))
  }

  func sameTargets(as other: Self, byTrack: Bool) -> Bool {
    guard document == other.document, tracks.map(\.index) == other.tracks.map(\.index) else {
      return false
    }
    return byTrack || zip(tracks, other.tracks).allSatisfy { lhs, rhs in
      lhs.clips.elementsEqual(rhs.clips) {
        $0.index == $1.index && $0.contentRef == $1.contentRef
      }
    }
  }

  static func readTracks(call: MCPCall) async throws -> Self {
    let data = try await call("arrangement_selected_note_clips", ["selected_tracks": true])
    guard data["scope"] as? String == "tracks" else {
      throw MCPFailure(message: "トラック取得対応の Bitwig MCP を読み込んでください")
    }
    return try decode(JSONSerialization.data(withJSONObject: data))
  }

  func rows(byTrack: Bool = false) throws -> [RollClip] {
    guard !truncated, unmatched == 0 else {
      throw MCPFailure(message: byTrack ? "アレンジャーのトラックを選択してください" : "選択の一部を照合できません。クリップ本体を選択してください")
    }
    guard tracks.flatMap(\.clips).reduce(0, { $0 + $1.notes.count }) <= 20000 else {
      throw MCPFailure(message: "合計が20,000音を超えます")
    }
    var limit = 50000
    var rows = [RollClip]()
    for track in tracks {
      for clip in track.clips {
        rows.append(try RollClip(track: track, clip: clip, remaining: &limit))
      }
    }
    if byTrack {
      let end = max(960, rows.map { $0.start + $0.length }.max() ?? 0)
      let groups = Dictionary(grouping: rows, by: \.track)
      return tracks.map { RollClip(track: $0, clips: groups[$0.index] ?? [], end: end) }
    }
    return rows.sorted { ($0.start, $0.track, $0.index) < ($1.start, $1.track, $1.index) }
  }
}

struct RollNote: Hashable {
  let start, end, key, velocity: Int
  var length: Int { end - start }
  func moved(_ offset: Int) -> Self {
    Self(start: start + offset, end: end + offset, key: key, velocity: velocity)
  }
}

struct RollClip {
  let track, index: Int
  let title: String
  let colorRgb: Int?
  let start, length: Int
  let notes: [RollNote]

  // Track lanes share beat zero and include the gaps between clips.
  init(track: ClipSelection.Track, clips: [RollClip], end: Int) {
    self.track = track.index
    colorRgb = track.colorRgb
    index = -1
    title = "\(track.index + 1)  \(track.name)"
    start = 0
    length = end
    notes = clips.flatMap { clip in clip.notes.map { $0.moved(clip.start) } }
  }

  init(track: ClipSelection.Track, clip: ClipSelection.Clip, remaining: inout Int) throws {
    self.track = track.index
    colorRgb = clip.colorRgb ?? track.colorRgb
    index = clip.index
    title = "\(track.index + 1)  \(track.name)  /  \(clip.name ?? "#\(index + 1)")"
    let invalid = MCPFailure(message: "\(title) の長さ・ループ・ノートを確認してください")
    guard clip.contentNoteCount == clip.notes.count, clip.durationBeats > 0,
      clip.durationBeats < 1e9, abs(clip.startBeat) < 1e9
    else { throw invalid }
    start = Int((clip.startBeat * 960).rounded())
    length = Int((clip.durationBeats * 960).rounded())
    let offset = clip.contentStartBeat ?? 0
    let loop = clip.loop
    if let loop, loop.durationBeats * 960 < 1 { throw invalid }
    var output = [RollNote]()
    for n in clip.notes where n.muted != true && n.durationBeats > 0 {
      guard (0...127).contains(n.midiNote) else { throw invalid }
      var at = n.contentBeat - offset
      var repeatBy: Double?
      if let loop {
        guard n.contentBeat < loop.startBeat + loop.durationBeats else { continue }
        if n.contentBeat >= loop.startBeat {
          repeatBy = loop.durationBeats
          at += max(0, floor((-at - n.durationBeats) / loop.durationBeats) + 1) * loop.durationBeats
        }
      }
      while at < clip.durationBeats {
        let end = min(clip.durationBeats, at + n.durationBeats)
        if end > max(0, at) {
          guard remaining > 0 else { throw MCPFailure(message: "ループ展開後の合計が50,000音を超えます") }
          remaining -= 1
          let on = Int((max(0, at) * 960).rounded())
          let off = Int((end * 960).rounded())
          output.append(
            RollNote(
              start: on, end: off, key: n.midiNote,
              velocity: Int((min(1, max(0, n.velocity)) * 127).rounded())))
        }
        guard let step = repeatBy, at + step > at else { break }
        at += step
      }
    }
    notes = output
  }
}

struct NoteDifference {
  struct Pair {
    let a: RollNote?
    let b: RollNote?
    var common: Bool { a == b }
    var start: Int { a?.start ?? b?.start ?? 0 }
    var lengthChanged: Bool { a != nil && b != nil && a?.length != b?.length }
    var velocityChanged: Bool { a != nil && b != nil && a?.velocity != b?.velocity }
  }
  private struct Position: Hashable {
    let start, key: Int
    init(_ n: RollNote) {
      start = n.start
      key = n.key
    }
  }
  let pairs: [Pair]
  let stops: [Int]
  let summary: String

  init(_ a: [RollNote], _ b: [RollNote]) {
    let left = Dictionary(grouping: a, by: Position.init)
    let right = Dictionary(grouping: b, by: Position.init)
    var result = [Pair]()
    for point in Set(left.keys).union(right.keys) {
      var counts = Dictionary(grouping: right[point] ?? [], by: { $0 }).mapValues(\.count)
      var rest = [RollNote]()
      for n in left[point] ?? [] {
        if counts[n, default: 0] > 0 {
          counts[n, default: 0] -= 1
          result.append(Pair(a: n, b: n))
        } else {
          rest.append(n)
        }
      }
      func order(_ l: RollNote, _ r: RollNote) -> Bool {
        (l.length, l.velocity) < (r.length, r.velocity)
      }
      rest.sort(by: order)
      let other = counts.flatMap { Array(repeating: $0.key, count: $0.value) }.sorted(by: order)
      for i in 0..<max(rest.count, other.count) {
        result.append(Pair(a: i < rest.count ? rest[i] : nil, b: i < other.count ? other[i] : nil))
      }
    }
    pairs = result.sorted {
      ($0.start, $0.a?.key ?? $0.b?.key ?? 0) < ($1.start, $1.a?.key ?? $1.b?.key ?? 0)
    }
    stops = Set(pairs.lazy.filter { !$0.common }.map(\.start)).sorted()
    let counts = [
      ("−", pairs.filter { $0.b == nil }.count), ("＋", pairs.filter { $0.a == nil }.count),
      ("長さ", pairs.filter(\.lengthChanged).count), ("強弱", pairs.filter(\.velocityChanged).count),
    ]
    summary =
      stops.isEmpty
      ? "比較項目が一致" : counts.filter { $0.1 > 0 }.map { "\($0.0)\($0.1)" }.joined(separator: "  ")
  }
}

extension ClipSelection {
  // Editing a single clip often drops the rest of the arranger selection.
  // Keep the original comparison set, checking both event slot and content identity.
  func refreshed(call: MCPCall) async throws -> ClipSelection? {
    let response = try await call("arrangement_selected_note_clips", [:])
    guard response["document"] as? String == document else { return nil }
    let current = try Self.decode(JSONSerialization.data(withJSONObject: response))
    guard !current.truncated else { throw MCPFailure(message: "ノート取得上限を超えました") }
    var result = [Track]()
    var readIndividual = false
    for track in tracks {
      let live = current.tracks.first { $0.index == track.index }
      var name = live?.name ?? track.name
      var color = live?.colorRgb ?? track.colorRgb
      var clips = [Clip]()
      for clip in track.clips {
        try Task.checkCancellation()
        var match = live?.clips.first { $0.index == clip.index }
        if match == nil {
          readIndividual = true
          let data = try await call(
            "arrangement_get_note_clips",
            [
              "detail": "notes", "track_index": track.index, "clip_index": clip.index,
              "max_notes": 2000,
            ])
          guard data["truncated"] as? Bool == false, let items = data["tracks"] as? [Fields],
            items.count == 1
          else { throw MCPFailure(message: "比較対象を再選択してください") }
          let decoder = JSONDecoder()
          decoder.keyDecodingStrategy = .convertFromSnakeCase
          let one = try decoder.decode(
            Track.self, from: JSONSerialization.data(withJSONObject: items[0]))
          if one.index == track.index {
            name = one.name
            color = one.colorRgb ?? color
            match = one.clips.first { $0.index == clip.index }
          }
        }
        guard let match, let ref = clip.contentRef, match.contentRef == ref else {
          throw MCPFailure(message: "クリップの位置または内容の参照が変わりました。上段1で選択固定を解除してください")
        }
        clips.append(match)
      }
      result.append(Track(index: track.index, name: name, clips: clips, colorRgb: color))
    }
    if readIndividual {
      let check = try await call("arrangement_selected_note_clips", ["identity_only": true])
      guard check["document"] as? String == document else { return nil }
    }
    return ClipSelection(
      document: document, excluded: excluded, unmatched: 0, tracks: result, truncated: false)
  }
}
