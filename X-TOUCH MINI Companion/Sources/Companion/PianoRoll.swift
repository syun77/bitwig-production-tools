import SwiftUI

private final class RollWindow: NSWindow {
  weak var editor: RollEditor?
  private var soundingKey: UInt16?
  // Physical positions on a Mac keyboard, independent of the input language.
  private static let pianoKeys: [UInt16] = [0, 13, 1, 14, 2, 3, 17, 5, 16, 4, 32, 38, 40]

  private func handleStep(_ event: NSEvent, editor: RollEditor) -> Bool {
    let code = event.keyCode
    let flags = event.modifierFlags.intersection([.command, .control, .option, .shift])
    guard flags.isEmpty || flags == .shift else { return false }
    if event.isARepeat { return true }
    switch code {
    case 53: editor.cancelSteps()
    case 36, 76: editor.applySteps()
    case 49: editor.step(.rest)
    case 124: editor.step(.extend)
    case 51, 117: editor.step(.back)
    case 6, 7: editor.stepBase = min(120, max(0, editor.stepBase + (code == 6 ? -12 : 12)))
    default:
      guard let offset = Self.pianoKeys.firstIndex(of: code) else { return false }
      if editor.snapPitch && editor.scale == nil {
        editor.sound(nil)
        editor.message = "スケールを取得できません"
        return true
      }
      let raw = editor.stepBase + offset
      let root = editor.inputScale?.nearest(raw) ?? raw
      let keys = flags == .shift ? editor.stamp.keys(root: root, scale: editor.scale) : [root]
      editor.step(.play(keys))
      soundingKey = code
    }
    return true
  }

  override func sendEvent(_ event: NSEvent) {
    if event.type == .keyUp, event.keyCode == soundingKey {
      if editor?.steps != nil { editor?.sound(nil) }
      soundingKey = nil
      return
    }
    if event.type == .keyDown, handleEdit(event) { return }
    super.sendEvent(event)
  }

  override func performKeyEquivalent(with event: NSEvent) -> Bool {
    handleEdit(event) || super.performKeyEquivalent(with: event)
  }

  private func handleEdit(_ event: NSEvent) -> Bool {
    guard let editor, isKeyWindow else { return false }
    if let field = firstResponder as? NSTextView {
      guard editor.previewEdit?.settings.tool == .properties, !field.hasMarkedText() else { return false }
    }
    if editor.steps != nil { return handleStep(event, editor: editor) }
    if editor.previewEdit != nil {
      if event.keyCode == 53 { editor.cancelTransform() }
      else if event.keyCode == 36 || event.keyCode == 76 { editor.applyTransform() }
      else { return false }
      return true
    }
    let flags = event.modifierFlags.intersection([.command, .shift, .option, .control])
    let action: RollEditor.Edit?
    let key = event.charactersIgnoringModifiers?.lowercased() ?? ""
    if flags == .option && key == "k" {
      if !event.isARepeat { editor.beginSteps() }
      return true
    }
    if flags == .option, let tool = RollTransform.allCases.first(where: { $0.optionKey == key }) {
      guard !editor.selected.isEmpty else { return false }
      if !event.isARepeat { editor.beginTransform(tool) }
      return true
    }
    switch (flags, key) {
    case (.command, "i"):
      if !event.isARepeat { editor.selectNotes(.invert) }
      return true
    case (.command, "b"): action = .duplicate
    case (.command, "c"): action = .copy
    case (.command, "x"): action = .cut
    case (.command, "v"): action = .paste
    case ([], "m"): action = .mute
    default:
      let octave = flags == .command
      guard octave || flags == .shift else { return false }
      switch event.keyCode {
      case 123, 124:
        action = octave ? nil : .move(steps: event.keyCode == 123 ? -1 : 1, semitones: 0)
      case 125, 126:
        action = .move(steps: 0, semitones: (event.keyCode == 125 ? -1 : 1) * (octave ? 12 : 1))
      default: action = nil
      }
    }
    guard let action else { return false }
    if !event.isARepeat || flags == .shift { editor.editSelection(action) }
    return true
  }
}

@MainActor
final class PianoWindow: NSObject, NSWindowDelegate {
  let editor = RollEditor()
  private lazy var window: NSWindow = {
    let w = RollWindow(contentRect: .init(x: 0, y: 0, width: 990, height: 575),
      styleMask: [.titled, .closable, .resizable, .miniaturizable], backing: .buffered, defer: false)
    w.editor = editor
    w.title = "ピアノロール  ·  Companion"
    w.isReleasedWhenClosed = false
    w.delegate = self
    w.level = .floating
    w.contentView = NSHostingView(rootView: PianoPanel(editor: editor))
    w.contentMinSize = NSSize(width: 740, height: 420)
    w.center()
    w.setFrameAutosaveName("PianoRoll")
    return w
  }()
  func show(matching selection: ClipSelection? = nil) {
    editor.open(matching: selection)
    NSApp.activate(ignoringOtherApps: true)
    window.makeKeyAndOrderFront(nil)
  }
  func turn(_ knob: Int, _ delta: Int) {
    if window.isVisible { editor.turn(knob, delta) }
  }
  func hide() { if window.isVisible { window.close() } }
  func windowWillClose(_ notification: Notification) { editor.close() }
  func windowDidResignKey(_ notification: Notification) {
    (window.firstResponder as? PianoGrid)?.cancelOperation(nil)
    editor.sound(nil)
  }
}

private struct RollStepBar: View {
  @ObservedObject var editor: RollEditor
  let draft: RollStep

  var body: some View {
    HStack(spacing: 9) {
      Text("ステップ入力").bold()
      Stepper(pitch(editor.stepBase), value: $editor.stepBase, in: 0...120, step: 12)
        .fixedSize().help("A の音高。Z / X でオクターブ移動")
      Button("休符") { editor.step(.rest) }.help("Space")
      Button("延長") { editor.step(.extend) }.help("→")
      Button("1手戻す") { editor.step(.back) }.disabled(!draft.canUndo).help("Delete")
      Spacer()
      Text("\(draft.notes.count)音　\((draft.cursor + 1).formatted(.number.precision(.fractionLength(0...3))))拍")
        .foregroundStyle(.yellow)
      Button("取消") { editor.cancelSteps() }
      Button("適用") { editor.applySteps() }.disabled(draft.notes.isEmpty)
    }.controlSize(.small).monospacedDigit().padding(.horizontal, 12).padding(.bottom, 9)
  }
}

private struct TransformBar: View {
  @ObservedObject var editor: RollEditor
  let preview: RollPreview

  private func setting<T>(_ path: WritableKeyPath<RollSettings, T>) -> Binding<T> {
    Binding(get: { preview.settings[keyPath: path] }, set: { value in
      guard let current = editor.previewEdit, current.revision == preview.revision,
        current.settings.tool == preview.settings.tool else { return }
      var settings = current.settings
      settings[keyPath: path] = value
      editor.previewTransform(settings)
    })
  }

  @ViewBuilder private var propertyControls: some View {
    ForEach(RollProperties.Field.allCases, id: \.self) { field in
      let hint = preview.propertyHints[field] ?? ""
      VStack(alignment: .leading, spacing: 2) {
        Text(field.rawValue).font(.caption)
        TextField(hint, text: setting(\.properties[field]))
          .textFieldStyle(.roundedBorder).accessibilityLabel(field.rawValue)
      }.frame(width: field == .start || field == .length ? 76 : 43).help(field.help)
    }
    VStack(alignment: .leading, spacing: 2) {
      Text("ミュート").font(.caption)
      Picker("ミュート", selection: setting(\.properties.mute)) {
        ForEach(RollProperties.Mute.allCases, id: \.self) { Text($0.rawValue).tag($0) }
      }.labelsHidden().frame(width: 68)
    }
  }

  private var swingControl: some View {
    let value = setting(\.swing)
    return VStack(spacing: 1) {
      Menu("スイング " + String(format: "%.1f%%", value.wrappedValue)) {
        Button("逆三連 1:2") { value.wrappedValue = 100.0 / 3 }
        Button("均等 1:1") { value.wrappedValue = 50 }
        Button("軽め 3:2") { value.wrappedValue = 60 }
        Button("三連 2:1") { value.wrappedValue = 200.0 / 3 }
      }.menuStyle(.borderlessButton).font(.caption)
      Slider(value: value, in: 25...75, step: 0.5).accessibilityLabel("スイング")
    }.frame(width: 122).help("2音分の時間に占める前半の割合。50%で均等です")
  }

  private func control(_ title: String, _ path: WritableKeyPath<RollSettings, Int>,
                       _ range: ClosedRange<Int>, _ suffix: String = "") -> some View {
    let value = setting(path)
    return VStack(alignment: .leading, spacing: 1) {
      Text("\(title) \(value.wrappedValue)\(suffix)").font(.caption)
      Slider(value: Binding(get: { Double(value.wrappedValue) },
        set: { value.wrappedValue = Int($0.rounded()) }),
        in: Double(range.lowerBound)...Double(range.upperBound), step: 1)
        .accessibilityLabel(title)
        .help("矢印キーで微調整できます。960 tick は四分音符1拍です")
    }.frame(minWidth: 88, idealWidth: 124, maxWidth: 150)
  }

  var body: some View {
    HStack(spacing: 10) {
      Text(preview.settings.tool.rawValue).bold()
      switch preview.settings.tool {
      case .properties: propertyControls
      case .scaleSnap:
        Text(preview.settings.scale?.title ?? "スケール未取得")
        Text("最寄りの構成音へ").foregroundStyle(.secondary)
      case .voicing:
        Stepper("転回 \(preview.settings.inversions)", value: setting(\.inversions), in: -4...4)
          .fixedSize()
        Text("＋で最低音を上へ、−で最高音を下へ").foregroundStyle(.secondary)
      case .strum:
        control("間隔", \.interval, 0...240, " tick")
        Toggle("高音から", isOn: setting(\.descending))
        Toggle("終点を固定", isOn: setting(\.keepEnds))
      case .humanize:
        control("位置 ±", \.timing, 0...120, " tick")
        control("音長 ±", \.lengthVariation, 0...50, "%")
        control("VEL ±", \.velocityVariation, 0...48)
        Button("再抽選") { setting(\.seed).wrappedValue = UInt64.random(in: .min ... .max) }
      case .repeatPhrase:
        Stepper("追加 \(preview.settings.repeats.count) 回", value: setting(\.repeats.count), in: 1...32)
          .fixedSize()
        Picker("間隔", selection: setting(\.repeats.period)) {
          ForEach(RollRepeat.Period.allCases, id: \.self) { period in
            Text(period.rawValue).tag(period)
              .disabled(period == .range && editor.timeSelection == nil)
          }
        }.labelsHidden().frame(width: 106).help("各反復の開始位置の間隔。指定区間は拍目盛りで選択した長さです")
        if preview.settings.repeats.period == .steps {
          Stepper("×\(preview.settings.repeats.steps)", value: setting(\.repeats.steps), in: 1...64).fixedSize()
        }
        control("移調", \.repeats.semitones, -12...12, " 半音/回")
        control("VEL", \.repeats.velocityDelta, -32...32, "/回")
      case .ramp:
        control("開始", \.curve.start, 1...127)
        control("終了", \.curve.end, 1...127)
        Button { setting(\.curve).wrappedValue.reverse() } label: {
          Image(systemName: "arrow.left.arrow.right")
        }.help("カーブを左右反転")
        Picker("形状", selection: setting(\.curve.shape)) {
          ForEach(RollVelocityCurve.Shape.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }.labelsHidden().frame(width: 104)
        control("適用量", \.curve.mix, 0...100, "%")
      case .velocity:
        control("増減", \.velocityOffset, -127...127)
        control("強弱の幅", \.spread, 0...200, "%")
        Button("元の幅") { setting(\.spread).wrappedValue = 100 }
      case .duration:
        control("倍率", \.durationPercent, 1...200, "%")
        control("加減", \.durationOffset, -480...480, " tick")
        Button("等倍") { setting(\.durationPercent).wrappedValue = 100 }
      case .glue:
        control("許容間隔", \.gapTicks, 0...960, " tick")
        Menu("間隔") {
          Button("隣接のみ") { setting(\.gapTicks).wrappedValue = 0 }
          Button("スナップ1個分") { setting(\.gapTicks).wrappedValue = Int((editor.snap.patternStep * 960).rounded()) }
          Button("1拍") { setting(\.gapTicks).wrappedValue = 960 }
        }.fixedSize()
        Toggle("最大VELを使用", isOn: setting(\.usePeakVelocity))
      case .legato: Text("次の発音までつなぐ")
      case .quantize:
        Text("強さ")
        Slider(value: setting(\.strength), in: 0...1, step: 0.01).frame(width: 130)
        Text(preview.settings.strength.formatted(.percent))
      case .swing:
        swingControl
        Picker("基準", selection: setting(\.fromSelection)) {
          Text("クリップ先頭").tag(false)
          Text("選択先頭").tag(true)
        }.labelsHidden().pickerStyle(.segmented).fixedSize()
        Text(editor.snap == .free ? "1/16" : editor.snap.rawValue).foregroundStyle(.secondary)
      case .arpeggio:
        Picker("順序", selection: setting(\.direction)) {
          ForEach(ArpDirection.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }.labelsHidden().frame(width: 112)
        Stepper("\(preview.settings.octaves) oct", value: setting(\.octaves), in: 1...4).fixedSize()
        control("ゲート", \.gate, 5...100, "%")
        swingControl
      case .chop:
        Stepper("\(preview.settings.divisions) 等分", value: setting(\.divisions), in: 2...32)
          .fixedSize()
      case .stretch:
        Slider(value: setting(\.factor), in: 0.25...4, step: 0.01).frame(width: 110)
        Menu(preview.settings.factor.formatted(.percent.precision(.fractionLength(0...1)))) {
          ForEach([0.5, 2.0 / 3, 1, 1.5, 2], id: \.self) { ratio in
            Button(ratio == 2.0 / 3 ? "2/3 倍" : ratio.formatted(.percent)) {
              setting(\.factor).wrappedValue = ratio
            }
          }
        }.fixedSize()
        Toggle("音長も伸縮", isOn: setting(\.scaleLengths))
      case .reverse: Text("選択範囲の中央で左右反転")
      case .invert: Text("最高音と最低音の中央で上下反転")
      }
      Spacer()
      if !preview.change.deleted.isEmpty { Text("\(preview.change.replaced.count)音 →") }
      Text("\(preview.change.copying ? "+" : "")\(preview.change.notes.count)音").foregroundStyle(.yellow)
      Button("取消") { editor.cancelTransform() }.keyboardShortcut(.cancelAction)
      Button("適用") { editor.applyTransform() }.keyboardShortcut(.defaultAction)
        .disabled(preview.issue != nil)
    }.monospacedDigit().controlSize(.small).padding(.horizontal, 12).padding(.bottom, 9)
  }
}

private struct PianoPanel: View {
  @ObservedObject var editor: RollEditor
  var body: some View {
    VStack(spacing: 0) {
      HStack(spacing: 14) {
        Image(systemName: "pianokeys").foregroundStyle(.mint)
        if editor.choices.count > 1 {
          Menu(editor.clip?.menuTitle ?? "編集先") {
            ForEach(editor.choices, id: \.target) { choice in
              Button(choice.menuTitle) { editor.switchClip(choice) }
            }
          }.frame(maxWidth: 300).disabled(editor.editingLocked || editor.dragging)
        } else {
          Text(editor.clip?.title ?? "ピアノロール").font(.headline).lineLimit(1)
        }
        if editor.clip?.looping == true {
          Label("ループ元・全反復に反映", systemImage: "repeat").foregroundStyle(.orange).fixedSize()
        }
        Spacer()
        Toggle("試聴", isOn: $editor.audition).toggleStyle(.switch).controlSize(.small)
        Picker("スナップ", selection: $editor.snap) {
          ForEach(RollSnap.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }.fixedSize().disabled(editor.previewEdit.map { !$0.settings.usesSnap } ?? false)
        Image(systemName: "magnifyingglass")
        Slider(value: $editor.zoom, in: 0...320).frame(width: 95)
        Image(systemName: "arrow.up.and.down")
        Slider(value: $editor.rowHeight, in: 8...44, step: 1).frame(width: 68).help("縦ズーム")
        Button("全体") { editor.fit(nil) }
          .help("⌘＋右ドラッグで範囲拡大、⌘＋右クリックで全体表示")
      }.padding(12)
      if let draft = editor.steps {
        RollStepBar(editor: editor, draft: draft)
      } else if let preview = editor.previewEdit {
        TransformBar(editor: editor, preview: preview)
      } else {
        HStack(spacing: 10) {
          Picker("入力", selection: $editor.tool) {
            Label("鉛筆", systemImage: "pencil").tag(RollEditor.Tool.pencil)
            Label("ブラシ", systemImage: "paintbrush").tag(RollEditor.Tool.brush)
            Label("分割", systemImage: "scissors").tag(RollEditor.Tool.split)
            Label("和音", systemImage: "pianokeys").tag(RollEditor.Tool.stamp)
          }.labelsHidden().pickerStyle(.segmented).frame(width: 235)
          RollSelectionMenu(editor: editor)
          Menu("編集") {
            Button("連続複製　⌘B") { editor.editSelection(.duplicate) }
            Button("コピー　⌘C") { editor.editSelection(.copy) }
            Button("切り取り　⌘X") { editor.editSelection(.cut) }
            Button("貼り付け　⌘V") { editor.editSelection(.paste) }.disabled(editor.clipboard.isEmpty)
            Button("ミュート切替　M") { editor.editSelection(.mute) }
          }.fixedSize()
          Menu("ツール") {
            ForEach(RollTransform.allCases, id: \.self) { tool in
              Button(tool.menuTitle) { editor.beginTransform(tool) }
                .disabled(tool == .scaleSnap && editor.scale == nil)
            }
          }.fixedSize().disabled(editor.selected.isEmpty)
          Button("全選択") { editor.selectNotes(.all) }
            .keyboardShortcut("a", modifiers: .command)
          Button("削除") {
            if let clip = editor.clip { editor.commit(RollChanges(deleted: editor.selected), revision: clip.revision) }
          }.disabled(editor.selected.isEmpty)
          Spacer()
          Text("Bitwig 全体").foregroundStyle(.secondary)
          Button { editor.history(undo: true) } label: { Image(systemName: "arrow.uturn.backward") }
            .help("プロジェクトの直前の操作を取り消す ⌘Z")
            .keyboardShortcut("z", modifiers: .command)
          Button { editor.history(undo: false) } label: { Image(systemName: "arrow.uturn.forward") }
            .help("プロジェクトの操作をやり直す ⇧⌘Z")
            .keyboardShortcut("z", modifiers: [.shift, .command])
        }.controlSize(.small).padding(.horizontal, 12).padding(.bottom, 9)
          .disabled(editor.busy || editor.dragging || editor.clip == nil || editor.waitingForTarget)
      }
      HStack(spacing: 8) {
        Toggle("追従", isOn: $editor.following)
          .help("再生位置が表示範囲を出ると横に移動します")
        Toggle(editor.scale?.title ?? "スケール", isOn: $editor.showScale)
          .disabled(editor.scale == nil).lineLimit(1)
          .help("Bitwig のスケールを背景に表示します。主音は金色です")
        Text("入力 VEL")
        Stepper("\(editor.inputVelocity)", value: $editor.inputVelocity, in: 1...127)
          .monospacedDigit().fixedSize()
        if let length = editor.lastLength, editor.steps == nil {
          Button("長さ \(length.formatted(.number.precision(.fractionLength(0...3))))拍 ×") { editor.lastLength = nil }
            .help("鉛筆の長さをスナップに戻す")
        }
        Spacer()
        if editor.steps == nil {
          Button("ステップ ⌥K") { editor.beginSteps() }
            .disabled(editor.editingLocked || editor.waitingForTarget || editor.clip == nil)
            .help("拍目盛りの目印、選択音の直後、または先頭からキーボードで入力")
        }
        RollExpressionPanel(editor: editor)
        RollLayers(editor: editor)
      }.font(.caption).controlSize(.small).padding(.horizontal, 12).padding(.bottom, 8)
        .disabled(editor.dragging)
      HStack(spacing: 12) {
        Toggle("音階スナップ", isOn: $editor.snapPitch).disabled(editor.scale == nil && !editor.snapPitch)
          .help("鉛筆・ブラシ・ステップ入力・スタンプのルートをスケールに合わせます")
        Picker("スタンプ", selection: $editor.stamp) {
          ForEach(RollStamp.allCases, id: \.self) { stamp in
            Text(stamp.rawValue).tag(stamp).disabled(stamp.diatonic && editor.scale?.sevenDegrees != true)
          }
        }.frame(width: 224).onChange(of: editor.stamp) { _ in if editor.steps == nil { editor.tool = .stamp } }
        Spacer()
        Picker("コード名", selection: $editor.chordMode) {
          ForEach(ChordMode.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }.pickerStyle(.segmented).frame(width: 235)
      }.controlSize(.small).padding(.horizontal, 12).padding(.bottom, 8)
        .disabled(editor.dragging || editor.busy || editor.previewEdit != nil)
      if editor.timeSelection != nil || editor.activeLoop != nil {
        HStack {
          if let range = editor.timeSelection {
            Text("区間  " + (range.lowerBound + 1).formatted(.number.precision(.fractionLength(0...3)))
              + " – " + (range.upperBound + 1).formatted(.number.precision(.fractionLength(0...3))) + " 拍")
            Button("区間を拡大") { editor.fit(editor.timeSelection) }
            Button("解除") { editor.timeSelection = nil }
          }
          Spacer()
          Button(editor.activeLoop == nil ? "ループ再生" : "停止・ループ復元") { editor.toggleLoop() }
            .help("Bitwig 全体のループと再生位置を変更します")
        }.controlSize(.small).padding(.horizontal, 12).padding(.bottom, 6)
          .disabled(editor.editingLocked || editor.dragging || editor.waitingForTarget || editor.clip == nil)
      }
      if editor.waitingForTarget {
        Text("同じプロジェクトでゴーストと別のクリップを選択するか、「背景・ゴースト」で参照を解除してください")
          .frame(maxWidth: .infinity, maxHeight: .infinity).foregroundStyle(.secondary)
      } else if editor.clip != nil {
        PianoSurface(editor: editor)
      } else {
        VStack(spacing: 12) {
          Image(systemName: "pianokeys").font(.largeTitle)
          Text(editor.message.isEmpty ? "Bitwig に接続中…" : editor.message)
        }.frame(maxWidth: .infinity, maxHeight: .infinity).foregroundStyle(.secondary)
      }
      HStack {
        Circle().fill(editor.busy ? .orange : editor.clip == nil ? .gray : .mint).frame(width: 7, height: 7)
        Text(editor.busy ? "反映中…" : editor.clip == nil ? "待機中" : "\(editor.clip?.notes.count ?? 0) 音")
        Divider().frame(height: 14)
        if let preview = editor.previewEdit {
          Text(preview.status)
            .help(preview.status)
            .foregroundColor(preview.issue == nil ? .yellow : .orange)
        } else if !editor.message.isEmpty && editor.clip != nil {
          Text(editor.message).foregroundStyle(.orange)
        } else if editor.steps != nil && editor.previewError.isEmpty {
          Text("白鍵 A S D F G H J K　黒鍵 W E T Y U　⇧ 和音　Z/X オクターブ　Space 休符　→ 延長　Delete 戻す")
        } else if !editor.previewError.isEmpty {
          Text(editor.previewError).foregroundStyle(.orange)
        } else {
          Text(editor.tool == .stamp ? "空白をクリックして和音を配置　右へドラッグで音長を調整　試聴はルートのみ" : editor.tool == .split ? "クリックで分割　縦ドラッグで複数音を分割　⌥でスナップ解除" : editor.tool == .brush ? "ドラッグで連続入力　自由時は1/16　右ドラッグで消去　Escで取消" :
            "目盛りドラッグ 区間　⌘右ドラッグ 拡大　⌥右ドラッグ 試聴　右ドラッグ 消去　Esc 取消")
        }
        Spacer()
      }.font(.caption).lineLimit(1).padding(10)
    }.preferredColorScheme(.dark)
  }
}

private struct PianoSurface: NSViewRepresentable {
  @ObservedObject var editor: RollEditor
  func makeNSView(context: Context) -> PianoGrid { PianoGrid(editor) }
  func updateNSView(_ view: PianoGrid, context: Context) { view.refresh() }
}

private final class PianoGrid: NSView {
  private let editor: RollEditor
  private let keys = 58.0
  private var row: Double { editor.rowHeight }
  private var lastRow = 19.0
  private var lastFit = 0
  private var scrubIndex: Int?
  private var ruler: Double { editor.chordMode == .off ? 25 : 45 }
  private var chordRevision: String?
  private var chordMode: ChordMode?
  private var chords = CompareChords()
  private var top = 73, origin = 0.0
  private var target: String?
  private var keyboard = false
  private var lastCursor: Double?
  private var verticalScroll = 0.0
  private var velocityTop: Double { bounds.height - 98 }
  private var velocityBase: Double { bounds.height - 6 }
  private let velocityHeight = 82.0
  private var velocityBarWidth: Double { min(9, max(2, scale * 0.09)) }
  private enum Mode { case time, zoom, scrub, add, move, resize, left, split, erase, select, paint, velocity }
  private struct Drag {
    let revision: String, start: NSPoint, mode: Mode
    var previous: NSPoint
    var originals: [EditorNote] = []
    var change = RollChanges()
    var brush: RollBrush?
    var values: [Int: EditorNote] = [:]
    var straight = false
    var selection = Set<Int>()
    var toggleSelection = false
    var pitchRange: ClosedRange<Int>?
    var stampName: String?
    var time: Range<Double>?
    var splitBeat: Double?
    var valid = true
  }
  private var drag: Drag?
  override var isFlipped: Bool { true }
  override var acceptsFirstResponder: Bool { true }
  override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
  init(_ editor: RollEditor) { self.editor = editor; super.init(frame: .zero) }
  required init?(coder: NSCoder) { fatalError() }

  private var scale: Double {
    if let range = editor.zoomRange { return max(1, bounds.width - keys) / (range.upperBound - range.lowerBound) }
    return editor.zoom > 0 ? max(8, editor.zoom) : max(1, bounds.width - keys) / (editor.clip?.length ?? 1)
  }
  private func x(_ beat: Double) -> Double { keys + (beat - origin) * scale }
  private func y(_ key: Int) -> Double { ruler + Double(top - key) * row }
  private func key(_ point: NSPoint) -> Int { top - Int(floor((point.y - ruler) / row)) }
  private func rect(_ n: EditorNote) -> NSRect {
    NSRect(x: x(n.beat), y: y(n.key) + 1, width: max(3, n.length * scale - 1), height: row - 2)
  }
  private func constrain() {
    let count = max(1, Int((velocityTop - ruler) / row))
    top = min(127, max(count - 1, top))
    origin = max(0, min(origin, (editor.clip?.length ?? 0) - (bounds.width - keys) / scale))
  }
  func refresh() {
    if chordRevision != editor.clip?.revision || chordMode != editor.chordMode || lastCursor != editor.steps?.cursor {
      chordRevision = editor.clip?.revision
      chordMode = editor.chordMode
      let notes = editor.clip?.notes ?? []
      chords = CompareChords(editorNotes: (editor.steps.map { notes + $0.notes } ?? notes), mode: editor.chordMode)
    }
    if row != lastRow {
      let mid = max(0, velocityTop - ruler) / 2
      top += Int((mid / row - mid / lastRow).rounded())
      lastRow = row
    }
    if target != editor.clip?.target {
      lastFit = editor.fitRequest
      cancelOperation(nil)
      target = editor.clip?.target
      let pitches = editor.clip?.notes.map(\.key) ?? []
      top = ((pitches.min() ?? 60) + (pitches.max() ?? 60)) / 2
        + (velocityTop > ruler ? Int((velocityTop - ruler) / (2 * row)) : 8)
      origin = 0
    }
    if lastFit != editor.fitRequest {
      if let range = editor.zoomRange {
        origin = range.lowerBound
      } else if let notes = editor.clip?.notes {
        let low = notes.map(\.key).min() ?? 60, high = notes.map(\.key).max() ?? 60
        top = (low + high) / 2 + Int(max(0, velocityTop - ruler) / (2 * row))
        origin = 0
      }
      lastFit = editor.fitRequest
    }
    if let drag, drag.revision != editor.clip?.revision { cancelOperation(nil) }
    if let cursor = editor.steps?.cursor, lastCursor != cursor {
      let width = max(1, bounds.width - keys) / scale
      if cursor < origin || cursor >= origin + width { origin = max(0, cursor - width * 0.2) }
      if let last = editor.steps?.notes.last, y(last.key) < ruler || y(last.key) >= velocityTop {
        top = last.key + Int(max(0, velocityTop - ruler) / (2 * row))
      }
    }
    lastCursor = editor.steps?.cursor
    if editor.steps == nil, editor.previewEdit == nil, editor.following, editor.playback?.playing == true, drag == nil, !keyboard,
      let clip = editor.clip, let beat = editor.playhead, bounds.width > keys {
      origin = clip.followOrigin(beat: beat, origin: origin, width: (bounds.width - keys) / scale)
    }
    constrain()
    needsDisplay = true
  }
  override func layout() { super.layout(); constrain(); needsDisplay = true }

  override func draw(_ dirtyRect: NSRect) {
    guard let clip = editor.clip else { return }
    func fill(_ rect: NSRect, _ color: NSColor) { color.setFill(); rect.fill() }
    func gray(_ value: Double) -> NSColor { NSColor(white: value, alpha: 1) }
    func label(_ text: String, _ x: Double, _ y: Double, _ color: NSColor) {
      (text as NSString).draw(at: NSPoint(x: x, y: y), withAttributes: [
        .foregroundColor: color, .font: NSFont.monospacedDigitSystemFont(ofSize: 10, weight: .medium)])
    }
    bounds.clip()
    fill(bounds, gray(0.09))
    let right = min(bounds.width, x(clip.length))
    NSGraphicsContext.saveGraphicsState()
    NSRect(x: 0, y: 0, width: bounds.width, height: velocityTop).clip()
    for k in 0...127 where y(k) >= ruler && y(k) < bounds.height {
      let black = [1,3,6,8,10].contains(k % 12)
      fill(.init(x: 0, y: y(k), width: keys - 1, height: row - 1), black ? gray(0.18) : gray(0.84))
      if k % 12 == 0 && row >= 14 { label("C\(k / 12 - 1)", 24, y(k) + 3, gray(0.12)) }
      var background = gray(black ? 0.135 : 0.18)
      if editor.showScale, let scale = editor.scale {
        if scale.isRoot(k) {
          background = NSColor(calibratedRed: 0.29, green: 0.24, blue: 0.15, alpha: 1)
          fill(.init(x: keys - 5, y: y(k), width: 4, height: row - 1), .systemYellow)
        } else if scale.contains(k) {
          background = NSColor(calibratedRed: 0.15, green: 0.21, blue: 0.28, alpha: 1)
        } else { background = gray(0.115) }
      }
      fill(.init(x: keys, y: y(k), width: max(0, right - keys), height: row - 1), background)
    }
    let spacing = editor.snap.step * scale >= 5 ? editor.snap.step : max(1, ceil(6 / scale))
    var beat = ceil(origin / spacing) * spacing
    var lastLabel = -100.0
    while beat <= clip.length && x(beat) <= bounds.width {
      let whole = abs(beat - beat.rounded()) < 0.00001
      fill(.init(x: x(beat), y: ruler, width: 1, height: bounds.height), gray(whole ? 0.34 : 0.215))
      if whole && x(beat) - lastLabel > 32 {
        label(String(Int(beat.rounded()) + 1), x(beat) + 4, 6, gray(0.8))
        lastLabel = x(beat)
      }
      beat += spacing
    }
    if let guide = editor.previewEdit?.swingGuide, guide.spacing * scale >= 8 {
      let skip = max(0, ceil((origin - guide.first) / guide.spacing))
      var at = guide.first + skip * guide.spacing
      let color = NSColor.systemYellow.withAlphaComponent(0.4)
      while x(at) < right {
        fill(.init(x: x(at), y: ruler, width: 1, height: velocityTop - ruler), color)
        at += guide.spacing
      }
    }
    if let at = editor.steps?.cursor ?? editor.insertion, x(at) >= keys, x(at) <= right {
      if editor.steps != nil {
        fill(.init(x: min(right - 2, x(at)), y: ruler, width: 2, height: velocityTop - ruler), .systemCyan)
      }
      fill(.init(x: x(at), y: 5, width: 2, height: ruler - 5), .systemCyan)
      fill(.init(x: x(at) - 4, y: ruler - 5, width: 10, height: 5), .systemCyan)
    }
    label("BEAT", 11, 6, gray(0.65))
    if editor.chordMode != .off, right > keys {
      label("CHORD", 9, 26, gray(0.65))
      let limit = min(clip.length, origin + (right - keys) / scale)
      let range = Int(origin * 960)...max(Int(origin * 960), Int(ceil(limit * 960)))
      let analysis = editor.previewEdit?.chords ?? chords
      for span in analysis.visible(in: range) {
        let left = max(keys, x(Double(span.start) / 960))
        let width = min(right, x(Double(span.end) / 960)) - left
        guard width > 1 else { continue }
        NSGraphicsContext.saveGraphicsState()
        let cell = NSRect(x: left, y: 24, width: width - 1, height: 18)
        cell.clip()
        fill(cell, NSColor.systemTeal.withAlphaComponent(0.18))
        label(span.name, left + 3, 26, .systemTeal)
        NSGraphicsContext.restoreGraphicsState()
      }
    }
    NSGraphicsContext.saveGraphicsState()
    NSRect(x: keys, y: ruler, width: max(0, right - keys), height: bounds.height).clip()
    func drawNote(_ n: EditorNote, _ color: NSColor) {
      let r = rect(n)
      guard (0...127).contains(n.key), r.intersects(bounds) else { return }
      color.setFill()
      NSBezierPath(roundedRect: r, xRadius: 3, yRadius: 3).fill()
      if n.muted { fill(.init(x: r.minX, y: r.midY, width: r.width, height: 2), gray(0.25)) }
      if r.width > 28 && row >= 16 {
        label(pitch(n.key), r.minX + 4, r.minY + 2, gray(0.09))
        fill(.init(x: r.maxX - 5, y: r.minY + 4, width: 1, height: 9), gray(0.35))
      }
    }
    if let wave = editor.waveform, editor.waveOpacity > 0 {
      let samples = wave.peaks.values
      let step = clip.length / Double(samples.count)
      let height = max(0, velocityTop - ruler)
      let center = ruler + height / 2
      let gain = height * 0.45 / wave.peaks.amplitude
      let tint = NSColor.systemTeal.withAlphaComponent(editor.waveOpacity)
      let path = CGMutablePath()
      for (i, peak) in samples.enumerated() {
        let left = x(editor.waveOffset + Double(i) * step)
        if left >= right { break }
        if left + step * scale <= keys { continue }
        path.addRect(NSRect(x: left, y: center - Double(peak.1) * gain,
          width: max(1, step * scale), height: Double(peak.1 - peak.0) * gain))
      }
      if let context = NSGraphicsContext.current?.cgContext {
        context.setFillColor(tint.cgColor)
        context.addPath(path)
        context.fillPath()
      }
    }
    for (i, ghost) in editor.ghosts.enumerated() where !editor.waitingForTarget && editor.ghostOpacity > 0 {
      let offset = ghost.offset(for: clip, absolute: editor.absoluteGhost)
      let tint = RollGhost.colors[i].withAlphaComponent(editor.ghostOpacity)
      for n in ghost.row.notes {
        let start = Double(n.start) / 960 + offset
        let end = Double(n.end) / 960 + offset
        guard end > origin, start < clip.length, x(start) < bounds.width else { continue }
        let left = max(keys, x(start))
        fill(NSRect(x: left, y: y(n.key) + 3, width: max(1, min(right, x(end)) - left - 1),
          height: row - 6), tint)
      }
    }
    let pending = editor.steps?.change ?? editor.submission ?? RollChanges()
    let change = drag?.change ?? editor.previewEdit?.change ?? pending
    let selected = drag?.mode == .select ? drag!.selection : editor.selected
    let replaced = change.replaced
    let originals = clip.notes.filter { !replaced.contains($0.index!) }
    let accent = NSColor(calibratedRed: 0.98, green: 0.68, blue: 0.3, alpha: 1)
    func color(_ n: EditorNote) -> NSColor {
      if let index = n.index, selected.contains(index) { return accent }
      return n.muted ? gray(0.45) : .systemMint
    }
    for n in originals { drawNote(n, color(n)) }
    let invalid = drag?.valid == false || editor.previewEdit?.issue != nil
    let pendingColor: NSColor = invalid ? .systemRed : .systemYellow
    for n in change.notes { drawNote(n, pendingColor) }
    if let d = drag, let name = d.stampName, let root = d.originals.first {
      label(name, x(root.beat) + 3, y(root.key) + row + 1, pendingColor)
    }
    if let d = drag, let cut = d.splitBeat {
      let first = min(d.start.y, d.previous.y)
      let span = max(row, abs(d.start.y - d.previous.y) + row)
      fill(.init(x: x(cut) - 1, y: first - row / 2, width: 2, height: span),
        d.change.notes.isEmpty ? .systemRed : .white)
    }
    if let d = drag, d.mode == .select || d.mode == .zoom {
      let region: CGRect
      if let pitches = d.pitchRange {
        region = CGRect(x: keys, y: y(pitches.upperBound), width: max(0, right - keys),
          height: Double(pitches.count) * row)
      } else {
        region = box(d.start, d.previous)
      }
      fill(region, accent.withAlphaComponent(0.16))
      accent.setStroke()
      NSBezierPath(rect: region).stroke()
    }
    NSGraphicsContext.restoreGraphicsState()
    NSGraphicsContext.restoreGraphicsState()
    fill(.init(x: 0, y: velocityTop, width: bounds.width, height: 1), gray(0.38))
    label("VEL", 13, velocityTop + 8, gray(0.78))
    if let d = drag, d.mode == .velocity {
      label(String(Int((velocity(d.previous) * 127).rounded())), 13, velocityTop + 28, accent)
    }
    for level in [0.25, 0.5, 0.75] {
      let line = velocityBase - level * velocityHeight
      fill(.init(x: keys, y: line, width: max(0, right - keys), height: 1), gray(0.18))
    }
    func bar(_ n: EditorNote, _ tint: NSColor) {
      let left = x(n.beat)
      guard left >= keys, left < right else { return }
      let h = max(1, n.velocity * velocityHeight)
      let r = NSRect(x: left, y: velocityBase - h, width: velocityBarWidth, height: h)
      fill(r, tint.withAlphaComponent(0.6))
      fill(.init(x: left, y: r.minY, width: r.width, height: 3), tint)
    }
    for n in originals where !selected.contains(n.index!) { bar(n, color(n)) }
    for n in originals where selected.contains(n.index!) { bar(n, accent) }
    for n in change.notes { bar(n, pendingColor) }
    drawVelocityGuide(right: right)
    if let range = drag?.time ?? editor.timeSelection {
      let left = max(keys, x(range.lowerBound)), end = min(right, x(range.upperBound))
      if end > left {
        fill(.init(x: left, y: 0, width: end - left, height: ruler), NSColor.systemCyan.withAlphaComponent(0.23))
        fill(.init(x: left, y: ruler - 2, width: end - left, height: 2), .systemCyan)
      }
    }
    if let d = drag, d.mode == .scrub {
      fill(.init(x: d.previous.x, y: ruler, width: 2, height: velocityTop - ruler), .systemYellow)
    }
    if let beat = editor.playhead, x(beat) >= keys, x(beat) < right {
      let px = floor(x(beat))
      let tint: NSColor = editor.playback?.playing == true ? .systemPink : .lightGray
      fill(.init(x: px, y: 0, width: 2, height: bounds.height), tint)
      fill(.init(x: px - 3, y: 0, width: 8, height: 5), tint)
    }
  }

  private func box(_ a: CGPoint, _ b: CGPoint) -> CGRect {
    CGRect(x: min(a.x,b.x), y: min(a.y,b.y), width: max(1,abs(a.x-b.x)), height: max(1,abs(a.y-b.y)))
  }

  private func drawVelocityGuide(right: Double) {
    let path = NSBezierPath()
    func point(_ x: Double, _ value: Double) -> NSPoint {
      NSPoint(x: x, y: velocityBase - value * velocityHeight)
    }
    if let d = drag, d.straight {
      path.move(to: point(d.start.x, velocity(d.start)))
      path.line(to: point(d.previous.x, velocity(d.previous)))
    } else if let preview = editor.previewEdit, let span = preview.velocitySpan {
      let first = span.lowerBound, last = span.upperBound
      let curve = preview.settings.curve
      path.move(to: point(x(first), curve.value(at: 0)))
      for i in 1...96 {
        let t = Double(i) / 96
        path.line(to: point(x(first + (last - first) * t), curve.value(at: t)))
      }
    } else { return }
    NSGraphicsContext.saveGraphicsState()
    NSRect(x: keys, y: velocityTop, width: max(0, right - keys), height: bounds.height - velocityTop).clip()
    NSColor.systemCyan.setStroke()
    path.lineWidth = 1.5
    path.stroke()
    NSGraphicsContext.restoreGraphicsState()
  }

  private func velocity(_ p: CGPoint) -> Double {
    min(1, max(1.0 / 127, (velocityBase - p.y) / velocityHeight))
  }

  private func group(_ hit: EditorNote, in clip: EditorClip) -> [EditorNote] {
    editor.selected.contains(hit.index!) ? clip.notes.filter { editor.selected.contains($0.index!) } : [hit]
  }

  override func scrollWheel(with event: NSEvent) {
    guard drag == nil, !keyboard else { return }
    if event.modifierFlags.contains(.command) {
      let p = convert(event.locationInWindow, from: nil)
      let factor = pow(1.12, min(4, max(-4, event.scrollingDeltaY)))
      if event.modifierFlags.contains(.shift) {
        let anchor = max(0, p.y - ruler)
        let old = row
        editor.rowHeight = min(44, max(8, (old * factor).rounded()))
        top += Int((anchor / row - anchor / old).rounded())
        lastRow = row
      } else {
        let anchor = max(0, p.x - keys)
        let beat = origin + anchor / scale
        let next = scale * factor
        if next > 320 || next < 8, let clip = editor.clip {
          editor.zoomRange = 0..<min(clip.length, max(1.0 / 960, (bounds.width - keys) / next))
        } else { editor.zoom = next }
        origin = beat - anchor / scale
        editor.following = false
      }
      constrain()
      needsDisplay = true
      return
    }
    if event.modifierFlags.contains(.option), let clip = editor.clip {
      let point = convert(event.locationInWindow, from: nil)
      guard !editor.editingLocked, point.y < velocityTop, point.x >= keys, event.scrollingDeltaY != 0,
        let hit = clip.notes.last(where: { rect($0).contains(point) }) else { return }
      let delta = (event.scrollingDeltaY > 0 ? 1.0 : -1.0) / 127
      let notes = group(hit, in: clip).map { $0.adjusted(velocity: $0.velocity + delta) }
      editor.commit(RollChanges(notes: notes, selectResult: editor.selected.contains(hit.index!)), revision: clip.revision)
      return
    }
    let shift = event.modifierFlags.contains(.shift)
    let dx = shift && event.scrollingDeltaX == 0 ? event.scrollingDeltaY : event.scrollingDeltaX
    if dx != 0, editor.zoomRange != nil || editor.zoom > 0, (editor.clip?.length ?? 0) * scale > bounds.width - keys {
      editor.following = false
    }
    origin -= dx * (event.hasPreciseScrollingDeltas ? 1 : 36) / scale
    if !shift && abs(dx) < abs(event.scrollingDeltaY) {
      verticalScroll += event.scrollingDeltaY * (event.hasPreciseScrollingDeltas ? 1 : row)
      let rows = Int(verticalScroll / row)
      top += rows
      verticalScroll -= Double(rows) * row
    }
    constrain()
    needsDisplay = true
  }
  override func mouseDown(with event: NSEvent) { begin(event, delete: event.modifierFlags.contains(.control)) }
  override func rightMouseDown(with event: NSEvent) { begin(event, delete: true) }
  private func begin(_ event: NSEvent, delete: Bool) {
    guard let clip = editor.clip, drag == nil, !keyboard else { return }
    guard !editor.editingLocked else { NSSound.beep(); return }
    window?.makeFirstResponder(self)
    let p = convert(event.locationInWindow, from: nil)
    let k = key(p)
    if p.y < ruler, p.x >= keys {
      if delete {
        editor.insertion = nil
        editor.timeSelection = nil
        editor.message = ""
      } else {
        drag = Drag(revision: clip.revision, start: p, mode: .time, previous: p)
        editor.dragging = true
      }
      return
    }
    guard p.y >= ruler, p.x < x(clip.length) else { return }
    editor.message = ""
    if p.x < keys && (delete || p.y >= velocityTop || !(0...127).contains(k)) { return }
    if p.x < keys && !event.modifierFlags.contains(.command) {
      keyboard = true
      editor.sound(k)
      return
    }
    func start(_ mode: Mode) -> Drag {
      Drag(revision: clip.revision, start: p, mode: mode, previous: p)
    }
    var d: Drag
    if p.y >= velocityTop {
      guard !delete else { return }
      d = start(.velocity)
      d.straight = event.modifierFlags.contains(.shift)
      d.originals = clip.notes.filter { editor.selected.isEmpty || editor.selected.contains($0.index!) }
      if !editor.selected.isEmpty { d.change.retained = Set(d.originals.map(\.location)) }
    } else if delete && event.modifierFlags.contains(.command) {
      d = start(.zoom)
    } else if delete && event.modifierFlags.contains(.option) {
      d = start(.scrub)
    } else if delete {
      d = start(.erase)
    } else if event.modifierFlags.contains(.command) {
      d = start(.select)
      d.toggleSelection = event.modifierFlags.contains(.shift)
    } else if editor.tool == .split {
      d = start(.split)
      d.change.selectResult = true
    } else if let hit = clip.notes.last(where: { rect($0).contains(p) }) {
      if event.clickCount == 2 && !event.modifierFlags.contains(.shift) {
        if !editor.selected.contains(hit.index!) { editor.selected = [hit.index!] }
        editor.beginTransform(.properties)
        return
      }
      let r = rect(hit)
      let copy = event.modifierFlags.contains(.shift)
      let edge = min(7, r.width * 0.25)
      if copy { d = start(.move) }
      else if p.x - r.minX < edge { d = start(.left) }
      else if r.maxX - p.x <= edge { d = start(.resize) }
      else { d = start(.move) }
      d.originals = group(hit, in: clip)
      if !editor.selected.contains(hit.index!) { editor.selected = [hit.index!] }
      editor.insertion = nil
      d.change.copying = copy
      d.change.selectResult = true
      editor.sound(hit.key)
    } else {
      guard (0...127).contains(k) else { return }
      editor.selected = []
      if editor.snapPitch && editor.scale == nil {
        editor.message = "音階スナップにはスケールが必要です"
        return
      }
      let root = editor.inputScale?.nearest(k) ?? k
      if editor.tool == .brush {
        d = start(.paint)
        d.brush = RollBrush(snap: editor.snap, velocity: Double(editor.inputVelocity) / 127, scale: editor.inputScale)
      } else {
        d = start(.add)
        let grid = event.modifierFlags.contains(.option) ? RollSnap.free : editor.snap
        let beat = floor((origin + (p.x - keys) / scale) / grid.step) * grid.step
        let length = editor.lastLength ?? editor.snap.patternStep
        let pitches = editor.tool == .stamp ? editor.stamp.keys(root: root, scale: editor.scale) : [root]
        guard !pitches.isEmpty else { editor.message = "7音のスケールが必要です"; return }
        d.originals = pitches.map { EditorNote(index: nil, beat: beat, length: min(clip.length - beat, length),
          key: $0, channel: 0, velocity: Double(editor.inputVelocity) / 127) }
        if editor.tool == .stamp {
          d.change.selectResult = true
          d.stampName = CompareChords(editorNotes: d.originals, mode: .simultaneous).spans.first?.name
        }
      }
      if let first = d.originals.first { editor.sound(first.key) }
    }
    editor.dragging = true
    drag = d
    advance(event)
  }

  override func rightMouseDragged(with event: NSEvent) { advance(event) }
  override func mouseDragged(with event: NSEvent) { advance(event) }
  private func advance(_ event: NSEvent) {
    var p = convert(event.locationInWindow, from: nil)
    let k = min(127, max(0, key(p)))
    if keyboard { editor.sound(k); return }
    guard var d = drag, let clip = editor.clip, clip.revision == d.revision else { return }
    let grid = event.modifierFlags.contains(.option) ? RollSnap.free : editor.snap
    let delta = grid.snap((p.x - d.start.x) / scale)
    switch d.mode {
    case .time:
      d.time = clip.timeRange(origin + (d.start.x - keys) / scale,
        origin + (p.x - keys) / scale, snap: grid)
    case .zoom:
      p.x = min(min(bounds.width, x(clip.length)), max(keys, p.x))
      p.y = min(velocityTop, max(ruler, p.y))
    case .scrub:
      let hit = p.x >= keys && p.y >= ruler && p.y < velocityTop
        ? clip.scrub(at: origin + (p.x - keys) / scale, near: k) : nil
      if hit?.index != scrubIndex {
        editor.sound(nil)
        editor.sound(hit?.key)
        scrubIndex = hit?.index
      }
    case .select:
      p.y = min(velocityTop, max(ruler, p.y))
      if d.start.x < keys {
        let first = key(d.start), last = key(p)
        let pitches = min(first, last)...max(first, last)
        d.pitchRange = pitches
        d.selection = Set(clip.notes.compactMap { pitches.contains($0.key) ? $0.index : nil })
      } else {
        let region = box(d.start, p)
        d.selection = Set(clip.notes.compactMap { rect($0).intersects(region) ? $0.index : nil })
      }
      if d.toggleSelection { d.selection.formSymmetricDifference(editor.selected) }
    case .erase:
      p.y = min(velocityTop, max(ruler, p.y))
      p.x = min(bounds.width, max(keys, p.x))
      for note in clip.notes where RollStroke.crosses(rect(note), from: d.previous, to: p) {
        d.change.deleted.insert(note.index!)
      }
    case .paint:
      d.brush?.paint(beat: origin + (p.x - keys) / scale, key: k, length: clip.length)
      d.change.notes = Array(d.brush!.cells.values)
      editor.sound(d.brush?.scale?.nearest(k) ?? k)
    case .split:
      let time = grid.snap(origin + (p.x - keys) / scale)
      d.splitBeat = time
      let rows = min(k, key(d.start))...max(k, key(d.start))
      d.change.notes = clip.notes.filter { rows.contains($0.key) }.flatMap { $0.split(at: time) }
    case .move, .resize, .left:
      d.change.notes = d.originals.map { old in
        var n = old
        if d.mode == .left { return old.trimmedLeft(by: delta) }
        if d.mode == .move {
          n.beat += delta
          n.key += k - key(d.start)
        } else if delta != 0 { n.length = max(grid.step, n.length + delta) }
        return n
      }
      if d.mode == .move { editor.sound(k) }
    case .add:
      var note = d.originals[0]
      if p.x - d.start.x > 3 {
        note.length = max(grid.step, grid.snap(origin + (p.x - keys) / scale - note.beat))
      }
      d.change.notes = d.originals.map { original in
        var result = original
        result.length = note.length
        return result
      }
    case .velocity:
      let from = d.straight ? d.start : d.previous
      if d.straight { d.values.removeAll(keepingCapacity: true) }
      let dx = p.x - from.x
      let startValue = velocity(from), endValue = velocity(p)
      let hitWidth = d.straight ? velocityBarWidth : 9
      let leftLimit = max(keys, min(from.x, p.x) - hitWidth)
      let rightLimit = min(bounds.width, x(clip.length), max(from.x, p.x) + (d.straight ? 0 : 2))
      for note in d.originals {
        let left = x(note.beat)
        guard left >= leftLimit, left <= rightLimit else { continue }
        let t = dx == 0 ? 1 : min(1, max(0, (left - from.x) / dx))
        let value = d.straight ? startValue + t * (endValue - startValue)
          : velocity(CGPoint(x: left, y: from.y + t * (p.y - from.y)))
        d.values[note.index!] = note.adjusted(velocity: value)
      }
      d.change.notes = Array(d.values.values)
    }
    d.previous = p
    if d.mode != .select { d.valid = clip.valid(d.change) }
    drag = d
    needsDisplay = true
  }

  override func mouseUp(with event: NSEvent) {
    defer { cancelOperation(nil) }
    guard let d = drag, d.revision == editor.clip?.revision else { return }
    if d.mode == .scrub { return }
    if d.mode == .time {
      let at = editor.snap.snap(origin + (d.start.x - keys) / scale)
      editor.timeSelection = abs(d.start.x - d.previous.x) >= 3 ? d.time : nil
      editor.insertion = editor.timeSelection?.lowerBound ?? (at < (editor.clip?.length ?? 0) ? at : nil)
      editor.message = editor.timeSelection == nil && editor.insertion != nil ? "水色の位置に ⌘V で貼り付け" : ""
      return
    }
    if d.mode == .zoom {
      let region = box(d.start, d.previous)
      guard region.width >= 4 else { editor.fit(nil); return }
      let start = origin + (region.minX - keys) / scale
      let end = origin + (region.maxX - keys) / scale
      if region.height >= row {
        let highest = key(CGPoint(x: 0, y: region.minY))
        let count = max(1, highest - key(CGPoint(x: 0, y: region.maxY)) + 1)
        editor.rowHeight = min(44, max(8, floor((velocityTop - ruler) / Double(count))))
        lastRow = row
        top = highest
      }
      editor.fit(start..<end)
      return
    }
    if d.mode == .select {
      editor.selected = d.selection
      editor.insertion = nil
      return
    }
    if d.valid, (d.mode == .resize || d.mode == .add), let first = d.change.notes.first,
      first.length != d.originals.first?.length { editor.lastLength = first.length }
    editor.commit(d.change, revision: d.revision)
  }
  override func rightMouseUp(with event: NSEvent) { mouseUp(with: event) }
  override func keyDown(with event: NSEvent) {
    if event.keyCode == 53 {
      if drag == nil { editor.selected = []; editor.insertion = nil }
      cancelOperation(nil)
    } else if [51,117].contains(event.keyCode), let clip = editor.clip, drag == nil {
      editor.commit(RollChanges(deleted: editor.selected), revision: clip.revision)
    } else { super.keyDown(with: event) }
  }
  override func cancelOperation(_ sender: Any?) {
    drag = nil
    scrubIndex = nil
    if editor.dragging { editor.dragging = false }
    keyboard = false
    editor.sound(nil)
    needsDisplay = true
  }
}
