import SwiftUI

extension Segment {
  var prefersSampler: Bool {
    guard absolutePath != nil, id == nil else { return false }
    if kind == "one_shot" { return true }
    // Some indexed drum kits have no kind tag. Keep loops and long files opt-in.
    guard kind == nil || kind == "unknown", let durationSeconds, durationSeconds > 0,
      durationSeconds <= 1, !name.localizedCaseInsensitiveContains("loop")
    else { return false }
    let tokens = name.lowercased().split { !$0.isLetter }.map(String.init)
    return !Set(tokens).isDisjoint(with: [
      "kick", "kicks", "bd", "snare", "clap", "hat", "hihat", "rim", "tom", "perc",
    ])
  }

  var original: URL? {
    guard id == nil, let path = absolutePath, path.hasPrefix("/"), let sourceStamp,
      FileManager.default.isReadableFile(atPath: path)
    else { return nil }
    let parts = sourceStamp.split(separator: "/", maxSplits: 1)
    var info = stat()
    guard parts.count == 2, stat(path, &info) == 0, info.st_mode & S_IFMT == S_IFREG,
      Int64(parts[0]) == info.st_size
    else { return nil }
    let date = String(parts[1])
    let seconds = String(date.prefix(19)) + "Z"
    let nanos = String(date.dropFirst(19).dropLast()).dropFirst()
    guard date.hasSuffix("Z"), let time = ISO8601DateFormatter().date(from: seconds),
      Int(time.timeIntervalSince1970) == info.st_mtimespec.tv_sec,
      Int((String(nanos) + "000000000").prefix(9)) == info.st_mtimespec.tv_nsec
    else { return nil }
    return URL(fileURLWithPath: path)
  }
}

struct SampleChoice: Identifiable {
  let id = UUID()
  let expires = Date().addingTimeInterval(60)
  let targets: [SampleTarget]
}

struct SampleTarget: Decodable, Equatable {
  var projectName = "", trackName = ""
  let target, deviceName, chainId: String
  let deviceIndex, trackIndex: Int
  let padId, samplePath, padName: String?
  let note, samplerIndex: Int?
  enum CodingKeys: String, CodingKey {
    case target, deviceName, chainId, deviceIndex, trackIndex, padId, samplePath, padName, note,
      samplerIndex
  }
  var device: String {
    "\(deviceIndex + 1)  "
      + (deviceName.isEmpty ? (note == nil ? "Sampler" : "Drum Machine") : deviceName)
  }
  var pad: String {
    guard let note else { return "" }
    return "\(note)  " + (padName ?? "") + (target == "drum_pad" ? "  空き" : "  使用中")
  }
  var label: String { [trackName, device, pad].filter { !$0.isEmpty }.joined(separator: " › ") }
  func sameLocation(_ other: Self) -> Bool {
    projectName == other.projectName && trackName == other.trackName && chainId == other.chainId
      && deviceIndex == other.deviceIndex && note == other.note
      && (target == "drum_pad"
        ? other.target == "pad_sampler"
        : padId == other.padId && samplerIndex == other.samplerIndex && target == other.target)
  }
}

enum SampleInsert {
  static func targets(_ call: MCPCall, allowEmpty: Bool = false) async throws -> [SampleTarget] {
    let result = try await call("sample_targets", [:])
    guard let project = result["project_name"] as? String,
      let track = result["track_name"] as? String,
      let rows = result["targets"] as? [Fields]
    else { throw URLError(.cannotParseResponse) }
    let decoder = JSONDecoder()
    decoder.keyDecodingStrategy = .convertFromSnakeCase
    var targets = try decoder.decode(
      [SampleTarget].self, from: JSONSerialization.data(withJSONObject: rows))
    guard allowEmpty || !targets.isEmpty else {
      throw MCPFailure(message: "Sampler または Drum Machine を追加してください。")
    }
    for i in targets.indices {
      targets[i].projectName = project
      targets[i].trackName = track
    }
    return targets
  }

  // A MIDI phrase can span several pitches. Only an explicit choice should target one pad.
  static func mainSampler(_ call: MCPCall, valid: () -> Bool) async throws -> SampleTarget? {
    let available = try await targets(call, allowEmpty: true)
    let main = available.filter { $0.target == "sampler" }
    if main.count == 1 { return main[0] }
    if !available.isEmpty { return nil }

    let snapshot = try await call("project_snapshot", [:])
    guard snapshot["audio_engine_active"] as? Bool == true,
      let project = snapshot["project_name"] as? String,
      let selected = snapshot["selected_track"] as? Fields,
      let index = selected["index"] as? Int, let name = selected["name"] as? String,
      let type = selected["type"] as? String, ["instrument", "hybrid"].contains(type)
    else { throw MCPFailure(message: "楽器トラックを選択し、オーディオエンジンを有効にしてください。") }
    let chain = try await call("device_chain_list", ["track_index": index])
    guard chain["track_name"] as? String == name, chain["truncated"] as? Bool == false,
      let devices = chain["devices"] as? [Fields], devices.isEmpty
    else { throw MCPFailure(message: "空のトラックまたは Single Sampler を選択してください。既存デバイスは変更していません。") }
    let current = try await call("project_snapshot", [:])
    guard valid(), current["project_name"] as? String == project,
      let track = current["selected_track"] as? Fields, track["index"] as? Int == index,
      track["name"] as? String == name
    else { throw MCPFailure(message: "選択が変わりました。") }
    let result = try await call(
      "utility_device",
      [
        "action": "insert", "project_name": project,
        "track_index": index, "utility": "sampler",
      ])
    let uncertain = MCPFailure(message: "Sampler の追加を確認できません。再実行前に Bitwig を確認してください。")
    guard result["requested"] as? Bool == true else { throw uncertain }
    for _ in 0..<8 {
      try await Task.sleep(for: .milliseconds(250))
      guard valid() else { throw uncertain }
      let rows = try await targets(call, allowEmpty: true)
      if rows.isEmpty { continue }
      guard rows.count == 1, let target = rows.first, target.projectName == project,
        target.trackIndex == index, target.deviceIndex == 0, target.target == "sampler",
        target.samplePath == nil, target.trackName == name || target.trackName == "Sampler"
      else { throw uncertain }
      return target
    }
    throw uncertain
  }

  static func load(
    _ item: Segment, _ manifest: URL, _ target: SampleTarget, _ call: MCPCall,
    valid: () -> Bool
  ) async throws -> SampleTarget {
    let changed = MCPFailure(message: "挿入先または原音が変わりました。選び直してください。")
    let uncertain = MCPFailure(message: "反映未確認。再実行前に Bitwig の素材を確認してください。")
    guard let source = item.original, let stamp = item.sourceStamp, let position = item.position,
      try await targets(call).contains(target), valid()
    else { throw changed }
    var args: Fields = [
      "manifest_path": manifest.path, "position": position,
      "project_name": target.projectName, "track_name": target.trackName,
      "track_index": target.trackIndex,
      "device_index": target.deviceIndex, "target": target.target, "chain_id": target.chainId,
      "source_path": source.path, "source_stamp": stamp, "replace": target.samplePath != nil,
      "dry_run": true,
    ]
    args["note"] = target.note
    args["sampler_index"] = target.samplerIndex
    args["pad_id"] = target.padId
    args["expected_path"] = target.samplePath
    let preview = try await call("sample_load", args)
    guard preview["status"] as? String == "validated",
      preview["absolute_path"] as? String == source.path,
      preview["previous_sample_path"] as? String == target.samplePath, valid(),
      item.original == source
    else { throw changed }
    args["dry_run"] = false
    let response: Fields
    do { response = try await call("sample_load", args) } catch let failure as MCPFailure {
      throw failure
    } catch { throw uncertain }
    let pad = target.target == "drum_pad"
    guard response["status"] as? String == (pad ? "requested" : "loaded") else { throw uncertain }
    for _ in 0..<(pad ? 8 : 1) {
      if pad { try await Task.sleep(for: .milliseconds(250)) }
      guard valid(), let rows = try? await targets(call) else { throw uncertain }
      if let loaded = rows.first(where: target.sameLocation), let path = loaded.samplePath,
        pad || response["sample_path"] as? String == path
      {
        if source.path == path { return loaded }
        // Bitwig may copy the original into the project.
        let matches = await Task.detached {
          FileManager.default.contentsEqual(atPath: source.path, andPath: path)
        }.value
        if matches { return loaded }
      }
    }
    throw uncertain
  }
}

struct SampleConfirm: View {
  @ObservedObject var review: Review
  let choice: SampleChoice
  @State private var device = -1
  @State private var selection = -1
  var body: some View {
    let rows = choice.targets
    let devices = Set(rows.map(\.deviceIndex)).sorted()
    VStack(spacing: 16) {
      Text("挿入先を確認").font(.title2.bold())
      Text(rows[0].projectName + "  ›  " + rows[0].trackName)
      Picker(
        "デバイス",
        selection: Binding(
          get: { device },
          set: { value in
            device = value
            selection = rows.firstIndex { $0.deviceIndex == value && $0.note == nil } ?? -1
          })
      ) {
        Text("選択してください").tag(-1)
        ForEach(devices, id: \.self) { id in
          Text(rows.first { $0.deviceIndex == id }?.device ?? "").tag(id)
        }
      }
      if rows.contains(where: { $0.deviceIndex == device && $0.note != nil }) {
        Picker("パッド", selection: $selection) {
          Text("ノート番号を選択").tag(-1)
          ForEach(rows.indices.filter { rows[$0].deviceIndex == device }, id: \.self) { i in
            Text(rows[i].pad).tag(i)
          }
        }
      }
      if rows.indices.contains(selection), let old = rows[selection].samplePath {
        Text("置換元　" + URL(fileURLWithPath: old).lastPathComponent).foregroundStyle(.orange)
      }
      Text("原音　" + (review.current?.name ?? "")).lineLimit(2)
      Text("以後の INSERT は同じ場所の素材を差し替えます。").foregroundStyle(.secondary)
      HStack {
        Button("試聴に戻る") { review.choice = nil }
        Button(
          rows.indices.contains(selection) && rows[selection].samplePath != nil
            ? "素材を置換" : "素材を読み込む"
        ) {
          if rows.indices.contains(selection) { review.confirmSample(rows[selection]) }
        }.disabled(!rows.indices.contains(selection)).buttonStyle(.borderedProminent)
      }
    }.frame(width: 460).frame(maxWidth: .infinity, maxHeight: .infinity).background(
      Color(white: 0.105)
    )
    .onAppear {
      if devices.count == 1 {
        device = devices[0]
        if rows[0].note == nil { selection = 0 }
      }
    }
  }
}
