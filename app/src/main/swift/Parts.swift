// What several places are made of.
import SwiftUI

struct Cover: View {
    let song: Song?
    let size: Double
    var radius: Double = 8

    var body: some View {
        AsyncImage(url: song?.id)
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: radius))
            .overlay { RoundedRectangle(cornerRadius: radius).strokeBorder(.primary.opacity(0.08), lineWidth: 0.5) }
    }
}

/// The cover of many songs: four of them, or the first one alone.
struct Mosaic: View {
    let songs: [Song]
    let size: Double
    var radius: Double = 8

    var body: some View {
        let four = Array(songs.prefix(4))
        return Group {
            if four.count < 4 { Cover(song: four.first, size: size, radius: radius) } else {
                VStack(spacing: 0) {
                    ForEach(0..<2) { y in
                        HStack(spacing: 0) {
                            ForEach(0..<2) { x in AsyncImage(url: four[y * 2 + x].id).frame(width: size / 2, height: size / 2).clipped() }
                        }
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: radius))
            }
        }
    }
}

/// Gives way a little under the finger.
struct Sinking: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.6), value: configuration.isPressed)
    }
}

/// Four bars which dance while the song plays.
struct Dancing: View {
    let on: Bool
    var height: Double = 16
    var color: Color = .white

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 15, paused: !on)) { context in
            HStack(alignment: .bottom, spacing: 2) {
                ForEach(0..<4) { i in
                    Capsule().fill(color).frame(width: height / 6.4, height: tall(i, context.date.timeIntervalSinceReferenceDate))
                }
            }
            .frame(height: height, alignment: .bottom)
        }
    }

    private func tall(_ i: Int, _ t: Double) -> Double {
        if !on { return height / 4 }
        let a = sin(t * (5.1 + Double(i) * 1.3) + Double(i) * 1.9)
        let b = sin(t * (8.7 - Double(i) * 0.9) + Double(i))
        return height * (0.55 + 0.27 * a + 0.18 * b)
    }
}
