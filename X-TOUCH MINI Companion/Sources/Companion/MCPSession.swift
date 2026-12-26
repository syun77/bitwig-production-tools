import Foundation

typealias Fields = [String: Any]

struct MCPFailure: LocalizedError {
  let message: String
  var errorDescription: String? { message }
}

final class MCPSession {
  private var request = URLRequest(
    url: URL(string: "http://127.0.0.1:61169/mcp")!, timeoutInterval: 10)
  private var sequence = 0
  private let session = URLSession(configuration: .ephemeral)

  func connect() async throws {
    request.httpMethod = "POST"
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    request.setValue("application/json, text/event-stream", forHTTPHeaderField: "Accept")
    let result = try await rpc(
      "initialize",
      [
        "protocolVersion": "2025-03-26", "capabilities": Fields(),
        "clientInfo": ["name": "xtouch-companion", "version": "1"],
      ])
    guard let version = result["protocolVersion"] as? String else {
      throw URLError(.badServerResponse)
    }
    request.setValue(version, forHTTPHeaderField: "MCP-Protocol-Version")
    _ = try await rpc("notifications/initialized", [:], notification: true)
  }

  func close() {
    if request.value(forHTTPHeaderField: "Mcp-Session-Id") != nil {
      request.httpMethod = "DELETE"
      request.httpBody = nil
      session.dataTask(with: request).resume()
    }
    session.finishTasksAndInvalidate()
  }

  private func rpc(_ method: String, _ params: Fields, notification: Bool = false) async throws
    -> Fields
  {
    sequence += 1
    var body: Fields = ["jsonrpc": "2.0", "method": method, "params": params]
    if !notification { body["id"] = sequence }
    request.httpBody = try JSONSerialization.data(withJSONObject: body)
    let (bytes, response) = try await session.bytes(for: request)
    guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
      throw URLError(.badServerResponse)
    }
    if let token = http.value(forHTTPHeaderField: "Mcp-Session-Id") {
      request.setValue(token, forHTTPHeaderField: "Mcp-Session-Id")
    }
    if notification { return [:] }
    let stream = response.mimeType == "text/event-stream"
    var payload = ""
    for try await line in bytes.lines {
      if stream && !line.hasPrefix("data:") { continue }
      payload += stream ? String(line.dropFirst(5)) : line
      guard let reply = try? JSONSerialization.jsonObject(with: Data(payload.utf8)) as? Fields
      else { continue }
      payload = ""
      guard reply["id"] as? Int == sequence else { continue }
      if let result = reply["result"] as? Fields { return result }
      break
    }
    throw URLError(.badServerResponse)
  }

  func call(_ tool: String, _ args: Fields) async throws -> Fields {
    let result = try await rpc("tools/call", ["name": tool, "arguments": args])
    guard let content = result["content"] as? [Fields],
      let text = content.first?["text"] as? String
    else { throw URLError(.cannotParseResponse) }
    guard let reply = try? JSONSerialization.jsonObject(with: Data(text.utf8)) as? Fields else {
      throw MCPFailure(message: text)
    }
    if let error = reply["error"] as? Fields, let message = error["message"] as? String {
      throw MCPFailure(message: message)
    }
    guard reply["status"] as? String == "success", let data = reply["data"] as? Fields
    else { throw URLError(.cannotParseResponse) }
    return data
  }
}

typealias MCPCall = (String, Fields) async throws -> Fields
