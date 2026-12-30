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
                GeometryReader { space in
                    // On its side the phone has room beside the cover, not under it.
                    if space.size.width > space.size.height * 1.2 { wide(track) } else { tall(track) }
                }
            }
        }
        .foregroundStyle(.white)
        .tint(.white)
        .preferredColorScheme(.dark)
    }

    private var handle: some View { Capsule().fill(.white.opacity(0.4)).frame(width: 60, height: 5).padding(.vertical, 10) }

    private func tall(_ track: Track) -> some View {
        VStack(spacing: 0) {
            handle
            if side == .cover {
                BigCover(music: music, track: track)
            } else {
                SmallHead(music: music, track: track) { turn(to: .cover) }
                if side == .words { WordsView(music: music) } else { QueueView(music: music) }
            }
            Controls(music: music, track: track, side: side) { turn(to: $0) }
        }
    }

    private func wide(_ track: Track) -> some View {
        VStack(spacing: 0) {
            handle
            HStack(spacing: 0) {
                VStack(spacing: 0) {
                    if side == .cover { BigCover(music: music, track: track) } else if side == .words { WordsView(music: music) } else { QueueView(music: music) }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                VStack(spacing: 0) {
                    Spacer()
                    if side != .cover { SmallHead(music: music, track: track) { turn(to: .cover) }.padding(.bottom, 14) }
                    Controls(music: music, track: track, side: side) { turn(to: $0) }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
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
            MoreButton(music: music, track: track)
        }
        .padding(.horizontal, 20)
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

struct MoreButton: View {
    let music: Music
    let track: Track

    var body: some View {
        Menu {
            TrackMenu(music: music, track: track, walks: false)
            Menu {
                ForEach([0.5, 0.75, 1, 1.25, 1.5, 2], id: \.self) { v in
                    Button(String(format: "%.2f×", v), systemImage: abs(music.speed - v) < 0.01 ? "checkmark" : "") { music.speed = v }
                }
            } label: { Label(music.say("Скорость", "Speed", "Швидкість", "Tempo", "Szybkość"), systemImage: "speedometer") }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 16, weight: .semibold))
                .frame(width: 34, height: 34)
                .background(.white.opacity(0.16), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(music.say("Ещё", "More", "Ще", "Mehr", "Więcej"))
    }
}

/// The words of the song run with it, each of them fills with light while it is sung. The engine draws them: src/main/swiftui/Lyrics.swift.
struct WordsView: View {
    let music: Music

    var body: some View {
        if music.words.contains(where: { $0.at > 0 }) {
            runningWords(music.words, Binding(get: { music.position }, set: { music.seek(to: $0) }), music.isPlaying, music.speed, music.length).id(music.now?.id ?? "")
        } else if music.words.isEmpty {
            VStack {
                Spacer()
                Nothing(icon: "quote.bubble", title: music.say("Текста пока нет", "No lyrics yet", "Тексту поки немає", "Noch kein Text", "Nie ma jeszcze tekstu"), text: music.say("Он появится сам, как только найдётся", "It will appear once it is found", "Він з'явиться сам, щойно знайдеться", "Er erscheint, sobald er gefunden ist", "Pojawi się, gdy tylko się znajdzie"))
                Spacer()
            }
        } else {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 12) {
                    ForEach(Array(music.words.enumerated()), id: \.offset) { _, line in Text(line.text).font(.system(size: 22, weight: .bold)) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 26)
                .padding(.vertical, 40)
            }
        }
    }
}

/// What comes after the song which plays, and how it goes on.
struct QueueView: View {
    let music: Music

    var body: some View {
        let first = (music.queue.firstIndex { $0.id == music.now?.id } ?? -1) + 1
        let next = Array(music.queue.dropFirst(first))
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                ModeButton(icon: "shuffle", name: music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), on: music.shuffles) { music.shuffles = !music.shuffles }
                ModeButton(icon: music.repeats == 1 ? "repeat.1" : "repeat", name: music.say("Повтор", "Repeat", "Повтор", "Wiederholen", "Powtarzanie"), on: music.repeats != 0) { music.turnRepeat() }
                ModeButton(icon: "infinity", name: music.say("Продолжать похожим", "Go on with similar songs", "Продовжувати схожим", "Ähnlich weiter", "Kontynuuj podobnymi"), on: music.goesOn) { music.goesOn = !music.goesOn }
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            HStack(alignment: .bottom) {
                Text(music.say("Далее", "Up next", "Далі", "Als Nächstes", "Następnie")).font(.headline)
                Spacer()
                if !next.isEmpty { Text(music.count(next.count)).font(.footnote).foregroundStyle(.white.opacity(0.55)) }
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            .padding(.bottom, 4)
            List {
                if next.isEmpty {
                    Text(music.goesOn ? music.say("Дальше пойдёт похожее", "Something similar comes next", "Далі піде схоже", "Danach kommt Ähnliches", "Dalej coś podobnego") : music.say("Это последняя песня", "This is the last song", "Це остання пісня", "Das ist der letzte Titel", "To ostatni utwór"))
                        .foregroundStyle(.white.opacity(0.6)).listRowBackground(.clear).listRowSeparator(.hidden)
                }
                ForEach(next) { track in
                    Button { music.play(track, from: music.queue) } label: {
                        HStack(spacing: 12) {
                            Cover(track: track, size: 46, radius: 7)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(track.title)
                                Text(track.artist).font(.footnote).foregroundStyle(.white.opacity(0.6))
                            }
                            .lineLimit(1)
                            Spacer()
                            Text(clock(track.seconds)).font(.footnote).monospacedDigit().foregroundStyle(.white.opacity(0.5))
                        }
                    }
                    .listRowBackground(.clear)
                    .listRowSeparator(.hidden)
                }
                .onDelete { places in if let i = places.first { music.leaveQueue(at: i + first) } }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
        }
    }
}

struct ModeButton: View {
    let icon: String
    let name: String
    let on: Bool
    let tap: () -> Void

    var body: some View {
        Button { tap() } label: {
            Image(systemName: icon)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(on ? .black.opacity(0.75) : .white)
                .frame(maxWidth: .infinity, minHeight: 38)
                .background(on ? .white.opacity(0.85) : .white.opacity(0.14), in: Capsule())
        }
        .buttonStyle(Sinking())
        .accessibilityLabel(name)
    }
}

struct Controls: View {
    let music: Music
    let track: Track
    let side: PlayerScreen.Side
    let turn: (PlayerScreen.Side) -> Void
    @State private var held: Double?
    @EnvironmentObject private var desk: Desk

    var body: some View {
        VStack(spacing: 0) {
            if side == .cover {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).font(.title2.bold())
                        Text(track.artist).font(.title3).foregroundStyle(.white.opacity(0.65))
                    }
                    .lineLimit(1)
                    Spacer()
                    LikeButton(music: music, track: track)
                    MoreButton(music: music, track: track)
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
                    .sliderThumbVisibility(.hidden)
                    .accessibilityLabel(music.say("Громкость", "Volume", "Гучність", "Lautstärke", "Głośność"))
                Image(systemName: "speaker.wave.3.fill").font(.footnote)
            }
            .foregroundStyle(.white.opacity(0.6))
            HStack {
                SideButton(icon: "quote.bubble", name: music.say("Текст", "Lyrics", "Текст", "Liedtext", "Tekst"), on: side == .words) { turn(.words) }
                Spacer()
                SideButton(icon: "moon.zzz.fill", name: music.say("Таймер сна", "Sleep timer", "Таймер сну", "Schlaftimer", "Wyłącznik"), on: music.sleepLeft != nil) { desk.sleeps = true }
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
            .sliderThumbVisibility(.hidden)
            .accessibilityLabel(music.say("Место в песне", "Position", "Місце в пісні", "Position", "Pozycja"))
            HStack {
                Text(clock(at)).frame(width: 60, alignment: .leading)
                Spacer()
                if let best = music.formats.first {
                    HStack(spacing: 4) {
                        Image(systemName: "waveform").font(.system(size: 11))
                        Text(best).font(.system(size: 11, weight: .semibold))
                    }
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 5))
                    Spacer()
                }
                Text("-" + clock(music.length - at)).frame(width: 60, alignment: .trailing)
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
        Button { tap() } label: { SideFace(icon: icon, on: on) }
            .buttonStyle(Sinking())
            .accessibilityLabel(name)
    }
}

struct SideFace: View {
    let icon: String
    let on: Bool

    var body: some View {
        Image(systemName: icon)
            .font(.system(size: 20))
            .foregroundStyle(on ? .black.opacity(0.75) : .white.opacity(0.75))
            .frame(width: 50, height: 36)
            .background(on ? .white.opacity(0.85) : .clear, in: Capsule())
    }
}
