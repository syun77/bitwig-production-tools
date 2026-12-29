import Foundation
import Network

// Bitwig RemoteConnection expects a big-endian byte count before each reply.
enum Wire {
  static func frame(_ line: String) -> Data {
    let message = Data(line.utf8)
    var count = UInt32(message.count).bigEndian
    return withUnsafeBytes(of: &count) { Data($0) } + message
  }
  static func command(_ data: Data) -> [Int]? {
    // A marker separates the payload from any transport length header.
    guard let marker = data.lastIndex(of: 64) else { return nil }
    let fields = String(decoding: data.suffix(from: marker + 1), as: UTF8.self).split(
      separator: ",", omittingEmptySubsequences: false)
    let nums = fields.compactMap { Int($0) }
    guard nums.count == fields.count else { return nil }
    if nums.count == 3, nums[0] == 5 {
      return (0...1).contains(nums[1]) && (-960000000000...960000000000).contains(nums[2]) ? nums : nil
    }
    guard nums.allSatisfy({ (-127...127).contains($0) }) else {
      return nil
    }
    return nums
  }
}
final class Bridge {
  let review: Review
  private var listener: NWListener?
  private var peer: NWConnection?
  private var input = Data()
  private var lastPing = ProcessInfo.processInfo.systemUptime
  private var timer: Timer?
  private(set) var comparing = false
  let navigation = CueNavigation()
  var navigating: Bool { navigation.snapshot != nil }
  var navigationVisibility: (Bool) -> Void = { _ in }
  func toggleTimeline() {
    guard navigating else { return }
    peer?.send(content: Wire.frame("T"), completion: .idempotent)
  }
  func seek(_ beat: Int) {
    guard navigation.timeline, (0...999999999).contains(beat) else { return }
    peer?.send(content: Wire.frame("P,\(beat)"), completion: .idempotent)
  }
  func swapTempo() {
    guard let peer, let target = navigation.beginSwap() else { return }
    peer.send(content: Wire.frame("B,\(target)"), completion: .idempotent)
  }
  func jump(revision: Int, id: Int) {
    guard let snapshot = navigation.snapshot, snapshot.revision == revision,
      snapshot.markers.contains(where: { $0.id == id }) else { return }
    peer?.send(content: Wire.frame("N,\(revision),\(id)"), completion: .idempotent)
  }
  var comparePinned: () -> Bool = { false }
  var compareVisibility: (Bool) -> Void = { _ in }
  var compareCommand: ([Int]) -> Void = { _ in }
  var visibility: (Bool) -> Void = { _ in }
  init(_ review: Review) { self.review = review }
  func listen() throws {
    let params = NWParameters.tcp
    params.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: 61178)
    let server = try NWListener(using: params)
    listener = server
    server.stateUpdateHandler = { [weak self] state in
      if case .failed(let error) = state { self?.review.error = "接続待受エラー  \(error)" }
    }
    server.newConnectionHandler = { [weak self] conn in
      guard let self, self.peer == nil else {
        conn.cancel()
        return
      }
      self.peer = conn
      self.input = Data()
      self.lastPing = ProcessInfo.processInfo.systemUptime
      conn.start(queue: .main)
      self.receive(conn)
    }
    server.start(queue: .main)
    timer = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in
      guard let self, self.peer != nil else { return }
      if ProcessInfo.processInfo.systemUptime - self.lastPing > 3 {
        self.end()
      } else if self.review.linked || self.comparing || self.navigating {
        self.reply()
      }
    }
  }
  func end() {
    peer?.cancel()
    peer = nil
    if navigating {
      navigation.receive(nil)
      navigationVisibility(false)
    }
    if comparing {
      comparing = false
      compareVisibility(false)
    }
    if review.linked {
      review.linked = false
      review.stop()
      visibility(false)
    }
  }
  private func reply() {
    let values: [Int]
    if navigating {
      values = Array(repeating: 0, count: 13)
    } else if comparing {
      values = Array(repeating: 0, count: 8) + [comparePinned() ? 1 : 0, 0, 0, 0, 0]
    } else {
      guard review.linked else { return }
      values = review.rings + [
        review.isLit(Review.insertNote) ? 1 : 0, review.rating.decision,
        review.reference == nil ? 0 : 1, review.repeatAudio ? 1 : 0, review.hideRejected ? 1 : 0,
      ]
    }
    peer?.send(
      content: Wire.frame(values.map(String.init).joined(separator: ",")), completion: .idempotent)
  }
  private func receive(_ conn: NWConnection) {
    conn.receive(minimumIncompleteLength: 1, maximumLength: 1024) {
      [weak self] data, _, done, error in
      guard let self, self.peer === conn else { return }
      if let data { self.input.append(data) }
      while let newline = self.input.firstIndex(of: 10) {
        let line = self.input.prefix(upTo: newline)
        self.input.removeSubrange(...newline)
        if !self.comparing, !self.review.linked, let snapshot = CueSnapshot.parse(line) {
          let opening = !self.navigating
          self.lastPing = ProcessInfo.processInfo.systemUptime
          self.navigation.receive(snapshot)
          if opening { self.navigationVisibility(true) }
          self.reply()
          continue
        }
        guard let c = Wire.command(line) else { continue }
        if self.navigating {
          if c.first == 5, c.count == 3, self.navigation.timeline {
            self.navigation.position = max(0, Double(c[2]) / 960)
          }
          if c == [6] { self.lastPing = ProcessInfo.processInfo.systemUptime }
          continue
        }
        if c == [4] && !self.review.linked {
          self.lastPing = ProcessInfo.processInfo.systemUptime
          if !self.comparing {
            self.comparing = true
            self.compareVisibility(true)
          }
        } else if self.comparing {
          self.compareCommand(c)
          if c.first == 5 { continue }
        } else if c == [1] {
          self.lastPing = ProcessInfo.processInfo.systemUptime
          if !self.review.linked {
            self.review.linked = true
            self.visibility(true)
          }
        } else if self.review.linked {
          if c.count == 3 && c[0] == 2 { self.review.turn(c[1], c[2]) }
          if c.count == 2 && c[0] == 3 { self.review.press(c[1]) }
        }
        self.reply()
      }
      if done || error != nil || self.input.count > 256 * 1024 { self.end() } else { self.receive(conn) }
    }
  }
}
