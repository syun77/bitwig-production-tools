import SwiftUI

struct RatingStars: View {
  let rating: Rating
  let feedback: RatingFeedback?
  let color: Color

  var body: some View {
    HStack(spacing: 0) {
      ForEach(0..<rating.stars, id: \.self) { i in
        Text("★").foregroundStyle(color)
          .modifier(RatingGlow(start: feedback?.stars[i], color: color, expand: true))
      }
    }
    .fixedSize()
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(rating.starSymbols)
  }
}

struct RatingGlow: ViewModifier {
  let start: Date?
  let color: Color
  var expand = false
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  // A finite schedule keeps the panel idle between rating changes.
  func body(content: Content) -> some View {
    if let start {
      TimelineView(.explicit((0...30).map { start.addingTimeInterval(Double($0) / 60) })) { tick in
        let strength = Self.strength(elapsed: tick.date.timeIntervalSince(start))
        content
          .scaleEffect(expand && !reduceMotion ? 1 + 0.65 * strength : 1)
          .brightness(0.28 * strength)
          .shadow(color: color.opacity(strength), radius: 3)
          .shadow(color: color.opacity(strength * 0.9), radius: 8)
      }.id(start)
    } else {
      content
    }
  }

  static func strength(elapsed: TimeInterval) -> Double {
    guard elapsed >= 0, elapsed < 0.5 else { return 0 }
    if elapsed < 0.08 { return elapsed / 0.08 }
    let remaining = (0.5 - elapsed) / 0.42
    return remaining * remaining
  }
}
