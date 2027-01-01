import Foundation

struct CompareScale: Equatable {
  let title: String
  private let rootPitchClass: Int
  private let pitches: Set<Int>

  init?(snapshot: Fields) {
    guard let scale = snapshot["global_scale"] as? Fields,
      let name = scale["scale_type"] as? String,
      let intervals = Self.intervals[name.lowercased()],
      let root = scale["root_note"] as? String,
      let key = Self.pitchClass(root)
    else { return nil }
    title = "\(root) \(name)"
    rootPitchClass = key
    pitches = Set(intervals.map { ($0 + key) % 12 })
  }

  func isRoot(_ note: Int) -> Bool { note % 12 == rootPitchClass }
  func contains(_ note: Int) -> Bool { pitches.contains(note % 12) }

  private static func pitchClass(_ root: String) -> Int? {
    let note = root.prefix { $0 != "/" }.trimmingCharacters(in: .whitespaces).lowercased()
    guard let letter = note.first,
      let base = ["c": 0, "d": 2, "e": 4, "f": 5, "g": 7, "a": 9, "b": 11][String(letter)]
    else { return nil }
    switch note.dropFirst() {
    case "": return base
    case "#", "♯": return (base + 1) % 12
    case "b", "♭": return (base + 11) % 12
    default: return nil
    }
  }

  // Semitone offsets from the project root for Bitwig's named scales.
  private static let intervals: [String: [Int]] = [
    "major": [0, 2, 4, 5, 7, 9, 11],
    "minor": [0, 2, 3, 5, 7, 8, 10],
    "dorian": [0, 2, 3, 5, 7, 9, 10],
    "phrygian": [0, 1, 3, 5, 7, 8, 10],
    "lydian": [0, 2, 4, 6, 7, 9, 11],
    "mixolydian": [0, 2, 4, 5, 7, 9, 10],
    "locrian": [0, 1, 3, 5, 6, 8, 10],
    "harmonic major": [0, 2, 4, 5, 7, 8, 11],
    "harmonic minor": [0, 2, 3, 5, 7, 8, 11],
    "overtone scale": [0, 2, 4, 6, 7, 9, 10],
    "jazz minor": [0, 2, 3, 5, 7, 9, 11],
    "blues major": [0, 2, 3, 4, 7, 9],
    "blues minor": [0, 3, 5, 6, 7, 10],
    "double harmonic major": [0, 1, 4, 5, 7, 8, 11],
    "double harmonic minor": [0, 2, 3, 6, 7, 8, 11],
    "whole tone": [0, 2, 4, 6, 8, 10],
    "half-diminished": [0, 2, 3, 5, 6, 8, 10],
    "diminished wh": [0, 2, 3, 5, 6, 8, 9, 11],
    "diminished hw": [0, 1, 3, 4, 6, 7, 9, 10],
    "major pentatonic": [0, 2, 4, 7, 9],
    "minor pentatonic": [0, 3, 5, 7, 10],
    "major triad": [0, 4, 7],
    "minor triad": [0, 3, 7]
  ]
}
