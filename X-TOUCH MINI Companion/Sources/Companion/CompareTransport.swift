import Foundation

struct CompareTransport: Equatable {
  let playing: Bool
  let tick: Int

  init(playing: Bool, tick: Int) {
    self.playing = playing
    self.tick = tick
  }

  init(snapshot: Fields) throws {
    guard let transport = snapshot["transport"] as? Fields,
      let playing = transport["playing"] as? Bool,
      let beat = transport["current_beat"] as? Double, abs(beat) <= 1e9
    else { throw MCPFailure(message: "再生位置を取得できません") }
    self.init(playing: playing, tick: Int((beat * 960).rounded()))
  }

  func position(in clip: RollClip, absolute: Bool) -> Int? {
    guard tick >= clip.start, tick < clip.start + clip.length else { return nil }
    return absolute ? tick : tick - clip.start
  }

  static func target(_ focus: Int?, in clip: RollClip, absolute: Bool) -> Int? {
    guard let focus else { return nil }
    let tick = absolute ? focus : clip.start + focus
    guard tick >= 0, tick >= clip.start, tick < clip.start + clip.length else { return nil }
    return tick
  }

  static func seek(tick: Int, document: String, call: MCPCall) async throws {
    let snapshot = try await call("project_snapshot", [:])
    guard let name = snapshot["project_name"] as? String, !name.isEmpty,
      let transport = snapshot["transport"] as? Fields,
      transport["recording"] as? Bool == false
    else { throw MCPFailure(message: "録音状態と曲名を確認してください") }
    let current = try await call("arrangement_selected_note_clips", ["identity_only": true])
    guard current["document"] as? String == document else {
      throw MCPFailure(message: "曲が切り替わりました。選択の自動更新をお待ちください")
    }
    try Task.checkCancellation()
    let reply = try await call(
      "transport_control",
      [
        "action": "seek", "project_name": name, "beat": Double(tick) / 960,
      ])
    guard reply["requested"] as? Bool == true else {
      throw MCPFailure(message: "位置の移動を確認できません")
    }
  }
}

struct RollViewport {
  let extent: ClosedRange<Int>
  let zoom: Int

  var width: Int { max(1, (extent.upperBound - extent.lowerBound) >> zoom) }
  func range(center: Int) -> ClosedRange<Int> {
    let left = max(extent.lowerBound, min(center - width / 2, extent.upperBound - width))
    return left...(left + width)
  }

  func anchoredCenter(in old: ClosedRange<Int>, fraction: Double) -> Int {
    old.lowerBound + Int((fraction * Double(old.upperBound - old.lowerBound - width)).rounded())
      + width / 2
  }
}

extension CompareTransport {
  @MainActor static func observe(
    document: () -> String?, controllerLive: () -> Bool,
    scale: (CompareScale?) -> Void, position: (CompareTransport?) -> Void
  ) async {
    while !Task.isCancelled {
      do {
        if document() == nil {
          try await Task.sleep(nanoseconds: 300_000_000)
          continue
        }
        let session = MCPSession()
        defer { session.close() }
        try await session.connect()
        while !Task.isCancelled, let id = document() {
          let snapshot = try await session.call("project_snapshot", [:])
          guard !Task.isCancelled, id == document() else { break }
          scale(CompareScale(snapshot: snapshot))
          if controllerLive() {
            try await Task.sleep(nanoseconds: 750_000_000)
            continue
          }
          let transport = try CompareTransport(snapshot: snapshot)
          position(transport)
          try await Task.sleep(nanoseconds: transport.playing ? 100_000_000 : 300_000_000)
        }
      } catch {
        guard !Task.isCancelled else { return }
        scale(nil)
        if !controllerLive() { position(nil) }
        try? await Task.sleep(nanoseconds: 1_000_000_000)
      }
    }
  }
}
