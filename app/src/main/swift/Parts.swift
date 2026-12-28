// What several screens are made of.
import SwiftUI

struct Cover: View {
    let track: Track?
    let size: Double
    var radius: Double = 8

    var body: some View {
        AsyncImage(url: track?.id)
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: radius))
            .overlay { RoundedRectangle(cornerRadius: radius).strokeBorder(.primary.opacity(0.08), lineWidth: 0.5) }
    }
}

/// The cover of a playlist: four of its songs, or the first one alone.
struct Mosaic: View {
    let tracks: [Track]
    let size: Double
    var radius: Double = 8

    var body: some View {
        let four = Array(tracks.prefix(4))
        return Group {
            if four.count < 4 { Cover(track: four.first, size: size, radius: radius) } else {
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
                    Capsule().fill(color).frame(width: 2.5, height: tall(i, context.date.timeIntervalSinceReferenceDate))
                }
            }
            .frame(height: height, alignment: .bottom)
        }
    }

    private func tall(_ i: Int, _ t: Double) -> Double {
        if !on { return 4 }
        let a = sin(t * (5.1 + Double(i) * 1.3) + Double(i) * 1.9)
        let b = sin(t * (8.7 - Double(i) * 0.9) + Double(i))
        return height * (0.55 + 0.27 * a + 0.18 * b)
    }
}

/// What can be done with a song; the same behind its three dots and under a long press.
struct TrackMenu: View {
    let music: Music
    let track: Track
    /// The playlist it stands in.
    var home: Shelf?
    var walks = true
    @EnvironmentObject private var desk: Desk

    var body: some View {
        Button(music.say("Играть следующей", "Play next", "Грати наступною", "Als Nächstes", "Odtwórz następnie"), systemImage: "text.insert") { music.playNext(track) }
        Button(music.likes(track) ? music.say("Убрать из любимых", "Remove from favourites", "Прибрати з улюблених", "Aus Favoriten", "Usuń z ulubionych") : music.say("В любимые", "Add to favourites", "До улюблених", "Zu Favoriten", "Do ulubionych"),
               systemImage: music.likes(track) ? "heart.fill" : "heart") { music.like(track) }
        Menu {
            Button(music.say("Новый плейлист…", "New playlist…", "Новий плейлист…", "Neue Playlist…", "Nowa playlista…"), systemImage: "plus") { desk.ask(for: track) }
            ForEach(music.playlists) { list in
                Button(list.title, systemImage: "music.note.list") { music.add(track, to: list) }
            }
        } label: { Label(music.say("В плейлист", "Add to playlist", "До плейлиста", "Zu Playlist", "Do playlisty"), systemImage: "text.badge.plus") }
        if walks, let by = music.artists.first(where: { $0.title.lowercased() == leader(track.artist).lowercased() }) {
            NavigationLink { ArtistScreen(music: music, artist: by) } label: { Label(music.say("К артисту", "Go to artist", "До артиста", "Zum Künstler", "Do wykonawcy"), systemImage: "music.mic") }
        }
        if walks, let on = music.albums.first(where: { $0.title.lowercased() == track.album.lowercased() }) {
            NavigationLink { ShelfScreen(music: music, shelf: on, kind: .album) } label: { Label(music.say("К альбому", "Go to album", "До альбому", "Zum Album", "Do albumu"), systemImage: "opticaldisc") }
        }
        if let list = home {
            Button(music.say("Убрать из плейлиста", "Remove from playlist", "Прибрати з плейлиста", "Aus Playlist entfernen", "Usuń z playlisty"), systemImage: "trash", role: .destructive) { music.remove(track, from: list) }
        }
    }
}

/// A song in a list: a tap plays it, the dots or a long press show what else can be done.
struct TrackRow: View {
    let music: Music
    let track: Track
    let list: [Track]
    /// In an album stands its number instead of the cover.
    var number: Int?
    var home: Shelf?

    var body: some View {
        let on = music.now?.id == track.id
        return HStack(spacing: 6) {
            Button { music.play(track, from: list) } label: {
                HStack(spacing: 12) {
                    if let n = number {
                        ZStack {
                            if on { Dancing(on: music.isPlaying, height: 14, color: .accentColor) } else { Text("\(n)").foregroundStyle(.secondary).monospacedDigit() }
                        }
                        .frame(width: 26, height: 40)
                    } else {
                        Cover(track: track, size: 48, radius: 7)
                            .overlay {
                                if on {
                                    ZStack {
                                        RoundedRectangle(cornerRadius: 7).fill(.black.opacity(0.45))
                                        Dancing(on: music.isPlaying)
                                    }
                                }
                            }
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).foregroundStyle(on ? .tint : .primary)
                        Text(number == nil ? "\(track.artist) · \(clock(track.seconds))" : clock(track.seconds)).font(.system(size: 14)).foregroundStyle(.secondary)
                    }
                    .lineLimit(1)
                    Spacer()
                    if music.likes(track) { Image(systemName: "heart.fill").font(.system(size: 11)).foregroundStyle(.tint) }
                }
            }
            Menu { TrackMenu(music: music, track: track, home: home) } label: {
                Image(systemName: "ellipsis").font(.system(size: 17)).foregroundStyle(.secondary).frame(width: 34, height: 40)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(music.say("Ещё", "More", "Ще", "Mehr", "Więcej"))
        }
        .contextMenu { TrackMenu(music: music, track: track, home: home) }
    }
}

/// Stands where there is nothing yet.
struct Nothing: View {
    let icon: String
    let title: String
    let text: String

    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: icon).font(.system(size: 46)).foregroundStyle(.tertiary).padding(.bottom, 6)
            Text(title).font(.title3.bold())
            Text(text).font(.subheadline).foregroundStyle(.secondary)
        }
        .multilineTextAlignment(.center)
        .padding(.horizontal, 36)
        .padding(.vertical, 90)
        .frame(maxWidth: .infinity)
    }
}

struct PlayButtons: View {
    let music: Music
    let tracks: [Track]

    var body: some View {
        HStack(spacing: 12) {
            Button { music.start(tracks) } label: { Label(music.say("Слушать", "Play", "Слухати", "Spielen", "Odtwórz"), systemImage: "play.fill").frame(maxWidth: .infinity) }
            Button { music.start(tracks, mixed: true) } label: { Label(music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), systemImage: "shuffle").frame(maxWidth: .infinity) }
        }
        .buttonStyle(.bordered)
        .font(.system(size: 16, weight: .semibold))
        .lineLimit(1)
    }
}
