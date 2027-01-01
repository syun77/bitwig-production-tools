import Foundation

extension CompareScale {
  // A tie goes down. Search only playable pitches, including at the MIDI limits.
  func nearest(_ key: Int) -> Int {
    for distance in 0...11 {
      if key >= distance, contains(key - distance) { return key - distance }
      if key + distance <= 127, contains(key + distance) { return key + distance }
    }
    return key
  }

  var sevenDegrees: Bool { (0..<12).filter(contains).count == 7 }
}

enum RollStamp: String, CaseIterable {
  case major = "Major", minor = "Minor", dominant = "7", major7 = "Major 7", minor7 = "Minor 7"
  case sus2 = "Sus2", sus4 = "Sus4", add9 = "Add9", dim = "Dim", aug = "Aug", power = "Power"
  case triad = "ダイアトニック 3和音", seventh = "ダイアトニック 4和音"

  var diatonic: Bool { self == .triad || self == .seventh }

  func keys(root: Int, scale: CompareScale?) -> [Int] {
    let intervals: [Int]
    switch self {
    case .major: intervals = [0, 4, 7]
    case .minor: intervals = [0, 3, 7]
    case .dominant: intervals = [0, 4, 7, 10]
    case .major7: intervals = [0, 4, 7, 11]
    case .minor7: intervals = [0, 3, 7, 10]
    case .sus2: intervals = [0, 2, 7]
    case .sus4: intervals = [0, 5, 7]
    case .add9: intervals = [0, 4, 7, 14]
    case .dim: intervals = [0, 3, 6]
    case .aug: intervals = [0, 4, 8]
    case .power: intervals = [0, 7]
    case .triad, .seventh:
      guard let scale, scale.sevenDegrees else { return [] }
      let base = scale.nearest(root)
      let degrees = (base..<(base + 12)).filter(scale.contains)
      return stride(from: 0, through: self == .triad ? 4 : 6, by: 2).map { degrees[$0] }
    }
    return intervals.map { root + $0 }
  }
}

extension CompareChords {
  init(editorNotes: [EditorNote], mode: ChordMode) {
    guard mode != .off else { self.init(); return }
    self.init(notes: editorNotes.compactMap { n in
      guard !n.muted, (0...127).contains(n.key) else { return nil }
      return RollNote(start: Int((n.beat * 960).rounded()), end: Int((n.end * 960).rounded()),
        key: n.key, velocity: Int((n.velocity * 127).rounded()))
    }, mode: mode)
  }
}

extension RollSettings {
  func voiced(_ notes: [EditorNote]) -> [EditorNote] {
    guard inversions != 0 else { return notes }
    var result = notes
    for group in Dictionary(grouping: notes.indices, by: { notes[$0].beat }).values {
      guard Set(group.map { notes[$0].key }).count >= 2 else { continue }
      for _ in 0..<abs(inversions) {
        let keys = group.map { result[$0].key }
        let edge = inversions > 0 ? keys.min()! : keys.max()!
        for index in group where result[index].key == edge {
          result[index].key += inversions > 0 ? 12 : -12
        }
      }
    }
    return result
  }
}
