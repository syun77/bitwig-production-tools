import SwiftUI

struct CueSnapshot: Decodable, Equatable {
  struct Marker: Decodable, Equatable, Identifiable {
    let id: Int
    let name: String
    let position: Double
  }

  let timeline: Bool
  let tempo: Int
  let previousTempo: Int?
  let revision: Int
  let selected: Int?
  let markers: [Marker]

  static func parse(_ line: Data) -> CueSnapshot? {
    guard let header = line.range(of: Data("@6,".utf8)), header.lowerBound - line.startIndex <= 4,
      let value = try? JSONDecoder().decode(Self.self, from: line[header.upperBound...]),
      CueNavigation.range.contains(value.tempo),
      value.previousTempo.map({ $0 == 0 || CueNavigation.range.contains($0) }) ?? true,
      value.revision > 0, value.markers.count <= 64,
      value.markers.allSatisfy({ (0..<64).contains($0.id) && $0.position >= 0 }),
      Set(value.markers.map(\.id)).count == value.markers.count,
      value.selected == nil || value.markers.contains(where: { $0.id == value.selected })
    else { return nil }
    return value
  }
}

final class CueNavigation: ObservableObject {
  @Published var position = 0.0
  var timeline: Bool { snapshot?.timeline == true }
  var onModeChange: (Bool) -> Void = { _ in }
  static let range = 20_000...999_000
  @Published private(set) var snapshot: CueSnapshot?
  @Published var input = "" {
    didSet { failed = false }
  }
  @Published private(set) var pending = false
  @Published private(set) var failed = false

  static func display(_ tempo: Int) -> String {
    (Double(tempo) / 1000).formatted(.number.grouping(.never).precision(.fractionLength(0...3)))
  }

  var target: Int? {
    let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
      .replacingOccurrences(of: ",", with: ".")
    guard text.range(of: #"^[0-9]{1,3}(\.[0-9]{1,3})?$"#, options: .regularExpression) != nil,
      let bpm = Double(text) else { return nil }
    let value = Int((bpm * 1000).rounded())
    return Self.range.contains(value) ? value : nil
  }

  func beginSwap() -> Int? {
    guard snapshot != nil, !pending, let target else { return nil }
    failed = false
    pending = true
    return target
  }

  func receive(_ value: CueSnapshot?) {
    if value == nil {
      pending = false
      failed = false
    } else if pending, let previous = value?.previousTempo {
      pending = false
      failed = previous == 0
      if !failed { input = Self.display(previous) }
    }
    let wasTimeline = timeline
    if snapshot != value { snapshot = value }
    if timeline != wasTimeline { onModeChange(timeline) }
    if value == nil { position = 0 }
  }
}

struct NavigationPanel: View {
  @ObservedObject var model: CueNavigation
  let swap: () -> Void
  let toggle: () -> Void
  let seek: (Int) -> Void
  let jump: (Int, Int) -> Void
  let close: () -> Void

  private var tempoBar: some View {
    VStack(alignment: .leading, spacing: 6) {
      HStack(spacing: 10) {
        Text("BPM").font(.headline)
        Text(model.snapshot.map { CueNavigation.display($0.tempo) } ?? "—")
          .font(.title2.bold().monospacedDigit())
        Spacer(minLength: 0)
        TextField("20〜999", text: $model.input)
          .accessibilityLabel("入れ替え先のBPM")
          .multilineTextAlignment(.trailing).monospacedDigit()
          .frame(width: 80).disabled(model.pending)
          .onSubmit(swap)
        Button(action: swap) { Label("入れ替え", systemImage: "arrow.left.arrow.right") }
          .buttonStyle(.borderedProminent)
          .disabled(model.target == nil || model.pending)
      }
      if model.failed {
        Text("BPMの変更を確認できませんでした").foregroundStyle(.orange)
      } else if !model.input.isEmpty && model.target == nil {
        Text("20〜999の数値を小数点以下3桁までで入力してください").font(.caption).foregroundStyle(.orange)
      }
    }.padding()
  }

  var body: some View {
    VStack(spacing: 0) {
      tempoBar
      Divider()
      HStack {
        Picker("表示", selection: Binding(get: { model.timeline }, set: {
          if $0 != model.timeline { toggle() }
        })) {
          Text("キューマーカー").tag(false)
          Text("タイムライン").tag(true)
        }.labelsHidden().pickerStyle(.segmented).frame(width: 240)
        Spacer()
        Text("\(model.snapshot?.markers.count ?? 0) 件").foregroundStyle(.secondary)
        Button(action: close) { Image(systemName: "xmark.circle.fill") }
          .buttonStyle(.plain).accessibilityLabel("閉じる")
      }.padding()
      Divider()
      if model.timeline {
        BeatTimeline(position: model.position, markers: model.snapshot?.markers ?? [], seek: seek)
      } else if let snapshot = model.snapshot, !snapshot.markers.isEmpty {
        ScrollViewReader { scroll in
          ScrollView {
            VStack(spacing: 3) {
              ForEach(snapshot.markers) { marker in
                let current = marker.id == snapshot.selected
                Button { jump(snapshot.revision, marker.id) } label: {
                  HStack(spacing: 10) {
                    Image(systemName: "play.fill").opacity(current ? 1 : 0)
                    Text(marker.name.isEmpty ? "無題" : marker.name).lineLimit(1)
                    Spacer()
                    Text(marker.position.formatted(.number.precision(.fractionLength(0...3))) + " 拍")
                      .font(.callout.monospacedDigit())
                  }
                  .padding(10).contentShape(Rectangle())
                  .background(current ? Color.accentColor.opacity(0.24) : Color.clear,
                              in: RoundedRectangle(cornerRadius: 6))
                }.buttonStyle(.plain).id(marker.id)
              }
            }.padding(8)
          }
          .task(id: snapshot.selected) {
            if let selected = snapshot.selected { scroll.scrollTo(selected, anchor: .center) }
          }
        }
      } else {
        Text("キューマーカーがありません").foregroundStyle(.secondary)
          .frame(maxWidth: .infinity, maxHeight: .infinity)
      }
      Divider()
      Text(model.timeline ? "ホイールでズーム　·　Shift で表示移動　·　Alt で1拍移動＋追従　·　ノブ1押下で一覧　·　上段8で終了" :
           "ノブ1で移動　·　押して表示切替　·　上段8で終了")
        .font(.callout).foregroundStyle(.secondary).padding(12)
    }.frame(minWidth: 370, minHeight: 290)
  }
}
