import AVFoundation
import SwiftUI

struct Segment: Codable {
  let name: String
  let revision: String?
  let plugin, id, absolutePath: String?
  let startFrame, endFrame: Int64
  var isPreset: Bool { id != nil && absolutePath == nil }
  var key: String { id.map { "preset:" + $0 } ?? "sample:" + (absolutePath ?? "") }
}
struct Batch: Decodable {
  let segments: [Segment]
  let sampleRate: Double
  let wavPath: String
  static func read(_ url: URL) throws -> (Batch, AVAudioFile) {
    let decoder = JSONDecoder()
    decoder.keyDecodingStrategy = .convertFromSnakeCase
    let batch = try decoder.decode(Self.self, from: Data(contentsOf: url))
    let wav = url.deletingLastPathComponent().appendingPathComponent("audition.wav")
    guard batch.wavPath.hasSuffix("/audition.wav"), !batch.segments.isEmpty else {
      throw CocoaError(.fileReadCorruptFile)
    }
    let file = try AVAudioFile(forReading: wav)
    guard batch.sampleRate == file.processingFormat.sampleRate,
      batch.segments.allSatisfy({ s in
        s.startFrame >= 0 && s.endFrame > s.startFrame && s.endFrame <= file.length
          && s.endFrame - s.startFrame <= Int64(UInt32.max)
          && (s.id?.isEmpty == false || s.absolutePath?.hasPrefix("/") == true)
      })
    else { throw CocoaError(.fileReadCorruptFile) }
    return (batch, file)
  }
}
struct Rating: Codable, Equatable {
  var stars = 0, fit = 0, reason = 0, decision = 0
  var starSymbols: String { String(repeating: "★", count: stars) }
}
final class Review: ObservableObject {
  static let insertNote = 89
  static let upper = [insertNote, 90, 40, 41, 42, 43, 44, 45]
  static let decisionByNote = [90: 3, 40: 1, 41: 2]
  static let lower = [87, 88, 91, 92, 86, 93, 94, 95]
  static let labels = ["候補", "好み", "適合度", "理由", "音量", "開始", "長さ", "A / B"]
  static let fits = ["未評価", "不一致", "部分一致", "一致"]
  static let reasons = ["指定なし", "明るすぎ", "暗すぎ", "硬すぎ", "長すぎ", "短すぎ", "低音不足", "理想的"]
  static let decisions = ["未決定", "保留", "採用", "見送り"]
  @Published var pendingLoad: Segment?
  @Published var linked = false
  @Published var items: [Segment] = []
  @Published private(set) var voicings = [String: Voicing]()
  @Published private(set) var inspecting = false
  private var inspection: Task<Void, Never>?

  @MainActor
  func inspectVoices(refresh: Bool = false) {
    inspection?.cancel()
    voicings.removeAll()
    let queue = items.filter { $0.isPreset && VoiceProbe.supported.contains($0.plugin ?? "") }
    inspecting = !queue.isEmpty
    guard inspecting else { return }
    inspection = Task { [weak self] in
      let session = MCPSession()
      defer {
        session.close()
        if !Task.isCancelled { self?.inspecting = false }
      }
      if !refresh {
        let cached = await Task.detached(priority: .utility) {
          var matches = [String: Voicing]()
          if let cache = try? VoiceCache() {
            for item in queue {
              guard let id = item.id, let plugin = item.plugin, let revision = item.revision else {
                continue
              }
              matches[item.key] = try? cache.preview(
                id, plugin: plugin, revision: revision, name: item.name)
            }
          }
          return matches
        }.value
        guard !Task.isCancelled else { return }
        self?.voicings = cached
      }
      let missing = queue.filter { self?.voicings[$0.key] == nil }
      guard !missing.isEmpty else { return }
      do {
        try await session.connect()
        for item in missing {
          if Task.isCancelled { return }
          if self?.voicings[item.key] != nil { continue }
          let result: Voicing
          do {
            result = try await VoiceProbe.inspect(item, session: session, refresh: refresh)
          } catch {
            result = .unknown(error.localizedDescription)
          }
          if !Task.isCancelled { self?.voicings[item.key] = result }
        }
      } catch {
        if Task.isCancelled { return }
        for item in missing { self?.voicings[item.key] = .unknown("Bitwig MCP に接続できません。") }
      }
    }
  }
  @Published var index = 0
  @Published var volume = 60
  @Published var start = 0
  @Published var length = 100
  @Published var playing = false
  @Published var reference: Int?
  @Published var alternate: Int?
  @Published var highlight: Int?
  @Published var error = ""
  @Published var autoChord = UserDefaults.standard.object(forKey: "AutoChord") as? Bool ?? true {
    didSet { UserDefaults.standard.set(autoChord, forKey: "AutoChord") }
  }
  @Published private(set) var inserting = false
  @Published var insertError: String?
  @Published private(set) var receipt: String?
  private let sendPreset: (Segment, Bool) async throws -> String
  @Published private(set) var ratings: [String: Rating] = [:]
  private let store: URL
  private var writable = true
  private let engine = AVAudioEngine(), player = AVAudioPlayerNode()
  private var file: AVAudioFile?
  private var generation = 0
  private var undo: (Int, Rating)?
  private var dim: DispatchWorkItem?
  var current: Segment? { items.isEmpty ? nil : items[index] }
  var rating: Rating { ratings[current?.key ?? ""] ?? Rating() }

  init(
    sendPreset: @escaping (Segment, Bool) async throws -> String = PresetInsert.send,
    store: URL = URL.applicationSupportDirectory.appending(
      path: "X-TOUCH MINI Companion/ratings.json")
  ) {
    self.sendPreset = sendPreset
    self.store = store
    if FileManager.default.fileExists(atPath: store.path) {
      do {
        ratings = try JSONDecoder().decode([String: Rating].self, from: Data(contentsOf: store))
        guard
          ratings.values.allSatisfy({
            (0...5).contains($0.stars) && Self.fits.indices.contains($0.fit)
              && Self.reasons.indices.contains($0.reason)
              && Self.decisions.indices.contains($0.decision)
          })
        else { throw CocoaError(.fileReadCorruptFile) }
      } catch {
        writable = false
        self.error = "評価ファイルを確認してください。保存を停止しました"
      }
    }
    engine.attach(player)
  }
  func load(_ url: URL) throws {
    let (batch, audio) = try Batch.read(url)
    stop()
    pendingLoad = nil
    receipt = nil
    insertError = nil
    engine.stop()
    engine.disconnectNodeOutput(player)
    engine.connect(player, to: engine.mainMixerNode, format: audio.processingFormat)
    file = audio
    index = 0
    items = batch.segments
    reference = nil
    alternate = nil
    undo = nil
    start = 0
    length = 100
    if writable { error = "" }
  }
  func stop() {
    generation += 1
    player.stop()
    playing = false
  }
  func play() {
    guard let file, let item = current else { return }
    stop()
    do {
      if !engine.isRunning { try engine.start() }
      let frames = item.endFrame - item.startFrame
      let offset = frames * Int64(start) / 100
      let count = max(1, min(frames - offset, frames * Int64(length) / 100))
      let ticket = generation
      player.volume = Float(volume) / 100
      player.scheduleSegment(
        file, startingFrame: item.startFrame + offset, frameCount: UInt32(count), at: nil,
        completionCallbackType: .dataPlayedBack
      ) { [weak self] _ in
        DispatchQueue.main.async {
          guard let self, self.generation == ticket else { return }
          self.playing = false
        }
      }
      player.play()
      playing = true
    } catch { self.error = error.localizedDescription }
  }
  func select(_ i: Int, audition: Bool = true) {
    guard items.indices.contains(i) else { return }
    pendingLoad = nil
    if index != i {
      receipt = nil
      start = 0
      length = 100
    }
    stop()
    index = i
    if i != reference { alternate = i }
    if audition { play() }
  }
  @discardableResult func save(_ value: Rating) -> Bool {
    guard writable, let current else { return false }
    var next = ratings
    next[current.key] = value
    do {
      try FileManager.default.createDirectory(
        at: store.deletingLastPathComponent(), withIntermediateDirectories: true)
      try JSONEncoder().encode(next).write(to: store, options: .atomic)
      undo = (index, rating)
      ratings = next
      error = ""
      return true
    } catch {
      self.error = error.localizedDescription
      return false
    }
  }
  var values: [Int] {
    [
      index, rating.stars, rating.fit, rating.reason, volume, start, length,
      reference == nil || index == reference ? 0 : 1,
    ]
  }
  var limits: [Int] {
    [max(1, items.count - 1), 5, 3, Self.reasons.count - 1, 100, 99, 100 - start, 1]
  }
  var rings: [Int] { zip(values, limits).map { $0 * 127 / $1 } }
  var captions: [String] {
    [
      items.isEmpty ? "—" : "\(index+1)/\(items.count)",
      rating.stars == 0 ? "未評価" : rating.starSymbols, Self.fits[rating.fit],
      Self.reasons[rating.reason], "\(volume)%", "\(start)%", "\(length)%",
      reference == nil ? "Aを固定" : (reference == index ? "A" : "B"),
    ]
  }
  func turn(_ k: Int, _ delta: Int) {
    guard !inserting, (0..<8).contains(k), delta != 0 else { return }
    dim?.cancel()
    highlight = k
    let work = DispatchWorkItem { [weak self] in self?.highlight = nil }
    dim = work
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: work)
    let v = min(limits[k], max(0, values[k] + delta))
    var r = rating
    switch k {
    case 0: select(v)
    case 1:
      r.stars = v
      save(r)
    case 2:
      r.fit = v
      save(r)
    case 3:
      r.reason = v
      save(r)
    case 4:
      volume = v
      player.volume = Float(v) / 100
    case 5:
      let end = start + length
      start = v
      length = max(1, end - v)
      if playing { play() }
    case 6:
      length = max(1, v)
      if playing { play() }
    default: if reference != nil, let target = delta < 0 ? reference : alternate { select(target) }
    }
  }
  func insert(_ i: Int) {
    guard !inserting, pendingLoad == nil, insertError == nil, items.indices.contains(i),
      items[i].isPreset
    else { return }
    let item = items[i]
    select(i, audition: false)
    let adjust = autoChord
    inserting = true
    receipt = nil
    Task { @MainActor in
      defer { inserting = false }
      do {
        let message = try await sendPreset(item, adjust)
        if current?.key == item.key { receipt = message }
      } catch {
        let reason =
          error is URLError
          ? "Bitwig MCP の接続と拡張の起動を確認してください。\n" + error.localizedDescription
          : error.localizedDescription
        insertError = item.name + "\n" + reason
      }
    }
  }

  func isLit(_ note: Int) -> Bool {
    if let decision = Self.decisionByNote[note] { return rating.decision == decision }
    switch note {
    case 88: return reference != nil
    case Self.insertNote: return inserting
    default: return false
    }
  }
  func press(_ note: Int) {
    guard !inserting else { return }
    if let decision = Self.decisionByNote[note] {
      var r = rating
      r.decision = decision
      save(r)
      return
    }
    switch note {
    case Self.insertNote: insert(index)
    case 87:
      if let (i, old) = undo {
        select(i, audition: false)
        if save(old) { undo = nil }
      }
    case 84, 91: select(index - 1)
    case 85, 92: select(index + 1)
    case 32: play()
    case 39, 88:
      reference = reference == index ? nil : index
      alternate = nil
    default: break
    }
  }
}
