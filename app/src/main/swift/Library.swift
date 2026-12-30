import SwiftUI

struct LibraryScreen: View {
    let music: Music
    @State private var filter = ""
    @EnvironmentObject private var desk: Desk

    var body: some View {
        NavigationStack {
            List {
                if filter.isEmpty { all } else {
                    let found = matching(music.songs, filter)
                    if found.isEmpty {
                        Nothing(icon: "magnifyingglass", title: music.say("Ничего не нашлось", "Nothing found", "Нічого не знайдено", "Nichts gefunden", "Nic nie znaleziono"), text: "«\(filter)»").listRowSeparator(.hidden)
                    }
                    ForEach(found) { track in TrackRow(music: music, track: track, list: found) }
                }
            }
            .listStyle(.plain)
            .navigationTitle(music.say("Медиатека", "Library", "Медіатека", "Mediathek", "Biblioteka"))
            .searchable(text: $filter, prompt: music.say("Песня, артист или альбом", "Song, artist or album", "Пісня, артист або альбом", "Titel, Künstler, Album", "Utwór, wykonawca, album"))
            .refreshable {
                music.refresh()
                try? await Task.sleep(nanoseconds: 1_200_000_000)
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { desk.ask(for: nil) } label: { Image(systemName: "plus") }
                        .accessibilityLabel(music.say("Новый плейлист", "New playlist", "Новий плейлист", "Neue Playlist", "Nowa playlista"))
                }
            }
        }
    }

    @ViewBuilder private var all: some View {
        let lists = music.say("Плейлисты", "Playlists", "Плейлисти", "Playlists", "Playlisty")
        let people = music.say("Артисты", "Artists", "Артисти", "Künstler", "Wykonawcy")
        let discs = music.say("Альбомы", "Albums", "Альбоми", "Alben", "Albumy")
        let songs = music.say("Песни", "Songs", "Пісні", "Titel", "Utwory")
        let loved = music.say("Любимое", "Favourites", "Улюблене", "Favoriten", "Ulubione")
        NavigationLink { ShelvesScreen(music: music, title: lists, kind: .playlist) } label: { Way(icon: "music.note.list", name: lists, count: music.playlists.count) }
        NavigationLink { ArtistsScreen(music: music, title: people) } label: { Way(icon: "music.mic", name: people, count: music.artists.count) }
        NavigationLink { ShelvesScreen(music: music, title: discs, kind: .album) } label: { Way(icon: "square.stack.fill", name: discs, count: music.albums.count) }
        NavigationLink { SongsScreen(music: music, title: songs, tracks: nil) } label: { Way(icon: "music.note", name: songs, count: music.songs.count) }
        NavigationLink { SongsScreen(music: music, title: loved, tracks: music.loved) } label: { Way(icon: "heart", name: loved, count: music.loved.count) }
        if music.songs.isEmpty {
            Nothing(icon: "music.note.list", title: music.say("Музыки пока нет", "No music yet", "Музики поки немає", "Noch keine Musik", "Nie ma jeszcze muzyki"),
                    text: music.say("Найди что-нибудь в поиске или добавь файлы на телефон", "Search for something or put files on the phone", "Знайди щось у пошуку або додай файли на телефон", "Suche etwas oder lege Dateien aufs Telefon", "Wyszukaj coś albo dodaj pliki do telefonu"))
                .listRowSeparator(.hidden)
        } else {
            VStack(alignment: .leading, spacing: 14) {
                Text(music.say("Недавно добавлено", "Recently added", "Нещодавно додано", "Zuletzt hinzugefügt", "Ostatnio dodane")).font(.title2.bold())
                GeometryReader { space in
                    let size = (space.size.width - 16) / 2
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 16) {
                        ForEach(music.songs.prefix(8)) { track in
                            Button { music.play(track, from: music.songs) } label: { Tile(title: track.title, text: track.artist, size: size) { Cover(track: track, size: size, radius: 10) } }
                                .buttonStyle(Sinking())
                                .contextMenu { TrackMenu(music: music, track: track) }
                        }
                    }
                }
                .frame(height: Double((min(8, music.songs.count) + 1) / 2) * 236)
            }
            .padding(.top, 18)
            .listRowSeparator(.hidden)
        }
    }
}

private struct Way: View {
    let icon: String
    let name: String
    let count: Int

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 21)).foregroundStyle(.tint).frame(width: 28)
            Text(name).font(.system(size: 20))
            Spacer()
            if count > 0 { Text("\(count)").foregroundStyle(.secondary) }
        }
        .frame(height: 38)
    }
}

func matching(_ all: [Track], _ words: String) -> [Track] {
    all.filter { $0.title.localizedCaseInsensitiveContains(words) || $0.artist.localizedCaseInsensitiveContains(words) || $0.album.localizedCaseInsensitiveContains(words) }
}

/// All songs, or those given to it, in an order and with a filter of its own.
struct SongsScreen: View {
    enum Order: String, CaseIterable { case title, artist, newest }

    let music: Music
    let title: String
    let tracks: [Track]?
    @AppStorage("libraryOrder") private var order = "newest"
    @State private var filter = ""

    private var shown: [Track] {
        let source = tracks ?? music.songs
        let all = filter.isEmpty ? source : matching(source, filter)
        switch Order(rawValue: order) ?? .newest {
        case .newest: return all
        case .title: return all.sorted { $0.title.lowercased() < $1.title.lowercased() }
        case .artist: return all.sorted { $0.artist.lowercased() < $1.artist.lowercased() }
        }
    }

    var body: some View {
        let list = shown
        return List {
            if list.isEmpty {
                Nothing(icon: filter.isEmpty ? "music.note" : "magnifyingglass", title: filter.isEmpty ? music.say("Здесь пусто", "Nothing here", "Тут порожньо", "Hier ist nichts", "Pusto tutaj") : music.say("Ничего не нашлось", "Nothing found", "Нічого не знайдено", "Nichts gefunden", "Nic nie znaleziono"), text: "")
                    .listRowSeparator(.hidden)
            } else {
                PlayButtons(music: music, tracks: list).padding(.vertical, 6).listRowSeparator(.hidden)
                ForEach(list) { track in TrackRow(music: music, track: track, list: list) }
                Text(music.count(list.count) + ", " + music.minutes(list.reduce(0) { $0 + $1.seconds })).font(.footnote).foregroundStyle(.secondary).padding(.vertical, 8).listRowSeparator(.hidden)
            }
        }
        .listStyle(.plain)
        .navigationTitle(title)
        .searchable(text: $filter, prompt: music.say("Найти здесь", "Find in here", "Знайти тут", "Hier suchen", "Szukaj tutaj"))
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    ForEach(Order.allCases, id: \.self) { o in
                        Button(name(of: o), systemImage: o.rawValue == order ? "checkmark" : "") { order = o.rawValue }
                    }
                } label: { Image(systemName: "line.3.horizontal.decrease") }
                    .accessibilityLabel(music.say("Порядок", "Order", "Порядок", "Reihenfolge", "Kolejność"))
            }
        }
    }

    private func name(of o: Order) -> String {
        switch o {
        case .newest: music.say("Как в приложении", "As in the app", "Як у застосунку", "Wie in der App", "Jak w aplikacji")
        case .title: music.say("По названию", "By title", "За назвою", "Nach Titel", "Według tytułu")
        case .artist: music.say("По артисту", "By artist", "За артистом", "Nach Künstler", "Według wykonawcy")
        }
    }
}

/// All albums or all playlists.
struct ShelvesScreen: View {
    let music: Music
    let title: String
    let kind: ShelfScreen.Kind
    @EnvironmentObject private var desk: Desk

    var body: some View {
        let all = kind == .album ? music.albums : music.playlists
        return List {
            if kind == .playlist {
                Button { desk.ask(for: nil) } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "plus").font(.system(size: 22)).foregroundStyle(.tint).frame(width: 62, height: 62).background(.primary.opacity(0.07), in: RoundedRectangle(cornerRadius: 9))
                        Text(music.say("Новый плейлист…", "New playlist…", "Новий плейлист…", "Neue Playlist…", "Nowa playlista…")).foregroundStyle(.tint)
                        Spacer()
                    }
                }
            } else if all.isEmpty {
                Nothing(icon: "square.stack.fill", title: music.say("Альбомов нет", "No albums", "Альбомів немає", "Keine Alben", "Brak albumów"), text: "").listRowSeparator(.hidden)
            }
            ForEach(all) { s in
                NavigationLink { ShelfScreen(music: music, shelf: s, kind: kind) } label: {
                    HStack(spacing: 14) {
                        if kind == .album { Cover(track: s.tracks.first, size: 62, radius: 9) } else { Mosaic(tracks: s.tracks, size: 62, radius: 9) }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(s.title)
                            Text(kind == .album ? s.artist : music.count(s.tracks.count)).font(.subheadline).foregroundStyle(.secondary)
                        }
                        .lineLimit(1)
                    }
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle(title)
    }
}

struct ArtistsScreen: View {
    let music: Music
    let title: String

    var body: some View {
        List {
            ForEach(music.artists) { a in
                NavigationLink { ArtistScreen(music: music, artist: a) } label: {
                    HStack(spacing: 14) {
                        Cover(track: a.tracks.first, size: 52, radius: 26)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.title)
                            Text(music.count(a.tracks.count)).font(.footnote).foregroundStyle(.secondary)
                        }
                        .lineLimit(1)
                    }
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle(title)
    }
}

/// An album or a playlist: its cover, large, and its songs.
struct ShelfScreen: View {
    enum Kind { case album, playlist }

    let music: Music
    let shelf: Shelf
    let kind: Kind
    @State private var headShown = true
    @EnvironmentObject private var desk: Desk

    /// A playlist changes while it is open.
    private var now: Shelf { kind == .playlist ? music.playlists.first { $0.id == shelf.id } ?? shelf : shelf }

    var body: some View {
        let s = now
        let own = kind == .playlist && music.playlists.contains { $0.id == s.id }
        return List {
            VStack(spacing: 4) {
                Group {
                    if kind == .album { Cover(track: s.tracks.first, size: 236, radius: 14) } else { Mosaic(tracks: s.tracks, size: 236, radius: 14) }
                }
                .shadow(color: .black.opacity(0.3), radius: 18, y: 10)
                .padding(.bottom, 18)
                Text(s.title).font(.title2.bold()).multilineTextAlignment(.center)
                if kind == .album { Text(s.artist).font(.title3).foregroundStyle(.tint).lineLimit(1) }
                Text(music.count(s.tracks.count) + " · " + music.minutes(s.seconds)).font(.footnote).foregroundStyle(.secondary).padding(.top, 2)
                PlayButtons(music: music, tracks: s.tracks).disabled(s.tracks.isEmpty).padding(.top, 14)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .onAppear { headShown = true }
            .onDisappear { headShown = false }
            .listRowSeparator(.hidden)
            if s.tracks.isEmpty {
                Text(music.say("Добавь песни через меню «…» у любой песни", "Add songs from the “…” menu of any song", "Додай пісні через меню «…» біля будь-якої пісні", "Füge Titel über das Menü „…“ hinzu", "Dodaj utwory z menu „…”")).foregroundStyle(.secondary).listRowSeparator(.hidden)
            }
            ForEach(Array(s.tracks.enumerated()), id: \.offset) { i, track in
                TrackRow(music: music, track: track, list: s.tracks, number: kind == .album ? i + 1 : nil, home: own ? s : nil)
            }
        }
        .listStyle(.plain)
        .navigationTitle(headShown ? "" : s.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button(music.say("Слушать", "Play", "Слухати", "Spielen", "Odtwórz"), systemImage: "play.fill") { music.start(s.tracks) }
                    Button(music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), systemImage: "shuffle") { music.start(s.tracks, mixed: true) }
                    Button(music.say("Играть следом", "Play next", "Грати далі", "Als Nächstes", "Odtwórz następnie"), systemImage: "text.insert") { for t in s.tracks.reversed() { music.playNext(t) } }
                    if own { Button(music.say("Удалить плейлист", "Delete the playlist", "Видалити плейлист", "Playlist löschen", "Usuń playlistę"), systemImage: "trash", role: .destructive) { desk.askToDrop(s) } }
                } label: { Image(systemName: "ellipsis") }
                    .accessibilityLabel(music.say("Ещё", "More", "Ще", "Mehr", "Więcej"))
            }
        }
    }
}

struct ArtistScreen: View {
    let music: Music
    let artist: Shelf
    @State private var headShown = true

    var body: some View {
        let theirs = music.albums.filter { leader($0.artist).lowercased() == artist.title.lowercased() }
        return List {
            VStack(spacing: 14) {
                Cover(track: artist.tracks.first, size: 190, radius: 95).shadow(color: .black.opacity(0.28), radius: 18, y: 10)
                Text(artist.title).font(.largeTitle.bold()).multilineTextAlignment(.center).lineLimit(2)
                PlayButtons(music: music, tracks: artist.tracks)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .onAppear { headShown = true }
            .onDisappear { headShown = false }
            .listRowSeparator(.hidden)
            if !theirs.isEmpty {
                Text(music.say("Альбомы", "Albums", "Альбоми", "Alben", "Albumy")).font(.title2.bold()).padding(.top, 12).listRowSeparator(.hidden)
                ForEach(theirs) { s in
                    NavigationLink { ShelfScreen(music: music, shelf: s, kind: .album) } label: {
                        HStack(spacing: 14) {
                            Cover(track: s.tracks.first, size: 62, radius: 9)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.title)
                                Text(music.count(s.tracks.count)).font(.subheadline).foregroundStyle(.secondary)
                            }
                            .lineLimit(1)
                        }
                    }
                }
            }
            Text(music.say("Песни", "Songs", "Пісні", "Titel", "Utwory")).font(.title2.bold()).padding(.top, 12).listRowSeparator(.hidden)
            ForEach(artist.tracks) { track in TrackRow(music: music, track: track, list: artist.tracks) }
        }
        .listStyle(.plain)
        .navigationTitle(headShown ? "" : artist.title)
        .navigationBarTitleDisplayMode(.inline)
    }
}
