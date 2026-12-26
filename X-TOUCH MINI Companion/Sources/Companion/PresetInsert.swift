import Foundation

enum PresetInsert {
  static func send(_ item: Segment, autoChord: Bool) async throws -> String {
    let session = MCPSession()
    defer { session.close() }
    try await session.connect()
    return try await load(item, autoChord: autoChord, call: session.call)
  }

  static func load(
    _ item: Segment, autoChord: Bool, attempts: Int = 10, call: MCPCall
  ) async throws -> String {
    guard let id = item.id, item.absolutePath == nil, let plugin = item.plugin,
      let revision = item.revision
    else { throw MCPFailure(message: "プリセットの情報が不足しています。試聴一覧を更新してください。") }
    let snapshot = try await call("project_snapshot", [:])
    guard snapshot["audio_engine_active"] as? Bool == true else {
      throw MCPFailure(message: "Bitwig のオーディオエンジンを有効にしてください。")
    }
    guard let project = snapshot["project_name"] as? String,
      let track = snapshot["selected_track"] as? Fields,
      let index = track["index"] as? Int, let name = track["name"] as? String,
      let type = track["type"] as? String, ["instrument", "hybrid"].contains(type)
    else { throw MCPFailure(message: "Bitwig で楽器またはハイブリッドトラックを選択してください。") }

    let search = try await call("preset_search", ["preset_id": id])
    guard let preset = (search["presets"] as? [Fields])?.first,
      preset["id"] as? String == id, preset["name"] as? String == item.name,
      preset["plugin"] as? String == plugin, preset["render_revision"] as? String == revision
    else { throw MCPFailure(message: "試聴した音色と索引が一致しません。試聴一覧を更新してください。") }

    var args: Fields = [
      "project_name": project, "track_index": index, "preset_id": id,
      "dry_run": true,
    ]
    let target = try await call("preset_load", args)
    guard target["track_name"] as? String == name, let replace = target["replace"] as? Bool,
      let slot = target["device_index"] as? Int, let path = target["preset_path"] as? String
    else { throw MCPFailure(message: "対象トラックを確認できません。選択を確認してください。") }
    args["dry_run"] = false
    args["replace"] = replace
    let result: Fields
    do {
      result = try await call("preset_load", args)
    } catch let error as URLError {
      throw MCPFailure(
        message: "読み込み要求の応答がありません。再試行前に Bitwig で「\(name)」を確認してください。\n" + error.localizedDescription)
    }
    guard result["requested"] as? Bool == true else {
      throw MCPFailure(message: "Bitwig が読み込み要求を受け付けませんでした。")
    }

    // The host loads plug-ins asynchronously. Retry reads only.
    let expected = URL(fileURLWithPath: path).deletingPathExtension().lastPathComponent
    for attempt in 0..<attempts {
      if attempt > 0 { try await Task.sleep(for: .milliseconds(350)) }
      let chain = try await call("device_chain_list", ["track_index": index])
      if let devices = chain["devices"] as? [Fields],
        devices.contains(where: {
          $0["device_index"] as? Int == slot && $0["name"] as? String == expected
        })
      {
        let receipt = "\(replace ? "置換" : "挿入")済み  ·  \(name)  ·  \(item.name)"
        guard autoChord else { return receipt }
        let target = ChordTarget(
          project: project, track: index, name: name, slot: slot, preset: expected, plugin: plugin)
        let status = await target.adjust(call: call)
        return status + "  ·  " + receipt
      }
    }
    throw MCPFailure(message: "「\(name)」で読み込み結果を確認できません。Bitwig の音源とプラグインの状態を確認してください。")
  }
}
