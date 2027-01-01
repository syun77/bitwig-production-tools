import SwiftUI

enum RollSelection {
  case all, clear, invert, range
  case same(Attribute)
  case highest, lowest, alternate, muted, outsideScale

  enum Attribute: String, CaseIterable {
    case pitch = "音高"
    case name = "音名（全オクターブ）"
    case length = "音長（1/960拍単位）"
    case velocity = "ベロシティ"
    case channel = "MIDI チャンネル"

    func value(_ note: EditorNote) -> Int {
      switch self {
      case .pitch: return note.key
      case .name: return note.key % 12
      case .length: return Int((note.length * 960).rounded())
      case .velocity: return Int((note.velocity * 127).rounded())
      case .channel: return note.channel
      }
    }
  }

  func indices(in notes: [EditorNote], selected: Set<Int>, range: Range<Double>? = nil,
               scale: CompareScale? = nil) -> Set<Int> {
    // An existing selection narrows the filter scope. Attribute matching expands it.
    lazy var pool = selected.isEmpty ? notes : notes.filter { note in
      guard let index = note.index else { return false }
      return selected.contains(index)
    }
    switch self {
    case .all: return Set(notes.compactMap(\.index))
    case .clear: return []
    case .invert: return Set(notes.compactMap(\.index)).subtracting(selected)
    case .range:
      guard let range else { return selected }
      return Set(notes.compactMap { range.contains($0.beat) ? $0.index : nil })
    case .same(let attribute):
      guard !selected.isEmpty else { return [] }
      let values = Set(pool.map(attribute.value))
      return Set(notes.compactMap { values.contains(attribute.value($0)) ? $0.index : nil })
    case .highest, .lowest:
      var pitches: [Double: Int] = [:]
      for note in pool {
        let previous = pitches[note.beat] ?? note.key
        if case .highest = self { pitches[note.beat] = max(previous, note.key) }
        else { pitches[note.beat] = min(previous, note.key) }
      }
      return Set(pool.compactMap { pitches[$0.beat] == $0.key ? $0.index : nil })
    case .alternate:
      let starts = Set(pool.map(\.beat)).sorted()
      let even = Set(stride(from: 1, to: starts.count, by: 2).map { starts[$0] })
      return Set(pool.compactMap { even.contains($0.beat) ? $0.index : nil })
    case .muted: return Set(pool.compactMap { $0.muted ? $0.index : nil })
    case .outsideScale:
      guard let scale else { return selected }
      return Set(pool.compactMap { scale.contains($0.key) ? nil : $0.index })
    }
  }
}

extension RollEditor {
  func selectNotes(_ action: RollSelection) {
    guard !editingLocked, !dragging, !waitingForTarget, let clip else { return }
    selected = action.indices(in: clip.notes, selected: selected, range: timeSelection, scale: scale)
    insertion = nil
    if case .clear = action { message = "" }
    else { message = selected.isEmpty ? "該当するノートがありません" : "" }
  }
}

struct RollSelectionMenu: View {
  @ObservedObject var editor: RollEditor

  var body: some View {
    Menu(editor.selected.isEmpty ? "選択" : "選択 (\(editor.selected.count))") {
      Button("全選択　⌘A") { editor.selectNotes(.all) }
      Button("選択解除　Esc") { editor.selectNotes(.clear) }
      Button("選択を反転　⌘I") { editor.selectNotes(.invert) }
      Button("指定区間で始まる音") { editor.selectNotes(.range) }
        .disabled(editor.timeSelection == nil)
      Menu("同じ属性の音を追加") {
        ForEach(RollSelection.Attribute.allCases, id: \.self) { attribute in
          Button(attribute.rawValue) { editor.selectNotes(.same(attribute)) }
        }
      }.disabled(editor.selected.isEmpty)
      Section(editor.selected.isEmpty ? "全体から選択" : "選択音から絞り込み") {
        Button("各和音の最高音") { editor.selectNotes(.highest) }
        Button("各和音の最低音") { editor.selectNotes(.lowest) }
        Button("偶数番目の発音") { editor.selectNotes(.alternate) }
        Button("ミュート音") { editor.selectNotes(.muted) }
        Button("スケール外の音") { editor.selectNotes(.outsideScale) }
          .disabled(editor.scale == nil)
      }
    }.fixedSize().help("⌘ドラッグで矩形選択・鍵盤で音域選択。⇧⌘で選択を切り替えます")
  }
}
