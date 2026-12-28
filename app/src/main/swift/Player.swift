import SwiftUI

struct PlayerScreen: View {
    enum Side { case cover, words, queue }

    let music: Music
    @Environment(\.dismiss) private var dismiss
    @State private var side = Side.cover

    var body: some View {
        ZStack {
            Backdrop(music: music)
                .ignoresSafeArea()
            if let track = music.now {
                VStack(spacing: 0) {
                    Capsule().fill(.white.opacity(0.4)).frame(width: 60, height: 5).padding(.vertical, 10)
                    if side == .cover {
                        BigCover(music: music, track: track)
                    } else {
                        SmallHead(music: music, track: track) { turn(to: .cover) }
                        if side == .words { WordsView(music: music) } else { QueueView(music: music) }
                    }
                    Controls(music: music, track: track, side: side) { turn(to: $0) }
                }
            }
        }
        .foregroundStyle(.white)
        .tint(.white)
        .preferredColorScheme(.dark)
    }

    private func turn(to new: Side) {
        withAnimation(.spring(response: 0.45, dampingFraction: 0.85)) { side = side == new ? .cover : new }
    }
}

/// The cover, large, soft and slowly turning.
struct Backdrop: View {
    let music: Music

    var body: some View {
        ZStack {
            Color(hex: music.deep)
            if let track = music.now {
                GeometryReader { space in
                    let wide = max(space.size.width, space.size.height)
                    TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !music.isPlaying)) { context in
                        let turn = context.date.timeIntervalSinceReferenceDate * 9
                        ZStack {
                            leaf(track, wide * 1.3, turn, 0, 0)
                            leaf(track, wide * 0.7, -turn * 1.4, space.size.width * 0.35, -space.size.height * 0.28)
                            leaf(track, wide * 0.6, turn * 1.8 + 120, -space.size.width * 0.35, space.size.height * 0.3)
                        }
                        .frame(width: space.size.width, height: space.size.height)
                        .blur(radius: 48)
                        .saturation(1.5)
                    }
                }
            }
            LinearGradient(colors: [.black.opacity(0.15), .black.opacity(0.5)], startPoint: .top, endPoint: .bottom)
        }
        .clipped()
    }

    private func leaf(_ track: Track, _ side: Double, _ turn: Double, _ x: Double, _ y: Double) -> some View {
        AsyncImage(url: track.id)
            .frame(width: side, height: side)
            .clipShape(Circle())
            .rotationEffect(.degrees(turn))
            .offset(x: x, y: y)
    }
}

struct BigCover: View {
    let music: Music
    let track: Track

    var body: some View {
        GeometryReader { space in
            let side = min(space.size.width - 48, space.size.height - 20)
            VStack {
                Spacer()
                Cover(track: track, size: side, radius: 14)
                    .shadow(color: .black.opacity(0.4), radius: 24, y: 14)
                    .scaleEffect(music.isPlaying ? 1 : 0.8)
                    .animation(.spring(response: 0.5, dampingFraction: 0.65), value: music.isPlaying)
                Spacer()
            }
            .frame(maxWidth: .infinity)
        }
    }
}

struct SmallHead: View {
    let music: Music
    let track: Track
    let open: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Cover(track: track, size: 60, radius: 9)
            VStack(alignment: .leading, spacing: 1) {
                Text(track.title).font(.headline)
                Text(track.artist).font(.subheadline).foregroundStyle(.white.opacity(0.6))
            }
            .lineLimit(1)
            Spacer()
            LikeButton(music: music, track: track)
        }
        .padding(.horizontal, 24)
        .padding(.top, 8)
        .onTapGesture { open() }
    }
}

struct LikeButton: View {
    let music: Music
    let track: Track

    var body: some View {
        Button { music.like(track) } label: {
            Image(systemName: music.likes(track) ? "heart.fill" : "heart")
                .font(.system(size: 16, weight: .semibold))
                .frame(width: 34, height: 34)
                .background(.white.opacity(0.16), in: Circle())
        }
        .buttonStyle(Sinking())
        .accessibilityLabel(music.say("Любимое", "Favourite", "Улюблене", "Favorit", "Ulubione"))
    }
}

/// The words of the song: the line which is sung stands bright a little above the middle.
struct WordsView: View {
    let music: Music

    private var current: Int {
        music.lines.lastIndex { $0.start <= music.position + 0.15 } ?? -1
    }

    var body: some View {
        let now = current
        return ScrollViewReader { reader in
            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    if music.lines.isEmpty {
                        Text(music.say("Текста пока нет", "No lyrics yet", "Тексту поки немає", "Noch kein Text", "Nie ma jeszcze tekstu")).font(.title2.bold()).opacity(0.5)
                    }
                    ForEach(music.lines) { line in
                        WordLine(line: line, state: line.id - now) { music.seek(to: line.start) }
                            .id(line.id)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 26)
                .padding(.vertical, 60)
            }
            .onAppear { reader.scrollTo(now, anchor: .center) }
            .onChange(of: now) { reader.scrollTo(now, anchor: .center) }
        }
    }
}

struct WordLine: View {
    let line: Line
    /// 0 is the line which is sung, below zero are those before it.
    let state: Int
    let tap: () -> Void

    var body: some View {
        Text(line.text.isEmpty ? "♪" : line.text)
            .font(.system(size: 28, weight: .bold))
            .opacity(state == 0 ? 1 : state < 0 ? 0.25 : 0.4)
            .animation(.easeInOut(duration: 0.4), value: state)
            .onTapGesture { tap() }
    }
}

struct QueueView: View {
    let music: Music

    var body: some View {
        List {
            Section(music.say("Далее", "Up next", "Далі", "Als Nächstes", "Następnie")) {
                ForEach(music.queue) { track in
                    Button { music.play(track, from: music.queue) } label: {
                        HStack(spacing: 12) {
                            Cover(track: track, size: 42, radius: 6)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(track.title)
                                Text(track.artist).font(.footnote).foregroundStyle(.white.opacity(0.6))
                            }
                            .lineLimit(1)
                            Spacer()
                            if track.id == music.now?.id { Image(systemName: "waveform") }
                        }
                    }
                    .listRowBackground(.clear)
                }
                .onDelete { places in if let i = places.first { music.leaveQueue(at: i) } }
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
    }
}

struct Controls: View {
    let music: Music
    let track: Track
    let side: PlayerScreen.Side
    let turn: (PlayerScreen.Side) -> Void
    @State private var held: Double?

    var body: some View {
        VStack(spacing: 0) {
            if side == .cover {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).font(.title2.bold())
                        Text(track.artist).font(.title3).foregroundStyle(.white.opacity(0.65))
                        if !music.formats.isEmpty {
                            Text(music.formats.prefix(2).joined(separator: " · "))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.white.opacity(0.5))
                        }
                    }
                    .lineLimit(1)
                    Spacer()
                    LikeButton(music: music, track: track)
                }
                .padding(.bottom, 14)
            }
            TimeLine(music: music, held: $held)
            HStack {
                Spacer()
                Button { music.back() } label: { Image(systemName: "backward.fill").font(.system(size: 34)) }
                    .accessibilityLabel(music.say("Назад", "Back", "Назад", "Zurück", "Wstecz"))
                Spacer()
                Button { music.toggle() } label: { Image(systemName: music.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 50)) }
                    .accessibilityLabel(music.isPlaying ? music.say("Пауза", "Pause", "Пауза", "Pause", "Pauza") : music.say("Играть", "Play", "Грати", "Spielen", "Graj"))
                Spacer()
                Button { music.next() } label: { Image(systemName: "forward.fill").font(.system(size: 34)) }
                    .accessibilityLabel(music.say("Дальше", "Next", "Далі", "Weiter", "Dalej"))
                Spacer()
            }
            .buttonStyle(Sinking())
            .padding(.vertical, 18)
            HStack(spacing: 12) {
                Image(systemName: "speaker.fill").font(.footnote)
                Slider(value: Binding(get: { music.volume }, set: { music.volume = $0 }))
                    .accessibilityLabel(music.say("Громкость", "Volume", "Гучність", "Lautstärke", "Głośność"))
                Image(systemName: "speaker.wave.3.fill").font(.footnote)
            }
            .foregroundStyle(.white.opacity(0.6))
            HStack {
                SideButton(icon: "quote.bubble", name: music.say("Текст", "Lyrics", "Текст", "Liedtext", "Tekst"), on: side == .words) { turn(.words) }
                Spacer()
                SideButton(icon: music.repeats == 1 ? "repeat.1" : "repeat", name: music.say("Повтор", "Repeat", "Повтор", "Wiederholen", "Powtarzanie"), on: music.repeats != 0) { music.turnRepeat() }
                Spacer()
                SideButton(icon: "shuffle", name: music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), on: music.shuffles) { music.shuffles = !music.shuffles }
                Spacer()
                SideButton(icon: "list.bullet", name: music.say("Очередь", "Queue", "Черга", "Warteschlange", "Kolejka"), on: side == .queue) { turn(.queue) }
            }
            .padding(.horizontal, 20)
            .padding(.top, 14)
        }
        .padding(.horizontal, 28)
        .padding(.bottom, 10)
    }
}

/// Where the song is. While the finger holds it, the music goes on; it jumps when the finger lets go.
struct TimeLine: View {
    let music: Music
    @Binding var held: Double?

    var body: some View {
        let at = held ?? music.position
        return VStack(spacing: 2) {
            Slider(value: Binding(get: { held ?? music.position }, set: { held = $0 }), in: 0...max(1, music.length)) { holds in
                if !holds, let to = held {
                    music.seek(to: to)
                    held = nil
                }
            }
            .accessibilityLabel(music.say("Место в песне", "Position", "Місце в пісні", "Position", "Pozycja"))
            HStack {
                Text(clock(at))
                Spacer()
                Text("-" + clock(music.length - at))
            }
            .font(.caption)
            .monospacedDigit()
            .foregroundStyle(.white.opacity(0.6))
        }
    }
}

struct SideButton: View {
    let icon: String
    let name: String
    let on: Bool
    let tap: () -> Void

    var body: some View {
        Button { tap() } label: {
            Image(systemName: icon)
                .font(.system(size: 19))
                .foregroundStyle(on ? .black : .white.opacity(0.75))
                .frame(width: 44, height: 36)
                .background(on ? .white : .clear, in: Capsule())
        }
        .buttonStyle(Sinking())
        .accessibilityLabel(name)
    }
}
