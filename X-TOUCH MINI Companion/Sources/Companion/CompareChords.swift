import Foundation

enum ChordMode: String, CaseIterable {
  case simultaneous = "同時音"
  case beat = "1拍"
  case off = "オフ"
}

struct CompareChords {
  struct Span: Equatable {
    let start: Int
    var end: Int
    let name: String
  }
  private struct Event {
    let tick, key, delta: Int
  }
  private struct Shape {
    let root: Int
    let suffix: String
    let omittedFifth: Bool
  }

  private static let notes = ["C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"]
  // All intervals are relative to the candidate root. Keep ambiguous spellings
  // in preference order after exact matches and root-position voicings.
  private static let lookup: [Int: [Shape]] = {
    let patterns: [(String, [Int])] = [
      ("", [0, 4, 7]), ("m", [0, 3, 7]), ("dim", [0, 3, 6]), ("aug", [0, 4, 8]),
      ("sus4", [0, 5, 7]), ("sus2", [0, 2, 7]),
      ("7", [0, 4, 7, 10]), ("maj7", [0, 4, 7, 11]), ("m7", [0, 3, 7, 10]),
      ("m(maj7)", [0, 3, 7, 11]), ("m7♭5", [0, 3, 6, 10]), ("dim7", [0, 3, 6, 9]),
      ("6", [0, 4, 7, 9]), ("m6", [0, 3, 7, 9]), ("7sus4", [0, 5, 7, 10]),
      ("add9", [0, 2, 4, 7]), ("m(add9)", [0, 2, 3, 7]),
      ("9", [0, 2, 4, 7, 10]), ("maj9", [0, 2, 4, 7, 11]), ("m9", [0, 2, 3, 7, 10]),
      ("7♭9", [0, 1, 4, 7, 10]), ("7♯9", [0, 3, 4, 7, 10]),
      ("6/9", [0, 2, 4, 7, 9]), ("m11", [0, 2, 3, 5, 7, 10]), ("13", [0, 2, 4, 7, 9, 10]),
    ]
    var result = [Int: [Shape]]()
    for (suffix, offsets) in patterns {
      for root in 0..<12 {
        let mask = offsets.reduce(0) { $0 | (1 << ((root + $1) % 12)) }
        result[mask, default: []].append(Shape(root: root, suffix: suffix, omittedFifth: false))
        if offsets.contains(7), offsets.contains(10) || offsets.contains(11) {
          let reduced = mask & ~(1 << ((root + 7) % 12))
          result[reduced, default: []].append(Shape(root: root, suffix: suffix, omittedFifth: true))
        }
      }
    }
    return result
  }()

  private static func label(mask: Int, bass: Int) -> String? {
    guard let choices = lookup[mask] else { return nil }
    func rank(_ shape: Shape) -> Int {
      (shape.omittedFifth ? 2 : 0) + (shape.root == bass ? 0 : 1)
    }
    guard let best = choices.min(by: { rank($0) < rank($1) }) else { return nil }
    return notes[best.root] + best.suffix + (best.root == bass ? "" : "/" + notes[bass])
  }

  private(set) var spans = [Span]()

  init(notes: [RollNote] = [], mode: ChordMode = .simultaneous) {
    guard mode != .off, !notes.isEmpty else { return }
    var events = [Event]()
    events.reserveCapacity(notes.count * 2)
    for n in notes where n.end > n.start {
      // Round outwards to include held and staggered notes in each touched beat.
      let start = mode == .beat ? Int(floor(Double(n.start) / 960)) * 960 : n.start
      let end = mode == .beat ? Int(ceil(Double(n.end) / 960)) * 960 : n.end
      events.append(Event(tick: start, key: n.key, delta: 1))
      events.append(Event(tick: end, key: n.key, delta: -1))
    }
    events.sort { $0.tick < $1.tick }
    var counts = [Int](repeating: 0, count: 128)
    var pitchCounts = [Int](repeating: 0, count: 12)
    var mask = 0
    var i = 0
    while i < events.count {
      let tick = events[i].tick
      repeat {
        let event = events[i]
        let pc = event.key % 12
        counts[event.key] += event.delta
        pitchCounts[pc] += event.delta
        if pitchCounts[pc] > 0 { mask |= 1 << pc } else { mask &= ~(1 << pc) }
        i += 1
      } while i < events.count && events[i].tick == tick
      guard i < events.count, mask.nonzeroBitCount >= 3,
        let bass = counts.firstIndex(where: { $0 > 0 }),
        let name = Self.label(mask: mask, bass: bass % 12)
      else { continue }
      if let last = spans.last, last.end == tick, last.name == name {
        spans[spans.count - 1].end = events[i].tick
      } else {
        spans.append(Span(start: tick, end: events[i].tick, name: name))
      }
    }
  }

  func visible(in range: ClosedRange<Int>) -> ArraySlice<Span> {
    var low = 0
    var high = spans.count
    while low < high {
      let mid = (low + high) / 2
      if spans[mid].end <= range.lowerBound { low = mid + 1 } else { high = mid }
    }
    return spans[low...].prefix { $0.start <= range.upperBound }
  }

  func name(at tick: Int) -> String? { visible(in: tick...tick).first?.name }
}
