import SwiftUI

enum RollExpression: String, CaseIterable {
  case gain, pan, transpose, timbre, pressure
  var limits: ClosedRange<Double> {
    switch self {
    case .gain: return -96...24
    case .pan: return -100...100
    case .transpose: return -127...127
    case .timbre, .pressure: return 0...100
    }
  }
  var unit: String { self == .gain ? "dB" : self == .transpose ? "st" : "%" }
}

struct RollCurve {
  struct Point: Codable, Equatable { let beat, value: Double }
  let revision: String
  let index: Int
  let kind: RollExpression
  let length: Double
  let original: [Point]
  var points: [Point]
  private let token: String
  private let request: Fields

  static func read(_ clip: EditorClip, index: Int, kind: RollExpression, call: MCPCall) async throws -> Self {
    guard clip.supportsExpression, let note = clip.notes.first(where: { $0.index == index }) else {
      throw MCPFailure(message: "拡張を更新し、ノートを1つ選択してください")
    }
    let args: Fields = ["track_index": clip.track, "clip_index": clip.clip, "event_index": index,
      "expression": kind.rawValue, "expected_revision": clip.revision]
    let result = try await call("arrangement_event_expression", args)
    guard let version = result["curve_revision"] as? String, !version.isEmpty,
      result["event_index"] as? Int == index, result["track_index"] as? Int == clip.track,
      result["expression"] as? String == kind.rawValue, let rows = result["points"] as? [Fields]
    else { throw MCPFailure(message: "表現の取得に失敗しました") }
    let points = try JSONDecoder().decode([Point].self, from: JSONSerialization.data(withJSONObject: rows))
    return Self(revision: clip.revision, index: index, kind: kind, length: note.length,
      original: points, points: points, token: version, request: args)
  }

  mutating func place(x: Double, y: Double, width: Double, erase: Bool = false) {
    let beat = min(1, max(0, x)) * length
    let range = kind.limits
    let value = range.upperBound - min(1, max(0, y)) * (range.upperBound - range.lowerBound)
    let nearby = max(1e-6, length * 5 / width)
    if let i = points.indices.min(by: { abs(points[$0].beat - beat) < abs(points[$1].beat - beat) }),
      abs(points[i].beat - beat) < nearby {
      points.remove(at: i)
    }
    if erase { return }
    points.append(Point(beat: beat, value: value))
    points.sort { $0.beat < $1.beat }
  }

  var replacement: Fields? {
    guard points != original, points.count <= 4096,
      points.allSatisfy({ (0...length).contains($0.beat) && kind.limits.contains($0.value) }),
      zip(points, points.dropFirst()).allSatisfy({ $1.beat - $0.beat >= 1e-6 }) else { return nil }
    var args = request
    args["expected_curve"] = token
    args["points"] = points.map { ["beat": $0.beat, "value": $0.value] }
    return args
  }
}

struct RollExpressionPanel: View {
  @ObservedObject var editor: RollEditor
  @State private var showing = false
  @State private var kind = RollExpression.pan
  @State private var curve: RollCurve?
  @State private var status = ""
  private let size = CGSize(width: 368, height: 145)

  var body: some View {
    Button("ノート表現") { showing = true }
      .disabled(editor.selected.count != 1 || editor.editingLocked || editor.waitingForTarget
        || editor.clip?.supportsExpression != true)
      .help("ノートを1音選択して表現を編集します。Phase 10 の拡張が必要です")
      .popover(isPresented: $showing) {
        VStack(spacing: 10) {
          Picker("表現", selection: $kind) {
            ForEach(RollExpression.allCases, id: \.self) { Text($0.rawValue).tag($0) }
          }.labelsHidden().pickerStyle(.segmented)
          if let curve, curve.kind == kind, curve.revision == editor.clip?.revision,
            editor.selected == [curve.index] {
            graph(curve)
            HStack {
              Button("全点消去") { self.curve?.points = [] }
              Button("戻す") { self.curve?.points = curve.original }
              Spacer()
              Button("取消") { showing = false }
              Button("カーブを置換") {
                editor.applyExpression(curve)
                showing = false
              }.disabled(curve.replacement == nil || editor.editingLocked || editor.waitingForTarget)
            }
          } else { Text(status).frame(height: 150) }
        }.padding().frame(width: 405)
          .task(id: kind) { await load() }
          .onDisappear { curve = nil }
      }
      .onChange(of: editor.selected) { _ in showing = false }
      .onChange(of: editor.clip?.revision) { _ in showing = false }
  }

  @MainActor private func load() async {
    curve = nil
    status = "読み込み中…"
    guard let clip = editor.clip, let index = editor.selected.first else { return }
    let session = MCPSession()
    defer { session.close() }
    do {
      try await session.connect()
      let result = try await RollCurve.read(clip, index: index, kind: kind, call: session.call)
      try Task.checkCancellation()
      curve = result
    } catch {
      if !Task.isCancelled { status = error.localizedDescription }
    }
  }

  private func graph(_ curve: RollCurve) -> some View {
    let range = kind.limits
    let span = range.upperBound - range.lowerBound
    return VStack {
      Text("0 〜 \(curve.length.formatted()) 拍　\(Int(range.lowerBound)) 〜 \(Int(range.upperBound)) \(kind.unit)")
      Canvas { context, size in
        let zero = size.height * range.upperBound / span
        context.fill(Path(CGRect(x: 0, y: zero, width: size.width, height: 1)), with: .color(.gray))
        var path = Path()
        for (i, point) in curve.points.enumerated() {
          let x = size.width * point.beat / curve.length
          let y = size.height * (range.upperBound - point.value) / span
          if i == 0 { path.move(to: CGPoint(x: 0, y: y)) }
          path.addLine(to: CGPoint(x: x, y: y))
          if i == curve.points.count - 1 { path.addLine(to: CGPoint(x: size.width, y: y)) }
          context.fill(Path(ellipseIn: CGRect(x: x-3, y: y-3, width: 6, height: 6)), with: .color(.mint))
        }
        context.stroke(path, with: .color(.mint), lineWidth: 1.5)
      }.frame(width: size.width, height: size.height).background(.black.opacity(0.35)).contentShape(Rectangle())
        .gesture(DragGesture(minimumDistance: 0).onEnded { event in
          self.curve?.place(x: event.location.x / size.width, y: event.location.y / size.height,
            width: size.width, erase: NSEvent.modifierFlags.contains(.option))
        })
      Text("クリックで追加・近くの点を置換　⌥＋クリックで削除　\(curve.points.count) 点").font(.caption)
    }
  }
}
