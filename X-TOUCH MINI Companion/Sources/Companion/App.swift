import Combine
import SwiftUI
import UniformTypeIdentifiers

@main
@MainActor
final class Delegate: NSObject, NSApplicationDelegate {
  static func main() {
    let app = NSApplication.shared
    let delegate = Delegate()
    app.delegate = delegate
    app.setActivationPolicy(.accessory)
    withExtendedLifetime(delegate) { app.run() }
  }
  let production = ProductionPanel()
  let review = Review()
  let navigationPanel = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 390, height: 500),
    styleMask: [.nonactivatingPanel, .titled, .resizable], backing: .buffered, defer: false)
  let piano = PianoWindow()
  let comparison = CompareModel()
  let comparePanel = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 980, height: 700),
    styleMask: [.nonactivatingPanel, .titled, .resizable], backing: .buffered, defer: false)
  let sync = RatingSync(
    file: URL.applicationSupportDirectory.appending(path: "X-TOUCH MINI Companion/sync-state.json"))
  private var observation: AnyCancellable?
  lazy var bridge = Bridge(review)
  let panel = NSPanel(
    contentRect: .zero, styleMask: [.nonactivatingPanel, .borderless], backing: .buffered,
    defer: false)
  let status = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
  func applicationDidFinishLaunching(_ notification: Notification) {
    if review.error.isEmpty {
      observation = review.$ratings.sink { [sync] in sync.update($0) }
    }
    status.button?.image = NSImage(
      systemSymbolName: "slider.horizontal.3", accessibilityDescription: "X-TOUCH MINI Companion")
    let menu = NSMenu()
    menu.addItem(withTitle: "評価パネルを表示", action: #selector(show), keyEquivalent: "")
    menu.addItem(withTitle: "ピアノロール", action: #selector(showPiano), keyEquivalent: "")
    menu.addItem(withTitle: "MIDI クリップ比較", action: #selector(showComparison), keyEquivalent: "")
    menu.addItem(withTitle: "試聴一覧を開く…", action: #selector(open), keyEquivalent: "o")
    menu.addItem(withTitle: "パネルを隠す", action: #selector(hide), keyEquivalent: "")
    menu.addItem(.separator())
    menu.addItem(
      withTitle: "終了", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
    for item in menu.items where item.action != #selector(NSApplication.terminate(_:)) {
      item.target = self
    }
    status.menu = menu
    panel.level = .floating
    panel.isMovable = true
    panel.isMovableByWindowBackground = false
    panel.hidesOnDeactivate = false
    panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
    let view = NSHostingView(
      rootView: Panel(
        review: review, sync: sync, open: { [weak self] in self?.open() },
        close: { [weak self] in self?.hide() }))
    panel.contentView = view
    panel.setContentSize(view.fittingSize)
    for window in [navigationPanel, comparePanel] {
      window.level = .floating
      window.title = "X-TOUCH MINI Companion"
      window.hidesOnDeactivate = false
      window.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
    }
    navigationPanel.contentView = NSHostingView(rootView: NavigationPanel(
      model: bridge.navigation, swap: { [weak self] in self?.bridge.swapTempo() },
      toggle: { [weak self] in self?.bridge.toggleTimeline() },
      seek: { [weak self] in self?.bridge.seek($0) },
      jump: { [weak self] in self?.bridge.jump(revision: $0, id: $1) },
      close: { [weak self] in self?.hide() }))
    navigationPanel.center()
    navigationPanel.setFrameAutosaveName("CueNavigation")
    var listFrame = navigationPanel.frame
    bridge.navigation.onModeChange = { [weak self] timeline in
      guard let panel = self?.navigationPanel, let screen = panel.screen ?? NSScreen.main else { return }
      guard timeline else {
        panel.setFrame(panel.constrainFrameRect(listFrame, to: screen), display: true)
        return
      }
      listFrame = panel.frame
      let area = screen.visibleFrame
      let size = NSSize(width: min(area.width, 1120), height: 360)
      let origin = NSPoint(x: min(area.maxX - size.width, max(area.minX, panel.frame.midX - size.width/2)),
                           y: max(area.minY, panel.frame.maxY - size.height))
      panel.setFrame(NSRect(origin: origin, size: size), display: true)
    }
    bridge.navigationVisibility = { [weak self] visible in
      guard let self else { return }
      if visible {
        self.hideComparison()
        self.hideReview()
        self.navigationPanel.orderFrontRegardless()
      } else {
        self.navigationPanel.orderOut(nil)
      }
    }
    comparePanel.contentView = NSHostingView(rootView: ComparePanel(model: comparison, edit: { [weak self] in
      self?.piano.show(matching: $0)
    }, useGhost: { [weak self] source in
      guard let self else { return }
      self.piano.show()
      self.piano.editor.addGhost(source)
      self.piano.editor.absoluteGhost = self.comparison.absolute
    }) { [weak self] in
      guard let self else { return }
      if self.bridge.comparing { self.bridge.end() } else { self.hideComparison() }
    })
    comparePanel.center()
    comparePanel.setFrameAutosaveName("MIDICompare")
    bridge.comparePinned = { [weak self] in self?.comparison.pinned ?? false }
    bridge.compareVisibility = { [weak self] visible in
      if visible { self?.showComparison() } else { self?.hideComparison() }
    }
    bridge.compareCommand = { [weak self] command in
      if command.count == 3, command[0] == 5 {
        self?.piano.editor.receiveTransport(playing: command[1] == 1, tick: command[2])
        self?.comparison.receiveTransport(playing: command[1] == 1, tick: command[2])
      }
      if command.count == 3, command[0] == 2 {
        if command[1] >= 3 { self?.piano.turn(command[1], command[2]) }
        else { self?.comparison.turn(command[1], command[2]) }
      }
      if command.count == 2, command[0] == 3 { self?.comparison.press(command[1]) }
    }
    bridge.visibility = { [weak self] visible in
      if visible {
        self?.show()
      } else {
        self?.review.pendingLoad = nil
        self?.panel.orderOut(nil)
      }
    }
    do { try bridge.listen() } catch { review.error = error.localizedDescription }
    if review.manifest == nil, let path = UserDefaults.standard.string(forKey: "manifest") {
      do { try review.load(URL(fileURLWithPath: path)) } catch { review.error = "前回の試聴一覧を開けません" }
    }
    if review.items.isEmpty || !review.error.isEmpty { show() }
  }
  private func hideReview() {
    review.stop()
    review.pendingLoad = nil
    panel.orderOut(nil)
  }
  @objc func showPiano() { piano.show() }
  @objc func showComparison() {
    if review.linked || bridge.navigating { bridge.end() }
    hideReview()
    comparePanel.orderFrontRegardless()
    comparison.open()
  }
  private func hideComparison() {
    comparison.close()
    comparePanel.orderOut(nil)
  }
  @objc func show() {
    production.hide()
    if bridge.comparing || bridge.navigating { bridge.end() }
    hideComparison()
    if !panel.isVisible { PanelPosition.restore(panel) }
    if review.voicings.isEmpty && !review.inspecting { review.inspectVoices() }
    review.refreshLights()
    panel.orderFrontRegardless()
  }
  @objc func hide() {
    production.hide()
    piano.hide()
    hideComparison()
    review.clearDestination()
    review.pendingLoad = nil
    bridge.end()
    review.stop()
    panel.orderOut(nil)
  }
  @objc func open() {
    let dialog = NSOpenPanel()
    dialog.allowedContentTypes = [.json]
    dialog.message = "manifest.json または制作比較の production.json を選択"
    dialog.level = .modalPanel
    dialog.begin { [weak self] result in
      if result == .OK, let url = dialog.url { self?.load(url) }
    }
  }
  func application(_ sender: NSApplication, open urls: [URL]) {
    if let url = urls.first { load(url) }
  }
  func load(_ url: URL) {
    guard !review.inserting else { return }
    if url.lastPathComponent == "production.json" {
      do {
        try production.open(url)
        review.stop()
      } catch { NSAlert(error: error).runModal() }
      return
    }
    do {
      try review.load(url)
      review.inspectVoices()
      UserDefaults.standard.set(url.path, forKey: "manifest")
    } catch { review.error = "一覧と audition.wav を確認してください  " + error.localizedDescription }
    show()
  }
}
