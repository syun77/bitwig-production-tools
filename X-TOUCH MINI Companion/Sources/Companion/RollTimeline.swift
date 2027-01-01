import Foundation

extension EditorClip {
  var playable: Double { min(length, arrangementLength) }

  func timeRange(_ a: Double, _ b: Double, snap: RollSnap) -> Range<Double>? {
    func bound(_ t: Double) -> Double {
      if t >= length { return length }
      return min(length, max(0, snap.snap(t)))
    }
    let start = bound(min(a,b)), end = bound(max(a,b))
    return end > start ? start..<end : nil
  }

  func scrub(at beat: Double, near key: Int) -> EditorNote? {
    notes.lazy.filter { !$0.muted && $0.beat <= beat && beat < $0.end }
      .min { abs($0.key - key) < abs($1.key - key) }
  }
}

struct RollLoop {
  let document: String
  let range: Range<Double>
  let original: Range<Double>
  let wasEnabled: Bool

  enum Conflict: Error { case changed }

  private static func state(_ snapshot: Fields) throws -> (name: String, playing: Bool, range: Range<Double>, enabled: Bool) {
    guard let name = snapshot["project_name"] as? String, !name.isEmpty,
      let tr = snapshot["transport"] as? Fields, tr["recording"] as? Bool == false,
      let playing = tr["playing"] as? Bool,
      let start = tr["loop_start_beat"] as? Double, start >= 0,
      let duration = tr["loop_duration_beats"] as? Double, duration > 0,
      let enabled = tr["loop_active"] as? Bool
    else { throw MCPFailure(message: "録音状態とループ設定を確認してください") }
    return (name, playing, start..<(start + duration), enabled)
  }

  static func perform(clip: EditorClip, selection: Range<Double>?, restoring previous: RollLoop?,
                      call: MCPCall) async throws -> RollLoop? {
    let (name, playing, current, enabled) = try state(await call("project_snapshot", [:]))
    func check() async throws {
      let result = try await call("arrangement_selected_note_clips", ["editor": true])
      guard EditorClip.matches(result, revision: clip.revision),
        result["document"] as? String == clip.document else {
        throw MCPFailure(message: "選択が変わったため再生操作を中止しました")
      }
      try Task.checkCancellation()
    }
    func setLoop(_ range: Range<Double>, _ active: Bool) async throws {
      _ = try await call("transport_control", ["action":"loop", "project_name":name,
        "start_beat":range.lowerBound, "end_beat":range.upperBound, "enabled":active])
    }
    try await check()
    if let previous {
      guard clip.document == previous.document, enabled,
        abs(current.lowerBound - previous.range.lowerBound) < 1e-5,
        abs(current.upperBound - previous.range.upperBound) < 1e-5 else {
        throw Conflict.changed
      }
      if playing { _ = try await call("transport_stop", [:]) }
      try await setLoop(previous.original, previous.wasEnabled)
      return nil
    }
    guard let selection, !selection.isEmpty, selection.lowerBound >= 0,
      selection.upperBound <= clip.playable, clip.arrangementStart >= 0
    else { throw MCPFailure(message: "再生できる範囲内で区間を選択してください") }
    let start = clip.arrangementStart + selection.lowerBound
    let range = start..<(clip.arrangementStart + selection.upperBound)
    try await setLoop(range, true)
    do {
      _ = try await call("transport_control", ["action":"seek","project_name":name,"beat":start])
      if !playing {
        try await check()
        let (activeName, _, _, _) = try state(await call("project_snapshot", [:]))
        guard activeName == name else { throw MCPFailure(message:"プロジェクトが変わりました") }
        _ = try await call("transport_start", [:])
      }
    } catch {
      if !Task.isCancelled, (try? await check()) != nil,
        let latest = try? state(await call("project_snapshot", [:])),
        latest.name == name, latest.enabled, latest.range == range {
        try? await setLoop(current, enabled)
      }
      throw error
    }
    return RollLoop(document: clip.document, range: range, original: current, wasEnabled: enabled)
  }
}
