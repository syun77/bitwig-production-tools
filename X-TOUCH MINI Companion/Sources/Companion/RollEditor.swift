import SwiftUI

struct EditorNote: Equatable {
  let index: Int?
  var beat, length: Double
  var key: Int
  let channel: Int
  var muted = false
  var velocity = 0.8
  var end: Double { beat + length }
}

struct EditorClip: Equatable {
  let target, revision, title: String
  let track, clip: Int
  let length, sourceStart, arrangementStart, arrangementLength: Double
  let document: String
  let contentRef: String?
  let looping: Bool
  let notes: [EditorNote]
  let supportsBatch: Bool

  init(_ data: Fields) throws {
    let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: data))
    guard !selection.truncated, selection.excluded == 0, selection.unmatched == 0,
      selection.tracks.count == 1, let row = selection.tracks.first,
      row.clips.count == 1, let item = row.clips.first, item.notes.count == item.contentNoteCount
    else { throw MCPFailure(message: "アレンジャーで MIDI クリップを1つ選択してください") }
    if let error = data["edit_error"] as? String { throw MCPFailure(message: error) }
    guard let token = data["edit_revision"] as? String, !token.isEmpty,
      let identity = data["edit_target"] as? String,
      item.durationBeats > 0, item.durationBeats <= 32768,
      data["edit_track"] as? Int == row.index, data["edit_clip"] as? Int == item.index
    else { throw MCPFailure(message: "編集対象を照合できません。Bitwig MCP の更新とクリップの範囲を確認してください") }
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
        key: $0.midiNote, channel: channel, muted: $0.muted == true, velocity: $0.velocity)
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
  func snap(_ beat: Double) -> Double { (beat / step).rounded() * step }
}

@MainActor
final class RollEditor: ObservableObject {
  @Published private(set) var clip: EditorClip?
  @Published private(set) var playback: CompareTransport?
  @Published private(set) var scale: CompareScale?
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

  @Published var snap = RollSnap.sixteenth
  @Published var zoom = 96.0
  @Published var audition = true { didSet { if !audition { sound(nil) } } }
  @Published var message = ""
  @Published var previewError = ""
  @Published var brush = false
  @Published var selected = Set<Int>()
  @Published var dragging = false
  @Published private(set) var submission: RollChanges?
  var busy: Bool { submission != nil }
  @Published var lastLength: Double?
  @Published var inputVelocity = 102
  @Published var ghost: RollGhost?
  @Published var ghostOpacity = 0.36
  @Published var absoluteGhost = false

  var waitingForTarget: Bool {
    guard let ghost, let clip else { return false }
    return !ghost.available(for: clip)
  }

  private enum Command {
    case write(Fields)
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
    guard !dragging, !busy, delta != 0 else { return }
    switch knob {
    case 3: zoom = min(320, max(0, zoom + Double(delta) * 8))
    case 4:
      let options = RollSnap.allCases
      let index = options.firstIndex(of: snap) ?? 0
      snap = options[min(options.count - 1, max(0, index + delta))]
    case 5: inputVelocity = min(127, max(1, inputVelocity + delta))
    case 6:
      let step = snap == .free ? 0.25 : snap.step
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
    if clearGhost { ghost = nil }
    selected = []
    dragging = false
    pending = nil
    submission = nil
  }

  func commit(_ change: RollChanges, revision: String) {
    guard !waitingForTarget, !busy, let clip, revision == clip.revision else { return }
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
    guard !waitingForTarget, let clip, !busy, !dragging else { return }
    message = ""
    submission = RollChanges()
    pending = .history(undo: undo, revision: clip.revision)
  }

  private func execute(_ command: Command, session: MCPSession) async throws {
    switch command {
    case .write(let args):
      _ = try await session.call("arrangement_edit_midi_notes", args)
    case .history(let undo, let revision):
      let project = try await session.call("project_snapshot", [:])
      let current = try await session.call("arrangement_selected_note_clips", ["editor": true])
      guard let name = project["project_name"] as? String,
        current["edit_revision"] as? String == revision, !Task.isCancelled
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
              let current = try EditorClip(result)
              if let expected = initialSelection {
                let selection = try ClipSelection.decode(JSONSerialization.data(withJSONObject: result))
                guard expected.sameTargets(as: selection, byTrack: false) else {
                  throw MCPFailure(message: "比較中のクリップを Bitwig で選択してください")
                }
                initialSelection = nil
              }
              if clip?.target != current.target { lastLength = nil; message = ""; previewError = "" }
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
