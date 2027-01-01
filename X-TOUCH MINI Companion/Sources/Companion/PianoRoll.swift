import SwiftUI

@MainActor
final class PianoWindow: NSObject, NSWindowDelegate {
  let editor = RollEditor()
  private lazy var window: NSWindow = {
    let w = NSWindow(contentRect: .init(x: 0, y: 0, width: 990, height: 575),
      styleMask: [.titled, .closable, .resizable, .miniaturizable], backing: .buffered, defer: false)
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

private struct PianoPanel: View {
  @ObservedObject var editor: RollEditor
  var body: some View {
    VStack(spacing: 0) {
      HStack(spacing: 14) {
        Image(systemName: "pianokeys").foregroundStyle(.mint)
        Text(editor.clip?.title ?? "ピアノロール").font(.headline).lineLimit(1)
        if editor.clip?.looping == true {
          Label("ループ元・全反復に反映", systemImage: "repeat").foregroundStyle(.orange).fixedSize()
        }
        Spacer()
        Toggle("試聴", isOn: $editor.audition).toggleStyle(.switch).controlSize(.small)
        Picker("スナップ", selection: $editor.snap) {
          ForEach(RollSnap.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }.fixedSize()
        Image(systemName: "magnifyingglass")
        Slider(value: $editor.zoom, in: 0...320).frame(width: 95)
        Button("全体") { editor.zoom = 0 }
      }.padding(12)
      HStack(spacing: 10) {
        Picker("入力", selection: $editor.brush) {
          Label("鉛筆", systemImage: "pencil").tag(false)
          Label("ブラシ", systemImage: "paintbrush").tag(true)
        }.labelsHidden().pickerStyle(.segmented).frame(width: 146)
        Text(editor.selected.isEmpty ? "⌘ドラッグで選択" : "\(editor.selected.count)音選択中")
          .foregroundStyle(.secondary)
        Button("全選択") { editor.selected = Set(editor.clip?.notes.compactMap(\.index) ?? []) }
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
      HStack(spacing: 8) {
        Toggle("追従", isOn: $editor.following)
          .help("再生位置が表示範囲を出ると横に移動します")
        Toggle(editor.scale?.title ?? "スケール", isOn: $editor.showScale)
          .disabled(editor.scale == nil).lineLimit(1)
          .help("Bitwig のスケールを背景に表示します。主音は金色です")
        Text("入力 VEL")
        Stepper("\(editor.inputVelocity)", value: $editor.inputVelocity, in: 1...127)
          .monospacedDigit().fixedSize()
        if let length = editor.lastLength {
          Button("長さ \(length.formatted(.number.precision(.fractionLength(0...3))))拍 ×") { editor.lastLength = nil }
            .help("鉛筆の長さをスナップに戻す")
        }
        Spacer()
        if let ghost = editor.ghost {
          Image(systemName: "square.on.square").foregroundStyle(.cyan)
          Text(ghost.row.title)
            .lineLimit(1).help(ghost.row.title)
          Picker("揃え方", selection: $editor.absoluteGhost) {
            Text("先頭").tag(false)
            Text("曲中").tag(true)
          }.labelsHidden().pickerStyle(.segmented).frame(width: 100)
          Slider(value: $editor.ghostOpacity, in: 0...1).frame(width: 74).help("ゴーストの濃さ")
          Button { editor.ghost = nil } label: { Image(systemName: "xmark") }.help("ゴーストを解除")
        } else {
          Text("MIDI 比較からゴーストを取り込めます").foregroundStyle(.secondary)
        }
      }.font(.caption).controlSize(.small).padding(.horizontal, 12).padding(.bottom, 8)
        .disabled(editor.dragging)
      if editor.waitingForTarget {
        Text("同じプロジェクトでゴーストと別のクリップを選択するか、× でゴーストを解除してください")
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
        if !editor.message.isEmpty && editor.clip != nil {
          Text(editor.message).foregroundStyle(.orange)
        } else if !editor.previewError.isEmpty {
          Text(editor.previewError).foregroundStyle(.orange)
        } else {
          Text(editor.brush ? "ドラッグで連続入力　自由時は1/16　右ドラッグで消去　Escで取消" :
            "⌘ドラッグ 選択　⇧ドラッグ 複製　右ドラッグ 消去　⌥ホイール 強弱　Esc 取消")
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
  private let keys = 58.0, ruler = 25.0, row = 19.0
  private var top = 73, origin = 0.0
  private var target: String?
  private var keyboard = false
  private var verticalScroll = 0.0
  private var velocityTop: Double { bounds.height - 98 }
  private enum Mode { case add, move, resize, erase, select, paint, velocity }
  private struct Drag {
    let revision: String, start: NSPoint, mode: Mode
    var previous: NSPoint
    var originals: [EditorNote] = []
    var change = RollChanges()
    var brush: RollBrush?
    var values: [Int: EditorNote] = [:]
    var selection = Set<Int>()
    var valid = true
  }
  private var drag: Drag?
  override var isFlipped: Bool { true }
  override var acceptsFirstResponder: Bool { true }
  override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
  init(_ editor: RollEditor) { self.editor = editor; super.init(frame: .zero) }
  required init?(coder: NSCoder) { fatalError() }

  private var scale: Double {
    editor.zoom > 0 ? max(8, editor.zoom) : max(1, bounds.width - keys) / (editor.clip?.length ?? 1)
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
    if target != editor.clip?.target {
      cancelOperation(nil)
      target = editor.clip?.target
      let pitches = editor.clip?.notes.map(\.key) ?? []
      top = ((pitches.min() ?? 60) + (pitches.max() ?? 60)) / 2
        + (velocityTop > ruler ? Int((velocityTop - ruler) / (2 * row)) : 8)
      origin = 0
    }
    if let drag, drag.revision != editor.clip?.revision { cancelOperation(nil) }
    if editor.following, editor.playback?.playing == true, drag == nil, !keyboard,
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
      if k % 12 == 0 { label("C\(k / 12 - 1)", 24, y(k) + 3, gray(0.12)) }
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
    label("BEAT", 11, 6, gray(0.65))
    NSGraphicsContext.saveGraphicsState()
    NSRect(x: keys, y: ruler, width: max(0, right - keys), height: bounds.height).clip()
    func drawNote(_ n: EditorNote, _ color: NSColor) {
      let r = rect(n)
      guard (0...127).contains(n.key), r.intersects(bounds) else { return }
      color.setFill()
      NSBezierPath(roundedRect: r, xRadius: 3, yRadius: 3).fill()
      if r.width > 28 {
        label(pitch(n.key), r.minX + 4, r.minY + 2, gray(0.09))
        fill(.init(x: r.maxX - 5, y: r.minY + 4, width: 1, height: 9), gray(0.35))
      }
    }
    if let ghost = editor.ghost, !editor.waitingForTarget, editor.ghostOpacity > 0 {
      let offset = ghost.offset(for: clip, absolute: editor.absoluteGhost)
      let tint = NSColor.systemCyan.withAlphaComponent(editor.ghostOpacity)
      for n in ghost.row.notes {
        let start = Double(n.start) / 960 + offset
        let end = Double(n.end) / 960 + offset
        guard end > origin, start < clip.length, x(start) < bounds.width else { continue }
        let left = max(keys, x(start))
        fill(NSRect(x: left, y: y(n.key) + 3, width: max(1, min(right, x(end)) - left - 1),
          height: row - 6), tint)
      }
    }
    let change = drag?.change ?? editor.submission ?? RollChanges()
    let selected = drag?.mode == .select ? drag!.selection : editor.selected
    let replaced = change.replaced
    let originals = clip.notes.filter { !replaced.contains($0.index!) }
    let accent = NSColor(calibratedRed: 0.98, green: 0.68, blue: 0.3, alpha: 1)
    func color(_ n: EditorNote) -> NSColor {
      if let index = n.index, selected.contains(index) { return accent }
      return n.muted ? gray(0.45) : .systemMint
    }
    for n in originals { drawNote(n, color(n)) }
    let pendingColor: NSColor = drag?.valid == false ? .systemRed : .systemYellow
    for n in change.notes { drawNote(n, pendingColor) }
    if let d = drag, d.mode == .select {
      let region = box(d.start, d.previous)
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
      let line = bounds.height - 6 - level * 82
      fill(.init(x: keys, y: line, width: max(0, right - keys), height: 1), gray(0.18))
    }
    func bar(_ n: EditorNote, _ tint: NSColor) {
      let left = x(n.beat)
      guard left >= keys, left < right else { return }
      let h = max(1, n.velocity * 82)
      let r = NSRect(x: left, y: bounds.height - 6 - h, width: min(9, max(2, scale * 0.09)), height: h)
      fill(r, tint.withAlphaComponent(0.6))
      fill(.init(x: left, y: r.minY, width: r.width, height: 3), tint)
    }
    for n in originals where !selected.contains(n.index!) { bar(n, color(n)) }
    for n in originals where selected.contains(n.index!) { bar(n, accent) }
    for n in change.notes { bar(n, pendingColor) }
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

  private func velocity(_ p: CGPoint) -> Double {
    min(1, max(1.0 / 127, (bounds.height - 6 - p.y) / 82))
  }

  private func group(_ hit: EditorNote, in clip: EditorClip) -> [EditorNote] {
    editor.selected.contains(hit.index!) ? clip.notes.filter { editor.selected.contains($0.index!) } : [hit]
  }

  override func scrollWheel(with event: NSEvent) {
    guard drag == nil, !keyboard else { return }
    if event.modifierFlags.contains(.option), let clip = editor.clip {
      let point = convert(event.locationInWindow, from: nil)
      guard !editor.busy, point.y < velocityTop, point.x >= keys, event.scrollingDeltaY != 0,
        let hit = clip.notes.last(where: { rect($0).contains(point) }) else { return }
      let delta = (event.scrollingDeltaY > 0 ? 1.0 : -1.0) / 127
      let notes = group(hit, in: clip).map { $0.adjusted(velocity: $0.velocity + delta) }
      editor.commit(RollChanges(notes: notes, selectResult: editor.selected.contains(hit.index!)), revision: clip.revision)
      return
    }
    let shift = event.modifierFlags.contains(.shift)
    let dx = shift && event.scrollingDeltaX == 0 ? event.scrollingDeltaY : event.scrollingDeltaX
    if dx != 0, editor.zoom > 0, (editor.clip?.length ?? 0) * scale > bounds.width - keys {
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
    guard !editor.busy else { NSSound.beep(); return }
    window?.makeFirstResponder(self)
    let p = convert(event.locationInWindow, from: nil)
    let k = key(p)
    guard p.y >= ruler, p.x < x(clip.length) else { return }
    editor.message = ""
    if p.x < keys {
      if !delete && p.y < velocityTop && (0...127).contains(k) { keyboard = true; editor.sound(k) }
      return
    }
    func start(_ mode: Mode) -> Drag {
      Drag(revision: clip.revision, start: p, mode: mode, previous: p)
    }
    var d: Drag
    if p.y >= velocityTop {
      guard !delete else { return }
      d = start(.velocity)
      d.originals = clip.notes.filter { editor.selected.isEmpty || editor.selected.contains($0.index!) }
      if !editor.selected.isEmpty { d.change.retained = Set(d.originals.map(\.location)) }
    } else if delete {
      d = start(.erase)
    } else if event.modifierFlags.contains(.command) {
      d = start(.select)
    } else if let hit = clip.notes.last(where: { rect($0).contains(p) }) {
      let r = rect(hit)
      let copy = event.modifierFlags.contains(.shift)
      d = start(!copy && r.maxX - p.x <= min(7, r.width * 0.32) ? .resize : .move)
      d.originals = group(hit, in: clip)
      if !editor.selected.contains(hit.index!) { editor.selected = [] }
      d.change.copying = copy
      d.change.selectResult = copy || !editor.selected.isEmpty
      editor.sound(hit.key)
    } else {
      guard (0...127).contains(k) else { return }
      editor.selected = []
      if editor.brush {
        d = start(.paint)
        d.brush = RollBrush(snap: editor.snap, velocity: Double(editor.inputVelocity) / 127)
      } else {
        d = start(.add)
        let grid = event.modifierFlags.contains(.option) ? RollSnap.free : editor.snap
        let beat = floor((origin + (p.x - keys) / scale) / grid.step) * grid.step
        let length = editor.lastLength ?? (editor.snap == .free ? 0.25 : editor.snap.step)
        d.originals = [EditorNote(index: nil, beat: beat, length: min(clip.length - beat, length), key: k, channel: 0, velocity: Double(editor.inputVelocity) / 127)]
      }
      editor.sound(k)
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
    case .select:
      p.y = min(velocityTop, max(ruler, p.y))
      let region = box(d.start, p)
      d.selection = Set(clip.notes.compactMap { rect($0).intersects(region) ? $0.index : nil })
    case .erase:
      p.y = min(velocityTop, max(ruler, p.y))
      p.x = min(bounds.width, max(keys, p.x))
      for note in clip.notes where RollStroke.crosses(rect(note), from: d.previous, to: p) {
        d.change.deleted.insert(note.index!)
      }
    case .paint:
      d.brush?.paint(beat: origin + (p.x - keys) / scale, key: k, length: clip.length)
      d.change.notes = Array(d.brush!.cells.values)
      editor.sound(k)
    case .move, .resize:
      d.change.notes = d.originals.map { old in
        var n = old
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
      d.change.notes = [note]
    case .velocity:
      let dx = p.x - d.previous.x
      for note in d.originals {
        let left = x(note.beat)
        guard left >= keys, left <= min(bounds.width, x(clip.length)),
          left >= min(d.previous.x, p.x) - 9, left <= max(d.previous.x, p.x) + 2 else { continue }
        let t = dx == 0 ? 1 : min(1, max(0, (left - d.previous.x) / dx))
        let y = d.previous.y + t * (p.y - d.previous.y)
        d.values[note.index!] = note.adjusted(velocity: velocity(CGPoint(x: left, y: y)))
      }
      d.change.notes = Array(d.values.values)
    }
    d.previous = p
    d.valid = clip.valid(d.change)
    drag = d
    needsDisplay = true
  }

  override func mouseUp(with event: NSEvent) {
    defer { cancelOperation(nil) }
    guard let d = drag, d.revision == editor.clip?.revision else { return }
    if d.mode == .select { editor.selected = d.selection; return }
    if d.valid, (d.mode == .resize || d.mode == .add), let first = d.change.notes.first,
      first.length != d.originals.first?.length { editor.lastLength = first.length }
    editor.commit(d.change, revision: d.revision)
  }
  override func rightMouseUp(with event: NSEvent) { mouseUp(with: event) }
  override func keyDown(with event: NSEvent) {
    if event.keyCode == 53 {
      if drag == nil { editor.selected = [] }
      cancelOperation(nil)
    } else if [51,117].contains(event.keyCode), let clip = editor.clip, drag == nil {
      editor.commit(RollChanges(deleted: editor.selected), revision: clip.revision)
    } else { super.keyDown(with: event) }
  }
  override func cancelOperation(_ sender: Any?) {
    drag = nil
    if editor.dragging { editor.dragging = false }
    keyboard = false
    editor.sound(nil)
    needsDisplay = true
  }
}
