import Foundation

struct RollStep {
  enum Action {
    case play([Int]), rest, extend, back
  }
  private enum Undo {
    case remove(Int), shorten(Int), rest
  }
  let revision: String
  private let start: Double
  private var ticks = 0
  private var history: [(undo: Undo, ticks: Int)] = []
  private(set) var notes: [EditorNote] = []
  var cursor: Double { start + Double(ticks) / 960 }
  var canUndo: Bool { !history.isEmpty }
  var change: RollChanges { RollChanges(notes: notes, selectResult: true) }

  init(clip: EditorClip, start: Double) {
    revision = clip.revision
    self.start = start
  }

  private var lastCount: Int {
    switch history.last?.undo {
    case .remove(let count), .shorten(let count): return count
    default: return 0
    }
  }

  mutating func perform(_ action: Action, in clip: EditorClip, snap: RollSnap, velocity: Int) throws {
    guard revision == clip.revision else { throw MCPFailure(message: "クリップが変更されました") }
    let advance = Int((snap.patternStep * 960).rounded())
    let end = start + Double(ticks + advance) / 960
    if end > clip.length + 1e-6 {
      guard case .back = action else {
        throw MCPFailure(message: "末尾を超えます。スナップを細かくしてください")
      }
    }
    let undo: Undo
    switch action {
    case .back:
      guard let last = history.popLast() else { return }
      ticks -= last.ticks
      switch last.undo {
      case .remove(let count): notes.removeLast(count)
      case .shorten(let count):
        for i in notes.indices.suffix(count) { notes[i].length = cursor - notes[i].beat }
      case .rest: break
      }
      return
    case .rest: undo = .rest
    case .play(let keys):
      guard !keys.isEmpty, keys.allSatisfy({ (0...127).contains($0) }) else {
        throw MCPFailure(message: "音域またはスタンプのスケールを確認してください")
      }
      let added = keys.map { EditorNote(index: nil, beat: cursor, length: end - cursor,
        key: $0, channel: 0, velocity: Double(velocity) / 127) }
      try validate(added, in: clip, total: notes.count + added.count)
      notes.append(contentsOf: added)
      undo = .remove(added.count)
    case .extend:
      let count = lastCount
      guard count > 0 else { throw MCPFailure(message: "直前に延長できる音がありません") }
      let extended = notes.suffix(count).map { note in
        var result = note
        result.length = end - note.beat
        return result
      }
      try validate(extended, in: clip, total: notes.count)
      notes.replaceSubrange(notes.indices.suffix(count), with: extended)
      undo = .shorten(count)
    }
    history.append((undo, advance))
    ticks += advance
  }

  private func validate(_ incoming: [EditorNote], in clip: EditorClip, total: Int) throws {
    guard clip.notes.count + total <= 20000 else { throw MCPFailure(message: "編集後の上限は2万音です") }
    // The draft advances monotonically. Earlier steps end before the incoming group.
    guard clip.valid(RollChanges(notes: incoming)) else {
      throw MCPFailure(message: "既存の同音と重なります。別の音か休符を入力してください")
    }
  }
}

extension RollEditor {
  func beginSteps() {
    guard let clip, !editingLocked, !dragging, !waitingForTarget else { return }
    guard clip.supportsBatch else { message = "ステップ入力には拡張の更新が必要です"; return }
    let start = insertion ?? clip.notes.filter { selected.contains($0.index!) }.map(\.end).max() ?? 0
    guard start < clip.length else { message = "拍目盛りをクリックして入力位置を指定してください"; return }
    message = ""
    steps = RollStep(clip: clip, start: start)
  }

  func step(_ action: RollStep.Action) {
    guard let clip, steps != nil, !busy, !waitingForTarget else { return }
    sound(nil)
    do {
      try steps?.perform(action, in: clip, snap: snap, velocity: inputVelocity)
      message = ""
      if case .play(let keys) = action { sound(keys.first) }
    } catch { message = error.localizedDescription }
  }

  func cancelSteps() {
    guard steps != nil else { return }
    sound(nil)
    steps = nil
    message = ""
  }

  func applySteps() {
    guard let draft = steps, !draft.notes.isEmpty, draft.revision == clip?.revision,
      !waitingForTarget, !busy else { return }
    cancelSteps()
    commit(draft.change, revision: draft.revision)
    if busy { insertion = draft.cursor }
    else { steps = draft }
  }
}
