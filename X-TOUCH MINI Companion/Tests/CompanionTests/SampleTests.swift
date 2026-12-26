import AVFoundation
import XCTest

@testable import Companion

final class SampleTests: XCTestCase {
  func testOneShotDefault() async throws {
    var item = Segment(
      name: "V_RIOT_kick_01.wav", revision: nil, plugin: nil, id: nil, absolutePath: "/kick.wav",
      startFrame: 0, endFrame: 20)
    item.kind = "unknown"
    item.durationSeconds = 0.32
    XCTAssertTrue(item.prefersSampler)
    item.kind = "loop"
    XCTAssertFalse(item.prefersSampler)
    item.kind = "one_shot"
    XCTAssertTrue(item.prefersSampler)
    var rows: [Fields] = []
    var insertions = 0
    let call: MCPCall = { name, args in
      switch name {
      case "sample_targets":
        return ["project_name": "Test", "track_name": "Inst 5", "targets": rows]
      case "project_snapshot":
        return [
          "project_name": "Test", "audio_engine_active": true,
          "selected_track": ["index": 4, "name": "Inst 5", "type": "instrument"],
        ]
      case "device_chain_list":
        return ["track_name": "Inst 5", "truncated": false, "devices": [Fields]()]
      case "utility_device":
        insertions += 1
        XCTAssertEqual(args["utility"] as? String, "sampler")
        rows = [
          [
            "device_index": 0, "device_name": "Sampler", "track_index": 4, "chain_id": "test",
            "target": "sampler",
          ]
        ]
        return ["requested": true]
      default:
        XCTFail(name)
        return [:]
      }
    }
    let target = try await SampleInsert.mainSampler(call, valid: { true })
    XCTAssertEqual(target?.target, "sampler")
    rows.append([
      "device_index": 1, "device_name": "Kit", "track_index": 4, "chain_id": "test",
      "target": "drum_pad", "note": 36,
    ])
    let main = try await SampleInsert.mainSampler(call, valid: { true })
    XCTAssertEqual(target, main)
    rows.removeFirst()
    let ambiguous = try await SampleInsert.mainSampler(call, valid: { true })
    XCTAssertNil(ambiguous)
    XCTAssertEqual(insertions, 1)
  }

  func testTimesAndSeek() {
    XCTAssertEqual(SampleTime.label(0.42), "420 ms")
    XCTAssertEqual(SampleTime.label(3.75), "3.75 s")
    XCTAssertEqual(SampleTime.label(72.5), "1:12.50")
    XCTAssertEqual(SampleTime.label(nil), "—")
    let range = PlaybackRange(frames: 1000, start: 20, length: 40)
    XCTAssertEqual(range.seeking(0.35).seek, 150)
    XCTAssertEqual(range.seeking(0.6).count, 400)
    XCTAssertTrue(range.seeking(0.1).outside)
    XCTAssertEqual(range.seeking(1).count, 1)
    XCTAssertEqual(PlaybackRange(frames: 1000, start: 95, length: 10).count, 50)
  }

  func testStereoPeaksAndStamp() throws {
    let url = FileManager.default.temporaryDirectory.appendingPathComponent(
      UUID().uuidString + ".wav")
    defer { try? FileManager.default.removeItem(at: url) }
    let format = AVAudioFormat(standardFormatWithSampleRate: 48000, channels: 2)!
    do {
      let wav = try AVAudioFile(forWriting: url, settings: format.settings)
      let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 4)!
      buffer.frameLength = 4
      for channel in 0..<2 { for i in 0..<4 { buffer.floatChannelData![channel][i] = 1 } }
      buffer.floatChannelData![0][1] = -0.4
      buffer.floatChannelData![1][1] = 0.6
      try wav.write(from: buffer)
    }
    var item = Segment(
      name: "tone", revision: nil, plugin: nil, id: nil, absolutePath: url.path, startFrame: 1,
      endFrame: 3)
    let values = try Peaks.read(url, item).values
    XCTAssertEqual(values.count, 2)
    XCTAssertEqual(values[0].0, -0.4, accuracy: 0.001)
    XCTAssertEqual(values[0].1, 0.6, accuracy: 0.001)
    XCTAssertNil(item.original)
    try FileManager.default.setAttributes(
      [.modificationDate: Date(timeIntervalSince1970: 1)], ofItemAtPath: url.path)
    item.sourceStamp = "\(try Data(contentsOf:url).count)/1970-01-01T00:00:01Z"
    XCTAssertEqual(item.original, url)
    try Data([0]).write(to: url)
    XCTAssertNil(item.original)
  }

  func testEmptyPadBecomesSamplerAndRejectsStaleSource() async throws {
    let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? FileManager.default.removeItem(at: url) }
    try Data([1]).write(to: url)
    try FileManager.default.setAttributes(
      [.modificationDate: Date(timeIntervalSince1970: 1)], ofItemAtPath: url.path)
    var item = Segment(
      name: "A", revision: nil, plugin: nil, id: nil, absolutePath: url.path, startFrame: 0,
      endFrame: 5)
    item.position = 3
    item.sourceStamp = "1/1970-01-01T00:00:01Z"
    var slot: Fields = [
      "target": "drum_pad", "track_index": 3, "device_index": 0, "device_name": "Kit", "note": 36,
      "chain_id": "abc",
    ]
    var actions = [Bool]()
    let call: MCPCall = { tool, args in
      if tool == "sample_targets" {
        return ["project_name": "Test", "track_name": "Kit", "targets": [slot]]
      }
      XCTAssertEqual(tool, "sample_load")
      XCTAssertEqual(args["position"] as? Int, 3)
      XCTAssertEqual(args["note"] as? Int, 36)
      XCTAssertEqual(args["track_index"] as? Int, 3)
      let dry = try XCTUnwrap(args["dry_run"] as? Bool)
      actions.append(dry)
      if dry { return ["status": "validated", "absolute_path": url.path] }
      slot["track_index"] = 5
      slot["target"] = "pad_sampler"
      slot["sampler_index"] = 0
      slot["sample_path"] = url.path
      slot["pad_id"] = "kit36"
      return ["status": "requested"]
    }
    let rows = try await SampleInsert.targets(call)
    let loaded = try await SampleInsert.load(item, url, rows[0], call, valid: { true })
    XCTAssertEqual(loaded.target, "pad_sampler")
    XCTAssertEqual(loaded.trackIndex, 5)
    XCTAssertEqual(AppliedItems.samples([item, item], targets: [loaded], fixed: nil), [item.key])
    XCTAssertEqual(AppliedItems.samples([item], targets: [loaded], fixed: loaded), [item.key])
    XCTAssertTrue(AppliedItems.samples([item], targets: [loaded], fixed: rows[0]).isEmpty)
    slot["sample_path"] = "/other.wav"
    do {
      _ = try await SampleInsert.load(item, url, loaded, call, valid: { true })
      XCTFail("Unexpected replacement")
    } catch is MCPFailure {}
    XCTAssertEqual(actions, [true, false])
  }
}
