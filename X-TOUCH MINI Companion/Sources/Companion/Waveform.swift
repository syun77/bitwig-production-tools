import AVFoundation
import SwiftUI

struct PlaybackRange {
  let frames: Int64
  var offset, count: Int64
  var seek: Int64 = 0
  var outside = false
  init(frames: Int64, start: Int, length: Int) {
    self.frames = frames
    offset = frames * Int64(start) / 100
    count = max(1, min(frames - offset, frames * Int64(length) / 100))
  }
  func seeking(_ fraction: Double?) -> Self {
    guard let fraction else { return self }
    let frame = min(frames - 1, Int64(min(1, max(0, fraction)) * Double(frames)))
    var range = self
    if frame >= offset && frame < offset + count {
      range.seek = frame - offset
    } else {
      range.outside = true
      range.offset = frame
      range.count = frames - frame
    }
    return range
  }
}

enum SampleTime {
  static func label(_ seconds: Double?, scale: Double? = nil, unit: Bool = true) -> String {
    guard let seconds, seconds.isFinite, seconds >= 0 else { return "—" }
    let size = scale ?? seconds
    if size < 1 { return String(format: "%.0f", seconds * 1000) + (unit ? " ms" : "") }
    if size < 60 { return String(format: "%.2f", seconds) + (unit ? " s" : "") }
    let total = (seconds * 100).rounded() / 100
    return String(format: "%d:%05.2f", Int(total / 60), total.truncatingRemainder(dividingBy: 60))
  }
}

struct Peaks {
  let values: [(Float, Float)]
  let amplitude: Double
  static func read(_ url: URL, _ item: Segment) throws -> Peaks {
    let file = try AVAudioFile(forReading: url)
    file.framePosition = item.startFrame
    let frames = Int(item.endFrame - item.startFrame)
    let columns = min(1440, frames)
    var peaks = Array(repeating: (Float.zero, Float.zero), count: columns)
    guard let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 8192),
      let data = buffer.floatChannelData
    else { throw CocoaError(.fileReadCorruptFile) }
    var base = 0
    while base < frames {
      try Task.checkCancellation()
      try file.read(into: buffer, frameCount: UInt32(min(frames - base, 8192)))
      guard buffer.frameLength > 0 else { throw CocoaError(.fileReadCorruptFile) }
      for channel in 0..<Int(file.processingFormat.channelCount) {
        for i in 0..<Int(buffer.frameLength) {
          let j = (base + i) * columns / frames
          let value = data[channel][i]
          peaks[j] = (min(peaks[j].0, value), max(peaks[j].1, value))
        }
      }
      base += Int(buffer.frameLength)
    }
    let peak = peaks.reduce(Float.zero) { max($0, abs($1.0), abs($1.1)) }
    return Peaks(values: peaks, amplitude: Double(max(0.00001, peak)))
  }
}

struct WaveMouse: NSViewRepresentable {
  let index: Int
  let item: Segment
  let review: Review
  func makeNSView(context: Context) -> Surface { Surface() }
  func updateNSView(_ view: Surface, context: Context) { view.input = self }
  final class Surface: NSView, NSDraggingSource {
    var input: WaveMouse?
    var pressed: (WaveMouse, NSEvent)?
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override func mouseDown(with event: NSEvent) {
      if let input { pressed = (input, event) }
    }
    override func mouseUp(with event: NSEvent) {
      defer { pressed = nil }
      guard let (source, down) = pressed else { return }
      let x = convert(down.locationInWindow, from: nil).x
      if source.index != source.review.index || x < 52 {
        source.review.select(source.index)
      } else {
        source.review.play(at: x / max(bounds.width, 1))
      }
    }
    override func mouseDragged(with event: NSEvent) {
      guard let (source, down) = pressed,
        hypot(
          event.locationInWindow.x - down.locationInWindow.x,
          event.locationInWindow.y - down.locationInWindow.y) >= 5
      else { return }
      pressed = nil
      guard let url = source.item.original else {
        source.review.checkOriginal(source.item)
        return
      }
      source.review.select(source.index, audition: false)
      let drag = NSDraggingItem(pasteboardWriter: url as NSURL)
      let text = NSAttributedString(
        string: "原音全体  " + url.lastPathComponent,
        attributes: [.font: NSFont.boldSystemFont(ofSize: 13), .foregroundColor: NSColor.white])
      let image = NSImage(size: NSSize(width: text.size().width + 20, height: 32), flipped: false) {
        rect in
        NSColor.darkGray.setFill()
        NSBezierPath(roundedRect: rect, xRadius: 6, yRadius: 6).fill()
        text.draw(at: NSPoint(x: 10, y: 8))
        return true
      }
      drag.setDraggingFrame(
        NSRect(origin: convert(event.locationInWindow, from: nil), size: image.size),
        contents: image)
      beginDraggingSession(with: [drag], event: event, source: self)
    }
    func draggingSession(
      _ session: NSDraggingSession, sourceOperationMaskFor context: NSDraggingContext
    ) -> NSDragOperation { .copy }
  }
}

struct RowWave: View {
  @ObservedObject var review: Review
  let item: Segment
  let index: Int
  let color: Color
  @State private var peaks: Peaks?

  var body: some View {
    let selected = review.index == index
    TimelineView(.animation(minimumInterval: 1 / 30, paused: !selected || !review.playing)) { _ in
      let range = review.displayedRange
      let position = selected ? range.offset + review.elapsedFrames : 0
      Canvas { context, size in
        let unit = size.width / Double(range.frames)
        if selected {
          let rect = CGRect(
            x: Double(range.offset) * unit, y: 0, width: Double(range.count) * unit,
            height: size.height)
          context.fill(Path(rect), with: .color(color.opacity(0.17)))
        }
        if let peaks {
          var path = Path()
          let mid = size.height / 2
          let scale = (mid - 1) / peaks.amplitude
          for (i, pair) in peaks.values.enumerated() {
            let x = Double(i) * size.width / Double(peaks.values.count)
            path.move(to: CGPoint(x: x, y: mid - Double(pair.1) * scale - 0.4))
            path.addLine(to: CGPoint(x: x, y: mid - Double(pair.0) * scale + 0.4))
          }
          context.stroke(path, with: .color(color.opacity(selected ? 0.48 : 0.28)), lineWidth: 1)
        }
        if selected {
          let x = min(size.width - 2, Double(position) * unit)
          context.fill(
            Path(CGRect(x: x, y: 0, width: 2, height: size.height)), with: .color(.white))
        }
      }
    }
    .clipShape(RoundedRectangle(cornerRadius: 6))
    .task {
      guard let manifest = review.manifest else { return }
      let file = manifest.deletingLastPathComponent().appendingPathComponent("audition.wav")
      let task = Task.detached(priority: .utility) { try Peaks.read(file, item) }
      await withTaskCancellationHandler {
        peaks = try? await task.value
      } onCancel: {
        task.cancel()
      }
    }
  }
}

struct SampleTiming: View {
  @ObservedObject var review: Review
  let item: Segment
  var body: some View {
    HStack(spacing: 12) {
      TimelineView(.animation(minimumInterval: 1 / 30, paused: !review.playing)) { _ in
        let range = review.displayedRange
        let duration = Double(range.count) / review.rate
        Text(
          SampleTime.label(Double(review.elapsedFrames) / review.rate, scale: duration, unit: false)
            + " / " + SampleTime.label(duration)
        )
        .monospacedDigit().foregroundStyle(.mint)
      }
      if item.truncated == true || (item.sourceStartS ?? 0) > 0 {
        let start = item.sourceStartS ?? 0
        Text(
          String(
            format: "抜粋 %.2f〜%.2f秒", start,
            start + Double(item.endFrame - item.startFrame) / review.rate))
      }
      Spacer()
      Text(item.prefersSampler ? "ONE SHOT" : (item.kind ?? "sample").uppercased()).font(
        .caption.bold())
      Text((item.bpm.map { String(format: "%g", $0) } ?? "—") + " BPM")
      Text("キー " + (item.musicalKey ?? "—"))

    }
  }
}
