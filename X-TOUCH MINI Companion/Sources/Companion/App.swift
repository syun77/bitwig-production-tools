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
  let review = Review()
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
    comparePanel.level = .floating
    comparePanel.title = "X-TOUCH MINI Companion"
    comparePanel.hidesOnDeactivate = false
    comparePanel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
    comparePanel.contentView = NSHostingView(rootView: ComparePanel(model: comparison) { [weak self] in
      self?.hide()
    })
    comparePanel.center()
    comparePanel.setFrameAutosaveName("MIDICompare")
    bridge.compareVisibility = { [weak self] visible in
      if visible { self?.showComparison() } else { self?.hideComparison() }
    }
    bridge.compareCommand = { [weak self] command in
      if command.count == 3, command[0] == 5 {
        self?.comparison.receiveTransport(playing: command[1] == 1, tick: command[2])
      }
      if command.count == 3, command[0] == 2 { self?.comparison.turn(command[1], command[2]) }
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
  @objc func showComparison() {
    if review.linked { bridge.end() }
    review.stop()
    review.pendingLoad = nil
    panel.orderOut(nil)
    comparePanel.orderFrontRegardless()
    comparison.open()
  }
  private func hideComparison() {
    comparison.close()
    comparePanel.orderOut(nil)
  }
  @objc func show() {
    if bridge.comparing { bridge.end() }
    hideComparison()
    if !panel.isVisible { PanelPosition.restore(panel) }
    if review.voicings.isEmpty && !review.inspecting { review.inspectVoices() }
    review.refreshLights()
    panel.orderFrontRegardless()
  }
  @objc func hide() {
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
    dialog.message = "試聴フォルダの manifest.json を選択"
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
    do {
      try review.load(url)
      review.inspectVoices()
      UserDefaults.standard.set(url.path, forKey: "manifest")
    } catch { review.error = "一覧と audition.wav を確認してください  " + error.localizedDescription }
    show()
  }
}
