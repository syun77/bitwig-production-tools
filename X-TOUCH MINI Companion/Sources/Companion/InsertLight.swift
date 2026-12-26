import SwiftUI

enum InsertLight: Equatable {
  case off, blinking, applied
  func lit(at time: TimeInterval) -> Bool {
    switch self {
    case .off: return false
    case .applied: return true
    case .blinking: return time.truncatingRemainder(dividingBy: 2) < 1
    }
  }

  var description: String {
    switch self {
    case .off: return "使用不可"
    case .blinking: return "未適用"
    case .applied: return "適用済み"
    }
  }
}

// Only the hardware LED blinks. Keep the on-screen label steady.
struct InsertLabel: View {
  let state: InsertLight
  let accent: Color
  var compact = false
  var body: some View {
    let on = state == .applied
    Text("INSERT")
      .font(compact ? .caption.bold() : .body)
      .foregroundStyle(on ? Color.black : Color.white)
      .frame(maxWidth: compact ? nil : .infinity)
      .padding(.horizontal, compact ? 8 : 0)
      .padding(.vertical, compact ? 3 : 7)
      .background(on ? accent : Color(white: 0.21), in: RoundedRectangle(cornerRadius: 5))
      .contentShape(Rectangle())
      .accessibilityValue(state.description)
  }
}

enum AppliedItems {
  static func samples(_ items: [Segment], targets: [SampleTarget], fixed: SampleTarget?) -> Set<
    String
  > {
    let paths = Set(targets.filter { fixed == nil || fixed == $0 }.compactMap(\.samplePath))
    return Set(
      items.compactMap { item in
        guard let path = item.absolutePath, paths.contains(path) else { return nil }
        return item.key
      })
  }

  static func read(_ items: [Segment], fixed: SampleTarget?, call: MCPCall) async throws -> Set<
    String
  > {
    if items.first?.isPreset != true {
      return samples(items, targets: try await SampleInsert.targets(call), fixed: fixed)
    }
    let snapshot = try await call("project_snapshot", [:])
    guard snapshot["audio_engine_active"] as? Bool == true,
      let track = snapshot["selected_track"] as? Fields, let index = track["index"] as? Int,
      let name = track["name"] as? String
    else { return [] }
    let chain = try await call("device_chain_list", ["track_index": index])
    guard chain["track_name"] as? String == name, chain["truncated"] as? Bool == false,
      let devices = chain["devices"] as? [Fields]
    else { return [] }
    // Match the same saved device name used by PresetInsert. Ambiguous names stay unconfirmed.
    let names = Set(devices.compactMap { $0["name"] as? String })
    let matches = Set(items.filter { $0.isPreset && names.contains($0.name) }.map(\.key))
    return matches.count == 1 ? matches : []
  }
}
