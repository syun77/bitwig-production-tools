import SwiftUI

@MainActor
final class CompareModel: ObservableObject {
  @Published private(set) var pinned = false {
    didSet { if pinned != oldValue { generation += 1 } }
  }
  @Published private(set) var trackMode = false
  @Published private(set) var rows = [RollClip]()
  @Published private(set) var a = 0
  @Published private(set) var b = 1
  @Published private(set) var chords = CompareChords()
  @Published var chordMode = ChordMode.simultaneous {
    didSet { if chordMode != oldValue { updateChords() } }
  }
  @Published private(set) var difference = NoteDifference([], [])
  @Published private(set) var summaries = [String]()
  @Published private(set) var stop = 0
  @Published private(set) var zoom = 0
  @Published var stacked = false
  @Published var changesOnly = false
  @Published private(set) var absolute = false
  @Published private(set) var message = ""
  @Published private(set) var stamp = ""
  @Published private(set) var busy = false
  @Published private(set) var scale: CompareScale?
  @Published private(set) var playback: CompareTransport?
  @Published private(set) var following = true
  @Published private(set) var seeking = false
  @Published private(set) var seekError = ""
  @Published private var manualCenter: Int?
  private var lastControllerUpdate = -Double.infinity
  private var monitor: Task<Void, Never>?
  private var jump: Task<Void, Never>?
  @Published private(set) var stale = false
  private var selection: ClipSelection?
  private var generation = 0
  private var document: String? { selection?.document }
  private var watcher: Task<Void, Never>?
  private(set) var pitches = 48...72
  private(set) var extent = 0...960

  var focus: Int? { difference.stops.indices.contains(stop) ? difference.stops[stop] : nil }
  var ready: Bool { rows.indices.contains(a) }
  var comparing: Bool { ready && rows.indices.contains(b) }
  var visibleIndices: [Int] { comparing ? [a, b] : ready ? [a] : [] }
  private(set) var soloNotes = [RollNote]()
  func origin(_ row: RollClip) -> Int { absolute ? row.start : 0 }
  func aligned(_ row: RollClip) -> [RollNote] {
    absolute ? row.notes.map { $0.moved(row.start) } : row.notes
  }
  var playhead: Int? {
    guard ready, let playback else { return nil }
    if absolute { return extent.contains(playback.tick) ? playback.tick : nil }
    return visibleIndices.lazy.compactMap { playback.position(in: self.rows[$0], absolute: false) }
      .first
  }

  var detailRange: ClosedRange<Int> {
    let center =
      (following && playback?.playing == true ? playhead : nil) ?? manualCenter ?? focus
      ?? extent.lowerBound
    return RollViewport(extent: extent, zoom: zoom).range(center: center)
  }

  func wheel(_ delta: Int, fraction: Double) {
    guard ready else { return }
    let next = min(12, max(0, zoom + delta))
    guard next != zoom else { return }
    let viewport = RollViewport(extent: extent, zoom: next)
    if !(following && playback?.playing == true && playhead != nil) {
      manualCenter = viewport.anchoredCenter(in: detailRange, fraction: fraction)
    }
    zoom = next
  }

  func receiveTransport(playing: Bool, tick: Int) {
    lastControllerUpdate = ProcessInfo.processInfo.systemUptime
    updatePosition(CompareTransport(playing: playing, tick: tick))
  }

  private func updatePosition(_ position: CompareTransport?) {
    guard playback != position else { return }
    playback = position
  }

  // The controller supplies the playhead. The snapshot supplies the scale and standalone playback.
  private var controllerLive: Bool {
    ProcessInfo.processInfo.systemUptime - lastControllerUpdate < 1.2
  }

  private func observeTransport() async {
    while !Task.isCancelled {
      do {
        if document == nil {
          try await Task.sleep(nanoseconds: 300_000_000)
          continue
        }
        let session = MCPSession()
        defer { session.close() }
        try await session.connect()
        while !Task.isCancelled, let id = document {
          let snapshot = try await session.call("project_snapshot", [:])
          guard !Task.isCancelled, id == document else { break }
          let current = CompareScale(snapshot: snapshot)
          if current != scale { scale = current }
          if controllerLive {
            try await Task.sleep(nanoseconds: 750_000_000)
            continue
          }
          let position = try CompareTransport(snapshot: snapshot)
          updatePosition(position)
          try await Task.sleep(nanoseconds: position.playing ? 100_000_000 : 300_000_000)
        }
      } catch {
        guard !Task.isCancelled else { return }
        if !controllerLive { updatePosition(nil) }
        try? await Task.sleep(nanoseconds: 1_000_000_000)
      }
    }
  }

  func jumpTarget(_ index: Int) -> Int? {
    guard comparing, !busy, !stale, !seeking, rows.indices.contains(index) else { return nil }
    return CompareTransport.target(focus, in: rows[index], absolute: absolute)
  }

  private func seek(_ index: Int) {
    guard let document, let tick = jumpTarget(index) else { return }
    seeking = true
    seekError = ""
    jump = Task {
      let session = MCPSession()
      defer {
        session.close()
        if !Task.isCancelled { seeking = false }
      }
      do {
        try await session.connect()
        try await CompareTransport.seek(tick: tick, document: document, call: session.call)
        guard !Task.isCancelled else { return }
        manualCenter = nil
        following = true
      } catch {
        if !Task.isCancelled { seekError = error.localizedDescription }
      }
    }
  }

  func open() {
    monitor?.cancel()
    monitor = Task { [weak self] in await self?.observeTransport() }
    reload()
  }

  var canTogglePin: Bool {
    !trackMode && ready && !busy && !seeking && (!stale || pinned)
  }

  func togglePin() {
    guard canTogglePin else { return }
    pinned.toggle()
    if !pinned, watcher != nil { reload() }
  }

  func reload() {
    guard !busy, !seeking else { return }
    watcher?.cancel()
    busy = true
    if selection == nil { message = "取得中…" }
    watcher = Task { [weak self] in await self?.watchSelection() }
  }

  private func watchSelection() async {
    while !Task.isCancelled {
      do {
        let session = MCPSession()
        defer { session.close() }
        try await session.connect()
        while !Task.isCancelled {
          try await pollSelection(call: session.call)
          try Task.checkCancellation()
          busy = false
          let delay: UInt64 = rows.count > 8 || rows.contains { $0.notes.count > 2000 } ? 1000 : 350
          try await Task.sleep(nanoseconds: delay * 1_000_000)
        }
      } catch {
        guard !Task.isCancelled else { return }
        selectionFailed(error)
        try? await Task.sleep(nanoseconds: 1_000_000_000)
      }
    }
  }

  func selectionFailed(_ error: Error) {
    busy = false
    stale = true
    message = (rows.isEmpty ? "" : "前回取得 • ") + error.localizedDescription
  }

  func pollSelection(call: MCPCall) async throws {
    guard !seeking, !Task.isCancelled else { return }
    let revision = generation
    let previous = selection
    let updated: ClipSelection?
    if pinned, let previous {
      updated = try await previous.refreshed(call: call)
    } else {
      updated = try await ClipSelection.read(byTrack: trackMode, call: call)
    }
    guard !Task.isCancelled, !seeking, generation == revision else { return }
    guard let updated else {
      pinned = false
      clear()
      return
    }
    if !stale, let previous, previous.document == updated.document,
      updated.tracks == previous.tracks, updated.excluded == previous.excluded,
      updated.unmatched == previous.unmatched, updated.truncated == previous.truncated { return }
    let same = previous?.sameTargets(as: updated, byTrack: trackMode) ?? false
    try apply(updated, preserving: same)
  }

  func apply(_ updated: ClipSelection, preserving: Bool) throws {
    let loaded = try updated.rows(byTrack: trackMode)
    let oldFocus = preserving ? focus : nil
    let center = preserving ? manualCenter : nil
    let oldA = preserving && comparing ? rows[a] : nil
    let oldB = preserving && comparing ? rows[b] : nil
    if !preserving {
      let currentScale = document == updated.document ? scale : nil
      clear()
      scale = currentScale
    }
    a = 0
    b = 1
    selection = updated
    stale = false
    rows = loaded
    if let oldA, let oldB,
      let newA = rows.firstIndex(where: { $0.track == oldA.track && $0.index == oldA.index }),
      let newB = rows.firstIndex(where: { $0.track == oldB.track && $0.index == oldB.index })
    {
      a = newA
      b = newB
    }
    let keys = loaded.flatMap { $0.notes.map(\.key) }
    pitches = max(0, (keys.min() ?? 49) - 1)...min(127, (keys.max() ?? 71) + 1)
    stamp = Date().formatted(.dateTime.hour().minute().second())
    message =
      (ready ? "" : trackMode ? "トラック名を選択してください  " : "MIDI クリップを選択してください  ")
      + (updated.excluded > 0 ? "オーディオ除外 \(updated.excluded)件" : "")
    refresh()
    manualCenter = center
    if let oldFocus {
      let points = difference.stops
      stop = points.indices.min { abs(points[$0] - oldFocus) < abs(points[$1] - oldFocus) } ?? 0
    }
  }

  func close() {
    stacked = false
    changesOnly = false
    absolute = false
    pinned = false
    trackMode = false
    monitor?.cancel()
    lastControllerUpdate = -Double.infinity
    playback = nil
    following = true
    watcher?.cancel()
    watcher = nil
    busy = false
    clear()
  }

  private func clear() {
    jump?.cancel()
    seeking = false
    seekError = ""
    manualCenter = nil
    stale = false
    scale = nil
    selection = nil
    generation += 1
    message = ""
    soloNotes = []
    rows = []
    chords = CompareChords()
    difference = NoteDifference([], [])
    summaries = []
    stamp = ""
    a = 0
    b = 1
    stop = 0
    zoom = 0
  }

  func switchMode() {
    guard !seeking else { return }
    busy = false
    clear()
    pinned = false
    trackMode.toggle()
    absolute = trackMode
    reload()
  }

  private func updateChords() {
    chords =
      chordMode == .off
      ? CompareChords() : CompareChords(notes: rows.flatMap(aligned), mode: chordMode)
  }

  private func refresh() {
    manualCenter = nil
    guard !rows.isEmpty else { return }
    let left = rows.map(origin).min() ?? 0
    extent = left...max(left + 1, rows.map { origin($0) + $0.length }.max() ?? 0)
    updateChords()
    let reference = aligned(rows[a])
    if !comparing {
      soloNotes = reference
      difference = NoteDifference([], [])
      summaries = [reference.isEmpty ? "MIDI ノートなし" : "単体表示"]
      return
    }
    soloNotes = []
    summaries = rows.indices.map { i in
      if i == a { return "基準 A" }
      let diff = NoteDifference(reference, aligned(rows[i]))
      if i == b { difference = diff }
      return diff.summary + (rows[i].length == rows[a].length ? "" : "  尺≠")
    }
    stop = 0
  }

  func choose(_ index: Int) {
    guard rows.indices.contains(index), index != a, index != b else { return }
    manualCenter = nil
    b = index
    difference = NoteDifference(aligned(rows[a]), aligned(rows[b]))
    stop = 0
  }

  func turn(_ knob: Int, _ delta: Int) {
    guard ready else { return }
    func wrap(_ n: Int, _ count: Int) -> Int { ((n % count) + count) % count }
    switch knob {
    case 0:
      let choices = rows.indices.filter { $0 != a }
      if let i = choices.firstIndex(of: b) { choose(choices[wrap(i + delta, choices.count)]) }
    case 1 where !comparing:
      let range = detailRange
      let width = range.upperBound - range.lowerBound
      following = false
      manualCenter = min(
        extent.upperBound - width / 2,
        max(
          extent.lowerBound + width / 2,
          range.lowerBound + width / 2 + delta * max(1, width / 8)))
    case 1 where !difference.stops.isEmpty:
      manualCenter = nil
      if playback?.playing == true && zoom > 0 { following = false }
      stop = wrap(stop + delta, difference.stops.count)
    case 2: zoom = min(12, max(0, zoom + delta))
    default: break
    }
  }

  func press(_ key: Int) {
    switch key {
    case 89: togglePin()
    case 35: switchMode()
    case 36:
      switch chordMode {
      case .simultaneous: chordMode = .beat
      case .beat: chordMode = .off
      case .off: chordMode = .simultaneous
      }
    case 90 where comparing: stacked.toggle()
    case 40 where !trackMode:
      absolute.toggle()
      refresh()
    case 32 where comparing:
      let old = a
      a = b
      b = old
      refresh()
    case 33 where comparing: changesOnly.toggle()
    case 34:
      zoom = 0
      manualCenter = nil
    case 41:
      following.toggle()
      manualCenter = nil
    case 43: seek(a)
    case 44: seek(b)
    default: break
    }
  }
}
