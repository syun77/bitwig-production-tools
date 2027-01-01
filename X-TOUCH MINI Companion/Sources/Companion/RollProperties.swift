import Foundation

struct RollProperties {
  enum Field: String, CaseIterable {
    case start = "開始 tick"
    case key = "音高"
    case length = "音長 tick"
    case velocity = "VEL"
    case release = "OFF"
    case channel = "CH"

    var bounds: ClosedRange<Int> {
      switch self {
      case .start: return 0...(32768 * 960)
      case .length: return 1...(32768 * 960)
      case .channel: return 1...16
      case .velocity: return 1...127
      case .key, .release: return 0...127
      }
    }

    var help: String {
      switch self {
      case .start: return "選択先頭の位置。クリップまたはループ先頭が0、四分音符は960 tick"
      case .key: return "最低音のMIDI番号（0〜127）。和音の音程差を維持します"
      case .length: return "音長。四分音符は960 tick"
      case .velocity: return "ベロシティ（1〜127）"
      case .release: return "リリースベロシティ（0〜127）"
      case .channel: return "MIDI チャンネル（1〜16）"
      }
    }
  }

  enum Mute: String, CaseIterable {
    case unchanged = "維持", on = "消音", off = "発音"
  }

  var text: [Field: String] = [:]
  var mute = Mute.unchanged

  subscript(field: Field) -> String {
    get { text[field] ?? "" }
    set { text[field] = newValue.isEmpty ? nil : newValue }
  }

  var issue: String? {
    for field in Field.allCases {
      guard let raw = text[field], !raw.isEmpty else { continue }
      let bounds = field.bounds
      guard let number = Int(raw), bounds.contains(number) else {
        return "\(field.rawValue) は \(bounds.lowerBound)〜\(bounds.upperBound) の整数で指定してください"
      }
    }
    return nil
  }

  static func hints(_ notes: [EditorNote]) -> [Field: String] {
    guard let first = notes.first else { return [:] }
    func common(_ value: (EditorNote) -> Int?) -> String {
      let initial = value(first)
      guard notes.allSatisfy({ value($0) == initial }) else { return "混在" }
      return initial.map(String.init) ?? "—"
    }
    return [
      .start: String(Int((notes.map(\.beat).min()! * 960).rounded())),
      .key: String(notes.map(\.key).min()!),
      .length: common { Int(($0.length * 960).rounded()) },
      .velocity: common { Int(($0.velocity * 127).rounded()) },
      .release: common { $0.releaseVelocity.map { Int(($0 * 127).rounded()) } },
      .channel: common { $0.channel + 1 }
    ]
  }

  func applying(to notes: [EditorNote]) -> [EditorNote] {
    guard !notes.isEmpty, issue == nil else { return notes }
    let values = text.compactMapValues { Int($0) }
    let shift = values[.start].map { Double($0) / 960 - notes.map(\.beat).min()! } ?? 0
    let transpose = values[.key].map { $0 - notes.map(\.key).min()! } ?? 0
    return notes.map { original in
      var note = original.shifted(by: shift, semitones: transpose)
      if let length = values[.length] { note.length = Double(length) / 960 }
      if let velocity = values[.velocity] { note.velocity = Double(velocity) / 127 }
      if let release = values[.release] { note.releaseVelocity = Double(release) / 127 }
      if let channel = values[.channel] { note.channel = channel - 1 }
      if mute != .unchanged { note.muted = mute == .on }
      return note
    }
  }
}
