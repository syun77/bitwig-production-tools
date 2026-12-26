import Combine
import Foundation

enum PresetFeedback {
  static func send(_ id: String, _ value: Rating) async throws {
    let session = MCPSession()
    defer { session.close() }
    try await session.connect()
    try await sync(id, value) { try await session.call("preset_rate", $0) }
  }

  static func sync(_ id: String, _ value: Rating, call: (Fields) async throws -> Fields)
    async throws
  {
    var query: Fields = ["action": "history", "preset_id": id, "limit": 100]
    var last: Fields?
    while true {
      let page = try await call(query)
      guard let events = page["events"] as? [Fields] else { throw URLError(.cannotParseResponse) }
      last = events.first { $0["scope"] as? String == "global" }
      guard last == nil, let cursor = page["next_before_id"] as? Int else { break }
      query["before_id"] = cursor
    }
    let decision = ["undecided", "undecided", "adopted", "rejected"][value.decision]
    var notes: [String] = []
    if value.fit != 0 { notes.append("検索適合度：" + Review.fits[value.fit]) }
    if value.reason != 0 { notes.append(Review.reasons[value.reason]) }
    let reason = notes.joined(separator: "。")
    let stars = last?["rating"] as? Int ?? 0
    let previous = last?["decision"] as? String
    if stars == value.stars && previous == decision && (last?["reason"] as? String ?? "") == reason
      && value != Rating()
    {
      return
    }

    func save(_ fields: Fields) async throws {
      let result = try await call(fields)
      guard result["saved"] as? Int == 1 else { throw URLError(.badServerResponse) }
    }
    // preset_rate inherits omitted stars. Clear before sending a decision without stars.
    if value.stars == 0 && (stars > 0 || value == Rating()) {
      if last != nil && previous != "clear" {
        try await save(["preset_id": id, "decision": "clear"])
      }
      if value == Rating() { return }
    }
    var args: Fields = ["preset_id": id, "decision": decision]
    if value.stars > 0 { args["rating"] = value.stars }
    if !reason.isEmpty { args["reason"] = reason }
    try await save(args)
  }
}

@MainActor
final class RatingSync: ObservableObject {
  struct State: Codable {
    var completed: [String: Rating]
    // An interrupted request may already have reached MCP, even after a local undo.
    var uncertain = Set<String>()
  }
  @Published private(set) var status = "MCP 同期待ち"
  private var state: State?
  private var latest = [String: Rating]()
  private var task: Task<Void, Never>?
  private var sending = false
  private var revision = 0
  private let file: URL
  private let send: (String, Rating) async throws -> Void

  init(file: URL, send: @escaping (String, Rating) async throws -> Void = PresetFeedback.send) {
    self.file = file
    self.send = send
  }
  private func persist(_ next: State) throws {
    try FileManager.default.createDirectory(
      at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
    try JSONEncoder().encode(next).write(to: file, options: .atomic)
    state = next
  }
  func update(_ ratings: [String: Rating]) {
    latest = ratings.filter {
      $0.key.hasPrefix("preset:") && UUID(uuidString: String($0.key.dropFirst(7))) != nil
    }
    if state == nil {
      do {
        if FileManager.default.fileExists(atPath: file.path) {
          state = try JSONDecoder().decode(State.self, from: Data(contentsOf: file))
        } else {
          // Existing reviews are the baseline. Never replay old ratings on installation.
          try persist(State(completed: latest))
        }
      } catch {
        status = "MCP 同期ファイル異常"
        return
      }
    }
    revision += 1
    if !sending { schedule(1.5) }
  }
  private var pending: [String: Rating] {
    latest.filter {
      state?.completed[$0.key] != $0.value || state?.uncertain.contains($0.key) == true
    }
  }
  private func schedule(_ delay: Double) {
    task?.cancel()
    let count = pending.count
    guard count > 0 else {
      status = "MCP 同期済み"
      return
    }
    status = delay > 2 ? "MCP 再試行待ち (\(count))" : "MCP 同期待ち (\(count))"
    task = Task { [weak self] in
      do { try await Task.sleep(for: .seconds(delay)) } catch { return }
      await self?.flush()
    }
  }
  func flush() async {
    guard !sending, var checkpoint = state else { return }
    sending = true
    let start = revision
    status = "MCP 同期中"
    for (key, value) in pending {
      if revision != start { break }
      do {
        checkpoint.uncertain.insert(key)
        try persist(checkpoint)
        try await send(String(key.dropFirst(7)), value)
        checkpoint.completed[key] = value
        checkpoint.uncertain.remove(key)
        try persist(checkpoint)
      } catch {
        if let failure = error as? URLError,
          [.cannotConnectToHost, .timedOut, .networkConnectionLost].contains(failure.code)
        {
          break
        }
      }
    }
    sending = false
    schedule(revision == start ? 30 : 1.5)
  }
}
