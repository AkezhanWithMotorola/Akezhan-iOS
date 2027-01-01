// Songs in lists, and what can be done with them.
import SwiftUI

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
        if music.isComing(track) {
            Button(music.say("Загружается…", "Loading…", "Завантажується…", "Wird geladen…", "Pobieranie…"), systemImage: "arrow.down.circle") {}.disabled(true)
        } else if !music.isHere(track) {
            Button(music.say("Скачать на телефон", "Download to the phone", "Завантажити на телефон", "Auf das Handy laden", "Pobierz na telefon"), systemImage: "arrow.down.circle") { music.fetch(track) }
        }
        Button(music.say("Скрыть из медиатеки", "Hide from the library", "Сховати з медіатеки", "In der Mediathek ausblenden", "Ukryj w bibliotece"), systemImage: "eye.slash") { music.hide(track) }
        if music.isHere(track) && home == nil {
            Button(music.say("Удалить с телефона", "Delete from the phone", "Видалити з телефона", "Vom Handy löschen", "Usuń z telefonu"), systemImage: "trash", role: .destructive) { desk.askToErase(track) }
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
