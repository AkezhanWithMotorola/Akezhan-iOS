import SwiftUI

struct HomeScreen: View {
    let music: Music

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 30) {
                    RadioCard(music: music).padding(.horizontal, 20)
                    if !music.shelves.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(music.say("Подобрано для тебя", "Picked for you", "Підібрано для тебе", "Für dich ausgewählt", "Wybrane dla ciebie")).font(.title2.bold()).padding(.horizontal, 20)
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 14) {
                                    ForEach(music.shelves.prefix(8)) { mix in ShelfCard(music: music, mix: mix) }
                                }
                                .padding(.horizontal, 20)
                            }
                        }
                    }
                    if !music.recent.isEmpty {
                        TrackShelf(music: music, title: music.say("Недавно играло", "Recently played", "Нещодавно грало", "Zuletzt gehört", "Ostatnio odtwarzane"), tracks: music.recent)
                    }
                    if music.recent.isEmpty && !music.songs.isEmpty {
                        TrackShelf(music: music, title: music.say("Недавно добавлено", "Recently added", "Нещодавно додано", "Zuletzt hinzugefügt", "Ostatnio dodane"), tracks: music.songs)
                    }
                    if !music.loved.isEmpty {
                        Columns(music: music, title: music.say("Любимое", "Favourites", "Улюблене", "Favoriten", "Ulubione"), tracks: music.loved)
                    }
                    if music.artists.count > 2 { Faces(music: music) }
                    if !music.albums.isEmpty {
                        ShelfRow(music: music, title: music.say("Альбомы", "Albums", "Альбоми", "Alben", "Albumy"), shelves: music.albums, kind: .album)
                    }
                    if !music.playlists.isEmpty {
                        ShelfRow(music: music, title: music.say("Плейлисты", "Playlists", "Плейлисти", "Playlists", "Playlisty"), shelves: music.playlists, kind: .playlist)
                    }
                    if music.recent.isEmpty && music.songs.isEmpty && music.shelves.isEmpty {
                        Nothing(icon: "music.note", title: music.say("Пока тихо", "Quiet for now", "Поки тихо", "Noch ist es still", "Na razie cisza"),
                                text: music.say("Здесь появится то, что ты слушаешь", "What you listen to will appear here", "Тут з'явиться те, що ти слухаєш", "Hier erscheint, was du hörst", "Tu pojawi się to, czego słuchasz"))
                    }
                }
                .padding(.top, 6)
                .padding(.bottom, 24)
            }
            .navigationTitle(music.say("Главная", "Home", "Головна", "Start", "Główna"))
            .refreshable {
                music.refresh()
                try? await Task.sleep(nanoseconds: 900_000_000)
                var rounds = 0
                while music.isRefreshing && rounds < 60 {
                    try? await Task.sleep(nanoseconds: 250_000_000)
                    rounds += 1
                }
            }
        }
    }
}

/// The radio of the app: one tap and it plays.
struct RadioCard: View {
    let music: Music

    var body: some View {
        let on = music.radioPlays
        return Button { music.turnRadio() } label: {
            HStack(spacing: 14) {
                Image(systemName: "antenna.radiowaves.left.and.right").font(.system(size: 26, weight: .semibold))
                    .frame(width: 52, height: 52)
                    .background(.white.opacity(0.2), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text("Радио Акежана").font(.system(size: 18, weight: .bold)).lineLimit(1)
                    Text(on ? music.radioSays ?? music.say("В эфире", "On air", "В ефірі", "Auf Sendung", "Na antenie") : music.say("Твоя музыка с ведущими", "Your music with hosts", "Твоя музика з ведучими", "Deine Musik mit Moderation", "Twoja muzyka z prowadzącymi")).font(.footnote).opacity(0.8).lineLimit(2)
                }
                Spacer()
                if music.radioTunes { ProgressView() } else { Image(systemName: on ? "stop.fill" : "play.fill").font(.system(size: 20)) }
            }
            .foregroundStyle(.white)
            .padding(14)
            .background(LinearGradient(colors: [Color(hex: 0xFF5E62), Color(hex: 0xA13BD6)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 24))
        }
        .buttonStyle(Sinking())
        .disabled(music.radioTunes)
    }
}

/// The heading of a shelf, which leads to all of it.
struct Heading<Page: View>: View {
    let title: String
    let page: Page

    var body: some View {
        NavigationLink { page } label: {
            HStack(spacing: 4) {
                Text(title).font(.title2.bold())
                Image(systemName: "chevron.right").font(.system(size: 17, weight: .bold)).foregroundStyle(.secondary)
            }
            .foregroundStyle(.primary)
        }
        .padding(.horizontal, 20)
    }
}

/// A mix as a large card: its covers, and its name on them.
struct ShelfCard: View {
    let music: Music
    let mix: Shelf

    var body: some View {
        NavigationLink { ShelfScreen(music: music, shelf: mix, kind: .playlist) } label: {
            ZStack(alignment: .bottomLeading) {
                VStack(spacing: 0) {
                    Mosaic(tracks: mix.tracks, size: 250, radius: 0)
                    Rectangle().fill(.black).frame(width: 250, height: 62)
                }
                LinearGradient(colors: [.clear, .clear, .clear, .black.opacity(0.4), .black, .black], startPoint: .top, endPoint: .bottom)
                HStack(alignment: .bottom, spacing: 10) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(mix.title).font(.system(size: 21, weight: .bold)).lineLimit(2)
                        Text(names).font(.footnote).opacity(0.75).lineLimit(2)
                    }
                    Spacer()
                    Button { music.start(mix.tracks) } label: {
                        Image(systemName: "play.fill").font(.system(size: 18)).frame(width: 40, height: 40).background(.white.opacity(0.24), in: Circle())
                    }
                    .buttonStyle(Sinking())
                    .accessibilityLabel(music.say("Слушать", "Play", "Слухати", "Spielen", "Odtwórz") + ": " + mix.title)
                }
                .foregroundStyle(.white)
                .padding(16)
            }
            .frame(width: 250, height: 312)
            .clipShape(RoundedRectangle(cornerRadius: 20))
            .shadow(color: .black.opacity(0.22), radius: 12, y: 6)
        }
        .buttonStyle(Sinking())
    }

    private var names: String {
        var all: [String] = []
        for t in mix.tracks {
            let n = leader(t.artist)
            if !all.contains(n) { all.append(n) }
            if all.count == 4 { break }
        }
        return all.joined(separator: ", ")
    }
}

struct TrackShelf: View {
    let music: Music
    let title: String
    let tracks: [Track]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Heading(title: title, page: SongsScreen(music: music, title: title, tracks: tracks))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 14) {
                    ForEach(tracks.prefix(12)) { track in
                        Button { music.play(track, from: tracks) } label: { Tile(title: track.title, text: track.artist, size: 150) { Cover(track: track, size: 150, radius: 12) } }
                            .buttonStyle(Sinking())
                            .contextMenu { TrackMenu(music: music, track: track) }
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

struct Tile<Picture: View>: View {
    let title: String
    let text: String
    let size: Double
    @ViewBuilder let picture: () -> Picture

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            picture().padding(.bottom, 6)
            Text(title).font(.system(size: 14, weight: .medium))
            Text(text).font(.footnote).foregroundStyle(.secondary)
        }
        .lineLimit(1)
        .frame(width: size, alignment: .leading)
    }
}

struct ShelfRow: View {
    let music: Music
    let title: String
    let shelves: [Shelf]
    let kind: ShelfScreen.Kind

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Heading(title: title, page: ShelvesScreen(music: music, title: title, kind: kind))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 14) {
                    ForEach(shelves.prefix(12)) { s in ShelfTile(music: music, shelf: s, kind: kind, size: 150) }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

struct ShelfTile: View {
    let music: Music
    let shelf: Shelf
    let kind: ShelfScreen.Kind
    let size: Double

    var body: some View {
        NavigationLink { ShelfScreen(music: music, shelf: shelf, kind: kind) } label: {
            Tile(title: shelf.title, text: kind == .album ? shelf.artist : music.count(shelf.tracks.count), size: size) {
                if kind == .album { Cover(track: shelf.tracks.first, size: size, radius: 12) } else { Mosaic(tracks: shelf.tracks, size: size, radius: 12) }
            }
        }
        .buttonStyle(Sinking())
    }
}

/// Songs in columns of three.
struct Columns: View {
    let music: Music
    let title: String
    let tracks: [Track]

    var body: some View {
        let some = Array(tracks.prefix(18))
        return VStack(alignment: .leading, spacing: 8) {
            Heading(title: title, page: SongsScreen(music: music, title: title, tracks: tracks))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 18) {
                    ForEach(0..<(some.count + 2) / 3) { c in
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(c * 3..<min(some.count, c * 3 + 3)) { i in line(some[i], last: i % 3 == 2 || i == some.count - 1) }
                        }
                        .frame(width: 300)
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    private func line(_ track: Track, last: Bool) -> some View {
        Button { music.play(track, from: tracks) } label: {
            HStack(spacing: 12) {
                Cover(track: track, size: 48, radius: 7)
                VStack(alignment: .leading, spacing: 2) {
                    Text(track.title).font(.system(size: 16)).foregroundStyle(music.now?.id == track.id ? .tint : .primary)
                    Text(track.artist).font(.footnote).foregroundStyle(.secondary)
                }
                .lineLimit(1)
                Spacer()
            }
            .frame(height: 60)
            .overlay(alignment: .bottomTrailing) { if !last { Rectangle().fill(.primary.opacity(0.12)).frame(width: 240, height: 0.5) } }
        }
        .buttonStyle(.plain)
        .contextMenu { TrackMenu(music: music, track: track) }
    }
}

/// The artists, as round pictures.
struct Faces: View {
    let music: Music

    var body: some View {
        let title = music.say("Артисты", "Artists", "Артисти", "Künstler", "Wykonawcy")
        return VStack(alignment: .leading, spacing: 10) {
            Heading(title: title, page: ArtistsScreen(music: music, title: title))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 16) {
                    ForEach(music.artists.sorted { $0.tracks.count > $1.tracks.count }.prefix(12)) { a in
                        NavigationLink { ArtistScreen(music: music, artist: a) } label: {
                            VStack(spacing: 7) {
                                Cover(track: a.tracks.first, size: 104, radius: 52)
                                Text(a.title).font(.footnote).lineLimit(1)
                            }
                            .frame(width: 104)
                        }
                        .buttonStyle(Sinking())
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}
