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
      } else if self.review.linked || self.comparing {
        self.reply()
      }
    }
  }
  func end() {
    peer?.cancel()
    peer = nil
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
    if comparing {
      peer?.send(content: Wire.frame("0,0,0,0,0,0,0,0,0,0,0,0,0"), completion: .idempotent)
      return
    }
    guard review.linked else { return }
    let values =
      review.rings + [
        review.isLit(Review.insertNote) ? 1 : 0, review.rating.decision,
        review.reference == nil ? 0 : 1, review.repeatAudio ? 1 : 0, review.hideRejected ? 1 : 0,
      ]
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
        guard let c = Wire.command(line) else { continue }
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
      if done || error != nil || self.input.count > 128 { self.end() } else { self.receive(conn) }
    }
  }
}
