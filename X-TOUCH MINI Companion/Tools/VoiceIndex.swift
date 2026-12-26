import Foundation

@main struct VoiceIndex {
  struct Entry: Decodable {
    let id, plugin, path, stamp: String
    let values: [String: String]
  }
  static func main() throws {
    let cache = try VoiceCache()
    print(VoiceCache.version)
    fflush(stdout)
    while let line = readLine() {
      do {
        let e = try JSONDecoder().decode(Entry.self, from: Data(line.utf8))
        let voice = Voicing.read(e.plugin, e.values)
        try cache.save(voice, id: e.id, plugin: e.plugin, path: e.path, stamp: e.stamp)
        print(voice.mode.rawValue)
      } catch { print("error", error.localizedDescription) }
      fflush(stdout)
    }
  }
}
