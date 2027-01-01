import Foundation

/// All indices in a gesture refer to the same snapshot.
struct RollChanges {
  var notes: [EditorNote] = []
  var deleted: Set<Int> = []
  var copying = false
  var selectResult = false
  var retained: Set<EditorNote.Location> = []
  var replaced: Set<Int> { copying ? deleted : deleted.union(notes.compactMap(\.index)) }

  func selection(in clip: EditorClip) -> Set<Int> {
    let wanted = selectResult ? Set(notes.map(\.location)) : retained
    guard !wanted.isEmpty else { return [] }
    let matches = clip.notes.filter { wanted.contains($0.location) }
    guard matches.count == wanted.count, Set(matches.map(\.location)) == wanted else { return [] }
    return Set(matches.compactMap(\.index))
  }
}

extension EditorNote {
  var lane: Int { channel * 128 + key }

  struct Location: Hashable {
    let key, channel, tick: Int
  }
  var location: Location {
    Location(key: key, channel: channel, tick: Int((beat * 96000).rounded()))
  }
  func adjusted(velocity value: Double) -> Self {
    var n = self
    n.velocity = min(1, max(1.0 / 127, value))
    return n
  }
}

extension EditorClip {
  func valid(_ change: RollChanges) -> Bool {
    let replaced = change.replaced
    guard notes.count - replaced.count + change.notes.count <= 20000,
      change.notes.count + change.deleted.count <= 20000,
      replaced.allSatisfy({ notes.indices.contains($0) }) else { return false }
    var lanes: [Int: [(Double, Double, Bool)]] = [:]
    for n in change.notes {
      guard n.beat >= 0, n.length > 0, n.end <= length + 0.000001,
        (0...127).contains(n.key), (0...15).contains(n.channel), (0...1).contains(n.velocity),
        n.releaseVelocity.map({ (0...1).contains($0) }) ?? true,
        !change.copying || n.index != nil else { return false }
      lanes[n.lane, default: []].append((n.beat, n.end, true))
    }
    for n in notes where !replaced.contains(n.index!) {
      lanes[n.lane]?.append((n.beat, n.end, false))
    }
    for lane in lanes.values {
      var end = -Double.infinity, editedEnd = -Double.infinity
      for (start, stop, edited) in lane.sorted(by: { $0.0 < $1.0 }) {
        if start + 0.000001 < (edited ? end : editedEnd) { return false }
        end = max(end, stop)
        if edited { editedEnd = max(editedEnd, stop) }
      }
    }
    return true
  }

  func request(_ change: RollChanges) -> Fields? {
    guard valid(change) else { return nil }
    let byIndex = Dictionary(uniqueKeysWithValues: notes.map { ($0.index!, $0) })
    var edits: [Fields] = change.deleted.sorted().map { ["action": "delete", "note_index": $0] }
    for note in change.notes {
      let source = note.index ?? note.copyFrom
      let original = source.flatMap { byIndex[$0] }
      guard original != nil || source == nil else { return nil }
      if original == note { continue }
      var patch: Fields = [:]
      if original?.beat != note.beat { patch["content_beat"] = note.beat + sourceStart }
      if original?.key != note.key { patch["midi_note"] = note.key }
      if original?.length != note.length { patch["duration_beats"] = note.length }
      if original?.velocity != note.velocity { patch["velocity"] = note.velocity }
      if original?.muted != note.muted && (original != nil || note.muted) { patch["muted"] = note.muted }
      if original?.channel != note.channel { patch["channel"] = note.channel }
      if let release = note.releaseVelocity, original?.releaseVelocity != release {
        patch["release_velocity"] = release
      }
      var item: Fields = ["note": patch]
      if let index = source {
        item["action"] = change.copying || note.copyFrom != nil ? "copy" : "update"
        item["note_index"] = index
      } else {
        item["action"] = "add"
      }
      edits.append(item)
    }
    guard !edits.isEmpty else { return nil }
    var args: Fields = ["track_index": track, "clip_index": clip, "expected_revision": revision]
    if edits.count == 1 && edits[0]["action"] as? String != "copy" {
      args.merge(edits[0]) { _, new in new }
    } else {
      args["action"] = "batch"
      args["edits"] = edits
    }
    return args
  }
}

struct RollBrush {
  let step: Double
  private(set) var cells: [Int: EditorNote] = [:]
  private var previous: (cell: Int, key: Int)?

  let velocity: Double
  let scale: CompareScale?
  init(snap: RollSnap, velocity: Double = 0.8, scale: CompareScale? = nil) {
    self.scale = scale
    step = snap.patternStep
    self.velocity = velocity
  }

  mutating func paint(beat: Double, key: Int, length: Double) {
    let cell = Int(floor(max(0, min(length.nextDown, beat)) / step))
    let start = previous ?? (cell, key)
    let distance = abs(cell - start.cell)
    for i in 0...distance {
      let column = start.cell + (cell < start.cell ? -i : i)
      let pitch = distance == 0 ? key : start.key + Int((Double(key - start.key) * Double(i) / Double(distance)).rounded())
      let time = Double(column) * step
      if cells.count > 20000 { break }
      cells[column] = EditorNote(index: nil, beat: time, length: min(length - time, step), key: scale?.nearest(pitch) ?? pitch, channel: 0, velocity: velocity)
    }
    previous = (cell, key)
  }
}

enum RollStroke {
  // Clip the segment against both rectangle axes so fast diagonals do not erase the bounding box.
  static func crosses(_ rect: CGRect, from a: CGPoint, to b: CGPoint) -> Bool {
    var low = 0.0, high = 1.0
    for (v, delta, lo, hi) in [(a.x, b.x - a.x, rect.minX, rect.maxX), (a.y, b.y - a.y, rect.minY, rect.maxY)] {
      if delta == 0 {
        if v < lo || v > hi { return false }
      } else {
        let t = (lo - v) / delta, u = (hi - v) / delta
        low = max(low, min(t, u))
        high = min(high, max(t, u))
      }
    }
    return low <= high
  }
}

/// A frozen comparison row. It never supplies editable note indices.
struct RollGhost {
  let document: String
  let contentRef: String?
  let row: RollClip

  func available(for target: EditorClip) -> Bool {
    document == target.document && (row.track != target.track || row.index != target.clip)
      && (contentRef == nil || contentRef != target.contentRef)
  }

  func offset(for target: EditorClip, absolute: Bool) -> Double {
    absolute ? Double(row.start) / 960 - target.arrangementStart : 0
  }
}

extension EditorNote {
  func shifted(by time: Double, semitones: Int = 0) -> Self {
    var result = self
    result.beat += time
    result.key += semitones
    return result
  }

  func trimmedLeft(by delta: Double) -> Self {
    var result = shifted(by: delta)
    result.length = end - result.beat
    return result
  }

  func split(at time: Double) -> [Self] {
    guard let index, time - beat >= 1.0 / 960 - 1e-6, end - time >= 1.0 / 960 - 1e-6 else { return [] }
    var left = self
    left.length = time - beat
    var right = trimmedLeft(by: time - beat)
    right.index = nil
    right.copyFrom = index
    return [left, right]
  }
}
