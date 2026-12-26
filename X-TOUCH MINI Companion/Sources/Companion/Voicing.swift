import Foundation

/// Interpret vendor-formatted strings. A voice count and a glide setting are independent.
struct Voicing: Equatable {
  enum Mode: String, Equatable {
    case mono, poly, mixed, unknown
  }
  let mode: Mode
  let voices: Int?
  let glide: Bool?
  let detail: String

  var label: String {
    let base: String
    switch mode {
    case .mono: base = "Mono"
    case .poly: base = voices.map { "Poly \($0)" } ?? "Poly"
    case .mixed: base = "混在"
    case .unknown: base = "不明"
    }
    return base + (glide == true ? " ↗" : "")
  }

  func assessment(required: Int) -> String {
    let note: String
    switch mode {
    case .mono: note = "単音"
    case .poly:
      if let voices {
        note = voices < required ? "\(voices)音まで（\(required)音には不足）" : "\(voices)音設定"
      } else {
        note = "ポリ設定・上限不明"
      }
    case .mixed: note = "パートごとに発音方式が異なります"
    case .unknown: note = "同時発音数は判定できません"
    }
    let porta = glide.map { $0 ? "設定あり" : "オフ／時間ゼロ" } ?? "不明"
    return "\(note)　グライド \(porta)\n\(detail)"
  }

  static func unknown(_ reason: String) -> Self {
    Self(mode: .unknown, voices: nil, glide: nil, detail: reason)
  }

  static func timeValue(_ raw: String) -> Bool? {
    let number = raw.replacingOccurrences(of: ",", with: ".")
      .replacingOccurrences(of: #"\s*(ms|s)$"#, with: "", options: .regularExpression)
    guard let n = Double(number), n.isFinite, n >= 0 else { return nil }
    return n > 0
  }

  static func read(_ plugin: String, _ fields: [String: String]) -> Self {
    var values = [String: String]()
    for (key, value) in fields {
      values[key.lowercased()] = value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
    func value(_ key: String) -> String? { values[key.lowercased()] }
    func count(_ key: String) -> Int? {
      guard let n = Int(value(key) ?? ""), n > 0 else { return nil }
      return n
    }
    func time(_ key: String) -> Bool? { value(key).flatMap(Self.timeValue) }
    func toggle(_ key: String) -> Bool? {
      switch value(key) {
      case "on", "1", "true": return true
      case "off", "0", "false": return false
      default: return nil
      }
    }
    func voiceMode(_ raw: String?) -> Mode {
      switch raw?.split(separator: "_").first {
      case "poly", "polyphonic": return .poly
      case "mono", "monophonic", "legato": return .mono
      default: return .unknown
      }
    }
    func monoSwitch(_ name: String) -> Mode {
      toggle(name).map { $0 ? .mono : .poly } ?? .unknown
    }
    func result(_ mode: Mode, _ limit: Int?, _ glide: Bool?, _ reason: String = "") -> Self {
      let effective: Mode = limit == 1 ? .mono : mode
      let evidence = fields.sorted { $0.key < $1.key }.map { "\($0.key) = \($0.value)" }.joined(
        separator: " · ")
      return Self(
        mode: effective, voices: effective == .mono ? 1 : (effective == .poly ? limit : nil),
        glide: glide, detail: [reason, evidence].filter { !$0.isEmpty }.joined(separator: "\n"))
    }
    switch plugin {
    case "Sylenth1":
      return result(monoSwitch("Mono Legato"), count("Polyphony"), time("Porta Time"))
    case "Spire":
      return result(voiceMode(value("mode")), count("poly"), time("glide"))
    case "Serum 2":
      return result(monoSwitch("Mono Toggle"), count("Polyphony"), time("Porta Time"))
    case "Hive":
      let duo = value("Mode") == "duo"
      return result(
        duo ? .poly : voiceMode(value("Mode")), duo ? 2 : count("Voices"), time("Glide"))
    case "ZENOLOGY":
      if let mode = value("Mono/Poly") {
        let glide = toggle("Portamento SW").flatMap { $0 ? time("Portamento Time") : false }
        return result(voiceMode(mode), nil, glide, "ZEN-Core の保存設定")
      }
      // Inactive model banks also publish zeroes, including SOLO SW and PORTAMENTO TIME.
      let active = count("TONE COMMON LEVEL") != nil
      let mode = active ? monoSwitch("SOLO SW") : voiceMode(value("KEY MODE"))
      let glide = active ? time("PORTAMENTO TIME") : time("PORTA TIME")
      return result(
        mode, nil, active || glide == true ? glide : nil,
        active ? "" : "モデル別の初期値だけでは発音方式を確定できません。")
    case "Xpand!2":
      var modes = [Mode]()
      var limits = [Int]()
      var glides = [Bool]()
      for part in ["A", "B", "C", "D"] {
        let key = "Part \(part) "
        if toggle(key + "On") == false { continue }
        guard toggle(key + "On") == true else {
          modes.append(.unknown)
          continue
        }
        let limit = count(key + "Polyphony")
        modes.append(limit == 1 ? .mono : voiceMode(value(key + "Voice Mode")))
        if let limit { limits.append(limit) }
        if let glide = time(key + "Glide") { glides.append(glide) }
      }
      let mode: Mode
      if modes.contains(.poly) && modes.contains(.mono) {
        mode = .mixed
      } else if modes.allSatisfy({ $0 == modes.first }) {
        mode = modes.first ?? .unknown
      } else {
        mode = .unknown
      }
      let glide: Bool? =
        glides.contains(true)
        ? true : (!glides.isEmpty && glides.count == modes.count ? false : nil)
      return result(
        mode, mode == .poly && limits.count == modes.count ? limits.min() : nil,
        glide, "オンのパートの最小設定値。鍵域や音量は未考慮。")
    case "KORG M1":
      let timbres = (1...8).compactMap { value("Timbre \($0) Voice Assign") }.map(voiceMode)
      if !timbres.isEmpty {
        let mode: Mode =
          timbres.contains(.unknown)
          ? .unknown : (timbres.allSatisfy { $0 == timbres.first } ? timbres[0] : .mixed)
        return result(mode, nil, nil, "Combination 内の各音色の ASSIGN。鍵域やミュートは未考慮。")
      }
      let mode = voiceMode(value("Voice Assign") ?? value("Key Mode") ?? value("Voice Mode"))
      let porta = toggle("Portamento SW") ?? time("Portamento Time")
      return result(
        mode, count("Polyphony"), porta,
        mode == .unknown ? "Voice Assign が非公開です。各 TRACK の SOLO は発音方式とは別です。" : "")
    case "VPS Avenger":
      var settings = [Bool]()
      for i in 1...8 {
        let key = "PITCH\(i) Porta."
        guard let mode = value(key + "Mode") else { continue }
        if mode == "off" || time(key + "Time") == false {
          settings.append(false)
        } else if ["on", "mono", "legato", "poly", "poly legato"].contains(mode),
          time(key + "Time") == true
        {
          settings.append(true)
        }
      }
      let glide: Bool? = settings.contains(true) ? true : (settings.count == 8 ? false : nil)
      return result(
        voiceMode(value("Voice Mode")), count("Polyphony"), glide,
        "PITCH 1〜8 の設定。未使用の経路を含み、Porta.Mode は同時発音数を示しません。")
    default: return .unknown("対象外の音源です。")
    }
  }
}
