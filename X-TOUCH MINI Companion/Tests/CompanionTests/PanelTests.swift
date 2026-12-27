import SwiftUI
import XCTest

@testable import Companion

final class PanelTests: XCTestCase {
  @MainActor
  func testPresetRatingVisibility() async {
    _ = NSApplication.shared
    let key = "ShowPresetRatings"
    let defaults = UserDefaults.standard
    let previous = defaults.object(forKey: key)
    defer { defaults.set(previous, forKey: key) }
    defaults.removeObject(forKey: key)
    let store = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? FileManager.default.removeItem(at: store) }
    let model = Review(store: store)
    model.items = [Segment(name: "A", revision: "r", plugin: "Test", id: "a",
                           absolutePath: nil, startFrame: 0, endFrame: 5)]
    model.turn(1, 3)
    let panel = Panel(review: model, open: {}, close: {})
    XCTAssertTrue(panel.showsRatings)
    let fullSize = NSHostingView(rootView: panel).fittingSize
    panel.showPresetRatings = false
    XCTAssertEqual(panel.dialIndices, [0, 4, 5, 6, 7])
    let reopened = Panel(review: model, open: {}, close: {})
    XCTAssertFalse(reopened.showsRatings)
    let compactSize = NSHostingView(rootView: reopened).fittingSize
    XCTAssertEqual(compactSize.width, fullSize.width)
    XCTAssertLessThan(compactSize.height, fullSize.height)
    model.press(90)
    XCTAssertNil(model.current)
    XCTAssertFalse(reopened.showsRatings)
    model.press(91)
    reopened.showPresetRatings = true
    XCTAssertEqual(reopened.dialIndices, Array(0..<8))
    XCTAssertEqual(model.rating.stars, 3)
    reopened.showPresetRatings = false
    model.items = [Segment(name: "Sample", revision: nil, plugin: nil, id: nil,
                           absolutePath: "/sample.wav", startFrame: 0, endFrame: 5)]
    XCTAssertTrue(reopened.showsRatings)
  }

  func testRatingDialBrightness() {
    let preference = (0...5).map { Rating(stars: $0).preferenceBrightness }
    let fit = Review.fits.indices.map { Rating(fit: $0).fitBrightness }
    for levels in [preference, fit] {
      XCTAssertTrue(zip(levels, levels.dropFirst()).allSatisfy { $0 < $1 })
      XCTAssertEqual(levels.last, 1)
    }
    for (index, reason) in Review.reasons.enumerated() {
      let brightness = Rating(reason: index).reasonBrightness
      XCTAssertEqual(brightness, reason == "理想的" ? 1 : 0.8)
    }
  }

  func testDialDragDirectionsAndSteps() {
    for index in 0..<8 {
      let step: CGFloat = (4...6).contains(index) ? 2 : 12
      for sign: CGFloat in [-1, 1] {
        var horizontal = DialDrag()
        var vertical = DialDrag()
        XCTAssertEqual(horizontal.steps(for: index, translation: CGSize(width: 1, height: 0)), 0)
        let distance = 2 * step * sign
        XCTAssertEqual(
          horizontal.steps(for: index, translation: CGSize(width: distance, height: 1)),
          Int(2 * sign))
        XCTAssertEqual(
          vertical.steps(for: index, translation: CGSize(width: 1, height: -distance)),
          Int(2 * sign))
        XCTAssertEqual(
          vertical.steps(for: index, translation: CGSize(width: 40, height: -distance)), 0)
        XCTAssertEqual(
          vertical.steps(for: index, translation: CGSize(width: 40, height: -distance / 2)),
          Int(-sign))
      }
    }
  }

  @MainActor
  func testOnlyHeaderStartsPanelDrag() async throws {
    _ = NSApplication.shared
    let panel = NSPanel(
      contentRect: .zero, styleMask: [.nonactivatingPanel, .borderless], backing: .buffered,
      defer: false)
    let model = Review(
      store: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
    let sync = RatingSync(
      file: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
    let host = NSHostingView(rootView: Panel(review: model, sync: sync, open: {}, close: {}))
    panel.contentView = host
    panel.setContentSize(host.fittingSize)
    host.layoutSubtreeIfNeeded()
    func handle(_ x: CGFloat, _ top: CGFloat) -> PanelDragArea.Handle? {
      let point = NSPoint(x: x, y: host.isFlipped ? top : host.bounds.height - top)
      return host.hitTest(host.convert(point, to: host.superview)) as? PanelDragArea.Handle
    }
    let title = try XCTUnwrap(handle(95, 32))
    XCTAssertTrue(title.acceptsFirstMouse(for: nil))
    XCTAssertTrue(handle(310, 32) === title)
    for x: CGFloat in [2, 310, 545, 640, 727, 758] {
      XCTAssertNotNil(handle(x, 3), "top at \(x)")
      XCTAssertNotNil(handle(x, 60), "bottom at \(x)")
    }
    XCTAssertNotNil(handle(3, 32))
    XCTAssertNotNil(handle(757, 32))
    XCTAssertNil(handle(545, 32))
    XCTAssertNil(handle(640, 32))
    XCTAssertNil(handle(727, 32))
    XCTAssertNil(handle(310, 110))
    XCTAssertNil(handle(310, 350))
    panel.center()
    let origin = panel.frame.origin
    func event(_ type: NSEvent.EventType, _ x: CGFloat, _ y: CGFloat) throws -> NSEvent {
      try XCTUnwrap(
        NSEvent.mouseEvent(
          with: type, location: NSPoint(x: x, y: y),
          modifierFlags: [], timestamp: 1, windowNumber: panel.windowNumber,
          context: nil, eventNumber: 1, clickCount: 1, pressure: 1))
    }
    title.saveName = "PanelTest-" + UUID().uuidString
    defer { UserDefaults.standard.removeObject(forKey: title.saveName) }
    title.mouseDown(with: try event(.leftMouseDown, 100, 490))
    title.mouseDragged(with: try event(.leftMouseDragged, 140, 510))
    XCTAssertEqual(panel.frame.origin, NSPoint(x: origin.x + 40, y: origin.y + 20))
    title.mouseDragged(with: try event(.leftMouseDragged, 60, 470))
    title.mouseUp(with: try event(.leftMouseUp, 100, 490))
    XCTAssertEqual(panel.frame.origin, origin)
    let saved = NSPoint(x: origin.x + 35, y: origin.y - 25)
    panel.setFrameOrigin(saved)
    title.mouseUp(with: try event(.leftMouseUp, 100, 490))
    panel.setFrameOrigin(.zero)
    PanelPosition.restore(panel, using: title.saveName)
    XCTAssertEqual(panel.frame.origin, saved)
    let reopened = NSPanel(
      contentRect: NSRect(x: 0, y: 0, width: 760, height: 480),
      styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: false)
    PanelPosition.restore(reopened, using: title.saveName)
    XCTAssertEqual(reopened.frame.origin, saved)
    XCTAssertEqual(reopened.frame.height, 480)
    for screen in NSScreen.screens
    where screen.visibleFrame.width >= 800 && screen.visibleFrame.height >= 600 {
      let location = NSPoint(x: screen.visibleFrame.minX + 20, y: screen.visibleFrame.minY + 30)
      panel.setFrameOrigin(location)
      title.mouseUp(with: try event(.leftMouseUp, 100, 490))
      PanelPosition.restore(reopened, using: title.saveName)
      XCTAssertEqual(reopened.frame.origin, location)
    }
  }
}
