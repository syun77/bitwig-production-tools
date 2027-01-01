import AVFoundation

struct Peaks {
  let values: [(Float, Float)]
  let amplitude: Double
  static func read(_ file: AVAudioFile, frames: Int, resolution: Int) throws -> Peaks {
    guard frames > 0, frames < Int.max / resolution else { throw CocoaError(.fileReadCorruptFile) }
    let columns = min(resolution, frames)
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
