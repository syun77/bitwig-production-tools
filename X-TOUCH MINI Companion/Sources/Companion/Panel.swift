import SwiftUI

enum PanelPosition {
  static let name = "ReviewPanelOrigin"

  // Global coordinates distinguish displays with identical resolutions.
  static func restore(_ panel: NSPanel, using key: String = name) {
    let size = panel.frame.size
    let origin: NSPoint
    if let saved = UserDefaults.standard.string(forKey: key) {
      origin = NSPointFromString(saved)
    } else if key == name, panel.setFrameUsingName("ReviewPanel", force: true) {
      origin = panel.frame.origin
    } else {
      panel.center()
      return
    }
    var frame = NSRect(origin: origin, size: size)
    let screens = NSScreen.screens.map(\.visibleFrame)
    if screens.contains(where: { $0.contains(frame) }) {
      panel.setFrame(frame, display: false)
      return
    }
    guard let bounds = screens.first(where: { $0.contains(NSPoint(x: frame.midX, y: frame.midY)) })
    else {
      panel.setFrame(frame, display: false)
      panel.center()
      return
    }
    frame.origin.x = max(bounds.minX, min(frame.minX, bounds.maxX - size.width))
    frame.origin.y = min(bounds.maxY - size.height, max(frame.minY, bounds.minY))
    panel.setFrame(frame, display: false)
  }
}

// NSPanel stays nonactivating even on the first click from Bitwig.
struct PanelDragArea: NSViewRepresentable {
  final class Handle: NSView {
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }

    override func resetCursorRects() {
      super.resetCursorRects()
      addCursorRect(bounds, cursor: .openHand)
    }

    var saveName = PanelPosition.name
    private var anchor: NSPoint?

    override func mouseDown(with event: NSEvent) {
      anchor = event.locationInWindow
    }

    override func mouseDragged(with event: NSEvent) {
      guard let window, let anchor else { return }
      let cursor = window.convertPoint(toScreen: event.locationInWindow)
      window.setFrameOrigin(NSPoint(x: cursor.x - anchor.x, y: cursor.y - anchor.y))
    }

    override func mouseUp(with event: NSEvent) {
      anchor = nil
      guard let window else { return }
      UserDefaults.standard.set(NSStringFromPoint(window.frame.origin), forKey: saveName)
    }
  }

  func makeNSView(context: Context) -> Handle {
    let handle = Handle()
    handle.toolTip = "ドラッグしてパネルを移動"
    return handle
  }

  func updateNSView(_ view: Handle, context: Context) {}
}

extension Rating {
  var preferenceBrightness: Double { 0.65 + 0.07 * Double(stars) }
  var fitBrightness: Double { 0.70 + 0.30 * Double(fit) / Double(Review.fits.count - 1) }
  var reasonBrightness: Double { isIdeal ? 1 : 0.80 }
}

struct DialDrag {
  private var horizontal: Bool?
  private var consumed: CGFloat = 0

  // Lock the axis once per drag so small sideways movements don't change the value.
  mutating func steps(for index: Int, translation: CGSize) -> Int {
    if horizontal == nil {
      guard max(abs(translation.width), abs(translation.height)) >= 3 else { return 0 }
      horizontal = abs(translation.width) > abs(translation.height)
    }
    let distance = horizontal == true ? translation.width : -translation.height
    let step: CGFloat = (4...6).contains(index) ? 2 : 12
    let delta = Int((distance - consumed) / step)
    consumed += CGFloat(delta) * step
    return delta
  }
}

private struct DialControl: ViewModifier {
  @ObservedObject var review: Review
  let index: Int
  @State private var drag = DialDrag()

  func adjust(_ delta: Int) {
    let lower = index == 6 ? 1 : 0
    let current = review.values[index]
    let next = min(review.limits[index], max(lower, current + delta))
    if current != next { review.turn(index, next - current) }
  }

  private func update(_ translation: CGSize) {
    let delta = drag.steps(for: index, translation: translation)
    if delta != 0 { adjust(delta) }
  }

  func body(content: Content) -> some View {
    content.contentShape(Rectangle())
      .gesture(
        DragGesture(minimumDistance: 3, coordinateSpace: .global)
          .onChanged { update($0.translation) }
          .onEnded { value in
            update(value.translation)
            drag = DialDrag()
          }
      )
      .help("上・右にドラッグで増加、下・左で減少")
      .accessibilityElement(children: .ignore)
      .accessibilityLabel(Review.labels[index])
      .accessibilityValue(review.captions[index])
      .accessibilityAdjustableAction { direction in
        switch direction {
        case .increment: adjust(1)
        case .decrement: adjust(-1)
        @unknown default: break
        }
      }
  }
}

struct Panel: View {
  @ObservedObject var review: Review
  var sync: RatingSync? = nil
  let open: () -> Void
  let close: () -> Void
  @AppStorage("ShowPresetRatings") var showPresetRatings = true
  private var isPresetList: Bool { review.items.first?.isPreset == true }
  var showsRatings: Bool { !isPresetList || showPresetRatings }
  var dialIndices: [Int] { showsRatings ? Array(Review.labels.indices) : [0, 4, 5, 6, 7] }

  @State private var requiredNotes = 5
  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  private var accent: Color {
    review.inserting ? Color(white: 0.82) : Color(red: 0.36, green: 0.91, blue: 0.76)
  }
  private var controllerAccent: Color { review.linked ? accent : Color(white: 0.82) }
  private var headerBackground: Color {
    review.linked && !review.inserting
      ? Color(red: 0.08, green: 0.25, blue: 0.21) : Color(white: 0.25)
  }

  var body: some View {
    VStack(spacing: 0) {
      HStack {
        HStack {
          Image(systemName: "slider.horizontal.3").foregroundStyle(controllerAccent)
          Text("SOUND REVIEW").font(.headline).tracking(2)
          Spacer()
          Image(systemName: "line.3.horizontal").foregroundStyle(.secondary)
          Spacer()
          Circle().fill(controllerAccent).frame(width: 7, height: 7)
          Text(review.linked ? "X-TOUCH MINI" : "単独操作").foregroundStyle(controllerAccent)
        }
        .frame(minHeight: 28)
        .allowsHitTesting(false)
        if review.current?.isPreset == true {
          Toggle("コード自動対応", isOn: $review.autoChord).toggleStyle(.switch)
            .controlSize(.small).tint(accent).fixedSize()
            .help("INSERT先のMIDIに和音がある場合、発音数とグライドを調整します。")
        }
        if showsRatings, let sync { SyncStatus(sync: sync) }
        Button("試聴一覧を開く", action: open)
        Button(action: close) { Image(systemName: "xmark") }
      }
      .padding([.horizontal, .top], 20)
      .padding(.bottom, 16)
      .background { PanelDragArea() }
      .background(headerBackground)
      VStack(spacing: review.isSample ? 10 : 16) {
        Group {
          if review.items.isEmpty {
            VStack(spacing: 12) {
              Image(systemName: "waveform").font(.largeTitle).foregroundStyle(accent)
              Text("試聴する候補を選択").font(.title2.bold())
              Text("プリセットまたはサンプルの manifest.json を開いてください").foregroundStyle(.secondary)
            }
          } else if review.visibleIndices.isEmpty {
            Text("すべて見送りです。「非表示」をもう一度押すと一覧に戻ります。")
              .foregroundStyle(.secondary)
          } else {
            ScrollViewReader { proxy in
              ScrollView {
                VStack(spacing: 3) {
                  ForEach(review.visibleIndices, id: \.self) { i in
                    row(i).id(i)
                  }
                }
              }
              .onAppear { proxy.scrollTo(review.index, anchor: .center) }
              .onChange(of: review.visibleIndices) { _ in
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.22)) {
                  proxy.scrollTo(review.index, anchor: .center)
                }
              }
              .onChange(of: review.index) { i in
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.22)) {
                  proxy.scrollTo(i, anchor: .center)
                }
              }
            }
          }
        }.frame(maxWidth: .infinity, minHeight: 170, maxHeight: showsRatings ? 170 : .infinity).padding(8)
          .background(.black.opacity(0.27), in: RoundedRectangle(cornerRadius: 10))
        if let item = review.current, !item.isPreset {
          SampleTiming(review: review, item: item)
          HStack {
            Text(
              review.destination?.label ?? (item.prefersSampler ? "INSERT → Sampler（自動）" : "挿入先を選択")
            ).lineLimit(1).truncationMode(.middle)
            if let path = review.destination?.samplePath {
              Text(review.receipt ?? URL(fileURLWithPath: path).lastPathComponent).lineLimit(1)
                .foregroundStyle(
                  .secondary)
            }
            Spacer()
            if review.destination != nil {
              Button("変更") { review.insert(review.index, confirm: true) }.disabled(
                !review.canInsert(item))
              Button("解除") {
                review.clearDestination()
                review.refreshLights()
              }
            }
            Button("Bitwigへ") { review.insert(review.index, confirm: true) }.buttonStyle(
              .borderedProminent
            ).disabled(!review.canInsert(item))
          }
        }
        if !review.isSample || !review.error.isEmpty
          || review.current.map({ review.unavailable.contains($0.key) }) == true
        {
          HStack {
            if let item = review.current, review.unavailable.contains(item.key) {
              Text("原音を確認できません。試聴一覧を再生成してください。").foregroundStyle(.orange)
            } else if !review.error.isEmpty {
              Text(review.error).foregroundStyle(review.inserting ? Color.gray : .orange).lineLimit(
                2)
            } else if let receipt = review.receipt {
              Text(receipt).font(.callout).foregroundStyle(receipt.contains("⚠") ? .orange : accent)
                .lineLimit(2).help(receipt)
            } else {
              Text(review.current?.name ?? (review.items.isEmpty ? "上段 8 で評価モードを切り替え" : "表示中の候補なし"))
                .lineLimit(1).foregroundStyle(accent)
            }
            Spacer()
            if isPresetList {
              Toggle("評価", isOn: $showPresetRatings).toggleStyle(.switch)
                .controlSize(.small).tint(accent).fixedSize()
                .help("評価欄の表示を切り替えます。実機の評価操作は有効です。")
            }
            if review.current?.isPreset == true {
              Stepper("必要 \(requiredNotes)音", value: $requiredNotes, in: 2...16)
                .fixedSize().help("同時に鳴らしたい音数。発音数の設定が足りない候補をオレンジで表示します。")
              Button(review.inspecting ? "判定中…" : "発音判定") { review.inspectVoices(refresh: true) }
                .disabled(review.inspecting)
                .help("保存版の発音設定を再取得します。Bitwig の選択トラックは変更しません。")
              LiveVoiceButton(required: requiredNotes)
              Button {
                review.stop()
                review.pendingLoad = review.current
              } label: {
                Label("Bitwigへ", systemImage: "pianokeys")
              }
              .buttonStyle(.borderedProminent)
              .disabled(
                review.current?.id == nil || review.current?.revision == nil
                  || review.current?.plugin == nil
              )
              .help("選択トラックと音源を確認して読み込む（プリセットのみ）")
            }
          }
        }
        HStack(spacing: 8) { ForEach(dialIndices, id: \.self) { i in dial(i) } }
        let playbackLabels = ["反復", "A固定", "非表示"]
        if showsRatings {
          keys(review.upperLabels, Review.upper)
          keys(playbackLabels + ["", "", "", "", ""], Review.lower)
        } else {
          keys(
            ["INSERT"] + playbackLabels + ["終了"],
            [Review.insertNote] + Review.lower.prefix(playbackLabels.count) + [45])
        }
      }
      .allowsHitTesting(
        review.pendingLoad == nil && review.insertError == nil && review.choice == nil
      )
      .overlay {
        if let insertError = review.insertError {
          VStack(spacing: 14) {
            Label("Bitwig への読み込みを確認できません", systemImage: "exclamationmark.triangle")
              .font(.headline).foregroundStyle(.orange)
            ScrollView {
              Text(insertError).textSelection(.enabled).frame(maxWidth: .infinity)
            }.frame(maxHeight: 120)
            Button("試聴に戻る") { review.insertError = nil }
          }.padding(24).frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color(white: 0.105))
        } else if let choice = review.choice {
          SampleConfirm(review: review, choice: choice).id(choice.id)
        } else if let item = review.pendingLoad {
          BitwigLoadView(item: item) {
            review.pendingLoad = nil
            review.refreshLights()
          }.id(item.key)
        }
      }
      .padding([.horizontal, .bottom], 20)
    }
    .frame(width: 760).background(Color(white: 0.105)).tint(accent)
    .disabled(review.inserting)
    .allowsHitTesting(!review.inserting)
    .grayscale(review.inserting ? 1 : 0)
    .overlay {
      if review.inserting {
        ZStack {
          Color.black.opacity(0.52)
          HStack(spacing: 12) {
            ProgressView().controlSize(.small).tint(.white)
            Text("Bitwig に反映中…").font(.headline)
          }
          .foregroundStyle(.white)
          .padding(.horizontal, 24).padding(.vertical, 16)
          .background(Color(white: 0.18), in: RoundedRectangle(cornerRadius: 12))
        }
        .accessibilityElement(children: .combine)
      }
    }
    .preferredColorScheme(.dark)
  }
  func row(_ i: Int) -> some View {
    let item = review.items[i]
    let r = (showsRatings ? review.ratings[item.key] : nil) ?? Rating()
    let rowAccent = r.dimsRow ? Color.gray : accent
    let acceptedColor = Color(red: 0.72, green: 1, blue: 0.84)
    return HStack(spacing: 6) {
      Button {
        review.select(i)
      } label: {
        HStack {
          Text(String(format: "%02d", i + 1)).monospacedDigit().foregroundStyle(.secondary)
          Image(systemName: i == review.index && review.playing ? "waveform" : "play.fill").frame(
            width: 20)
          Text(item.name).lineLimit(1).truncationMode(.middle)
          Spacer()
          if review.reference == i { Text("A").bold() }
          Text(item.plugin ?? SampleTime.label(item.durationSeconds)).monospacedDigit()
            .foregroundStyle(.secondary)
          if showsRatings {
            RatingStars(
              rating: r, feedback: i == review.index && !review.inserting ? review.feedback : nil,
              color: review.inserting || r.dimsRow ? .gray : .yellow
            )
            .frame(width: 80)
            Text(Review.decisions[r.decision])
              .foregroundStyle(r.isAccepted ? acceptedColor : Color.primary)
              .fontWeight(r.isAccepted ? .semibold : .regular)
              .frame(width: 50)
          }
        }.padding(8)
          .shadow(color: item.isPreset ? .clear : .black, radius: 2)
          .background {
            if r.isAccepted {
              RoundedRectangle(cornerRadius: 6).fill(acceptedColor.opacity(0.13))
                .overlay {
                  RoundedRectangle(cornerRadius: 6).strokeBorder(acceptedColor.opacity(0.42))
                }
            }
            if item.isPreset {
              RoundedRectangle(cornerRadius: 6).fill(
                i == review.index ? rowAccent.opacity(0.17) : .clear)
            } else {
              RowWave(review: review, item: item, index: i, color: rowAccent).id(
                "\(review.manifest?.path ?? "")/\(i)/\(item.sourceStamp ?? "")")
            }
          }.contentShape(Rectangle())
      }.buttonStyle(.plain)
        .overlay {
          if !item.isPreset {
            WaveMouse(index: i, item: item, review: review)
              .help("クリックで選択・試聴、選択中の波形をクリックで位置指定、ドラッグで原音全体を配置")
          }
        }
      if let voice = review.voicings[item.key] {
        VoiceBadge(voice: voice, required: requiredNotes)
      }
      if item.isPreset || item.absolutePath != nil {
        Button {
          review.insert(i)
        } label: {
          InsertLabel(state: review.insertLight(for: item), accent: rowAccent, compact: true)
        }.buttonStyle(.plain)
          .help(
            item.isPreset
              ? "選択中のトラックに直接挿入します。既存の音源は設定・内部チェーンごと置き換わります。"
              : "Sampler または Drum Machine に原音を読み込みます。"
          )
          .disabled(!review.canInsert(item))
          .accessibilityLabel("INSERT " + item.name)
      }
    }
    .grayscale(r.dimsRow ? 1 : 0)
    .opacity(r.dimsRow ? (review.index == i ? 0.7 : 0.53) : 1)
  }
  private func dialColor(_ index: Int) -> Color {
    if review.inserting { return controllerAccent }
    let brightness: Double
    switch index {
    case 1: brightness = review.rating.preferenceBrightness
    case 2: brightness = review.rating.fitBrightness
    case 3: brightness = review.rating.reasonBrightness
    case 4...7: return Color(red: 0.26, green: 0.81, blue: 0.94)
    default: return controllerAccent
    }
    return Color(hue: 0.19, saturation: 0.72, brightness: brightness)
  }

  func dial(_ i: Int) -> some View {
    let color = dialColor(i)
    return VStack(spacing: 5) {
      Text(Review.labels[i]).font(.caption)
      ZStack {
        Circle().trim(from: 0, to: 0.76).stroke(
          i == 0 ? Color.white.opacity(0.14) : color.opacity(0.24), lineWidth: 4)
        Circle().trim(from: 0, to: 0.76 * CGFloat(review.rings[i]) / 127).stroke(
          color, lineWidth: 4)
        Text("\(i+1)").rotationEffect(.degrees(-133)).monospacedDigit().foregroundStyle(
          i == 0 ? Color.primary : color)
      }.rotationEffect(.degrees(133)).frame(width: 39, height: 39)
        .modifier(
          RatingGlow(start: review.inserting ? nil : review.feedback.glow(for: i), color: color))
      Group {
        if i == 1 && review.rating.stars > 0 {
          RatingStars(
            rating: review.rating, feedback: review.inserting ? nil : review.feedback,
            color: review.inserting ? .gray : .yellow)
        } else {
          Text(review.captions[i])
        }
      }.font(.system(size: 11, weight: .medium)).lineLimit(1)
    }.padding(.vertical, 8).frame(maxWidth: .infinity)
      .background(
        review.highlight == i ? color.opacity(0.25) : .white.opacity(0.045),
        in: RoundedRectangle(cornerRadius: 8)
      )
      .modifier(DialControl(review: review, index: i))
  }
  func keys(_ labels: [String], _ notes: [Int]) -> some View {
    HStack(spacing: 8) {
      ForEach(labels.indices, id: \.self) { i in
        let n = notes[i]
        let lit = n != Review.insertNote && review.isLit(n)
        Button {
          if n == 45 { close() } else { review.press(n) }
        } label: {
          if n == Review.insertNote {
            InsertLabel(state: review.insertLight(for: review.current), accent: accent)
          } else {
            Text(labels[i]).frame(maxWidth: .infinity).padding(.vertical, 7).foregroundStyle(
              lit ? Color.black : .white
            )
            .background(lit ? accent : Color(white: 0.21), in: RoundedRectangle(cornerRadius: 5))
            .contentShape(Rectangle())
          }
        }.buttonStyle(.plain)
          .disabled(
            labels[i].isEmpty
              || (n == Review.insertNote && review.current.map(review.canInsert) != true)
          )
          .help(n == 91 ? "見送りの候補を表示／非表示" : labels[i])
          .opacity(labels[i].isEmpty ? 0.25 : 1)
          .accessibilityHidden(labels[i].isEmpty)
      }
    }
  }
}

private struct SyncStatus: View {
  @ObservedObject var sync: RatingSync
  var body: some View {
    Button(sync.status) { Task { await sync.flush() } }
      .font(.caption)
      .help("プリセットの共通評価を同期します。クリックで再試行")
  }
}

extension Voicing {
  fileprivate func color(required: Int) -> Color {
    if mode == .mono { return .red }
    if glide == true || mode == .mixed || (voices.map { $0 < required } ?? false) { return .orange }
    if mode == .poly && voices != nil && glide == false { return .mint }
    return .secondary
  }
}

private struct LiveVoiceButton: View {
  let required: Int
  @State private var showing = false
  @State private var message = ""
  var body: some View {
    Button("現在値") { showing = true }
      .help("Bitwig の選択トラックの公開パラメーターを確認します。保存版の判定とは独立しています。")
      .popover(isPresented: $showing) {
        ScrollView {
          Text(message).frame(maxWidth: .infinity, alignment: .leading).textSelection(.enabled)
        }.frame(width: 340, height: 150).padding()
          .task {
            message = "Bitwig の発音設定を確認中…"
            do {
              let (title, result) = try await VoiceProbe.live()
              message =
                title + "  ·  " + result.label + "\n" + result.assessment(required: required)
            } catch { message = error.localizedDescription }
          }
      }
  }
}

private struct VoiceBadge: View {
  @Environment(\.isEnabled) private var enabled
  let voice: Voicing
  let required: Int
  @State private var showing = false
  var body: some View {
    Button(voice.label) { showing = true }
      .font(.caption.bold()).buttonStyle(.plain)
      .foregroundStyle(enabled ? voice.color(required: required) : .gray)
      .frame(width: 72)
      .help(voice.assessment(required: required))
      .popover(isPresented: $showing) {
        ScrollView {
          Text("保存版 · " + voice.label + "\n" + voice.assessment(required: required))
            .frame(maxWidth: .infinity, alignment: .leading).textSelection(.enabled)
        }.frame(width: 340, height: 150).padding()
      }
  }
}
