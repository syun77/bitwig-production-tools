import Foundation

struct ChordControl {
  let key: String
  let path: String
  let value: Double
  let display: String

  // Query the vendor's formatter first. Never send a guessed normalized value.
  static func samples(_ plugin: String, _ key: String, _ needed: Int) -> [Double] {
    switch (plugin, key) {
    case ("Spire", "mode"), ("Spire", "poly"): return (0..<16).map { Double($0) / 999 }
    case ("Hive", "voices"): return (0...7).map { Double($0) / 7 }
    case ("Xpand!2", _) where key.hasSuffix(" polyphony"):
      return [Double(min(64, needed) - 1) / 63, 1]
    case (_, "polyphony"): return (1...16).map { Double($0) / 16 }
    default: return [0, 1]
    }
  }

  static func plan(_ plugin: String, _ params: [String: VoiceProbe.Parameter], _ needed: Int)
    -> [Self]
  {
    guard needed > 1 else { return [] }
    var changes = [Self]()
    func clean(_ raw: String) -> String {
      raw.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
    }
    func current(_ key: String) -> String { clean(params[key]?.display ?? "") }
    func choose(_ key: String, rank: (String) -> Int?) {
      guard let parameter = params[key], rank(current(key)) == nil else { return }
      var best: Self?
      var score = Int.max
      for option in parameter.options {
        guard let label = option["display_value"] as? String,
          let value = option["value"] as? Double,
          (0...1).contains(value), let priority = rank(clean(label)), priority < score
        else { continue }
        score = priority
        best = Self(key: key, path: parameter.path, value: value, display: label)
      }
      if let best { changes.append(best) }
    }
    func off(_ key: String) {
      guard ["on", "1", "true", "legato", "mono", "poly", "poly legato"].contains(current(key))
      else { return }
      choose(key) { ["off", "false", "0"].contains($0) ? 0 : nil }
    }
    func glide(_ key: String) {
      guard Voicing.timeValue(current(key)) == true else { return }
      choose(key) { Voicing.timeValue($0) == false ? 0 : nil }
    }
    func poly(_ key: String) {
      let mode = current(key).components(separatedBy: "_")[0]
      guard ["mono", "monophonic", "legato"].contains(mode) || (mode == "duo" && needed > 2) else {
        return
      }
      choose(key) { ["poly", "polyphonic", "poly_1", "poly_2"].firstIndex(of: $0) }
    }
    func count(_ key: String) {
      guard let n = Int(current(key)), n >= 0, n < needed else { return }
      choose(key) {
        guard let n = Int($0), n >= needed else { return nil }
        return n
      }
    }
    switch plugin {
    case "Sylenth1":
      off("mono legato")
      count("polyphony")
      glide("porta time")
    case "Serum 2":
      off("mono toggle")
      off("legato")
      off("porta always")
      count("polyphony")
      glide("porta time")
    case "Spire":
      poly("mode")
      count("poly")
      glide("glide")
    case "Hive":
      poly("mode")
      count("voices")
      glide("glide")
    case "Xpand!2":
      for prefix in ["part a ", "part b ", "part c ", "part d "]
      where ["on", "1", "true"].contains(current(prefix + "on")) {
        poly(prefix + "voice mode")
        count(prefix + "polyphony")
        glide(prefix + "glide")
      }
    case "KORG M1":
      if let key = ["voice assign", "key mode", "voice mode"].first(where: { params[$0] != nil }) {
        poly(key)
        count("polyphony")
        off("portamento sw")
        glide("portamento time")
      }
    case "ZENOLOGY":
      if (Int(current("tone common level")) ?? 0) > 0 {
        off("solo sw")
        glide("portamento time")
      } else if ["mono", "poly", "legato"].contains(current("key mode")) {
        poly("key mode")
        glide("porta time")
      }
    case "VPS Avenger":
      for i in 1...8 {
        let prefix = "pitch\(i) porta."
        if Voicing.timeValue(current(prefix + "time")) == true { off(prefix + "mode") }
      }
    default: break
    }
    return changes
  }
}
