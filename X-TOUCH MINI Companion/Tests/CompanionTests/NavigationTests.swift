import XCTest
@testable import Companion

final class NavigationTests: XCTestCase {
  func testBeatGrid() {
    let grid = BeatGrid(position: 264.75)
    XCTAssertEqual(grid.start, 256)
    XCTAssertEqual(grid.beat(at: 80, width: 320), 264)
    XCTAssertEqual(grid.beat(at: 319, width: 320), 287)
    XCTAssertEqual(grid.beat(at: 320, width: 320), 287)
    XCTAssertEqual(BeatGrid(position: 288).start, 288)
  }

  func testWheelModifiersAndZoom() {
    XCTAssertEqual(TimelineAction(flags: []), .zoom)
    XCTAssertEqual(TimelineAction(flags: .shift), .pan)
    XCTAssertEqual(TimelineAction(flags: .option), .seek)
    var grid = BeatGrid(position: 264)
    XCTAssertNil(grid.wheel(.zoom, steps: 1, fraction: 0.25, position: 264, time: 0))
    XCTAssertEqual(grid.count, 16)
    XCTAssertEqual(grid.beat(at: 80, width: 320), 264)
    for _ in 0..<10 { XCTAssertNil(grid.wheel(.zoom, steps: 1, fraction: 0, position: 264, time: 0)) }
    XCTAssertEqual(grid.count, 4)
    for _ in 0..<10 { XCTAssertNil(grid.wheel(.zoom, steps: -1, fraction: 0, position: 264, time: 0)) }
    XCTAssertEqual(grid.count, 256)
  }

  func testPanStaysDetachedUntilSeek() {
    var grid = BeatGrid(position: 264)
    XCTAssertNil(grid.wheel(.pan, steps: -1, fraction: 0, position: 264, time: 0))
    grid.update(position: 323)
    XCTAssertEqual(grid.start, 257)
    XCTAssertFalse(grid.following)
    XCTAssertEqual(grid.wheel(.seek, steps: -1, fraction: 0, position: 323.5, time: 1), 324)
    XCTAssertTrue(grid.following)
    XCTAssertEqual(grid.start, 308)
    XCTAssertEqual(grid.wheel(.seek, steps: -1, fraction: 0, position: 323.5, time: 1.02), 325)
    grid.update(position: 325)
    grid.update(position: 326)
    XCTAssertEqual(grid.start, 310)
    XCTAssertEqual(grid.wheel(.seek, steps: 1, fraction: 0, position: 326.5, time: 2), 326)
    XCTAssertEqual(grid.wheel(.seek, steps: 1, fraction: 0, position: 0, time: 3), 0)
    XCTAssertEqual(grid.start, 0)
  }

  func testTimelineMode() {
    let model = CueNavigation()
    var changes: [Bool] = []
    model.onModeChange = { changes.append($0) }
    let state = CueSnapshot(timeline: true, tempo: 143000, previousTempo: nil,
                            revision: 1, selected: nil, markers: [])
    model.receive(state)
    model.receive(state)
    model.receive(nil)
    XCTAssertEqual(changes, [true, false])
  }

  func testNamesAndFraming() throws {
    let packet = Data(#"@6,{"timeline":false,"tempo":143000,"revision":2,"selected":1,"markers":[{"id":1,"name":"A,@\u66f2\n","position":12.5,"exists":true}]}"#.utf8)
    let snapshot = try XCTUnwrap(CueSnapshot.parse(Data([0,0,0,99]) + packet))
    XCTAssertEqual(snapshot.markers.first?.name, "A,@曲\n")
    XCTAssertEqual(snapshot.markers.first?.position, 12.5)
    XCTAssertEqual(snapshot.selected, 1)
    XCTAssertNil(CueSnapshot.parse(packet.dropLast()))
  }

  func testEmptyAndInvalid() {
    func parse(_ selection: String) -> CueSnapshot? {
      CueSnapshot.parse(Data("@6,{\"timeline\":false,\"tempo\":143000,\"revision\":1,\"selected\":\(selection),\"markers\":[]}".utf8))
    }
    XCTAssertNotNil(parse("null"))
    XCTAssertNil(parse("0"))
    XCTAssertNil(CueSnapshot.parse(Data("@4".utf8)))
  }

  func testSwapAndExternalChanges() {
    let model = CueNavigation()
    func update(_ tempo: Int, previous: Int? = nil) {
      model.receive(CueSnapshot(timeline: false, tempo: tempo, previousTempo: previous, revision: 1, selected: nil, markers: []))
    }
    update(143000)
    model.input = "80"
    XCTAssertEqual(model.beginSwap(), 80000)
    XCTAssertNil(model.beginSwap())
    update(143000)
    XCTAssertTrue(model.pending)
    update(80000, previous: 143000)
    XCTAssertEqual(model.input, "143")
    XCTAssertEqual(model.beginSwap(), 143000)
    update(143000, previous: 80000)
    XCTAssertEqual(model.input, "80")
    update(123456)
    XCTAssertEqual(model.input, "80")
    XCTAssertEqual(model.beginSwap(), 80000)
    update(123456, previous: 0)
    XCTAssertTrue(model.failed)
    XCTAssertEqual(model.input, "80")
    model.input = "124,125"
    XCTAssertEqual(model.beginSwap(), 124125)
    model.receive(nil)
    XCTAssertFalse(model.pending)
    XCTAssertNil(model.beginSwap())
  }

  func testTempoValidation() {
    let model = CueNavigation()
    for value in ["", "19.999", "999.001", "NaN", "1e2", "80.1234", "-80"] {
      model.input = value
      XCTAssertNil(model.target)
    }
    for bpm in [20000, 999000, 80456] {
      model.input = CueNavigation.display(bpm)
      XCTAssertEqual(model.target, bpm)
    }
  }
}
