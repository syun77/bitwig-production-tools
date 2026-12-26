import Foundation

enum VoiceProbe {
  static let supported = [
    "Sylenth1", "Spire", "Serum 2", "ZENOLOGY", "Xpand!2", "KORG M1", "Hive", "VPS Avenger",
  ]

  static func inspect(_ item: Segment, session: MCPSession, refresh: Bool) async throws -> Voicing {
    guard let plugin = item.plugin, let id = item.id, let revision = item.revision,
      item.isPreset, supported.contains(plugin)
    else { return .unknown("対象外の音源です。") }
    let lookup = try await session.call("preset_search", ["preset_id": id])
    guard let preset = (lookup["presets"] as? [Fields])?.first,
      preset["id"] as? String == id, preset["name"] as? String == item.name,
      preset["render_revision"] as? String == revision, preset["plugin"] as? String == plugin,
      let path = preset["preset_path"] as? String, path.hasSuffix(".bwpreset")
    else { return .unknown("索引に一致する保存版がありません。") }
    return try await Task.detached(priority: .utility) {
      let stamp = VoiceCache.stamp(path)
      let cache = try? VoiceCache()
      if !refresh, let stamp,
        let cached = try? cache?.lookup(id, plugin: plugin, path: path, stamp: stamp)
      {
        return cached
      }
      let voice = try read(plugin: plugin, path: path)
      if let stamp, let cache {
        do { try cache.save(voice, id: id, plugin: plugin, path: path, stamp: stamp) } catch {
          NSLog("VoiceCache: %@", error.localizedDescription)
        }
      }
      return voice
    }.value
  }

  static func read(plugin: String, path: String) throws -> Voicing {
    guard
      let executable = Bundle.main.executableURL?.deletingLastPathComponent()
        .appendingPathComponent("VoiceProbe"),
      FileManager.default.isExecutableFile(atPath: executable.path)
    else { throw MCPFailure(message: "VoiceProbe が未導入です。") }
    let task = Process()
    task.executableURL = executable
    task.arguments = [plugin, path]
    task.standardError = FileHandle.nullDevice
    let out = Pipe()
    task.standardOutput = out
    try task.run()
    let data = out.fileHandleForReading.readDataToEndOfFile()
    task.waitUntilExit()
    guard task.terminationStatus == 0 else {
      throw MCPFailure(message: "保存版の読み込みに失敗しました（\(task.terminationStatus)）。")
    }
    return Voicing.read(plugin, try JSONDecoder().decode([String: String].self, from: data))
  }
}

extension VoiceProbe {
  static func live() async throws -> (String, Voicing) {
    let session = MCPSession()
    defer { session.close() }
    try await session.connect()
    return try await current(call: session.call)
  }

  static func current(call: MCPCall) async throws -> (
    String, Voicing
  ) {
    let snapshot = try await call("project_snapshot", [:])
    guard let track = snapshot["selected_track"] as? Fields, let index = track["index"] as? Int,
      let name = track["name"] as? String
    else { throw MCPFailure(message: "楽器トラックを選択してください。") }
    let details = try await call(
      "get_track_details", ["track_target": "track", "track_index": index])
    let instruments = (details["devices"] as? [Fields] ?? []).filter {
      $0["type"] as? String == "instrument"
    }
    guard details["name"] as? String == name, instruments.count == 1,
      let device = instruments.first,
      let slot = device["index"] as? Int, let raw = device["name"] as? String
    else {
      throw MCPFailure(message: "メインチェーンに音源が1つあるトラックを選んでください。")
    }
    let plugin = canonical(raw)
    guard supported.contains(plugin) else { throw MCPFailure(message: "対象外の音源です（\(raw)）。") }
    let args: Fields = ["track_index": index, "device_index": slot]
    let fields = try await parameters(plugin, args, call: call).mapValues(\.display)
    let finalDetails = try await call(
      "get_track_details", ["track_target": "track", "track_index": index])
    let sameDevice = (finalDetails["devices"] as? [Fields] ?? []).contains {
      $0["index"] as? Int == slot && $0["name"] as? String == raw
    }
    let after = try await call("project_snapshot", [:])
    guard sameDevice, snapshot["project_name"] as? String == after["project_name"] as? String,
      let selected = after["selected_track"] as? Fields, selected["index"] as? Int == index,
      selected["name"] as? String == name
    else {
      throw MCPFailure(message: "選択が変わりました。もう一度確認してください。")
    }
    return ("\(name) · \(plugin)", Voicing.read(plugin, fields))
  }

  static func canonical(_ raw: String) -> String {
    let aliases = [
      "M1": "KORG M1", "Serum2": "Serum 2", "Avenger": "VPS Avenger", "Xpand!": "Xpand!2",
    ]
    return aliases[raw] ?? raw
  }

  struct Parameter {
    let path: String
    let display: String
    let options: [Fields]
  }

  static func parameters(_ plugin: String, _ args: Fields, probing: Int? = nil, call: MCPCall)
    async throws -> [String: Parameter]
  {
    let list = try await call("plugin_parameters", args)
    guard let params = list["parameters"] as? [Fields] else { throw URLError(.cannotParseResponse) }
    var fields = [String: Parameter]()
    var seen = Set<String>()
    for p in params {
      guard let label = p["name"] as? String, let path = p["parameter"] as? String else { continue }
      let key = (label.components(separatedBy: "/").last ?? label).lowercased()
      guard relevant(key, plugin: plugin, path: path) else { continue }
      guard seen.insert(key).inserted else {
        fields[key] = nil
        continue
      }
      var request = args
      request["parameter"] = path
      if let probing {
        request["display_values"] = ChordControl.samples(plugin, key, probing)
      }
      try Task.checkCancellation()
      let result = try await call("plugin_parameters", request)
      guard let current = (result["parameters"] as? [Fields])?.first,
        current["name"] as? String == label, let display = current["display_value"] as? String,
        probing == nil || current["parameter"] as? String == path
      else { continue }
      let options =
        (current["choices"] as? [Fields] ?? []) + (current["display_values"] as? [Fields] ?? [])
      fields[key] = Parameter(path: path, display: display, options: options)
    }
    return fields
  }

  private static func relevant(_ name: String, plugin: String, path: String) -> Bool {
    let key = name.lowercased()
    switch plugin {
    case "Sylenth1": return ["mono legato", "polyphony", "porta time", "porta mode"].contains(key)
    case "Serum 2":
      return ["mono toggle", "legato", "polyphony", "porta time", "porta always"].contains(key)
    case "Spire": return ["mode", "poly", "glide"].contains(key)
    case "Hive":
      return ["mode", "glide", "voices"].contains(key)
        && ["pid8", "pid9", "pidb"].contains(
          path.components(separatedBy: "/").last?.lowercased() ?? "")
    case "ZENOLOGY":
      return ["solo sw", "key mode", "tone common level", "portamento time", "porta time"].contains(
        key)
    case "Xpand!2":
      return key.range(
        of: #"^part [a-d] (on|voice mode|polyphony|glide)$"#, options: .regularExpression) != nil
    case "VPS Avenger":
      return key.range(of: #"^pitch[1-8] porta\.(mode|time)$"#, options: .regularExpression) != nil
    case "KORG M1":
      return [
        "voice assign", "voice mode", "key mode", "polyphony", "portamento sw", "portamento time",
      ].contains(key)
    default: return false
    }
  }
}
