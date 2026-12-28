import SwiftUI

struct AkeHookApp: View {
    let music: Music
    @State private var tab = 0
    @State private var playerShown = false

    var body: some View {
        TabView(selection: $tab) {
            HomeScreen(music: music)
                .tabItem { Label(music.say("Главная", "Home", "Головна", "Start", "Główna"), systemImage: "house.fill") }
                .tag(0)
            LibraryScreen(music: music)
                .tabItem { Label(music.say("Медиатека", "Library", "Медіатека", "Mediathek", "Biblioteka"), systemImage: "square.stack.fill") }
                .tag(1)
            SearchScreen(music: music)
                .tabItem { Label(music.say("Поиск", "Search", "Пошук", "Suche", "Szukaj"), systemImage: "magnifyingglass") }
                .tag(2)
            SettingsScreen(music: music)
                .tabItem { Label(music.say("Настройки", "Settings", "Налаштування", "Einstellungen", "Ustawienia"), systemImage: "gearshape.fill") }
                .tag(3)
        }
        .tabViewBottomAccessory {
            if let now = music.now {
                MiniPlayer(music: music, track: now) { playerShown = true }
            }
        }
        .fullScreenCover(isPresented: $playerShown) { PlayerScreen(music: music) }
    }
}

struct Cover: View {
    let track: Track
    let size: Double
    var radius: Double = 8

    var body: some View {
        AsyncImage(url: track.id)
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: radius))
    }
}

struct MiniPlayer: View {
    let music: Music
    let track: Track
    let open: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            HStack(spacing: 10) {
                Cover(track: track, size: 32, radius: 7)
                VStack(alignment: .leading, spacing: 0) {
                    Text(track.title).font(.system(size: 14, weight: .semibold))
                    Text(track.artist).font(.caption).foregroundStyle(.secondary)
                }
                .lineLimit(1)
                Spacer()
            }
            .onTapGesture { open() }
            Button { music.toggle() } label: { Image(systemName: music.isPlaying ? "pause.fill" : "play.fill").font(.title3) }
                .buttonStyle(.plain)
                .accessibilityLabel(music.isPlaying ? music.say("Пауза", "Pause", "Пауза", "Pause", "Pauza") : music.say("Играть", "Play", "Грати", "Spielen", "Graj"))
            Button { music.next() } label: { Image(systemName: "forward.fill").font(.title3) }
                .buttonStyle(.plain)
                .accessibilityLabel(music.say("Дальше", "Next", "Далі", "Weiter", "Dalej"))
        }
        .padding(.leading, 9)
        .padding(.trailing, 16)
    }
}

/// A song in a list: a tap plays it, a long press shows what else can be done.
struct TrackRow: View {
    let music: Music
    let track: Track
    let list: [Track]

    var body: some View {
        Button { music.play(track, from: list) } label: {
            HStack(spacing: 12) {
                Cover(track: track, size: 46)
                VStack(alignment: .leading, spacing: 2) {
                    Text(track.title).foregroundStyle(music.now?.id == track.id ? .tint : .primary)
                    Text(track.artist).font(.subheadline).foregroundStyle(.secondary)
                }
                .lineLimit(1)
                Spacer()
                if music.likes(track) {
                    Image(systemName: "heart.fill").font(.caption).foregroundStyle(.tint)
                }
                Text(clock(track.seconds)).font(.footnote).monospacedDigit().foregroundStyle(.secondary)
            }
        }
        .contextMenu {
            Button(music.say("Играть следующей", "Play next", "Грати наступною", "Als Nächstes", "Odtwórz następnie"), systemImage: "list.bullet") { music.playNext(track) }
            Button(music.likes(track) ? music.say("Убрать из любимых", "Remove from favourites", "Прибрати з улюблених", "Aus Favoriten", "Usuń z ulubionych") : music.say("В любимые", "Add to favourites", "До улюблених", "Zu Favoriten", "Do ulubionych"),
                   systemImage: music.likes(track) ? "heart.fill" : "heart") { music.like(track) }
        }
    }
}
