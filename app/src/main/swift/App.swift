import SwiftUI

struct AkeHookApp: View {
    let music: Music
    @State private var tab = 0
    @State private var playerShown = false
    @StateObject private var desk = Desk()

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
        .alert(music.say("Новый плейлист", "New playlist", "Новий плейлист", "Neue Playlist", "Nowa playlista"), isPresented: $desk.naming) {
            TextField(music.say("Название", "Name", "Назва", "Name", "Nazwa"), text: $desk.name)
            Button(music.say("Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj"), role: .cancel) {}
            Button(music.say("Создать", "Create", "Створити", "Anlegen", "Utwórz")) { desk.finish(music) }
        }
        .environmentObject(desk)
    }
}

/// What is asked for from anywhere and shown above everything: the name of a new playlist.
final class Desk: ObservableObject {
    @Published var naming = false
    @Published var name = ""
    private var track: Track?

    func ask(for track: Track?) {
        self.track = track
        name = ""
        naming = true
    }

    func finish(_ music: Music) {
        let clean = name.trimmingCharacters(in: .whitespaces)
        if !clean.isEmpty { music.makePlaylist(clean, with: track) }
        track = nil
    }
}

struct MiniPlayer: View {
    let music: Music
    let track: Track
    let open: () -> Void

    var body: some View {
        HStack(spacing: 14) {
            HStack(spacing: 10) {
                Cover(track: track, size: 32, radius: 7)
                VStack(alignment: .leading, spacing: 0) {
                    Text(track.title).font(.system(size: 14, weight: .semibold))
                    Text(track.artist).font(.caption).foregroundStyle(.secondary)
                }
                .lineLimit(1)
                Spacer()
            }
            .contentShape(Rectangle())
            .onTapGesture { open() }
            .gesture(DragGesture(minimumDistance: 12).onEnded { g in
                if g.translation.height < -18 { open() } else if g.translation.width < -50 { music.next() } else if g.translation.width > 50 { music.back() }
            })
            Button { music.toggle() } label: { Image(systemName: music.isPlaying ? "pause.fill" : "play.fill").font(.title3).frame(width: 30, height: 40) }
                .buttonStyle(.plain)
                .accessibilityLabel(music.isPlaying ? music.say("Пауза", "Pause", "Пауза", "Pause", "Pauza") : music.say("Играть", "Play", "Грати", "Spielen", "Graj"))
            Button { music.next() } label: { Image(systemName: "forward.fill").font(.title3).frame(width: 30, height: 40) }
                .buttonStyle(.plain)
                .accessibilityLabel(music.say("Дальше", "Next", "Далі", "Weiter", "Dalej"))
        }
        .padding(.leading, 9)
        .padding(.trailing, 14)
    }
}
