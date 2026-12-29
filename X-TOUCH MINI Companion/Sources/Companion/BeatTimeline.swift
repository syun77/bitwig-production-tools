import SwiftUI

enum TimelineAction {
  case zoom, pan, seek

  init(flags: NSEvent.ModifierFlags) {
    self = flags.contains(.option) ? .seek : flags.contains(.shift) ? .pan : .zoom
  }
}

struct BeatGrid {
  static let lastBeat = 999_999_999
  private(set) var count = 32
  private(set) var start: Int
  private enum Tracking: Equatable {
    case page, detached, anchored(Int)
  }
  private var tracking = Tracking.page
  var following: Bool { tracking != .detached }
  var end: Int { start + count }
  private var pending: (beat: Int, time: Double)?

  init(position: Double) {
    start = max(0, Int(position)) / count * count
  }

  mutating func update(position: Double) {
    let beat = Int(position)
    if pending?.beat == beat { pending = nil }
    switch tracking {
    case .detached: break
    case .anchored(let offset): start = max(0, beat - offset)
    case .page:
      if !(start..<end).contains(beat) { start = beat / count * count }
    }
  }

  mutating func follow(position: Double) {
    tracking = .anchored(count / 2)
    pending = nil
    update(position: position)
  }

  mutating func page() {
    pending = nil
    tracking = .page
  }

  mutating func wheel(_ action: TimelineAction, steps: Int, fraction: Double,
                      position: Double, time: Double) -> Int? {
    switch action {
    case .zoom:
      let next = steps > 0 ? max(4, count / 2) : min(256, count * 2)
      guard next != count else { return nil }
      start = max(0, min(Self.lastBeat, start + Int((Double(count - next) * fraction).rounded())))
      count = next
      if following {
        let offset = Int(position) - start
        tracking = (0..<count).contains(offset) ? .anchored(offset) : .detached
      }
    case .pan:
      start = min(Self.lastBeat, max(0, start - steps))
      tracking = .detached
      pending = nil
    case .seek:
      let base: Double
      if let pending, time - pending.time < 0.35 {
        base = Double(pending.beat)
      } else {
        base = position
      }
      let beat = min(Self.lastBeat, max(0, Int(steps > 0 ? ceil(base) : floor(base)) - steps))
      follow(position: Double(beat))
      pending = (beat, time)
      return beat
    }
    return nil
  }

  func beat(at x: CGFloat, width: CGFloat) -> Int {
    start + min(count - 1, max(0, Int(x / max(1, width) * CGFloat(count))))
  }
}

struct BeatTimeline: View {
  let position: Double
  let markers: [CueSnapshot.Marker]
  let seek: (Int) -> Void

  @State private var grid = BeatGrid(position: 0)

  private func jump(_ beat: Int) {
    grid.page()
    seek(beat)
  }

  private func wheel(_ action: TimelineAction, _ steps: Int, _ fraction: Double, _ time: Double) {
    if let beat = grid.wheel(action, steps: steps, fraction: fraction, position: position, time: time) {
      seek(beat)
    }
  }

  var body: some View {
    VStack(spacing: 8) {
      HStack {
        Button { jump(max(0, grid.start - grid.count)) } label: {
          Label("前の\(grid.count)拍", systemImage: "chevron.left")
        }.disabled(grid.start == 0)
        Spacer()
        Button { grid.follow(position: position) } label: {
          Label(grid.following ? "追従中" : "追従に戻る", systemImage: "scope")
        }
        Text("現在位置  \(Int(position) / 4 + 1) 小節  \(Int(position) % 4 + 1) 拍目")
          .font(.headline.monospacedDigit())
        Spacer()
        Button { jump(grid.end) } label: {
          Label("次の\(grid.count)拍", systemImage: "chevron.right")
        }.disabled(grid.end > BeatGrid.lastBeat)
      }
      GeometryReader { geo in
        Canvas { context, size in
          let step = size.width / CGFloat(grid.count)
          let labelInterval = 4 * max(1, Int(ceil(36 / (step * 4))))
          for offset in 0..<grid.count {
            let x = CGFloat(offset) * step
            let beat = grid.start + offset
            let down = beat % 4 == 0
            let cell = CGRect(x: x, y: 0, width: step, height: size.height)
            let shade = beat == Int(position) ? Color.accentColor.opacity(0.28)
              : Color.primary.opacity(beat / 4 % 2 == 0 ? 0.09 : 0.045)
            context.fill(Path(cell), with: .color(shade))
            context.fill(Path(CGRect(x: x, y: 0, width: 1, height: size.height)),
                         with: .color(.primary.opacity(down ? 0.35 : 0.12)))
            if beat % labelInterval == 0 || step > 20 {
              let text = down ? String(beat / 4 + 1) : "·" + String(beat % 4 + 1)
              context.draw(Text(text).font(down ? .headline : .caption)
                .foregroundColor(down ? .primary : .secondary),
                at: CGPoint(x: x + 4, y: 14), anchor: .leading)
            }
          }
          for (index, marker) in markers.enumerated() {
            let end = index + 1 < markers.count ? markers[index + 1].position : Double(grid.end)
            let left = max(0, marker.position - Double(grid.start)) * step
            let right = min(size.width, (end - Double(grid.start)) * step)
            guard right > left + 2 else { continue }
            let rect = CGRect(x: left + 1, y: 29, width: right - left - 2, height: 28)
            let color: Color = [.teal, .indigo, .orange, .pink][index % 4]
            context.fill(Path(roundedRect: rect, cornerRadius: 4), with: .color(color.opacity(0.32)))
            var lane = context
            lane.clip(to: Path(rect))
            lane.draw(Text(marker.name.isEmpty ? "無題" : marker.name).font(.headline),
                      at: CGPoint(x: left + 6, y: rect.midY), anchor: .leading)
          }
          let head = (position - Double(grid.start)) * step
          context.fill(Path(CGRect(x: head, y: 0, width: 2, height: size.height)), with: .color(.red))
        }
        .overlay {
          TimelineInput(scroll: wheel) { x in
            jump(grid.beat(at: x, width: geo.size.width))
          }
        }
      }
    }
    .onAppear { grid = BeatGrid(position: position) }
    .onChange(of: position) { grid.update(position: $0) }
    .padding(.horizontal, 16).padding(.vertical, 10)
  }
}

private struct TimelineInput: NSViewRepresentable {
  let scroll: (TimelineAction, Int, Double, Double) -> Void
  let click: (CGFloat) -> Void

  func makeNSView(context: Context) -> InputView { InputView() }
  func updateNSView(_ view: InputView, context: Context) { view.input = self }

  final class InputView: NSView {
    var input: TimelineInput?
    private var preciseWheel = WheelSteps()
    private var previous: TimelineAction?

    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }

    override func mouseDown(with event: NSEvent) {
      input?.click(convert(event.locationInWindow, from: nil).x)
    }

    override func scrollWheel(with event: NSEvent) {
      guard event.momentumPhase.isEmpty, bounds.width > 0 else { return }
      let action = TimelineAction(flags: event.modifierFlags)
      if action != previous { preciseWheel = WheelSteps() }
      previous = action
      // macOS may translate Shift + vertical wheel to a horizontal delta.
      let delta = action == .pan && abs(event.scrollingDeltaX) > abs(event.scrollingDeltaY)
        ? event.scrollingDeltaX : event.scrollingDeltaY
      guard delta != 0 else { return }
      let steps = event.hasPreciseScrollingDeltas
        ? preciseWheel.step(delta: delta, precise: true, time: event.timestamp)
        : (delta > 0 ? 1 : -1)
      guard steps != 0 else { return }
      let x = convert(event.locationInWindow, from: nil).x
      input?.scroll(action, steps, min(1, max(0, x / bounds.width)), event.timestamp)
    }
  }
}
