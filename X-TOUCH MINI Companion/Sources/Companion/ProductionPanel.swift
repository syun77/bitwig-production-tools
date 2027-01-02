import AVFoundation
import SwiftUI

struct ProductionList: Decodable {
  struct Audio: Decodable {
    let label, path: String
    let lufs: Double?
    let bands: [Double]
  }
  struct Section: Decodable {
    let name, mode: String
    let files: [Audio]
  }
  let version: Int
  let items: [Section]

  func validate(root: URL) throws {
    guard version == 1, (1...64).contains(items.count) else { throw CocoaError(.fileReadCorruptFile) }
    for item in items {
      guard (2...34).contains(item.files.count) else { throw CocoaError(.fileReadCorruptFile) }
      for file in item.files {
        let url = root.appendingPathComponent(file.path).standardizedFileURL.resolvingSymlinksInPath()
        guard url.path.hasPrefix(root.resolvingSymlinksInPath().path + "/"),
          url.pathExtension == "wav", file.bands.count == 13,
          file.bands.allSatisfy({ (0...1).contains($0) }),
          try url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true
        else { throw CocoaError(.fileReadCorruptFile) }
      }
    }
  }
}

@MainActor
final class ProductionPanel: NSObject, NSWindowDelegate, ObservableObject {
  private var window: NSPanel?
  private var players: [AVAudioPlayer] = []
  private var root = URL(fileURLWithPath: "/")
  private var sections: [ProductionList.Section] = []
  @Published var index = 0
  @Published var selected = 0
  @Published var muted = Set<Int>()
  @Published var playing = false
  var items: [ProductionList.Section] { sections }

  func open(_ url: URL) throws {
    let list = try JSONDecoder().decode(ProductionList.self, from: Data(contentsOf: url))
    let directory = url.deletingLastPathComponent()
    try list.validate(root: directory)
    let first = try prepare(list.items[0], directory)
    stop()
    index = 0
    selected = 0
    root = directory
    sections = list.items
    switchPlayers(first, section: 0)
    if window == nil {
      let panel = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 530, height: 480),
        styleMask: [.titled, .resizable, .closable], backing: .buffered, defer: false)
      panel.title = "楽曲比較"
      panel.delegate = self
      panel.isReleasedWhenClosed = false
      panel.hidesOnDeactivate = false
      panel.center()
      window = panel
    }
    window?.contentView = NSHostingView(rootView: ProductionView(model: self))
    window?.makeKeyAndOrderFront(nil)
  }

  func windowWillClose(_ notification: Notification) { stop() }

  func hide() {
    stop()
    window?.orderOut(nil)
  }

  private func prepare(_ section: ProductionList.Section, _ root: URL) throws -> [AVAudioPlayer] {
    let audio = try section.files.map { file -> AVAudioPlayer in
      let p = try AVAudioPlayer(contentsOf: root.appendingPathComponent(file.path))
      p.numberOfLoops = -1
      p.prepareToPlay()
      return p
    }
    guard let first = audio.first, first.duration > 0,
      audio.allSatisfy({ abs($0.duration - first.duration) < 0.01 })
    else { throw CocoaError(.fileReadCorruptFile) }
    return audio
  }

  func load(_ next: Int) throws {
    switchPlayers(try prepare(sections[next], root), section: next)
  }

  private func switchPlayers(_ audio: [AVAudioPlayer], section: Int) {
    stop()
    players = audio
    choose(0)
    index = section
    muted = []
  }

  func choose(_ side: Int) {
    selected = side
    for (i, player) in players.enumerated() {
      player.volume = (side == i || (side == -1 && i >= 2 && !muted.contains(i))) ? 1 : 0
    }
  }

  func toggle() {
    if playing {
      players.forEach { $0.pause() }
    } else if let first = players.first {
      let time = first.deviceCurrentTime + 0.08
      for player in players {
        player.currentTime = first.currentTime
        if !player.play(atTime: time) {
          stop()
          return
        }
      }
    }
    playing.toggle()
  }

  func stop() {
    players.forEach { $0.stop(); $0.currentTime = 0 }
    playing = false
  }
}

private struct ProductionView: View {
  @ObservedObject var model: ProductionPanel
  var body: some View {
    let files = model.items[model.index].files
    VStack(alignment: .leading, spacing: 14) {
      Picker("区間", selection: Binding(get: { model.index }, set: { i in
        do { try model.load(i) } catch { NSAlert(error: error).runModal() }
      })) {
        ForEach(model.items.indices, id: \.self) { i in
          Text(model.items[i].name + "  ·  " + model.items[i].mode).tag(i)
        }
      }
      HStack {
        Button(model.playing ? "一時停止" : "ループ再生") { model.toggle() }
        Button("先頭へ") { model.stop() }
        Spacer()
        Button("A  変更前") { model.choose(0) }
        Button("B  変更後") { model.choose(1) }
      }
      if model.selected >= 0 {
        let audio = files[model.selected]
        Text(audio.label + (audio.lufs.map { String(format: "    %.1f LUFS", $0) } ?? ""))
          .font(.title3.monospacedDigit())
        HStack(alignment: .bottom, spacing: 4) {
          ForEach(audio.bands.indices, id: \.self) { i in
            RoundedRectangle(cornerRadius: 3).fill(Color.accentColor)
              .frame(height: 2 + 106 * sqrt(audio.bands[i]))
          }
        }.frame(height: 110, alignment: .bottom)
        HStack { Text("20 Hz"); Spacer(); Text("区間の帯域別エネルギー"); Spacer(); Text("22 kHz") }
          .font(.caption).foregroundStyle(.secondary)
      }
      Text("A/B は音量補正前の測定値を表示し、音量をそろえて再生します。").font(.caption)
      if files.count > 2 {
        Text("ステムのソロとミュートはこの画面だけに反映されます。").font(.caption)
        Button("ステムをミックス") { model.choose(-1) }
        ScrollView {
          ForEach(2..<files.count, id: \.self) { i in
            HStack {
              Text(files[i].label)
              Spacer()
              Button("ソロ") { model.choose(i) }
              Button(model.muted.contains(i) ? "ミュート解除" : "ミュート") {
                if !model.muted.insert(i).inserted { model.muted.remove(i) }
                model.choose(-1)
              }
            }
          }
        }
      }
      Spacer()
    }.padding(22).frame(minWidth: 460, minHeight: 380)
  }
}
