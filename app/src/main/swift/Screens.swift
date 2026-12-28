import SwiftUI

struct HomeScreen: View {
    let music: Music

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    if !music.recent.isEmpty {
                        ShelfView(music: music, title: music.say("Недавно играло", "Recently played", "Нещодавно грало", "Zuletzt gehört", "Ostatnio odtwarzane"), tracks: music.recent, size: 158)
                    }
                    if !music.loved.isEmpty {
                        ShelfView(music: music, title: music.say("Любимое", "Favourites", "Улюблене", "Favoriten", "Ulubione"), tracks: music.loved, size: 128)
                    }
                    ForEach(music.shelves) { shelf in
                        ShelfView(music: music, title: shelf.title, tracks: shelf.tracks, size: 128)
                    }
                    if music.recent.isEmpty && music.loved.isEmpty && music.shelves.isEmpty {
                        Text(music.say("Здесь появится то, что ты слушаешь", "What you listen to will appear here", "Тут з'явиться те, що ти слухаєш", "Hier erscheint, was du hörst", "Tu pojawi się to, czego słuchasz"))
                            .foregroundStyle(.secondary)
                            .padding()
                    }
                }
                .padding(.bottom, 20)
            }
            .navigationTitle(music.say("Главная", "Home", "Головна", "Start", "Główna"))
        }
    }
}

struct ShelfView: View {
    let music: Music
    let title: String
    let tracks: [Track]
    let size: Double

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink {
                TracksScreen(music: music, title: title, tracks: tracks)
            } label: {
                HStack(spacing: 2) {
                    Text(title).font(.title2.bold())
                    Image(systemName: "chevron.right").foregroundStyle(.secondary)
                }
                .foregroundStyle(.primary)
            }
            .padding(.horizontal, 20)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(tracks.prefix(12)) { track in
                        Button { music.play(track, from: tracks) } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Cover(track: track, size: size, radius: 12)
                                    .shadow(color: .black.opacity(0.25), radius: 8, y: 4)
                                    .padding(.bottom, 5)
                                Text(track.title).font(.subheadline)
                                Text(track.artist).font(.footnote).foregroundStyle(.secondary)
                            }
                            .lineLimit(1)
                            .frame(width: size, alignment: .leading)
                        }
                        .buttonStyle(Sinking())
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 4)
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

struct TracksScreen: View {
    let music: Music
    let title: String
    let tracks: [Track]

    var body: some View {
        List {
            Section {
                HStack(spacing: 10) {
                    Button { play(tracks) } label: { Label(music.say("Слушать", "Play", "Слухати", "Spielen", "Odtwórz"), systemImage: "play.fill").frame(maxWidth: .infinity) }
                    Button { play(tracks.shuffled()) } label: { Label(music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), systemImage: "shuffle").frame(maxWidth: .infinity) }
                }
                .buttonStyle(.bordered)
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .listRowBackground(.clear)
            }
            Section {
                ForEach(tracks) { track in TrackRow(music: music, track: track, list: tracks) }
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func play(_ list: [Track]) {
        if let first = list.first { music.play(first, from: list) }
    }
}

struct LibraryScreen: View {
    enum Order: String, CaseIterable { case title, artist, newest }

    let music: Music
    @AppStorage("libraryOrder") private var order = "newest"
    @State private var filter = ""

    private var shown: [Track] {
        let all = filter.isEmpty ? music.songs : music.songs.filter { $0.title.localizedCaseInsensitiveContains(filter) || $0.artist.localizedCaseInsensitiveContains(filter) }
        switch Order(rawValue: order) ?? .newest {
        case .newest: return all
        case .title: return all.sorted { $0.title < $1.title }
        case .artist: return all.sorted { $0.artist < $1.artist }
        }
    }

    var body: some View {
        let tracks = shown
        return NavigationStack {
            List {
                if tracks.isEmpty {
                    Text(filter.isEmpty ? music.say("На телефоне пока нет музыки", "There is no music on this phone yet", "На телефоні поки немає музики", "Noch keine Musik auf dem Telefon", "Na telefonie nie ma jeszcze muzyki") : music.say("Ничего не нашлось", "Nothing found", "Нічого не знайдено", "Nichts gefunden", "Nic nie znaleziono"))
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(tracks) { track in TrackRow(music: music, track: track, list: tracks) }
                }
            }
            .listStyle(.plain)
            .navigationTitle(music.say("Медиатека", "Library", "Медіатека", "Mediathek", "Biblioteka"))
            .searchable(text: $filter, prompt: music.say("Песня или артист", "Song or artist", "Пісня або артист", "Titel oder Künstler", "Utwór lub wykonawca"))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        ForEach(Order.allCases, id: \.self) { o in
                            Button(name(of: o), systemImage: o.rawValue == order ? "checkmark" : "circle") { order = o.rawValue }
                        }
                    } label: { Image(systemName: "line.3.horizontal") }
                }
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

struct SearchScreen: View {
    let music: Music

    var body: some View {
        NavigationStack {
            List {
                if music.isSearching {
                    HStack { Spacer(); ProgressView(); Spacer() }
                } else if music.found.isEmpty {
                    Text(music.query.isEmpty ? music.say("Песни, артисты, альбомы из YouTube Music", "Songs, artists, albums from YouTube Music", "Пісні, артисти, альбоми з YouTube Music", "Titel, Künstler, Alben aus YouTube Music", "Utwory, wykonawcy, albumy z YouTube Music") : music.say("Ничего не нашлось", "Nothing found", "Нічого не знайдено", "Nichts gefunden", "Nic nie znaleziono"))
                        .foregroundStyle(.secondary)
                }
                ForEach(music.found) { track in TrackRow(music: music, track: track, list: music.found) }
            }
            .listStyle(.plain)
            .navigationTitle(music.say("Поиск", "Search", "Пошук", "Suche", "Szukaj"))
            .searchable(text: Binding(get: { music.query }, set: { music.query = $0 }), prompt: music.say("Что включить?", "What shall it be?", "Що ввімкнути?", "Was soll es sein?", "Co włączyć?"))
        }
    }
}

struct SettingsScreen: View {
    let music: Music
    @Environment(\.dismiss) private var dismiss
    @State private var asks = false

    var body: some View {
        NavigationStack {
            List {
                Section(music.say("Воспроизведение", "Playback", "Відтворення", "Wiedergabe", "Odtwarzanie")) {
                    Toggle(music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo"), systemImage: "shuffle", isOn: Binding(get: { music.shuffles }, set: { music.shuffles = $0 }))
                    Toggle(music.say("Продолжать похожим", "Go on with similar songs", "Продовжувати схожим", "Ähnlich weiter", "Kontynuuj podobnymi"), systemImage: "infinity", isOn: Binding(get: { music.goesOn }, set: { music.goesOn = $0 }))
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Label(music.say("Скорость", "Speed", "Швидкість", "Tempo", "Szybkość"), systemImage: "speedometer")
                            Spacer()
                            Text(String(format: "%.2f×", music.speed)).foregroundStyle(.secondary).monospacedDigit()
                        }
                        Slider(value: Binding(get: { music.speed }, set: { music.speed = $0 }), in: 0.5...2, step: 0.05)
                    }
                    Picker(music.say("Таймер сна", "Sleep timer", "Таймер сну", "Schlaftimer", "Wyłącznik"), selection: Binding(get: { music.sleep }, set: { music.sleep = $0 })) {
                        Text(music.say("Выкл.", "Off", "Вимк.", "Aus", "Wył.")).tag(0)
                        ForEach([5, 15, 30, 45, 60], id: \.self) { m in Text("\(m) " + music.say("мин", "min", "хв", "Min.", "min")).tag(m) }
                    }
                }
                Section {
                    Toggle(music.say("Снег", "Snow", "Сніг", "Schnee", "Śnieg"), systemImage: "snowflake", isOn: Binding(get: { music.snows }, set: { music.snows = $0 }))
                } header: { Text(music.say("Вид", "Look", "Вигляд", "Aussehen", "Wygląd")) } footer: {
                    Text(music.say("Снег идёт в основном интерфейсе AkeHook.", "It snows in the main interface of AkeHook.", "Сніг іде в основному інтерфейсі AkeHook.", "Es schneit in der normalen Oberfläche von AkeHook.", "Śnieg pada w głównym interfejsie AkeHook."))
                }
                Section {
                    Label(music.say("Написано на Swift", "Written in Swift", "Написано на Swift", "In Swift geschrieben", "Napisane w Swift"), systemImage: "swift")
                    Button(music.say("Вернуться в обычный интерфейс", "Back to the usual interface", "Повернутися до звичайного інтерфейсу", "Zurück zur normalen Oberfläche", "Wróć do zwykłego interfejsu"), role: .destructive) { asks = true }
                } footer: {
                    Text(music.say("Экраны и всё, что их рисует, — фоны, стекло, кнопки, анимации — написаны на Swift. Транслятор превратил их в Java при сборке приложения.", "These screens and all that draws them — backgrounds, glass, buttons, motion — are written in Swift. A translator turned them into Java when the app was built.", "Екрани й усе, що їх малює, — фони, скло, кнопки, анімації — написані на Swift. Транслятор перетворив їх на Java під час збирання.", "Diese Ansichten und alles, was sie zeichnet — Hintergründe, Glas, Tasten, Bewegung — sind in Swift geschrieben. Ein Übersetzer hat daraus beim Bauen der App Java gemacht.", "Te ekrany i wszystko, co je rysuje — tła, szkło, przyciski, ruch — napisano w Swift. Translator zamienił je w Javę podczas budowania aplikacji."))
                }
            }
            .navigationTitle(music.say("Настройки", "Settings", "Налаштування", "Einstellungen", "Ustawienia"))
            .alert(music.say("Закрыть этот интерфейс?", "Close this interface?", "Закрити цей інтерфейс?", "Diese Oberfläche schließen?", "Zamknąć ten interfejs?"), isPresented: $asks) {
                Button(music.say("Остаться", "Stay", "Залишитися", "Bleiben", "Zostań"), role: .cancel) {}
                Button(music.say("Закрыть", "Close", "Закрити", "Schließen", "Zamknij")) { dismiss() }
            } message: { Text(music.say("Музыка продолжит играть.", "The music goes on.", "Музика гратиме далі.", "Die Musik spielt weiter.", "Muzyka gra dalej.")) }
        }
    }
}
