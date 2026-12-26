import AVFoundation
import SwiftUI

struct Segment: Codable {
  let name: String
  let revision: String?
  let plugin, id, absolutePath: String?
  let startFrame, endFrame: Int64
  var position: Int?
  var sourceStamp, kind, musicalKey: String?
  var durationSeconds, bpm, sourceStartS: Double?
  var truncated: Bool?
  enum CodingKeys: String, CodingKey {
    case name, revision, plugin, id, absolutePath, startFrame, endFrame, position, sourceStamp, kind
    case musicalKey = "key"
    case durationSeconds, bpm, sourceStartS, truncated
  }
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
  var isIdeal: Bool { reason == Review.reasons.count - 1 }
  var isAccepted: Bool { decision == 2 }
  var dimsRow: Bool { decision == 3 }
  var starSymbols: String { String(repeating: "★", count: stars) }
}

struct RatingFeedback {
  private(set) var stars = [Date?](repeating: nil, count: 5)
  private(set) var fit: Date?
  private(set) var reason: Date?

  init(selected rating: Rating = Rating(), now: Date = Date()) {
    if rating.fit == Review.fits.count - 1 { fit = now }
    if rating.isIdeal { reason = now }
  }

  mutating func changed(from old: Rating, to new: Rating, now: Date = Date()) {
    for i in stars.indices {
      if i >= new.stars { stars[i] = nil } else if i >= old.stars { stars[i] = now }
    }
    if old.fit != new.fit { fit = new.fit == Review.fits.count - 1 ? now : nil }
    if old.reason != new.reason { reason = new.isIdeal ? now : nil }
  }

  func glow(for dial: Int) -> Date? {
    switch dial {
    case 2: return fit
    case 3: return reason
    default: return nil
    }
  }
}

final class Review: ObservableObject {
  static let insertNote = 89
  static let samplePlay = 43, sampleStop = 44
  var isSample: Bool { current?.absolutePath != nil && current?.id == nil }
  var upperLabels: [String] {
    ["INSERT", "見送り", "保留", "採用", "", isSample ? "単体再生" : "", isSample ? "単体停止" : "", "終了"]
  }
  @Published private(set) var appliedKeys = Set<String>()
  private var lightCheck: Task<Void, Never>?

  func insertLight(for item: Segment?) -> InsertLight {
    guard let item, canInsert(item) else { return .off }
    return appliedKeys.contains(item.key) ? .applied : .blinking
  }

  func refreshLights() {
    lightCheck?.cancel()
    guard !inserting, !items.isEmpty else { return }
    let batch = items
    let fixed = destination
    lightCheck = Task { @MainActor [weak self] in
      let session = MCPSession()
      defer { session.close() }
      do {
        try await session.connect()
        let keys = try await AppliedItems.read(batch, fixed: fixed, call: session.call)
        guard !Task.isCancelled else { return }
        self?.appliedKeys = keys
      } catch {
        if !Task.isCancelled { self?.appliedKeys = [] }
      }
    }
  }

  private func markApplied(_ item: Segment) {
    lightCheck?.cancel()
    appliedKeys = [item.key]
  }
  static let upper = [insertNote, 90, 40, 41, 42, 43, 44, 45]
  static let decisionByNote = [90: 3, 40: 1, 41: 2]
  static let lower = [87, 88, 91, 92, 86, 93, 94, 95]
  static let labels = ["候補", "好み", "適合度", "理由", "音量", "開始", "長さ", "A / B"]
  static let fits = ["未評価", "不一致", "部分一致", "一致"]
  static let reasons = ["指定なし", "明るすぎ", "暗すぎ", "硬すぎ", "長すぎ", "短すぎ", "低音不足", "理想的"]
  static let decisions = ["未決定", "保留", "採用", "見送り"]
  @Published var pendingLoad: Segment?
  @Published var linked = false { didSet { if !linked { clearDestination() } } }
  @Published private var repeatOverride: Bool?
  var repeatAudio: Bool { repeatOverride ?? (current?.kind == "loop") }
  @Published private(set) var hideRejected = true
  // Keep the original indices for the audition manifest, INSERT and A/B comparison.
  var visibleIndices: [Int] {
    items.indices.filter { !hideRejected || ratings[items[$0].key]?.decision != 3 }
  }
  private var visiblePosition: Int { visibleIndices.firstIndex(of: index) ?? 0 }

  private func reconcileSelection() {
    let visible = visibleIndices
    if let reference, !visible.contains(reference) {
      self.reference = nil
      alternate = nil
    }
    if let alternate, !visible.contains(alternate) { self.alternate = nil }
    guard !visible.contains(index) else { return }
    if let next = visible.first(where: { $0 > index }) ?? visible.last {
      select(next, audition: playing)
    } else {
      stop()
      pendingLoad = nil
      receipt = nil
      feedback = RatingFeedback()
    }
  }
  @Published private(set) var destination: SampleTarget?
  @Published private(set) var unavailable = Set<String>()
  func canInsert(_ item: Segment) -> Bool {
    item.isPreset || (item.position != nil && !unavailable.contains(item.key))
  }
  func checkOriginal(_ item: Segment) {
    guard !item.isPreset else { return }
    if item.original == nil { unavailable.insert(item.key) } else { unavailable.remove(item.key) }
  }
  @Published var choice: SampleChoice?
  private var destinationVersion = 0
  private(set) var manifest: URL?
  private(set) var rate = 44100.0
  private var playback: PlaybackRange?
  private var ended = false
  private var looping = false
  var auditionRange: PlaybackRange {
    PlaybackRange(
      frames: (current?.endFrame ?? 1) - (current?.startFrame ?? 0), start: start, length: length)
  }
  var displayedRange: PlaybackRange { playback ?? auditionRange }
  var elapsedFrames: Int64 {
    guard let playback else { return 0 }
    if ended { return playback.count }
    guard playing, let time = player.lastRenderTime,
      let clock = player.playerTime(forNodeTime: time)
    else {
      return playback.seek
    }
    let frame = max(0, clock.sampleTime) + playback.seek
    return looping ? frame % playback.count : min(frame, playback.count)
  }
  func clearDestination() {
    lightCheck?.cancel()
    appliedKeys = []
    destinationVersion += 1
    destination = nil
    choice = nil
  }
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
  @Published private(set) var feedback = RatingFeedback()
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
  private var dim: DispatchWorkItem?
  var current: Segment? {
    guard items.indices.contains(index) else { return nil }
    let item = items[index]
    return hideRejected && ratings[item.key]?.decision == 3 ? nil : item
  }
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
    clearDestination()
    manifest = url
    rate = batch.sampleRate
    file = audio
    hideRejected = true
    repeatOverride = nil
    items = batch.segments
    index = visibleIndices.first ?? 0
    feedback = RatingFeedback(selected: rating)
    unavailable = Set(items.filter { !$0.isPreset && $0.original == nil }.map(\.key))
    reference = nil
    alternate = nil
    start = 0
    length = 100
    if writable { error = "" }
  }
  func stop() {
    generation += 1
    player.stop()
    playback = nil
    ended = false
    playing = false
  }
  func play(at fraction: Double? = nil) {
    guard let file, let item = current else { return }
    stop()
    do {
      if !engine.isRunning { try engine.start() }
      let range = auditionRange.seeking(fraction)
      playback = range
      looping = repeatAudio && !range.outside
      let ticket = generation
      player.volume = Float(volume) / 100
      if looping {
        guard range.count <= Int64(rate * 15),
          let buffer = AVAudioPCMBuffer(
            pcmFormat: file.processingFormat, frameCapacity: UInt32(range.count))
        else { throw CocoaError(.fileReadTooLarge) }
        file.framePosition = item.startFrame + range.offset
        try file.read(into: buffer)
        guard buffer.frameLength == UInt32(range.count) else {
          throw CocoaError(.fileReadCorruptFile)
        }
        if range.seek > 0 {
          player.scheduleSegment(
            file, startingFrame: item.startFrame + range.offset + range.seek,
            frameCount: UInt32(range.count - range.seek), at: nil)
        }
        player.scheduleBuffer(buffer, at: nil, options: .loops)
      } else {
        player.scheduleSegment(
          file, startingFrame: item.startFrame + range.offset + range.seek,
          frameCount: UInt32(range.count - range.seek), at: nil,
          completionCallbackType: .dataPlayedBack
        ) { [weak self] _ in
          DispatchQueue.main.async {
            guard let self, self.generation == ticket else { return }
            self.ended = true
            self.playing = false
          }
        }
      }
      player.play()
      playing = true
    } catch { self.error = error.localizedDescription }
  }
  func select(_ i: Int, audition: Bool = true) {
    guard visibleIndices.contains(i) else { return }
    pendingLoad = nil
    if index != i {
      receipt = nil
      start = 0
      length = 100
    }
    stop()
    index = i
    if audition { feedback = RatingFeedback(selected: rating) } else { feedback = RatingFeedback() }
    checkOriginal(items[i])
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
      feedback.changed(from: rating, to: value)
      ratings = next
      error = ""
      if hideRejected && value.decision == 3 { reconcileSelection() }
      return true
    } catch {
      self.error = error.localizedDescription
      return false
    }
  }
  var values: [Int] {
    [
      visiblePosition, rating.stars, rating.fit, rating.reason, volume, start, length,
      reference == nil || index == reference ? 0 : 1,
    ]
  }
  var limits: [Int] {
    [max(1, visibleIndices.count - 1), 5, 3, Self.reasons.count - 1, 100, 99, 100 - start, 1]
  }
  var rings: [Int] { zip(values, limits).map { $0 * 127 / $1 } }
  var captions: [String] {
    [
      current == nil ? "—" : "\(visiblePosition+1)/\(visibleIndices.count)",
      rating.stars == 0 ? "未評価" : rating.starSymbols, Self.fits[rating.fit],
      Self.reasons[rating.reason], "\(volume)%", "\(start)%", "\(length)%",
      reference == nil ? "Aを固定" : (reference == index ? "A" : "B"),
    ]
  }
  func turn(_ k: Int, _ delta: Int) {
    guard !inserting, choice == nil, (0..<8).contains(k), delta != 0 else { return }
    guard current != nil || k == 4 else { return }
    dim?.cancel()
    highlight = k
    let work = DispatchWorkItem { [weak self] in self?.highlight = nil }
    dim = work
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: work)
    let v = min(limits[k], max(0, values[k] + delta))
    var r = rating
    switch k {
    case 0:
      let visible = visibleIndices
      if visible.indices.contains(v) { select(visible[v]) }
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
      if playing { play() } else { playback = nil }
    case 6:
      length = max(1, v)
      if playing { play() } else { playback = nil }
    default: if reference != nil, let target = delta < 0 ? reference : alternate { select(target) }
    }
  }
  func insert(_ i: Int, confirm: Bool = false) {
    guard visibleIndices.contains(i) else { return }
    if !items[i].isPreset {
      guard !inserting, choice == nil, insertError == nil, pendingLoad == nil else { return }
      select(i, audition: false)
      guard canInsert(items[i]) else {
        return
      }
      sendSample(confirm ? nil : destination, automatic: !confirm && items[i].prefersSampler)
      return
    }
    guard !inserting, pendingLoad == nil, insertError == nil
    else { return }
    let item = items[i]
    select(i, audition: false)
    lightCheck?.cancel()
    let adjust = autoChord
    inserting = true
    receipt = nil
    Task { @MainActor in
      defer { inserting = false }
      do {
        let message = try await sendPreset(item, adjust)
        if current?.key == item.key {
          markApplied(item)
          receipt = message
        }
      } catch {
        let reason =
          error is URLError
          ? "Bitwig MCP の接続と拡張の起動を確認してください。\n" + error.localizedDescription
          : error.localizedDescription
        insertError = item.name + "\n" + reason
      }
    }
  }

  func confirmSample(_ target: SampleTarget) {
    guard let choice, choice.expires > Date(), choice.targets.contains(target), !inserting else {
      return
    }
    self.choice = nil
    sendSample(target)
  }

  private func sendSample(_ target: SampleTarget?, automatic: Bool = false) {
    guard let item = current, let manifest else { return }
    lightCheck?.cancel()
    let version = destinationVersion
    inserting = true
    receipt = nil
    if writable { error = "" }
    Task { @MainActor in
      defer { inserting = false }
      let session = MCPSession()
      defer { session.close() }
      do {
        try await session.connect()
        guard version == destinationVersion else { return }
        var resolved = target
        if resolved == nil && automatic {
          resolved = try await SampleInsert.mainSampler(
            session.call, valid: { self.destinationVersion == version })
        }
        guard version == destinationVersion else { return }
        if let resolved {
          let loaded = try await SampleInsert.load(
            item, manifest, resolved, session.call,
            valid: { self.destinationVersion == version })
          guard version == destinationVersion else { return }
          destination = loaded
          markApplied(item)
          receipt = "反映済み　" + item.name
        } else {
          let targets = try await SampleInsert.targets(session.call)
          guard version == destinationVersion else { return }
          appliedKeys = AppliedItems.samples(items, targets: targets, fixed: destination)
          let prompt = SampleChoice(targets: targets)
          choice = prompt
          let id = prompt.id
          DispatchQueue.main.asyncAfter(deadline: .now() + 60) { [weak self = self] in
            if self?.choice?.id == id { self?.choice = nil }
          }
        }
      } catch {
        guard version == destinationVersion else { return }
        clearDestination()
        insertError = item.name + "\n" + error.localizedDescription
      }
    }
  }

  func isLit(_ note: Int, at time: TimeInterval = ProcessInfo.processInfo.systemUptime) -> Bool {
    if let decision = Self.decisionByNote[note] { return rating.decision == decision }
    switch note {
    case 87: return repeatAudio
    case 88: return reference != nil
    case 91: return hideRejected
    case Self.insertNote: return insertLight(for: current).lit(at: time)
    default: return false
    }
  }
  func press(_ note: Int) {
    guard !inserting, choice == nil else { return }
    if let decision = Self.decisionByNote[note] {
      var r = rating
      r.decision = decision
      save(r)
      return
    }
    switch note {
    case Self.samplePlay where isSample: play()
    case Self.sampleStop where isSample: stop()
    case Self.insertNote: insert(index)
    case 87:
      repeatOverride = !repeatAudio
      if playing { play() }
    case 91:
      hideRejected.toggle()
      reconcileSelection()
    case 84, 85:
      let visible = visibleIndices
      let next = visiblePosition + (note == 84 ? -1 : 1)
      if visible.indices.contains(next) { select(visible[next]) }
    case 32: play()
    case 39, 88:
      guard current != nil else { return }
      reference = reference == index ? nil : index
      alternate = nil
    default: break
    }
  }
}
