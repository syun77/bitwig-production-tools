import Foundation

struct ChordTarget {
  let project: String
  let track: Int
  let name: String
  let slot: Int
  let preset: String
  let plugin: String

  private var args: Fields { ["track_index": track, "device_index": slot] }

  // End notes before attacks at a shared boundary. Repeated pitches count only once.
  static func peak(_ notes: [Fields], from: Double = -.infinity, to: Double = .infinity) throws
    -> Int
  {
    var events = [(beat: Double, pitch: Int, delta: Int)]()
    for note in notes {
      guard let start = note["content_beat"] as? Double,
        let length = note["duration_beats"] as? Double, length > 0,
        let key = note["midi_note"] as? Int, (0...127).contains(key)
      else { throw URLError(.cannotParseResponse) }
      let begin = max(from, start)
      let end = min(to, start + length) - 0.00001
      if end <= begin || note["muted"] as? Bool == true || note["velocity"] as? Double == 0 {
        continue
      }
      events.append((begin, key, 1))
      events.append((end, key, -1))
    }
    events.sort { $0.beat == $1.beat ? $0.delta < $1.delta : $0.beat < $1.beat }
    var counts = [Int: Int]()
    var maximum = 0
    for event in events {
      counts[event.pitch, default: 0] += event.delta
      if counts[event.pitch] == 0 { counts[event.pitch] = nil }
      maximum = max(maximum, counts.count)
    }
    return maximum
  }

  func requiredNotes(call: MCPCall) async throws -> Int {
    func clips(_ result: Fields) throws -> [Fields] {
      guard result["truncated"] as? Bool != true,
        let tracks = result["tracks"] as? [Fields],
        let current = tracks.first(where: { $0["index"] as? Int == track }),
        current["name"] as? String == name, let rows = current["clips"] as? [Fields]
      else { throw MCPFailure(message: "MIDI取得不完全") }
      return rows
    }
    let list = try await call(
      "arrangement_get_note_clips", ["track_index": track, "detail": "summary"])
    if list["clip_count"] as? Int == 0 { return 0 }
    var maximum = 0
    var cache = [String: [Fields]]()
    for clip in try clips(list) where clip["muted"] as? Bool != true {
      guard let index = clip["index"] as? Int, let ref = clip["content_ref"] as? String,
        let length = clip["duration_beats"] as? Double, length > 0
      else { throw URLError(.cannotParseResponse) }
      if cache[ref] == nil {
        let result = try await call(
          "arrangement_get_note_clips",
          ["track_index": track, "clip_index": index, "detail": "notes", "max_notes": 2000])
        guard let row = try clips(result).first, row["content_ref"] as? String == ref,
          let notes = row["notes"] as? [Fields], notes.count == clip["content_note_count"] as? Int
        else { throw MCPFailure(message: "MIDI変更または取得上限") }
        cache[ref] = notes
      }
      let notes = cache[ref] ?? []
      let start = clip["content_start_beat"] as? Double ?? 0
      var end = start + length
      if let loop = clip["loop"] as? Fields {
        guard let first = loop["start_beat"] as? Double,
          let period = loop["duration_beats"] as? Double,
          period > 0, start < first + period
        else { throw MCPFailure(message: "ループ範囲不明") }
        let boundary = first + period
        if end > boundary {
          maximum = max(
            maximum, try Self.peak(notes, from: first, to: min(boundary, first + end - boundary)))
          end = boundary
        }
      }
      maximum = max(maximum, try Self.peak(notes, from: start, to: end))
    }
    return maximum
  }

  private func check(call: MCPCall) async throws {
    let details = try await call(
      "get_track_details", ["track_target": "track", "track_index": track])
    let chain = try await call("device_chain_list", ["track_index": track])
    let snapshot = try await call("project_snapshot", [:])
    guard snapshot["project_name"] as? String == project,
      let selected = snapshot["selected_track"] as? Fields, selected["index"] as? Int == track,
      selected["name"] as? String == name, details["name"] as? String == name,
      (details["devices"] as? [Fields])?.contains(where: {
        $0["index"] as? Int == slot && $0["type"] as? String == "instrument"
          && VoiceProbe.canonical($0["name"] as? String ?? "") == plugin
      }) == true,
      (chain["devices"] as? [Fields])?.contains(where: {
        $0["device_index"] as? Int == slot && $0["name"] as? String == preset
      }) == true
    else { throw MCPFailure(message: "対象が変わったか音源が未準備です") }
  }

  func adjust(call: MCPCall) async -> String {
    var attempted = false
    do {
      let needed = try await requiredNotes(call: call)
      guard needed > 1 else { return needed == 0 ? "MIDIなし・設定維持" : "単音・設定維持" }
      guard VoiceProbe.supported.contains(plugin) else { return "⚠ 調整不可・対象外" }
      try await check(call: call)
      let params = try await VoiceProbe.parameters(plugin, args, probing: needed, call: call)
      let changes = ChordControl.plan(plugin, params, needed)
      for change in changes {
        try Task.checkCancellation()
        try await check(call: call)
        var request = args
        request["parameter"] = change.path
        request["value"] = change.value
        attempted = true
        _ = try await call("plugin_parameters", request)
      }
      let final = attempted ? try await VoiceProbe.parameters(plugin, args, call: call) : params
      try await check(call: call)
      let verified = changes.allSatisfy { change in
        final[change.key]?.path == change.path && final[change.key]?.display == change.display
      }
      guard verified else { return "⚠ 調整結果を確認できません・現在値を確認" }
      return summary(
        Voicing.read(plugin, final.mapValues(\.display)), needed: needed, attempted: attempted)
    } catch {
      return "⚠ " + (attempted ? "調整中断・現在値を確認" : "調整なし") + "・" + error.localizedDescription
    }
  }

  private func summary(_ voice: Voicing, needed: Int, attempted: Bool) -> String {
    let label = attempted ? "自動調整" : "コード対応"
    if voice.mode == .poly && voice.glide == false, let count = voice.voices, count >= needed {
      return "\(label)済み・Poly \(count)・Glide OFF"
    }
    let status =
      attempted
      ? "一部調整"
      : (voice.mode == .poly && voice.glide != true && (voice.voices ?? needed) >= needed
        ? "要確認" : "調整不可")
    let limit = voice.mode == .poly && voice.voices == nil ? "Poly 上限不明" : voice.label
    let glide = voice.glide.map { $0 ? "Glide ON" : "Glide OFF" } ?? "Glide不明"
    return "⚠ \(status)・\(limit)・\(glide)（必要\(needed)音）"
  }
}
