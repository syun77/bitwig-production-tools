import SwiftUI

struct EditorNote: Equatable {
  var index: Int?
  var beat, length: Double
  var key: Int
  var channel: Int
  var muted = false
  var velocity = 0.8
  var releaseVelocity: Double?
  var copyFrom: Int?
  var end: Double { beat + length }
}

struct EditorClip: Equatable {
  let target, revision, title: String
  var menuTitle: String { "\(track + 1).\(clip + 1)  \(title)" }
  let track, clip: Int
  let length, sourceStart, arrangementStart, arrangementLength: Double
  let document: String
  let contentRef: String?
  let looping: Bool
  let notes: [EditorNote]
  let supportsBatch, supportsExpression: Bool

  static func matches(_ data: Fields, revision: String) -> Bool {
    (data["edit_options"] as? [Fields] ?? [data]).contains { $0["edit_revision"] as? String == revision }
  }

  static func choices(_ data: Fields) throws -> [EditorClip] {
    guard let options = data["edit_options"] as? [Fields] else { return [try EditorClip(data)] }
    let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: data))
    let choices = try options.map { try EditorClip($0, selection: selection) }
    guard !choices.isEmpty else { throw MCPFailure(message: "編集可能な MIDI クリップを選択してください") }
    return choices
  }

  init(_ data: Fields) throws {
    let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: data))
    guard selection.tracks.count == 1, selection.tracks.first?.clips.count == 1
    else { throw MCPFailure(message: "MIDI クリップを1つ選択してください。複数選択には拡張の更新が必要です") }
    try self.init(data, selection: selection)
  }

  private init(_ data: Fields, selection: ClipSelection) throws {
    guard !selection.truncated, selection.excluded == 0, selection.unmatched == 0,
      let row = selection.tracks.first(where: { $0.index == data["edit_track"] as? Int }),
      let item = row.clips.first(where: { $0.index == data["edit_clip"] as? Int }), item.notes.count == item.contentNoteCount
    else { throw MCPFailure(message: "アレンジャーで MIDI クリップを1つ選択してください") }
    if let error = data["edit_error"] as? String { throw MCPFailure(message: error) }
    guard let token = data["edit_revision"] as? String, !token.isEmpty,
      let identity = data["edit_target"] as? String,
      item.durationBeats > 0, item.durationBeats <= 32768
    else { throw MCPFailure(message: "編集対象を照合できません。Bitwig MCP の更新とクリップの範囲を確認してください") }
    supportsExpression = data["edit_expression"] as? Bool == true
    supportsBatch = data["edit_batch"] as? Bool == true
    target = identity
    revision = token
    title = "\(row.name)  /  \(item.name ?? "Clip \(item.index + 1)")"
    track = row.index
    clip = item.index
    document = selection.document
    contentRef = item.contentRef
    arrangementStart = item.startBeat
    arrangementLength = item.durationBeats
    looping = item.loop != nil
    let offset: Double
    if let loop = item.loop {
      guard let start = data["edit_loop_start"] as? Double, let duration = data["edit_loop_length"] as? Double,
        start >= 0, duration > 0, duration <= 32768, abs(loop.startBeat - start) <= 0.000001,
        abs((item.contentStartBeat ?? 0) - start) <= 0.000001, abs(loop.durationBeats - duration) <= 0.000001
      else { throw MCPFailure(message: "ループ元を照合できません。拡張と再生開始位置を確認してください") }
      offset = start
      length = duration
    } else {
      guard (item.contentStartBeat ?? 0) == 0 else { throw MCPFailure(message: "開始位置にオフセットがあります") }
      offset = 0
      length = item.durationBeats
    }
    sourceStart = offset
    notes = try item.notes.map {
      guard let i = $0.noteIndex, item.notes.indices.contains(i), let channel = $0.channel,
        (0...15).contains(channel), (0...127).contains($0.midiNote), $0.durationBeats > 0
      else { throw MCPFailure(message: "ノート情報が不完全です") }
      return EditorNote(index: i, beat: $0.contentBeat - offset, length: $0.durationBeats,
        key: $0.midiNote, channel: channel, muted: $0.muted == true, velocity: $0.velocity, releaseVelocity: $0.releaseVelocity)
    }
    guard Set(notes.map(\.index)).count == notes.count else { throw MCPFailure(message: "ノート番号が重複しています") }
  }

  func followOrigin(beat: Double, origin: Double, width: Double) -> Double {
    guard beat < origin || beat >= origin + width * 0.95 else { return origin }
    return max(0, min(length - width, beat - width * 0.12))
  }

  func position(at tick: Int) -> Double? {
    let local = tick - Int((arrangementStart * 960).rounded())
    guard local >= 0, local < Int((arrangementLength * 960).rounded()) else { return nil }
    let beat = Double(local) / 960
    return looping ? beat.truncatingRemainder(dividingBy: length) : beat
  }

  func valid(_ note: EditorNote) -> Bool { valid(RollChanges(notes: [note])) }

  func edit(_ note: EditorNote, delete: Bool = false) -> Fields? {
    if delete {
      guard let index = note.index else { return nil }
      return request(RollChanges(deleted: [index]))
    }
    return request(RollChanges(notes: [note]))
  }
}

enum RollSnap: String, CaseIterable {
  case quarter = "1/4", eighth = "1/8", sixteenth = "1/16", thirtySecond = "1/32"
  case triplet = "1/8 T", free = "自由"
  var step: Double {
    switch self {
    case .quarter: return 1
    case .eighth: return 0.5
    case .sixteenth: return 0.25
    case .thirtySecond: return 0.125
    case .triplet: return 1.0 / 3
    case .free: return 1.0 / 960
    }
  }
  var patternStep: Double { self == .free ? RollSnap.sixteenth.step : step }
  func snap(_ beat: Double) -> Double { (beat / step).rounded() * step }
}

@MainActor
final class RollEditor: ObservableObject {
  @Published private(set) var clip: EditorClip? {
    didSet {
      if clip != oldValue {
        previewEdit = nil
        if steps != nil {
          cancelSteps()
          message = "クリップの変更によりステップ入力を取り消しました"
        }
      }
    }
  }
  @Published private(set) var previewEdit: RollPreview?
  @Published var steps: RollStep?
  @Published var stepBase = 60
  var editingLocked: Bool { busy || previewEdit != nil || steps != nil }

  func beginTransform(_ tool: RollTransform) {
    previewTransform(RollSettings(tool: tool, swing: tool == .swing ? 60 : 50))
  }

  func previewTransform(_ settings: RollSettings) {
    guard let clip, steps == nil, !selected.isEmpty, !busy, !dragging, !waitingForTarget else { return }
    var settings = settings
    if settings.tool == .repeatPhrase {
      settings.repeats.rangeLength = timeSelection.map { $0.upperBound - $0.lowerBound }
    }
    if settings.tool == .scaleSnap {
      guard let scale else { message = "Bitwig のスケールを取得できません"; return }
      settings.scale = scale
    }
    message = ""
    previewEdit = RollPreview(clip: clip, selected: selected, settings: settings, snap: snap, chordMode: chordMode)
  }

  func cancelTransform() { previewEdit = nil }

  func applyTransform() {
    guard let previewEdit, previewEdit.issue == nil else { return }
    cancelTransform()
    commit(previewEdit.change, revision: previewEdit.revision)
  }
  @Published private(set) var playback: CompareTransport?
  @Published private(set) var scale: CompareScale? {
    didSet {
      if scale != oldValue, previewEdit?.settings.tool == .scaleSnap { cancelTransform() }
    }
  }
  @Published var chordMode = ChordMode.simultaneous
  @Published var snapPitch = false
  @Published var stamp = RollStamp.major
  var inputScale: CompareScale? { snapPitch ? scale : nil }
  @Published var following = true
  @Published var showScale = true
  private var monitor: Task<Void, Never>?
  private var lastControllerUpdate = -Double.infinity

  var playhead: Double? { playback.flatMap { clip?.position(at: $0.tick) } }

  func receiveTransport(playing: Bool, tick: Int) {
    guard clip != nil else { return }
    lastControllerUpdate = ProcessInfo.processInfo.systemUptime
    updatePosition(CompareTransport(playing: playing, tick: tick))
  }

  private func updatePosition(_ value: CompareTransport?) {
    if playback != value { playback = value }
  }

  @Published var snap = RollSnap.sixteenth {
    didSet {
      if let settings = previewEdit?.settings, settings.usesSnap, oldValue != snap {
        previewTransform(settings)
      }
    }
  }
  @Published var zoom = 96.0 { didSet { zoomRange = nil } }
  @Published var rowHeight = 19.0
  @Published var timeSelection: Range<Double>?
  @Published private(set) var activeLoop: RollLoop?
  @Published var zoomRange: Range<Double>?
  @Published var fitRequest = 0
  func fit(_ range: Range<Double>?) {
    if range == nil { zoom = 0; rowHeight = 19 }
    zoomRange = range
    following = false
    fitRequest += 1
  }

  func toggleLoop() {
    guard let clip, !editingLocked, !dragging, !waitingForTarget,
      activeLoop != nil || timeSelection != nil else { return }
    message = ""
    pending = .loop(clip, timeSelection, activeLoop)
    submission = RollChanges()
  }
  @Published var audition = true { didSet { if !audition { sound(nil) } } }
  @Published var message = ""
  @Published var previewError = ""
  enum Tool { case pencil, brush, split, stamp }
  @Published var tool = Tool.pencil
  @Published var insertion: Double?
  @Published private(set) var clipboard: [EditorNote] = []
  @Published var selected = Set<Int>() {
    didSet { if oldValue != selected { cancelTransform() } }
  }
  @Published var dragging = false
  @Published private(set) var submission: RollChanges?
  var busy: Bool { submission != nil }
  @Published var lastLength: Double?
  @Published var inputVelocity = 102
  @Published private(set) var choices: [EditorClip] = []
  func switchClip(_ option: EditorClip) {
    guard !editingLocked, !dragging, choices.contains(option), clip?.target != option.target else { return }
    sound(nil)
    selected = []
    resetPosition()
    clip = option
  }

  private func resetPosition() {
    timeSelection = nil
    zoomRange = nil
    insertion = nil
    lastLength = nil
    waveOffset = 0
    message = ""
    previewError = ""
  }

  @Published var waveform: RollWave?
  @Published var waveOpacity = 0.24
  @Published var waveOffset = 0.0
  @Published var waveURL: URL?
  @Published var ghosts: [RollGhost] = [] {
    didSet { if waitingForTarget { cancelTransform(); cancelSteps() } }
  }
  @Published var ghostOpacity = 0.36
  @Published var absoluteGhost = false

  var waitingForTarget: Bool {
    guard let clip else { return false }
    return ghosts.contains { !$0.available(for: clip) }
  }

  func addGhost(_ ghost: RollGhost) {
    var layers = ghosts.filter {
      $0.document == ghost.document && ($0.row.track != ghost.row.track || $0.row.index != ghost.row.index)
    }
    guard layers.count < RollGhost.colors.count else { message = "ゴーストは6件までです"; return }
    layers.append(ghost)
    ghosts = layers
  }

  func applyExpression(_ curve: RollCurve) {
    guard let clip, clip.supportsExpression, clip.revision == curve.revision,
      selected == [curve.index], !editingLocked, !dragging, !waitingForTarget,
      let args = curve.replacement else { return }
    message = ""
    submission = RollChanges()
    pending = .expression(args)
  }

  private enum Command {
    case loop(EditorClip, Range<Double>?, RollLoop?)
    case write(Fields)
    case expression(Fields)
    case history(undo: Bool, revision: String)
  }
  private var pending: Command?
  private var worker: Task<Void, Never>?
  private struct Preview {
    let key: Int?
    let revision: String
    let sequence: Int
  }
  private var preview: AsyncStream<Preview>.Continuation?
  private var initialSelection: ClipSelection?
  private var desiredKey: Int?
  private var lastAttack = 0
  private var finishedAttack = 0
  private var generation = 0
  func turn(_ knob: Int, _ delta: Int) {
    guard !dragging, !editingLocked, delta != 0 else { return }
    switch knob {
    case 3: zoom = min(320, max(0, zoom + Double(delta) * 8))
    case 4:
      let options = RollSnap.allCases
      let index = options.firstIndex(of: snap) ?? 0
      snap = options[min(options.count - 1, max(0, index + delta))]
    case 5: inputVelocity = min(127, max(1, inputVelocity + delta))
    case 6:
      let step = snap.patternStep
      lastLength = min(clip?.length ?? 32, max(step, (lastLength ?? step) + Double(delta) * step))
    case 7: ghostOpacity = min(1, max(0, ghostOpacity + Double(delta) * 0.04))
    default: break
    }
  }

  func open(matching selected: ClipSelection? = nil) {
    if selected != nil && worker != nil && !busy {
      close(clearGhost: false)
    }
    guard worker == nil else { return }
    message = ""
    initialSelection = selected
    let epoch = generation
    let (stream, continuation) = AsyncStream<Preview>.makeStream(bufferingPolicy: .bufferingNewest(2))
    preview = continuation
    Task { await play(stream, epoch: epoch) }
    monitor = Task { [weak self] in
      guard let self else { return }
      await CompareTransport.observe(document: { self.clip?.document },
        controllerLive: { ProcessInfo.processInfo.systemUptime - self.lastControllerUpdate < 1.2 },
        scale: { if self.scale != $0 { self.scale = $0 } }, position: self.updatePosition)
    }
    worker = Task { [weak self] in await self?.run(epoch) }
  }

  func close(clearGhost: Bool = true) {
    sound(nil)
    preview?.finish()
    preview = nil
    generation += 1
    finishedAttack = lastAttack
    monitor?.cancel()
    monitor = nil
    playback = nil
    scale = nil
    lastControllerUpdate = -Double.infinity
    worker?.cancel()
    worker = nil
    clip = nil
    choices = []
    if clearGhost { ghosts = []; waveform = nil; waveURL = nil }
    selected = []
    dragging = false
    pending = nil
    submission = nil
  }

  func commit(_ change: RollChanges, revision: String) {
    guard !waitingForTarget, !editingLocked, let clip, revision == clip.revision else { return }
    guard let args = clip.request(change) else {
      if !clip.valid(change) { message = "範囲外、同音の重なり、または2万音の上限を確認してください" }
      return
    }
    if args["action"] as? String == "batch" && !clip.supportsBatch {
      message = "一括編集には Bitwig MCP の更新と Bitwig の再起動が必要です"
      return
    }
    message = ""
    pending = .write(args)
    submission = change
  }

  func history(undo: Bool) {
    guard !waitingForTarget, let clip, !editingLocked, !dragging else { return }
    message = ""
    submission = RollChanges()
    pending = .history(undo: undo, revision: clip.revision)
  }

  private func execute(_ command: Command, session: MCPSession) async throws {
    switch command {
    case .loop(let target, let range, let restore):
      do {
        let updated = try await RollLoop.perform(clip: target, selection: range, restoring: restore, call: session.call)
        activeLoop = updated
        message = updated == nil ? "停止し、元のループ設定に戻しました" : "Bitwig の区間ループを開始しました"
      } catch RollLoop.Conflict.changed {
        activeLoop = nil
        message = "Bitwigで変更されたループ設定を維持しました"
      } catch {
        message = error.localizedDescription
      }
    case .expression(let args):
      do {
        _ = try await session.call("arrangement_event_expression", args)
        message = "ノート表現を適用しました"
      } catch { message = error.localizedDescription }
    case .write(let args):
      _ = try await session.call("arrangement_edit_midi_notes", args)
    case .history(let undo, let revision):
      let project = try await session.call("project_snapshot", [:])
      let current = try await session.call("arrangement_selected_note_clips", ["editor": true])
      guard let name = project["project_name"] as? String,
        EditorClip.matches(current, revision: revision), !Task.isCancelled
      else { throw MCPFailure(message: "選択が変わったため履歴操作を中止しました") }
      let reply = try await session.call(undo ? "project_undo" : "project_redo", ["project_name": name])
      if reply["changed"] as? Bool != true { message = "利用できる履歴がありません" }
      try await Task.sleep(for: .milliseconds(80))
    }
  }

  // A single connection owns all selection reads and writes. Never replay a failed edit.
  private func run(_ epoch: Int) async {
    while !Task.isCancelled {
      let session = MCPSession()
      defer { session.close() }
      do {
        try await session.connect()
        var nextRead = Date.distantPast
        while !Task.isCancelled {
          // A note-on checks the same revision as its gesture. Let the last one
          // finish before the edit changes it. Note-off needs no revision.
          if pending != nil && finishedAttack < lastAttack {
            try await Task.sleep(for: .milliseconds(5))
            continue
          }
          if let edit = pending {
            pending = nil
            try await execute(edit, session: session)
            guard generation == epoch else { return }
            nextRead = .distantPast
          }
          if Date() >= nextRead {
            let result = try await session.call("arrangement_selected_note_clips", ["editor": true])
            guard epoch == generation else { return }
            if pending != nil { continue }
            do {
              let options = try EditorClip.choices(result)
              let current = options.first { $0.target == clip?.target }
                ?? options.first { option in ghosts.allSatisfy { $0.available(for: option) } }
                ?? options[0]
              if let expected = initialSelection {
                let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: result))
                guard expected.sameTargets(as: selection, byTrack: false) else {
                  throw MCPFailure(message: "比較中のクリップを Bitwig で選択してください")
                }
                initialSelection = nil
              }
              if choices != options { choices = options }
              if activeLoop?.document != current.document { activeLoop = nil }
              if clip?.target != current.target { resetPosition() }
              if clip?.document != current.document {
                playback = nil
                scale = nil
                lastControllerUpdate = -Double.infinity
              }
              if current != clip {
                dragging = false
                sound(nil)
                selected = clip?.target == current.target ? submission?.selection(in: current) ?? [] : []
                clip = current
              }
            } catch {
              sound(nil)
              selected = []
              dragging = false
              choices = []
              clip = nil
              message = error.localizedDescription
            }
            submission = nil
            nextRead = Date().addingTimeInterval(0.45)
          }
          try await Task.sleep(for: .milliseconds(20))
        }
      } catch {
        guard epoch == generation else { return }
        sound(nil)
        pending = nil
        submission = nil
        selected = []
        dragging = false
        choices = []
        clip = nil
        let reason = error.localizedDescription
        let oldExtension = reason.contains("editor") && reason.contains("validation")
        message = oldExtension
          ? "Bitwig MCP が旧版です。曲を保存し、Bitwig Studio を再起動してください"
          : reason
        try? await Task.sleep(for: .seconds(oldExtension ? 4 : 1))
      }
    }
  }

  // Keep the preview connection warm and retain both edges of a quick tap.
  func sound(_ key: Int?) {
    let next = audition ? key : nil
    guard desiredKey != next else { return }
    desiredKey = next
    guard let preview else { return }
    if next != nil { lastAttack += 1 }
    preview.yield(Preview(key: next, revision: clip?.revision ?? "", sequence: lastAttack))
  }

  private func play(_ stream: AsyncStream<Preview>, epoch: Int) async {
    var session = MCPSession()
    defer { session.close() }
    var connected = false
    do {
      try await session.connect()
      connected = true
    } catch {
      session.close()
      session = MCPSession()
    }
    for await event in stream {
      defer {
        if epoch == generation && event.key != nil { finishedAttack = event.sequence }
      }
      if event.key != nil && (epoch != generation || event.revision != clip?.revision
        || event.sequence < lastAttack) { continue }
      do {
        if !connected { try await session.connect(); connected = true }
        var args: Fields = [:]
        if let key = event.key {
          args = ["midi_note": key, "expected_revision": event.revision]
        }
        _ = try await session.call("arrangement_preview_note", args)
        if event.key != nil && epoch == generation { previewError = "" }
      } catch {
        if epoch == generation { previewError = "試聴できません • " + error.localizedDescription }
        session.close()
        session = MCPSession()
        connected = false
      }
    }
  }
}

extension RollEditor {
  enum Edit {
    case duplicate, copy, cut, paste, mute
    case move(steps: Int, semitones: Int)
  }

  func editSelection(_ edit: Edit) {
    guard let clip, !editingLocked, !dragging, !waitingForTarget else { return }
    let group = clip.notes.filter { selected.contains($0.index!) }
    if case .paste = edit {
      guard !clipboard.isEmpty else { message = "先にノートをコピーしてください"; return }
      let at = insertion ?? group.map(\.end).max() ?? 0
      let pasted = clipboard.map { $0.shifted(by: at) }
      commit(RollChanges(notes: pasted, selectResult: true), revision: clip.revision)
      if busy { insertion = nil }
      return
    }
    guard !group.isEmpty else {
      message = "ノートを選択してください"
      return
    }
    var change = RollChanges(selectResult: true)
    switch edit {
    case .copy, .cut:
      let start = group.lazy.map(\.beat).min()!
      clipboard = group.map { n in
        var copy = n.shifted(by: -start)
        copy.index = nil
        return copy
      }
      if case .copy = edit { message = "\(group.count)音をコピーしました"; return }
      change.deleted = selected
      insertion = start
    case .duplicate:
      change.copying = true
      change.notes = RollRepeat().copies(group, snap: snap)
      guard !change.notes.isEmpty else { message = "編集後の上限は2万音です"; return }
    case .move(let steps, let semitones):
      change.notes = group.map { $0.shifted(by: Double(steps) * snap.step, semitones: semitones) }
    case .mute:
      let mute = group.contains { !$0.muted }
      change.notes = group.map { var note = $0; note.muted = mute; return note }
    case .paste: return
    }
    commit(change, revision: clip.revision)
  }
}
