import AVFoundation
import SwiftUI

struct RollWave {
  let name: String
  let peaks: Peaks
  static func load(_ url: URL) async throws -> Self {
    let task = Task.detached(priority: .utility) {
      let file = try AVAudioFile(forReading: url)
      return RollWave(name: url.lastPathComponent,
        peaks: try Peaks.read(file, frames: Int(file.length), resolution: 8192))
    }
    return try await withTaskCancellationHandler { try await task.value } onCancel: { task.cancel() }
  }
}

extension RollGhost {
  static let colors: [NSColor] = [.systemCyan, .systemOrange, .systemPurple, .systemPink, .systemYellow, .systemBlue]
}

struct RollLayers: View {
  @ObservedObject var editor: RollEditor
  @State private var showing = false

  var body: some View {
    Button("背景・ゴースト (\(editor.ghosts.count))") { showing.toggle() }
      .popover(isPresented: $showing) {
        VStack(alignment: .leading, spacing: 10) {
          Text("ゴースト").font(.headline)
          if editor.ghosts.isEmpty {
            Text("MIDI 比較から最大6件取り込めます").foregroundStyle(.secondary)
          } else {
            ForEach(Array(editor.ghosts.enumerated()), id: \.offset) { i, ghost in
              HStack {
                Circle().fill(Color(nsColor: RollGhost.colors[i])).frame(width: 9)
                Text(ghost.row.title).lineLimit(1)
                Spacer()
                Button("解除") { if editor.ghosts.indices.contains(i) { editor.ghosts.remove(at: i) } }
              }
            }
            HStack {
              Picker("揃え方", selection: $editor.absoluteGhost) {
                Text("先頭").tag(false)
                Text("曲中").tag(true)
              }.labelsHidden().pickerStyle(.segmented).frame(width: 100)
              Slider(value: $editor.ghostOpacity, in: 0...1).help("ゴーストの濃さ")
              Button("全解除") { editor.ghosts = [] }
            }
          }
          Divider()
          HStack {
            Text("波形").font(.headline)
            Spacer()
            Button("音声を開く…") {
              let panel = NSOpenPanel()
              panel.allowedContentTypes = [.audio]
              panel.begin { result in
                if result == .OK, let url = panel.url { editor.waveURL = url }
              }
            }
            if editor.waveURL != nil {
              Button("解除") { editor.waveURL = nil; editor.waveform = nil }
            }
          }
          if let wave = editor.waveform, let clip = editor.clip {
            Text(wave.name).lineLimit(1)
            Slider(value: $editor.waveOpacity, in: 0...0.8) { Text("濃さ") }
            Slider(value: $editor.waveOffset, in: -clip.length...clip.length) { Text("位置") }
            Button(String(format: "%.2f 拍 → 0", editor.waveOffset)) { editor.waveOffset = 0 }
          } else if editor.waveURL != nil {
            Text("波形を読み込み中…")
          }
          Text("音声全体をクリップまたはループ元の長さに合わせます").font(.caption)
        }.padding().frame(width: 355)
      }
      .task(id: editor.waveURL) {
        guard let url = editor.waveURL else { return }
        editor.waveform = nil
        do {
          let wave = try await RollWave.load(url)
          guard !Task.isCancelled, editor.waveURL == url else { return }
          editor.waveOffset = 0
          editor.waveform = wave
        } catch {
          guard !Task.isCancelled else { return }
          editor.waveURL = nil
          editor.message = error.localizedDescription
        }
      }
  }
}
