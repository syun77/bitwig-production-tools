import XCTest

@testable import Companion

final class PresetInsertTests: XCTestCase {
  private let item = Segment(
    name: "Guitar", revision: "r", plugin: "Synth", id: "abc",
    absolutePath: nil, startFrame: 0, endFrame: 100)
  private var writes = 0
  private var replacement = false
  private var trackType = "instrument"
  private var device = "Guitar"
  private var rejected = false

  private func call(_ tool: String, _ args: Fields) throws -> Fields {
    switch tool {
    case "project_snapshot":
      return [
        "project_name": "Demo", "audio_engine_active": true,
        "selected_track": ["index": 5, "name": "Inst", "type": trackType],
      ]
    case "preset_search":
      return [
        "presets": [["name": "Guitar", "id": "abc", "plugin": "Synth", "render_revision": "r"]]
      ]
    case "preset_load":
      XCTAssertEqual(args["project_name"] as? String, "Demo")
      XCTAssertEqual(args["track_index"] as? Int, 5)
      XCTAssertEqual(args["preset_id"] as? String, "abc")
      if args["dry_run"] as? Bool == true {
        if rejected { throw MCPFailure(message: "音源が複数あります") }
        return [
          "track_name": "Inst", "replace": replacement, "device_index": 1,
          "preset_path": "/test/Guitar.bwpreset",
        ]
      }
      writes += 1
      XCTAssertEqual(args["replace"] as? Bool, replacement)
      return ["requested": true]
    case "device_chain_list":
      return ["devices": [["name": device, "device_index": 1]]]
    default:
      XCTFail(tool)
      return [:]
    }
  }

  func testInsertAndReplace() async throws {
    for replace in [false, true] {
      replacement = replace
      let receipt = try await PresetInsert.load(item, autoChord: false, call: call)
      XCTAssertTrue(receipt.contains(replace ? "置換" : "挿入"))
    }
    XCTAssertEqual(writes, 2)
  }

  func testRefusals() async {
    trackType = "audio"
    await checkFailure("トラック")
    trackType = "instrument"
    rejected = true
    await checkFailure("音源が複数")
    XCTAssertEqual(writes, 0)
  }

  func testUnverifiedDoesNotWriteAgain() async {
    device = "Other"
    await checkFailure("読み込み結果")
    XCTAssertEqual(writes, 1)
  }

  private func checkFailure(_ reason: String) async {
    do {
      _ = try await PresetInsert.load(item, autoChord: false, attempts: 1, call: call)
      XCTFail("Expected refusal")
    } catch { XCTAssertTrue(error.localizedDescription.contains(reason)) }
  }
}
