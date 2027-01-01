import Foundation

enum RollTransform: String, CaseIterable {
  case properties = "数値編集"
  case repeatPhrase = "フレーズ反復"
  case glue = "ノート結合"
  case legato = "レガート"
  case swing = "スイング"
  case quantize = "クオンタイズ"
  case arpeggio = "アルペジエーター"
  case chop = "等分割"
  case stretch = "比例伸縮"
  case reverse = "時間反転"
  case invert = "音程反転"
  case strum = "ストラム"
  case humanize = "ヒューマナイズ"
  case velocity = "ベロシティ"
  case ramp = "強弱カーブ"
  case duration = "音長"
  case scaleSnap = "スケール補正"
  case voicing = "コード転回"

  var optionKey: String? {
    switch self {
    case .repeatPhrase: return "r"
    case .ramp: return "v"
    case .glue: return "g"
    case .properties: return "p"
    case .arpeggio: return "a"
    case .swing: return "s"
    default: return nil
    }
  }

  var menuTitle: String { rawValue + (optionKey.map { "　⌥" + $0.uppercased() } ?? "") }

  var changesHarmony: Bool { self == .repeatPhrase || self == .glue || self == .properties || self == .voicing || self == .scaleSnap || self == .arpeggio }
}

enum ArpDirection: String, CaseIterable {
  case up = "上昇", down = "下降", upDown = "上昇→下降", downUp = "下降→上昇"

  func position(_ step: Int, count: Int) -> Int {
    guard count > 1 else { return 0 }
    let last = count - 1
    let bounce = last - abs(last - step % (2 * last))
    switch self {
    case .up: return step % count
    case .down: return last - step % count
    case .upDown: return bounce
    case .downUp: return last - bounce
    }
  }
}

struct RollSwing {
  let step: Double
  let percent: Double
  var pair: Double { step * 2 }
  var split: Double { pair * percent / 100 }

  func slot(_ index: Int, span: Double) -> (offset: Double, duration: Double) {
    let start = Double(index / 2) * pair
    // Leave an incomplete final pair straight to retain every original onset.
    let first = start + pair <= span + 1e-6 ? split : step
    return index.isMultiple(of: 2) ? (start, first) : (start + first, pair - first)
  }

  // Linear on either side of the offbeat. Shared note boundaries stay shared.
  func warp(_ time: Double) -> Double {
    let phase = time.truncatingRemainder(dividingBy: pair)
    let distance = min(phase, pair - phase)
    return time + distance * (percent - 50) / 50
  }
}

struct RollVelocityCurve {
  enum Shape: String, CaseIterable {
    case linear = "直線", early = "前半で変化", late = "後半で変化", smooth = "S字"
  }

  var start = 64
  var end = 112
  var shape = Shape.linear
  var mix = 100

  mutating func reverse() {
    (start, end) = (end, start)
    switch shape {
    case .early: shape = .late
    case .late: shape = .early
    default: break
    }
  }

  func value(at fraction: Double) -> Double {
    let t = min(1, max(0, fraction))
    let amount: Double
    switch shape {
    case .linear: amount = t
    case .early: amount = t * (2 - t)
    case .late: amount = t * t
    case .smooth: amount = t * t * (3 - 2 * t)
    }
    return (Double(start) + Double(end - start) * amount) / 127
  }

  static func span(_ notes: [EditorNote]) -> ClosedRange<Double>? {
    guard let first = notes.lazy.map(\.beat).min(), let last = notes.lazy.map(\.beat).max(),
      first < last else { return nil }
    return first...last
  }

  func apply(_ notes: [EditorNote]) -> [EditorNote] {
    guard mix > 0, let span = Self.span(notes) else { return notes }
    let duration = span.upperBound - span.lowerBound
    return notes.map { note in
      let target = value(at: (note.beat - span.lowerBound) / duration)
      let delta = (target - note.velocity) * Double(mix) / 100
      return abs(delta) < 1e-12 ? note : note.adjusted(velocity: note.velocity + delta)
    }
  }
}

struct RollRepeat {
  enum Period: String, CaseIterable {
    case phrase = "フレーズ長", steps = "スナップ", range = "指定区間"
  }

  var count = 1
  var period = Period.phrase
  var steps = 4
  var rangeLength: Double?
  var semitones = 0
  var velocityDelta = 0

  func spacing(_ notes: [EditorNote], snap: RollSnap) -> Double {
    switch period {
    case .phrase:
      guard let first = notes.lazy.map(\.beat).min(), let last = notes.lazy.map(\.end).max() else { return 0 }
      return last - first
    case .steps: return Double(steps) * snap.patternStep
    case .range: return rangeLength ?? 0
    }
  }

  func copies(_ notes: [EditorNote], snap: RollSnap) -> [EditorNote] {
    guard (1...32).contains(count), notes.count <= 20000 / (count + 1) else { return [] }
    let interval = spacing(notes, snap: snap)
    guard interval > 0 else { return [] }
    // Derive every pass from its source to avoid compounding timing and velocity rounding.
    return (1...count).flatMap { pass in
      notes.map { source in
        let copy = source.shifted(by: interval * Double(pass), semitones: semitones * pass)
        guard velocityDelta != 0 else { return copy }
        return copy.adjusted(velocity: source.velocity + Double(velocityDelta * pass) / 127)
      }
    }
  }
}

struct RollSettings {
  var tool: RollTransform
  var repeats = RollRepeat()
  var properties = RollProperties()
  var gapTicks = 0
  var usePeakVelocity = false
  var direction = ArpDirection.up
  var octaves = 1
  var gate = 90
  var swing = 50.0
  var fromSelection = false
  var divisions = 2
  var factor = 0.5
  var scaleLengths = true
  var strength = 1.0
  var interval = 24
  var descending = false
  var keepEnds = true
  var timing = 10
  var lengthVariation = 5
  var velocityVariation = 6
  var seed = UInt64.random(in: .min ... .max)
  var curve = RollVelocityCurve()
  var velocityOffset = 0
  var spread = 80
  var durationPercent = 90
  var durationOffset = 0
  var inversions = 1
  var scale: CompareScale?

  var usesSnap: Bool {
    switch tool {
    case .repeatPhrase: return repeats.period == .steps
    case .quantize, .arpeggio, .swing: return true
    default: return false
    }
  }

  func swingOrigin(_ notes: [EditorNote]) -> Double {
    fromSelection ? notes.map(\.beat).min() ?? 0 : 0
  }

  func transform(_ notes: [EditorNote], snap: RollSnap, limit: Double = .infinity,
                 unselected: [EditorNote] = []) -> [EditorNote] {
    guard !notes.isEmpty else { return [] }
    switch tool {
    case .repeatPhrase: return repeats.copies(notes, snap: snap)
    case .properties: return properties.applying(to: notes)
    case .scaleSnap:
      guard let scale else { return notes }
      return notes.map { note in
        var n = note
        n.key = scale.nearest(note.key)
        return n
      }
    case .voicing: return voiced(notes)
    case .strum:
      return strum(notes)
    case .humanize:
      return humanize(notes, limit: limit)
    case .ramp: return curve.apply(notes)
    case .velocity:
      let mean = notes.reduce(0.0) { $0 + $1.velocity } / Double(notes.count)
      return notes.map { note in
        let delta = (note.velocity - mean) * Double(spread - 100) / 100 + Double(velocityOffset) / 127
        return abs(delta) < 1e-12 ? note : note.adjusted(velocity: note.velocity + delta)
      }
    case .duration:
      return notes.map { note in
        var n = note
        n.length = note.length * (Double(durationPercent) / 100) + Double(durationOffset) / 960
        return n
      }
    case .glue: return glue(notes, unselected: unselected)
    case .legato:
      let starts = Set(notes.map(\.beat)).sorted()
      let next = Dictionary(uniqueKeysWithValues: zip(starts, starts.dropFirst()))
      return notes.map { note in
        var n = note
        if let stop = next[n.beat] { n.length = stop - n.beat }
        return n
      }
    case .quantize:
      return notes.map { $0.shifted(by: (snap.snap($0.beat) - $0.beat) * strength) }
    case .swing:
      guard swing != 50 else { return notes }
      let rhythm = RollSwing(step: snap.patternStep, percent: swing)
      let origin = swingOrigin(notes)
      return notes.map { note in
        var adjusted = note
        let start = rhythm.warp(note.beat - origin) + origin
        let end = rhythm.warp(note.end - origin) + origin
        if abs(start - note.beat) > 1e-9 { adjusted.beat = start }
        if abs(end - adjusted.beat - note.length) > 1e-9 { adjusted.length = end - adjusted.beat }
        return adjusted
      }
    case .arpeggio: return arpeggiate(notes, step: snap.patternStep)
    case .chop:
      guard (2...32).contains(divisions), notes.count <= 20000 / divisions else { return [] }
      return notes.flatMap { note in
        let step = note.length / Double(divisions)
        return (0..<divisions).map { i in
          var part = note.shifted(by: Double(i) * step)
          part.length = step
          if i > 0 {
            part.copyFrom = note.index
            part.index = nil
          }
          return part
        }
      }
    case .stretch:
      let first = notes.map(\.beat).min()!
      return notes.map { note in
        var n = note
        n.beat = first + (note.beat - first) * factor
        if scaleLengths { n.length *= factor }
        return n
      }
    case .reverse:
      let first = notes.map(\.beat).min()!
      let end = notes.map(\.end).max()!
      return notes.map { note in
        var n = note
        n.beat = first + (end - note.end)
        return n
      }
    case .invert:
      let keys = notes.map(\.key)
      let sum = keys.min()! + keys.max()!
      return notes.map { note in
        var n = note
        n.key = sum - note.key
        return n
      }
    }
  }
}

struct RollPreview {
  let revision: String
  let settings: RollSettings
  let change: RollChanges
  let issue: String?
  let chords: CompareChords?
  let propertyHints: [RollProperties.Field: String]
  let repeatSpacing: Double?
  let velocitySpan: ClosedRange<Double>?
  let swingGuide: (first: Double, spacing: Double)?

  var status: String {
    if let issue { return issue }
    if let repeatSpacing {
      let beats = repeatSpacing.formatted(.number.precision(.fractionLength(0...4)))
      return "間隔 \(beats)拍　黄色の複製だけを追加・選択します　Return で適用　Esc で取消"
    }
    if settings.tool == .glue {
      return "後続の\(change.deleted.count)音とその表現を削除します。先頭の表現・末尾のリリースを使用　Return で適用　Esc で取消"
    }
    return "プレビュー中　Return で適用　Esc で取消"
  }

  init(clip: EditorClip, selected: Set<Int>, settings: RollSettings, snap: RollSnap, chordMode: ChordMode = .off) {
    self.settings = settings
    revision = clip.revision
    let group = clip.notes.filter { selected.contains($0.index!) }
    repeatSpacing = settings.tool == .repeatPhrase ? settings.repeats.spacing(group, snap: snap) : nil
    velocitySpan = settings.tool == .ramp ? RollVelocityCurve.span(group) : nil
    propertyHints = settings.tool == .properties ? RollProperties.hints(group) : [:]
    if settings.tool == .swing && settings.swing != 50 {
      let rhythm = RollSwing(step: snap.patternStep, percent: settings.swing)
      swingGuide = (settings.swingOrigin(group) + rhythm.split, rhythm.pair)
    } else { swingGuide = nil }
    lazy var others = clip.notes.filter { !selected.contains($0.index!) }
    let result = settings.transform(group, snap: snap, limit: clip.length,
      unselected: settings.tool == .glue ? others : [])
    var edits = RollChanges(notes: result, copying: settings.tool == .repeatPhrase, selectResult: true)
    if settings.tool == .glue {
      edits.deleted = Set(group.compactMap(\.index)).subtracting(result.compactMap(\.index))
    }
    change = edits
    let overLimit = clip.notes.count - change.replaced.count + result.count > 20000
    if chordMode != .off && settings.tool.changesHarmony && !overLimit {
      chords = CompareChords(editorNotes: (change.copying ? clip.notes : others) + result, mode: chordMode)
    } else { chords = nil }
    if repeatSpacing == 0 {
      issue = "拍目盛りで反復に使う区間を指定してください"
    } else if change.copying && result.contains(where: { !(0...127).contains($0.key) }) {
      issue = "移調後の音が MIDI 0〜127 を超えます"
    } else if change.copying && result.contains(where: { $0.end > clip.length + 1e-6 }) {
      issue = "クリップ末尾を超えます。追加回数か間隔を減らしてください"
    } else if settings.tool == .properties, let error = settings.properties.issue {
      issue = error
    } else if settings.tool == .properties && result.contains(where: { $0.key > 127 }) {
      issue = "移調後の最高音が MIDI 127 を超えます"
    } else if result.isEmpty || overLimit {
      issue = "編集後の上限は2万音です"
    } else if settings.tool == .arpeggio && change.replaced.count != group.count {
      issue = "和音の全音が入りません。スナップを細かくするか、音を伸ばしてください"
    } else if settings.tool == .arpeggio && result.contains(where: { $0.key > 127 }) {
      issue = "MIDI の音域を超えます。オクターブ数を減らしてください"
    } else if result == group {
      switch settings.tool {
      case .ramp where velocitySpan == nil:
        issue = "開始位置が異なる音を2つ以上選択してください"
      case .glue: issue = "結合できる同音がありません。選択範囲と許容間隔を確認してください"
      case .properties: issue = "変更する項目だけ入力してください。空欄は元の値を維持します"
      case .voicing where settings.inversions != 0: issue = "同時に始まる和音を選択してください"
      case .swing where settings.swing != 50: issue = "スナップを変えるか、基準を切り替えてください"
      case .scaleSnap: issue = "選択音はスケール内です"
      case .strum where settings.interval > 0:
        issue = "開始位置が同じ異なる音高のノートを選択してください"
      case .velocity where settings.velocityOffset == 0 && settings.spread != 100:
        issue = "強弱の差がありません。「増減」で全体を調整できます"
      default: issue = "変更はありません"
      }
    } else if result.contains(where: { $0.length < 1.0 / 960 - 1e-6 }) {
      issue = "1/960拍より短い音があります"
    } else if !clip.valid(change) {
      issue = "クリップ範囲外または同音の重なりがあります"
    } else {
      issue = nil
    }
  }
}

private extension RollSettings {
  func glue(_ notes: [EditorNote], unselected: [EditorNote]) -> [EditorNote] {
    // Indices below refer to the input arrays. Only the selected prefix can be
    // edited. An unselected note breaks the chain on its own MIDI lane.
    let all = notes + unselected
    let tolerance = Double(gapTicks) / 960
    var headByLane: [Int: Int] = [:]
    var result = notes
    var removed = IndexSet()
    for i in all.indices.sorted(by: { all[$0].beat < all[$1].beat }) {
      let note = all[i]
      guard i < notes.count else {
        headByLane[note.lane] = nil
        continue
      }
      guard let head = headByLane[note.lane], result[head].muted == note.muted,
        note.beat >= result[head].end - 1e-6, note.beat <= result[head].end + tolerance + 1e-6 else {
        headByLane[note.lane] = i
        continue
      }
      result[head].length = note.end - result[head].beat
      if usePeakVelocity { result[head].velocity = max(result[head].velocity, note.velocity) }
      result[head].releaseVelocity = note.releaseVelocity ?? notes[head].releaseVelocity
      removed.insert(i)
    }
    return result.indices.compactMap { removed.contains($0) ? nil : result[$0] }
  }

  func arpeggiate(_ notes: [EditorNote], step: Double) -> [EditorNote] {
    guard (1...4).contains(octaves), (5...100).contains(gate) else { return [] }
    let rhythm = RollSwing(step: step, percent: swing)
    let groups = Dictionary(grouping: notes, by: \.beat)
    let starts = groups.keys.sorted()
    var result: [EditorNote] = []
    for (i, start) in starts.enumerated() {
      let chord = groups[start]!
      let stop = min(chord.map(\.end).max()!, i + 1 < starts.count ? starts[i + 1] : .infinity)
      let span = stop - start
      guard span <= Double(20000 - result.count) * step + 1e-6 else { return [] }
      // Sort after expansion so open voicings still ascend across octave boundaries.
      let pool = (0..<octaves).flatMap { octave in
        chord.map { $0.shifted(by: 0, semitones: 12 * octave) }
      }.sorted { ($0.key, $0.channel) < ($1.key, $1.channel) }
      var used = Set<Int>()
      // Calculate each onset from the chord start so triplets don't accumulate drift.
      for slot in 0..<Int(ceil(span / step)) {
        let (offset, duration) = rhythm.slot(slot, span: span)
        let remaining = span - offset
        if remaining <= 1e-6 { break }
        var note = pool[direction.position(slot, count: pool.count)]
        note.beat = start + offset
        note.length = min(duration * Double(gate) / 100, remaining)
        if let index = note.index, !used.insert(index).inserted {
          note.copyFrom = index
          note.index = nil
        }
        result.append(note)
      }
    }
    return result
  }

  func strum(_ notes: [EditorNote]) -> [EditorNote] {
    guard interval > 0 else { return notes }
    let chords = Dictionary(grouping: notes.indices, by: { notes[$0].beat })
    var output = notes
    for chord in chords.values where chord.count > 1 {
      let order = chord.sorted { descending ? notes[$0].key > notes[$1].key : notes[$0].key < notes[$1].key }
      var rank = 0
      for (i, index) in order.enumerated() {
        if i > 0, notes[index].key != notes[order[i - 1]].key { rank += 1 }
        let delay = Double(rank * interval) / 960
        output[index].beat += delay
        if keepEnds { output[index].length -= delay }
      }
    }
    return output
  }

  func humanize(_ notes: [EditorNote], limit: Double) -> [EditorNote] {
    // Consume three samples per note even when a control is zero.
    var state = seed
    func sample(_ amount: Int) -> Double {
      state = state &* 6364136223846793005 &+ 1442695040888963407
      let unit = Double(state >> 11) / 9007199254740992
      return ((2 * unit - 1) * Double(amount)).rounded()
    }
    var output = notes.map { note in
      var n = note
      let offset = sample(timing) / 960
      let ratio = 1 + sample(lengthVariation) / 100
      if timing != 0 || lengthVariation != 0 {
        n.beat = min(max(0, limit - 1.0 / 960), max(0, note.beat + offset))
        n.length = min(limit - n.beat, note.length * ratio)
      }
      let delta = sample(velocityVariation)
      return delta == 0 ? n : n.adjusted(velocity: n.velocity + delta / 127)
    }
    guard timing != 0 || lengthVariation != 0 else { return output }
    // Selection order follows the clip's sorted starts, even if jitter crosses two attacks.
    var next: [Int: Double] = [:]
    for i in output.indices.reversed() {
      let lane = output[i].channel * 128 + output[i].key
      if let stop = next[lane], output[i].end > stop + 1e-6 {
        output[i].length = stop - output[i].beat
      }
      next[lane] = output[i].beat
    }
    return output
  }
}
