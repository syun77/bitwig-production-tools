import AVFoundation
import Foundation

@main
struct ProductionSmoke {
  static func main() throws {
    let url = URL(fileURLWithPath: CommandLine.arguments[1])
    let root = url.deletingLastPathComponent()
    let list = try JSONDecoder().decode(ProductionList.self, from: Data(contentsOf: url))
    try list.validate(root: root)
    for section in list.items {
      let lengths = try section.files.map { file in
        try AVAudioPlayer(contentsOf: root.appendingPathComponent(file.path)).duration
      }
      precondition(lengths[0] > 0 && lengths.allSatisfy { abs($0 - lengths[0]) < 0.01 })
    }
    let bad = ProductionList.Audio(label: "X", path: "../A.wav", lufs: nil, bands: Array(repeating: 0, count: 13))
    let invalid = ProductionList(version: 1, items: [.init(name: "X", mode: "mono", files: [bad,bad])])
    do {
      try invalid.validate(root: root)
      fatalError("Path escape accepted")
    } catch is CocoaError {}
    print("Validated", list.items.count, "production sections")
  }
}
