import XCTest

@testable import Companion

final class VoicingTests: XCTestCase {
  func testMonoOverridesPolyphonyAndGlideIsIndependent() {
    let syl = Voicing.read(
      "Sylenth1", ["Mono Legato": "On", "Polyphony": "8", "Porta Time": "0.000"])
    XCTAssertEqual(syl.label, "Mono")
    XCTAssertEqual(syl.voices, 1)
    XCTAssertEqual(syl.glide, false)
    let spire = Voicing.read(
      "Spire", ["mode": "poly_1", "poly": "4", "glide": "30", "lfo1_mono": "on"])
    XCTAssertEqual(spire.label, "Poly 4 ↗")
    XCTAssertTrue(spire.assessment(required: 5).contains("不足"))
    XCTAssertFalse(spire.assessment(required: 4).contains("不足"))
    XCTAssertEqual(Voicing.read("Spire", ["mode": "mono_2", "poly": "16"]).mode, .mono)
    XCTAssertEqual(Voicing.read("Spire", ["mode": "poly_2", "poly": "1"]).mode, .mono)
  }

  func testSerumAndHive() {
    let serum = Voicing.read(
      "Serum 2", ["Mono Toggle": "Off", "Legato": "On", "Porta Time": "0.0 ms"])
    XCTAssertEqual(serum.mode, .poly)
    XCTAssertNil(serum.voices)
    XCTAssertEqual(serum.glide, false)
    XCTAssertEqual(Voicing.read("Serum 2", ["Porta Time": "0,50 s"]).glide, true)
    XCTAssertEqual(Voicing.read("Hive", ["Mode": "duo", "Voices": "16"]).voices, 2)
    XCTAssertEqual(Voicing.read("Hive", ["Mode": "legato", "Glide": "0"]).mode, .mono)
    XCTAssertEqual(Voicing.read("Hive", ["Mode": "poly", "Voices": "8"]).label, "Poly 8")
  }

  func testZenActiveBank() {
    let zen = Voicing.read(
      "ZENOLOGY", ["Mono/Poly": "Poly", "Portamento SW": "Off", "Portamento Time": "60"])
    XCTAssertEqual(zen.mode, .poly)
    XCTAssertEqual(zen.glide, false)
    XCTAssertEqual(
      Voicing.read("ZENOLOGY", ["SOLO SW": "0", "PORTAMENTO TIME": "0"]).mode, .unknown)
    XCTAssertEqual(
      Voicing.read(
        "ZENOLOGY", ["Mono/Poly": "Mono", "Portamento SW": "On", "Portamento Time": "20"]
      ).label, "Mono ↗")
  }

  func testPartLimits() {
    var p = [
      "Part A On": "On", "Part A Voice Mode": "Poly", "Part A Polyphony": "8",
      "Part B On": "Off", "Part B Voice Mode": "Mono", "Part C On": "On",
      "Part C Voice Mode": "Poly", "Part C Polyphony": "4", "Part D On": "Off",
    ]
    XCTAssertEqual(Voicing.read("Xpand!2", p).label, "Poly 4")
    p["Part B On"] = "On"
    XCTAssertEqual(Voicing.read("Xpand!2", p).mode, .mixed)
    p.removeValue(forKey: "Part B On")
    XCTAssertEqual(Voicing.read("Xpand!2", p).mode, .unknown)
    XCTAssertEqual(Voicing.read("KORG M1", ["Voice Assign": "Poly"]).mode, .poly)
    XCTAssertEqual(
      Voicing.read("KORG M1", ["Timbre 1 Voice Assign": "Mono", "Timbre 2 Voice Assign": "Poly"])
        .mode, .mixed)
    XCTAssertEqual(Voicing.read("KORG M1", ["TRACK1 SOLO": "On"]).mode, .unknown)
  }

  func testAvengerAndUnknowns() {
    var settings = Dictionary(
      uniqueKeysWithValues: (1...8).map { ("PITCH\($0) Porta.Mode", "OFF") })
    XCTAssertEqual(Voicing.read("VPS Avenger", settings).glide, false)
    settings["PITCH3 Porta.Mode"] = "POLY LEGATO"
    settings["PITCH3 Porta.Time"] = "10.00"
    let voice = Voicing.read("VPS Avenger", settings)
    XCTAssertTrue(voice.glide == true)
    XCTAssertEqual(voice.mode, .unknown)
    for plugin in VoiceProbe.supported {
      let value = Voicing.read(plugin, [:])
      XCTAssertEqual(value.mode, .unknown, plugin)
      XCTAssertNil(value.glide, plugin)
      XCTAssertNil(value.voices, plugin)
    }
  }

  func testLiveUsesReadOnlyDisplayStrings() async throws {
    let params = ["Mono Legato": "Off", "Polyphony": "3", "Porta Time": "0", "OSC Voices": "8"]
    let (_, result) = try await VoiceProbe.current { tool, args in
      XCTAssertNil(args["value"])
      switch tool {
      case "project_snapshot":
        return ["project_name": "Demo", "selected_track": ["name": "Keys", "index": 2]]
      case "get_track_details":
        return [
          "name": "Keys", "devices": [["type": "instrument", "name": "Sylenth1", "index": 0]],
        ]
      case "plugin_parameters":
        if let k = args["parameter"] as? String {
          XCTAssertNotEqual(k, "OSC Voices")
          return ["parameters": [["name": k, "display_value": params[k]!]]]
        }
        return [
          "parameters": params.keys.map {
            ["name": $0, "parameter": $0, "value": 0.1875] as Fields
          }
        ]
      default:
        XCTFail(tool)
        return [:]
      }
    }
    XCTAssertEqual(result.label, "Poly 3")
  }
}
