import SwiftUI

private func beats(_ ticks: Int) -> String {
  (Double(ticks) / 960).formatted(.number.precision(.fractionLength(0...3)))
}

func pitch(_ key: Int) -> String {
  ["C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"][key % 12] + String(key / 12 - 1)
}

struct ComparePanel: View {
  @ObservedObject var model: CompareModel
  let edit: (ClipSelection) -> Void
  let useGhost: (RollGhost) -> Void
  let close: () -> Void
  @State private var hoverFraction: Double?
  private let rootRow = Color(.sRGB, red: 64.0 / 255, green: 62.0 / 255, blue: 44.0 / 255, opacity: 1)
  private let scaleRow = Color(.sRGB, white: 48.0 / 255.0, opacity: 1)
  private let blue = Color(red: 0.31, green: 0.76, blue: 1)

  private var soloColor: Color {
    guard let rgb = model.rows.first?.colorRgb, (0...0xFFFFFF).contains(rgb) else { return .orange }
    return Color(.sRGB, red: Double(rgb >> 16) / 255, green: Double((rgb >> 8) & 255) / 255,
                 blue: Double(rgb & 255) / 255, opacity: 1)
  }

  var body: some View {
    VStack(alignment: .leading, spacing: 12) {
      HStack {
        Image(systemName: "pianokeys").foregroundStyle(blue)
        Text("MIDI 比較").font(.title3.bold())
        if let selection = model.editableSelection {
          Button("編集") { edit(selection) }
        }
        if let source = model.ghostSource {
          Button(model.comparing ? "Bをゴーストに" : "ゴーストに") { useGhost(source) }
            .help("表示中の音を固定します。Bitwigで編集先を1つ選んでください")
        }
        Picker(
          "表示対象",
          selection: Binding(
            get: { model.trackMode }, set: { if $0 != model.trackMode { model.switchMode() } })
        ) {
          Text("クリップ").tag(false)
          Text("トラック").tag(true)
        }.pickerStyle(.segmented).labelsHidden().frame(width: 190).disabled(model.seeking)
          .help("ノブ4押下で表示対象を切替")
        Text("\(model.rows.count)件   \(model.stamp)").foregroundStyle(.secondary)
        Spacer()
        if model.trackMode {
          Text("曲中位置").foregroundStyle(.secondary)
        } else {
          let pinTitle = "選択固定"
          Toggle(pinTitle, isOn: Binding(
            get: { model.pinned }, set: { if $0 != model.pinned { model.togglePin() } }
          )).toggleStyle(.button)
            .overlay {
              if model.pinned {
                RoundedRectangle(cornerRadius: 5)
                  .fill(Color(.sRGB, red: 0.34, green: 1, blue: 0.48, opacity: 1))
                  .overlay(Text(pinTitle).foregroundStyle(.black).fontWeight(.semibold))
                  .allowsHitTesting(false)
                  .accessibilityHidden(true)
              }
            }
            .disabled(!model.canTogglePin)
            .help("上段1で固定・解除。固定中もノート編集は反映します")
          Button(model.absolute ? "曲中位置" : "先頭揃え") { model.press(40) }
        }
        if model.stale {
          Button("再取得", action: model.reload).disabled(model.busy || model.seeking)
        }
        Button(action: close) { Image(systemName: "xmark.circle.fill") }.buttonStyle(.plain)
      }
      if !model.message.isEmpty {
        Text(model.message).foregroundColor(.yellow).lineLimit(2).textSelection(.enabled)
      }
      if !model.seekError.isEmpty { Text(model.seekError).foregroundColor(.yellow).lineLimit(2) }
      if model.rows.indices.contains(model.a) {
        row(model.a)
        ScrollViewReader { scroll in
          ScrollView {
            LazyVStack(spacing: 4) {
              ForEach(model.rows.indices.filter { $0 != model.a }, id: \.self) { i in row(i).id(i) }
            }
          }
          .frame(height: CGFloat(min(3, max(0, model.rows.count - 1))) * 56)
          .onChange(of: model.b) { i in scroll.scrollTo(i) }
        }
      }
      if model.ready {
        HStack {
          if let p = model.playback {
            Text("\(p.playing ? "▶" : "■")  \(beats(p.tick)) 拍").monospacedDigit().foregroundColor(
              .green)
          } else {
            Text("同期待ち").foregroundStyle(.secondary)
          }
          Button(model.following ? "✓ 追従" : "追従") { model.press(41) }
          Picker("コード", selection: $model.chordMode) {
            ForEach(ChordMode.allCases, id: \.self) { mode in Text(mode.rawValue).tag(mode) }
          }.fixedSize().help("ノブ5押下 • 全選択のノートで判定")
          if model.chordMode != .off {
            Text(currentChord).bold().foregroundColor(.mint).lineLimit(1)
              .help("コード欄にポインターを合わせると、その位置の判定を表示します")
          }
          Spacer()
          if model.comparing {
            seekButton("A", model.a, 43)
            seekButton("B", model.b, 44)
          }
        }
        HStack {
          if model.comparing {
            Button("A ⇄ B") { model.press(32) }
            Button(model.stacked ? "上下表示" : "重ね表示") { model.press(90) }
            Toggle("差分のみ", isOn: $model.changesOnly).toggleStyle(.button)
          } else {
            Text(model.rows[model.a].title).foregroundColor(soloColor).lineLimit(1)
          }
          Spacer()
          Button("−") { model.turn(2, -1) }
          Button("全体  ×\(1 << model.zoom)") { model.press(34) }
          Button("＋") { model.turn(2, 1) }
          Button("◀") { model.turn(1, -1) }
          if model.comparing {
            Text("\(model.focus == nil ? 0 : model.stop + 1) / \(model.difference.stops.count) 箇所")
              .monospacedDigit()
          } else {
            Text("表示範囲")
          }
          Button("▶") { model.turn(1, 1) }
        }
        if model.comparing {
          HStack {
            Text("A  ┄  \(model.rows[model.a].title)").foregroundColor(.orange)
            Text("B  ━  \(model.rows[model.b].title)").foregroundColor(blue)
            Spacer()
            Text("灰色  共通   斜線  長さ   ↑↓  強弱").foregroundStyle(.secondary)
          }.lineLimit(1)
        }
        VStack(spacing: 4) {
          if model.chordMode != .off {
            chordLane
          }
          roll(lane: model.comparing && model.stacked ? 0 : nil)
          if model.comparing && model.stacked { roll(lane: 1) }
        }.frame(minHeight: 160, maxHeight: .infinity)
        if let tick = model.focus {
          ScrollView(.horizontal, showsIndicators: true) {
            HStack(spacing: 16) {
              Text("\(beats(tick)) 拍").bold()
              ForEach(
                Array(
                  model.difference.pairs.filter { $0.start == tick && !$0.common }.enumerated()),
                id: \.offset
              ) { _, pair in
                HStack(spacing: 6) {
                  if let n = pair.a { noteLabel("A", n).foregroundColor(.orange) }
                  if let n = pair.b { noteLabel("B", n).foregroundColor(blue) }
                }
              }
            }
          }.frame(height: 26).id(tick)
        }
      } else {
        Spacer()
        Text("アレンジャーで選択すると自動で表示します").frame(maxWidth: .infinity).foregroundStyle(.secondary)
        Spacer()
      }
      Text(
        model.comparing
          ? "ノブ1  比較先 / A・B交換    ノブ2  差分移動 / 差分のみ    ノブ3  ズーム / 全体    ノブ4押下  モード切替    上段8  閉じる"
          : "ノブ2  表示範囲の移動    ノブ3  ズーム / 全体    ノブ4押下  モード切替    上段8  閉じる"
      )
      .font(.caption).foregroundStyle(.secondary)
    }
    .padding(18).frame(minWidth: 800, minHeight: 610)
    .background(Color(red: 0.105, green: 0.116, blue: 0.14)).preferredColorScheme(.dark)
  }

  private var chordTick: Int? {
    let range = model.detailRange
    if let f = hoverFraction {
      return range.lowerBound + Int(f * Double(range.upperBound - range.lowerBound))
    }
    return model.playhead ?? model.focus ?? model.chords.visible(in: range).first?.start
  }

  private var currentChord: String {
    if model.chords.spans.isEmpty { return "判定なし" }
    guard let tick = chordTick else { return "—" }
    return model.chords.name(at: tick) ?? "—"
  }

  private var chordLane: some View {
    GeometryReader { geometry in
      let width = max(1, geometry.size.width - 44)
      let range = model.detailRange
      let step = width / CGFloat(range.upperBound - range.lowerBound)
      let cursor = chordTick
      Canvas { ctx, size in
        ctx.draw(
          Text("全選択").font(.system(size: 10)).foregroundColor(.secondary),
          at: CGPoint(x: 4, y: size.height / 2), anchor: .leading)
        if model.chords.spans.isEmpty {
          ctx.draw(
            Text("判定できる和音がありません").font(.caption).foregroundColor(.secondary),
            at: CGPoint(x: 49, y: size.height / 2), anchor: .leading)
        }
        for chord in model.chords.visible(in: range) {
          let left = 44 + CGFloat(max(range.lowerBound, chord.start) - range.lowerBound) * step
          let right = 44 + CGFloat(min(range.upperBound, chord.end) - range.lowerBound) * step
          guard right > left else { continue }
          let active = cursor.map { chord.start <= $0 && $0 < chord.end } ?? false
          let rect = CGRect(x: left, y: 1, width: max(1, right - left - 1), height: size.height - 2)
          ctx.fill(
            Path(roundedRect: rect, cornerRadius: min(4, rect.width / 2)),
            with: .color(.mint.opacity(active ? 0.42 : 0.16)))
          if rect.width > 10 {
            let text = ctx.resolve(
              Text(chord.name).font(.system(size: 12, weight: .semibold)).foregroundColor(
                active ? .white : .mint))
            if text.measure(in: CGSize(width: 200, height: 30)).width + 4 <= rect.width {
              ctx.draw(text, at: CGPoint(x: rect.midX, y: rect.midY))
            }
          }
        }
        if let cursor, range.contains(cursor) {
          let x = 44 + CGFloat(cursor - range.lowerBound) * step
          ctx.fill(Path(CGRect(x: x, y: 0, width: 1, height: size.height)), with: .color(.mint))
        }
      }
      .contentShape(Rectangle())
      .onContinuousHover { phase in
        switch phase {
        case .active(let p): hoverFraction = p.x < 44 ? nil : min(1, (p.x - 44) / width)
        case .ended: hoverFraction = nil
        }
      }
      .onDisappear { hoverFraction = nil }
    }.frame(height: 26)
  }

  private func seekButton(_ label: String, _ index: Int, _ key: Int) -> some View {
    let target = model.jumpTarget(index)
    return Button("\(label) へ移動" + (target.map { "  \(beats($0))拍" } ?? "")) { model.press(key) }
      .disabled(target == nil)
      .help("上段\(key == 43 ? 6 : 7) • 選択した差分の曲中位置へジャンプ")
  }

  private func noteLabel(_ side: String, _ n: RollNote) -> Text {
    Text("\(side)  \(pitch(n.key))  \(beats(n.length))拍  v\(n.velocity)").monospacedDigit()
  }

  @ViewBuilder private func row(_ i: Int) -> some View {
    if model.rows.indices.contains(i) { clipRow(model.rows[i], i) }
  }

  private func clipRow(_ clip: RollClip, _ i: Int) -> some View {
    let tint: Color = !model.comparing ? soloColor : i == model.a ? .orange : i == model.b ? blue : .secondary
    return HStack {
      Text(i == model.a ? "A" : i == model.b ? "B" : "·").bold().foregroundColor(tint)
      VStack(alignment: .leading, spacing: 4) {
        Text(clip.title).lineLimit(1).help(clip.title)
        Text("@\(beats(clip.start))拍   \(beats(clip.length))拍   \(clip.notes.count)音").font(
          .caption
        ).foregroundStyle(.secondary)
      }.frame(width: 198, alignment: .leading)
      Canvas { ctx, size in
        let scale = size.width / CGFloat(model.extent.upperBound - model.extent.lowerBound)
        let x = CGFloat(model.origin(clip) - model.extent.lowerBound) * scale
        ctx.fill(
          Path(CGRect(x: x, y: 0, width: CGFloat(clip.length) * scale, height: size.height)),
          with: .color(.white.opacity(0.07)))
        let h = size.height / CGFloat(model.pitches.count)
        let cursor = model.playback?.position(in: clip, absolute: false)
        for n in clip.notes {
          let rect = CGRect(
            x: x + CGFloat(n.start) * scale, y: CGFloat(model.pitches.upperBound - n.key) * h,
            width: max(1, CGFloat(n.length) * scale), height: max(1.5, h * 0.85))
          let active =
            model.playback?.playing == true && cursor.map { n.start <= $0 && $0 < n.end } == true
          ctx.fill(Path(rect), with: .color(active ? .green : tint))
        }
        if let cursor {
          ctx.fill(
            Path(CGRect(x: x + CGFloat(cursor) * scale, y: 0, width: 2, height: size.height)),
            with: .color(.green))
        }
      }.frame(height: 38)
      Text(model.summaries.indices.contains(i) ? model.summaries[i] : "").font(.caption)
        .frame(width: 165, alignment: .trailing)
    }.padding(7).background(
      tint.opacity(i == model.b ? 0.15 : 0.055), in: RoundedRectangle(cornerRadius: 6)
    )
    .contentShape(Rectangle()).onTapGesture { model.choose(i) }
  }

  private func roll(lane: Int?) -> some View {
    Canvas { ctx, size in
      guard model.ready, size.width > 44, size.height > 20 else { return }
      let high = model.pitches.upperBound
      let range = model.detailRange
      let h = (size.height - 20) / CGFloat(model.pitches.count)
      let scale = (size.width - 44) / CGFloat(range.upperBound - range.lowerBound)
      func x(_ tick: Int) -> CGFloat { 44 + CGFloat(tick - range.lowerBound) * scale }
      func label(_ s: String, _ px: CGFloat, _ py: CGFloat) {
        ctx.draw(
          Text(s).font(.system(size: 10, design: .monospaced)).foregroundColor(.secondary),
          at: CGPoint(x: px, y: py), anchor: .leading)
      }
      if let lane { label(lane == 0 ? "A" : "B", 8, 10) }
      for key in model.pitches {
        let y = 20 + CGFloat(model.pitches.upperBound - key) * h
        if let scale = model.scale, scale.contains(key) {
          let background = scale.isRoot(key) ? rootRow : scaleRow
          ctx.fill(Path(CGRect(x: 0, y: y, width: size.width, height: h)), with: .color(background))
        } else if model.scale == nil && [1, 3, 6, 8, 10].contains(key % 12) {
          ctx.fill(
            Path(CGRect(x: 0, y: y, width: size.width, height: h)),
            with: .color(.black.opacity(0.28)))
        }
        if h >= 11 || (key % 12 == 0 && h >= 1) { label(pitch(key), 5, y + h / 2) }
      }
      var step = 120
      while CGFloat(step) * scale < 50 { step *= 2 }
      let first = Int(ceil(Double(range.lowerBound) / Double(step))) * step
      for tick in stride(from: first, through: range.upperBound, by: step) {
        label(beats(tick), x(tick) + 2, 10)
        ctx.fill(
          Path(CGRect(x: x(tick), y: 18, width: 1, height: size.height)),
          with: .color(.white.opacity(0.12)))
      }
      ctx.clip(to: Path(CGRect(x: 44, y: 18, width: size.width - 44, height: size.height - 18)))
      func stripe(_ rect: CGRect, _ color: Color) {
        var layer = ctx
        layer.clip(to: Path(rect))
        var path = Path()
        for px in stride(
          from: max(0, rect.minX) - rect.height, to: min(size.width, rect.maxX), by: 6)
        {
          path.move(to: CGPoint(x: px, y: rect.maxY))
          path.addLine(to: CGPoint(x: px + rect.height, y: rect.minY))
        }
        layer.stroke(path, with: .color(color), lineWidth: 1)
      }
      let end = model.visibleIndices.map { model.origin(model.rows[$0]) + model.rows[$0].length }
      if end.count == 2, end[0] != end[1], lane == nil || end[lane ?? 0] < max(end[0], end[1]) {
        stripe(
          CGRect(
            x: x(min(end[0], end[1])), y: 18, width: CGFloat(abs(end[1] - end[0])) * scale,
            height: size.height), .white.opacity(0.09))
      }
      let heads = model.visibleIndices.map {
        model.playback?.position(in: model.rows[$0], absolute: model.absolute)
      }
      let playing = model.playback?.playing == true
      if !model.comparing, let head = heads.first {
        for note in model.soloNotes
        where note.end >= range.lowerBound && note.start <= range.upperBound {
          let rect = CGRect(
            x: x(note.start), y: 20 + CGFloat(high - note.key) * h,
            width: max(1, CGFloat(note.length) * scale - 0.6), height: max(1, h - 1))
          let active = playing && head.map { note.start <= $0 && $0 < note.end } == true
          ctx.fill(Path(rect), with: .color(active ? .green : soloColor))
        }
      }
      for pair in model.difference.pairs where !model.changesOnly || !pair.common {
        func draw(_ n: RollNote, _ side: Int) {
          guard n.end >= range.lowerBound, n.start <= range.upperBound else { return }
          let rect = CGRect(
            x: x(n.start), y: 20 + CGFloat(high - n.key) * h,
            width: max(1, CGFloat(n.length) * scale - 0.6), height: max(1, h - 1))
          let color: Color = pair.common ? .gray : side == 0 ? .orange : blue
          if side == 0 && !pair.common {
            ctx.stroke(
              Path(rect), with: .color(color), style: StrokeStyle(lineWidth: 1.5, dash: [4, 2]))
          } else {
            ctx.fill(Path(rect), with: .color(color.opacity(0.85)))
          }
          if pair.lengthChanged, let a = pair.a, let b = pair.b {
            stripe(
              CGRect(
                x: x(min(a.end, b.end)), y: rect.minY, width: CGFloat(abs(a.end - b.end)) * scale,
                height: rect.height), .white)
          }
          let active =
            playing
            && (heads[side].map { n.start <= $0 && $0 < n.end } == true
              || (lane == nil && pair.common
                && heads[0].map { n.start <= $0 && $0 < n.end } == true))
          if active {
            ctx.fill(Path(rect), with: .color(.green.opacity(0.65)))
            ctx.stroke(Path(rect), with: .color(.white), lineWidth: 1)
          }
          if pair.velocityChanged, let a = pair.a, let b = pair.b, side == 1 {
            ctx.draw(
              Text(b.velocity > a.velocity ? "↑" : "↓").bold().foregroundColor(.white),
              at: CGPoint(x: rect.minX + 4, y: rect.midY))
          }
        }
        if lane != 0, let n = pair.b { draw(n, 1) }
        if lane != 1, let n = pair.a, !pair.common || lane == 0 { draw(n, 0) }
      }
      if let focus = model.focus {
        ctx.fill(
          Path(CGRect(x: x(focus), y: 18, width: 1.5, height: size.height)), with: .color(.yellow))
      }
      var cursors = Set<Int>()
      if model.absolute, let tick = model.playback?.tick {
        cursors.insert(tick)
      } else if let lane {
        if heads.indices.contains(lane), let tick = heads[lane] { cursors.insert(tick) }
      } else {
        cursors.formUnion(heads.compactMap { $0 })
      }
      for tick in cursors where range.contains(tick) {
        ctx.fill(
          Path(CGRect(x: x(tick), y: 18, width: 2, height: size.height)), with: .color(.green))
      }
    }.background(Color.black.opacity(0.2))
      .overlay { RollWheel { delta, fraction in model.wheel(delta, fraction: fraction) } }
      .help("ホイールでズーム • 上段4で再生追従を切替")
  }
}
