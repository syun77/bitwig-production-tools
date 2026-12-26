import XCTest

@testable import Companion

final class ChordTests: XCTestCase {
  let target = ChordTarget(
    project: "Demo", track: 5, name: "Inst", slot: 1, preset: "Lead", plugin: "Sylenth1")
  var state = ["mono legato": "On", "polyphony": "3", "porta time": "25"]
  var writes = [String]()
  var pitches = [60, 64, 67, 70, 74]
  var truncate = false
  var changed = false
  var ignore = false

  func note(_ pitch: Int, _ start: Double = 0, _ length: Double = 1) -> Fields {
    ["content_beat": start, "duration_beats": length, "midi_note": pitch]
  }

  func call(_ tool: String, _ args: Fields) throws -> Fields {
    switch tool {
    case "arrangement_get_note_clips":
      var row: Fields = [
        "index": 0, "duration_beats": 4.0, "content_ref": "a", "content_note_count": pitches.count,
      ]
      if args["detail"] as? String == "notes" { row["notes"] = pitches.map { note($0) } }
      return ["tracks": [["index": 5, "name": "Inst", "clips": [row]]], "truncated": truncate]
    case "project_snapshot":
      return [
        "project_name": "Demo",
        "selected_track": ["index": 5, "name": "Inst", "type": "instrument"],
        "audio_engine_active": true,
      ]
    case "preset_search":
      return [
        "presets": [["id": "abc", "name": "Lead", "plugin": "Sylenth1", "render_revision": "r"]]
      ]
    case "preset_load":
      return [
        "track_name": "Inst", "replace": true, "device_index": 1,
        "preset_path": "/test/Lead.bwpreset", "requested": true,
      ]
    case "get_track_details":
      return ["name": "Inst", "devices": [["name": "Sylenth1", "index": 1, "type": "instrument"]]]
    case "device_chain_list":
      return [
        "devices": [["name": changed && !writes.isEmpty ? "Else" : "Lead", "device_index": 1]]
      ]
    case "plugin_parameters":
      XCTAssertEqual(args["track_index"] as? Int, 5)
      XCTAssertEqual(args["device_index"] as? Int, 1)
      guard let key = args["parameter"] as? String else {
        return ["parameters": state.keys.map { ["name": $0, "parameter": $0] }]
      }
      func format(_ value: Double) -> String {
        switch key {
        case "polyphony": return String(Int(value * 16))
        case "mono legato": return value == 0 ? "Off" : "On"
        default: return value == 0 ? "0" : "500"
        }
      }
      if let value = args["value"] as? Double {
        writes.append(key)
        if !ignore { state[key] = format(value) }
      }
      let options = (args["display_values"] as? [Double] ?? []).map {
        ["value": $0, "display_value": format($0)] as Fields
      }
      XCTAssertLessThanOrEqual(options.count, 16)
      return [
        "parameters": [
          ["name": key, "parameter": key, "display_value": state[key]!, "display_values": options]
            as Fields
        ]
      ]
    default:
      XCTFail(tool)
      return [:]
    }
  }

  func testDistinctPitchesAndClipBoundaries() throws {
    var muted = note(70)
    muted["muted"] = true
    let notes = [note(60), note(60), note(64, 0.999999), muted, note(65, 1.5)]
    XCTAssertEqual(try ChordTarget.peak(notes, to: 1.5), 1)
    XCTAssertEqual(try ChordTarget.peak(notes), 2)
    XCTAssertEqual(try ChordTarget.peak(notes, from: 3), 0)
  }

  func testInsertRechecksAndDoesNotLower() async throws {
    let item = Segment(
      name: "Lead", revision: "r", plugin: "Sylenth1", id: "abc", absolutePath: nil, startFrame: 0,
      endFrame: 10)
    let result = try await PresetInsert.load(item, autoChord: true, call: call)
    XCTAssertTrue(result.contains("自動調整済み・Poly 5・Glide OFF"), result)
    XCTAssertEqual(writes, ["mono legato", "polyphony", "porta time"])
    state["polyphony"] = "8"
    let again = await target.adjust(call: call)
    XCTAssertTrue(again.contains("コード対応済み"))
    XCTAssertEqual(writes.count, 3)
  }

  func testSingleAndIncompleteDataDoNotWrite() async {
    pitches = [60, 60]
    let status = await target.adjust(call: call)
    XCTAssertTrue(status.contains("単音"))
    truncate = true
    pitches = [60, 64]
    let warning = await target.adjust(call: call)
    XCTAssertTrue(warning.contains("⚠"))
    XCTAssertTrue(writes.isEmpty)
  }

  func testStopOnReplacement() async {
    changed = true
    let warning = await target.adjust(call: call)
    XCTAssertTrue(warning.contains("中断"))
    XCTAssertEqual(writes.count, 1)
  }

  func testUnconfirmedWrite() async {
    ignore = true
    let warning = await target.adjust(call: call)
    XCTAssertTrue(warning.contains("確認できません"))
  }

  func testVendorChoicesAndDisabledParts() {
    func control(_ display: String, _ next: String) -> VoiceProbe.Parameter {
      .init(path: "x", display: display, options: [["value": 0.2, "display_value": next]])
    }
    func plan(_ plugin: String, _ params: [String: VoiceProbe.Parameter]) -> [String] {
      ChordControl.plan(plugin, params, 5).map(\.key)
    }
    XCTAssertEqual(
      plan("Spire", ["mode": control("mono_1", "poly_1"), "poly": control("2", "8")]),
      ["mode", "poly"])
    XCTAssertEqual(
      plan("Hive", ["mode": control("duo", "poly"), "voices": control("8", "16")]), ["mode"])
    XCTAssertEqual(
      plan(
        "Serum 2", ["mono toggle": control("On", "Off"), "porta time": control("25 ms", "0.0 ms")]),
      ["mono toggle", "porta time"])
    XCTAssertEqual(
      plan(
        "Xpand!2",
        ["part a on": control("Off", "On"), "part a voice mode": control("Mono", "Poly")]), [])
    XCTAssertEqual(plan("KORG M1", [:]), [])
    XCTAssertEqual(
      plan("ZENOLOGY", ["solo sw": control("1", "0"), "tone common level": control("0", "127")]), []
    )
    XCTAssertEqual(
      plan(
        "VPS Avenger",
        ["pitch1 porta.mode": control("LEGATO", "OFF"), "pitch1 porta.time": control("10", "0")]),
      ["pitch1 porta.mode"])
    XCTAssertEqual(
      plan("Sylenth1", ["polyphony": control("3", "4"), "mono legato": control("On", "?")]), [])
  }
}
