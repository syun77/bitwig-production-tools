import CryptoKit
import SQLite3
import SwiftUI
import WebKit

enum BitwigLoad {
  static let endpoint = URL(string: "http://127.0.0.1:61169/audition")!

  // PresetIndex.Entry.id() uses Java's nameUUIDFromBytes (UUID v3, UTF-8).
  static func presetID(_ relative: String) -> String {
    var bytes = Array(Insecure.MD5.hash(data: Data(relative.utf8)))
    bytes[6] = (bytes[6] & 0x0f) | 0x30
    bytes[8] = (bytes[8] & 0x3f) | 0x80
    return bytes.withUnsafeBytes { UUID(uuid: $0.loadUnaligned(as: uuid_t.self)) }.uuidString
      .lowercased()
  }

  static func confirmation(
    _ item: Segment,
    database: URL = URL.homeDirectory
      .appending(path: ".bitwig-mcp/preset-index.sqlite3")
  ) -> URL? {
    guard let id = item.id, let plugin = item.plugin, let revision = item.revision,
      item.absolutePath == nil
    else { return nil }
    var db: OpaquePointer?
    defer { sqlite3_close(db) }
    guard sqlite3_open_v2(database.path, &db, SQLITE_OPEN_READONLY, nil) == SQLITE_OK else {
      return nil
    }
    let sql = """
      SELECT relative, json_extract(preview,'$.wavSha256')
      FROM presets JOIN preset_previews ON relative = source AND stamp = version
      WHERE plugin = ? AND json_extract(preview,'$.revision') = ?
      """
    var statement: OpaquePointer?
    defer { sqlite3_finalize(statement) }
    let copyText = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
    guard sqlite3_prepare_v2(db, sql, -1, &statement, nil) == SQLITE_OK,
      sqlite3_bind_text(statement, 1, plugin, -1, copyText) == SQLITE_OK,
      sqlite3_bind_text(statement, 2, revision, -1, copyText) == SQLITE_OK
    else { return nil }
    while sqlite3_step(statement) == SQLITE_ROW {
      guard let path = sqlite3_column_text(statement, 0),
        let digest = sqlite3_column_text(statement, 1)
      else { continue }
      let relative = String(cString: path)
      guard relative.hasSuffix("/" + item.name + ".bwpreset"), presetID(relative) == id else {
        continue
      }
      let hash = String(cString: digest)
      guard hash.utf8.count == 64, hash.allSatisfy({ $0.isHexDigit }) else { return nil }
      return endpoint.appending(queryItems: [
        URLQueryItem(name: "id", value: id), URLQueryItem(name: "wav", value: hash),
      ])
    }
    return nil
  }
}

struct BitwigLoadView: View {
  let item: Segment
  let dismiss: () -> Void
  @State private var url: URL?
  @State private var error: String?

  var body: some View {
    VStack(spacing: 8) {
      HStack {
        Label("Bitwig へ", systemImage: "pianokeys")
        Text(item.name).lineLimit(1).foregroundStyle(.secondary)
        Spacer()
        Button("試聴に戻る", action: dismiss)
      }
      ZStack {
        Color(white: 0.08)
        if let error {
          Text(error).multilineTextAlignment(.center).padding()
        } else if let url {
          ConfirmationPage(url: url) {
            error = "Bitwig MCP に接続できません。Bitwig のエンジンと拡張の起動を確認してください。"
          }
        } else {
          ProgressView("プリセットを確認中…")
        }
      }.clipShape(RoundedRectangle(cornerRadius: 8))
    }
    .padding(16)
    .background(Color(white: 0.105))
    .task {
      let result = await Task.detached(priority: .userInitiated) { [item] in
        BitwigLoad.confirmation(item)
      }.value
      guard !Task.isCancelled else { return }
      if let result { url = result } else { error = "対応する保存版が見つかりません。プリセット索引と試聴一覧を更新してください。" }
    }
  }
}

// Let the existing servlet own the one-use confirmation and target checks.
private struct ConfirmationPage: NSViewRepresentable {
  let url: URL
  let failed: () -> Void

  func makeCoordinator() -> Navigation { Navigation(url, failed) }
  func makeNSView(context: Context) -> WKWebView {
    let config = WKWebViewConfiguration()
    config.websiteDataStore = .nonPersistent()
    config.defaultWebpagePreferences.allowsContentJavaScript = false
    let web = WKWebView(frame: .zero, configuration: config)
    web.navigationDelegate = context.coordinator
    web.pageZoom = 0.82
    web.load(URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15))
    return web
  }
  func updateNSView(_ view: WKWebView, context: Context) {}
  static func dismantleNSView(_ view: WKWebView, coordinator: Navigation) {
    view.navigationDelegate = nil
    view.stopLoading()
  }

  final class Navigation: NSObject, WKNavigationDelegate {
    let url: URL
    let failed: () -> Void
    init(_ url: URL, _ failed: @escaping () -> Void) {
      self.url = url
      self.failed = failed
    }
    func webView(
      _ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
      decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
      let request = action.request
      let preview = request.url == url && request.httpMethod == "GET"
      let submit =
        request.url == BitwigLoad.endpoint && request.httpMethod == "POST"
        && action.navigationType == .formSubmitted
      let allowed = action.targetFrame?.isMainFrame == true && (preview || submit)
      decisionHandler(allowed ? .allow : .cancel)
      if !allowed { failed() }
    }
    func webView(
      _ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!,
      withError error: Error
    ) {
      failed()
    }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
      failed()
    }
  }
}
