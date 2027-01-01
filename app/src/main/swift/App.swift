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
        .confirmationDialog(music.say("Удалить файл с телефона?", "Delete the file from the phone?", "Видалити файл із телефона?", "Datei vom Handy löschen?", "Usunąć plik z telefonu?"), isPresented: $desk.erases) {
            Button(music.say("Удалить", "Delete", "Видалити", "Löschen", "Usuń"), role: .destructive) { if let t = desk.track { music.erase(t) } }
        } message: { Text("«\(desk.track?.title ?? "")». " + music.say("Вернуть его будет нельзя.", "It cannot be brought back.", "Повернути його не вдасться.", "Das lässt sich nicht rückgängig machen.", "Nie da się go przywrócić.")) }
        .confirmationDialog(music.say("Удалить плейлист?", "Delete the playlist?", "Видалити плейлист?", "Playlist löschen?", "Usunąć playlistę?"), isPresented: $desk.drops) {
            Button(music.say("Удалить", "Delete", "Видалити", "Löschen", "Usuń"), role: .destructive) { if let l = desk.list { music.drop(l) } }
        } message: { Text("«\(desk.list?.title ?? "")». " + music.say("Сами песни останутся.", "The songs themselves stay.", "Самі пісні залишаться.", "Die Titel selbst bleiben.", "Same utwory zostaną.")) }
        .sheet(isPresented: $desk.sleeps) { SleepTimerView(sleeper: music) }
        .overlay(alignment: .top) {
            // As wide as the screen even when there is nothing to say, so that what goes stays in the middle.
            ZStack(alignment: .top) {
                Color.clear.frame(maxWidth: .infinity).frame(height: 0)
                if let n = music.notice { NoticeView(notice: n).transition(.opacity) }
            }
                .animation(.spring(response: 0.4, dampingFraction: 0.9), value: music.notice?.title ?? "")
        }
        .environmentObject(desk)
    }
}

/// Says something for a moment.
struct NoticeView: View {
    let notice: Notice

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: notice.icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(.tint)
            VStack(alignment: .leading, spacing: 1) {
                Text(notice.title).font(.system(size: 14, weight: .semibold)).lineLimit(2)
                if !notice.text.isEmpty { Text(notice.text).font(.footnote).foregroundStyle(.secondary).lineLimit(2) }
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 11)
        .glassEffect(.regular.tint(Color("card").opacity(0.6)))
        .padding(.horizontal, 24)
        .padding(.top, 6)
    }
}

/// What is asked for from anywhere and shown above everything: the name of a new playlist, whether a file may go, the sleep timer.
final class Desk: ObservableObject {
    @Published var naming = false
    @Published var name = ""
    @Published var erases = false
    @Published var drops = false
    @Published var sleeps = false
    private(set) var track: Track?
    private(set) var list: Shelf?

    func askToErase(_ t: Track) {
        track = t
        erases = true
    }

    func askToDrop(_ l: Shelf) {
        list = l
        drops = true
    }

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
