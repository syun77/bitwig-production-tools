import SwiftUI

struct RollWheel: NSViewRepresentable {
  let zoom: (Int, Double) -> Void
  func makeNSView(context: Context) -> WheelView { WheelView() }
  func updateNSView(_ view: WheelView, context: Context) { view.zoom = zoom }

  final class WheelView: NSView {
    var zoom: ((Int, Double) -> Void)?
    private var wheel = WheelSteps()

    override func scrollWheel(with event: NSEvent) {
      guard event.momentumPhase.isEmpty, bounds.width > 44 else { return }
      let steps = wheel.step(
        delta: event.scrollingDeltaY, precise: event.hasPreciseScrollingDeltas,
        time: event.timestamp)
      let x = convert(event.locationInWindow, from: nil).x
      if steps != 0 { zoom?(steps, min(1, max(0, (x - 44) / (bounds.width - 44)))) }
    }
  }
}

struct WheelSteps {
  private var remainder = 0.0
  private var last = -Double.infinity
  private var emitted = -Double.infinity
  private var direction = 0

  mutating func step(delta: Double, precise: Bool, time: Double) -> Int {
    guard delta != 0 else { return 0 }
    let sign = delta > 0 ? 1 : -1
    if time - last > 0.3 || sign != direction { remainder = 0 }
    last = time
    if sign == direction && time - emitted < 0.09 { return 0 }
    direction = sign
    if precise {
      remainder += delta
      guard abs(remainder) >= 28 else { return 0 }
      remainder = 0
    }
    emitted = time
    return sign
  }
}
