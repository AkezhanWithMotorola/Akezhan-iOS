import SwiftUI

/// The white symbol on a coloured square before a setting.
struct Badge: View {
    let icon: String
    let color: Color
    let name: String

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 17)).foregroundStyle(.white).frame(width: 30, height: 30).background(color, in: RoundedRectangle(cornerRadius: 8))
            Text(name)
        }
    }
}

struct SettingsScreen: View {
    let music: Music
    @EnvironmentObject private var desk: Desk
    @State private var asks = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 14) {
                        Mosaic(tracks: music.loved.isEmpty ? music.songs : music.loved, size: 62, radius: 31)
                        VStack(alignment: .leading, spacing: 3) {
                            Text("AkeHook").font(.title3.bold())
                            Text(music.count(music.songs.count) + " · " + music.minutes(music.songs.reduce(0) { $0 + $1.seconds })).font(.subheadline).foregroundStyle(.secondary)
                        }
                        Spacer()
                    }
                }
                Section {
                    Toggle(isOn: Binding(get: { true }, set: { if !$0 { asks = true } })) { Badge(icon: "swift", color: .orange, name: "iOS-свифтер") }
                } footer: {
                    Text(music.say("Если включишь, будет нативный интерфейс iOS исключительно без Material 3", "Switched on, there is a native iOS interface, entirely without Material 3", "Якщо ввімкнеш, буде нативний інтерфейс iOS винятково без Material 3", "Eingeschaltet gibt es eine native iOS-Oberfläche, ganz ohne Material 3", "Po włączeniu będzie natywny interfejs iOS, całkowicie bez Material 3"))
                }
                playback
                sound
                look
                about
            }
            .navigationTitle(music.say("Настройки", "Settings", "Налаштування", "Einstellungen", "Ustawienia"))
            .alert(music.say("Вернуться в обычный интерфейс?", "Back to the usual interface?", "Повернутися до звичайного інтерфейсу?", "Zurück zur normalen Oberfläche?", "Wrócić do zwykłego interfejsu?"), isPresented: $asks) {
                Button(music.say("Остаться", "Stay", "Залишитися", "Bleiben", "Zostań"), role: .cancel) {}
                Button(music.say("Вернуться", "Go back", "Повернутися", "Zurück", "Wróć")) { music.leave() }
            } message: { Text(music.say("Музыка продолжит играть. Включить iOS-свифтер снова можно в настройках.", "The music goes on. The iOS-свифтер can be switched on again in the settings.", "Музика гратиме далі. Увімкнути iOS-свифтер знову можна в налаштуваннях.", "Die Musik spielt weiter. Der iOS-свифтер lässt sich in den Einstellungen wieder einschalten.", "Muzyka gra dalej. iOS-свифтер można znów włączyć w ustawieniach.")) }
        }
    }

    private var playback: some View {
        Section(music.say("Воспроизведение", "Playback", "Відтворення", "Wiedergabe", "Odtwarzanie")) {
            Toggle(isOn: Binding(get: { music.mixes }, set: { music.mixes = $0 })) { Badge(icon: "waveform", color: .pink, name: "AutoMix") }
            Toggle(isOn: Binding(get: { music.shuffles }, set: { music.shuffles = $0 })) { Badge(icon: "shuffle", color: .orange, name: music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo")) }
            Toggle(isOn: Binding(get: { music.goesOn }, set: { music.goesOn = $0 })) { Badge(icon: "infinity", color: .purple, name: music.say("Продолжать похожим", "Go on with similar songs", "Продовжувати схожим", "Ähnlich weiter", "Kontynuuj podobnymi")) }
            Button { desk.sleeps = true } label: {
                HStack {
                    Badge(icon: "moon.fill", color: .indigo, name: music.say("Таймер сна", "Sleep timer", "Таймер сну", "Schlaftimer", "Wyłącznik czasowy"))
                    Spacer()
                    Text(music.sleepLeft.map { clock(Double($0)) } ?? music.say("Выкл.", "Off", "Вимк.", "Aus", "Wył.")).foregroundStyle(.secondary).monospacedDigit()
                    Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(.tertiary)
                }
            }
        }
    }

    private var sound: some View {
        Section(music.say("Звук", "Sound", "Звук", "Klang", "Dźwięk")) {
            NavigationLink { EqualizerScreen(music: music) } label: {
                HStack {
                    Badge(icon: "slider.horizontal.3", color: .green, name: music.say("Эквалайзер", "Equalizer", "Еквалайзер", "Equalizer", "Korektor"))
                    Spacer()
                    Text(music.tones ? music.say("Вкл.", "On", "Увімк.", "Ein", "Wł.") : music.say("Выкл.", "Off", "Вимк.", "Aus", "Wył.")).foregroundStyle(.secondary)
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Badge(icon: "speedometer", color: .blue, name: music.say("Скорость", "Speed", "Швидкість", "Tempo", "Szybkość"))
                    Spacer()
                    Text(String(format: "%.2f×", music.speed)).foregroundStyle(.secondary).monospacedDigit()
                }
                Slider(value: Binding(get: { music.speed }, set: { music.speed = $0 }), in: 0.5...2, step: 0.05)
            }
        }
    }

    private var look: some View {
        Section(music.say("Вид", "Look", "Вигляд", "Aussehen", "Wygląd")) {
            VStack(alignment: .leading, spacing: 12) {
                Badge(icon: "paintbrush.fill", color: .cyan, name: music.say("Тема", "Appearance", "Тема", "Erscheinungsbild", "Motyw"))
                Picker("", selection: Binding(get: { music.theme }, set: { music.theme = $0 })) {
                    Text(music.say("Авто", "Auto", "Авто", "Auto", "Auto")).tag(0)
                    Text(music.say("Светлая", "Light", "Світла", "Hell", "Jasny")).tag(2)
                    Text(music.say("Тёмная", "Dark", "Темна", "Dunkel", "Ciemny")).tag(1)
                }
                .pickerStyle(.segmented)
            }
            NavigationLink { TongueScreen(music: music) } label: {
                HStack {
                    Badge(icon: "globe", color: .blue, name: music.say("Язык", "Language", "Мова", "Sprache", "Język"))
                    Spacer()
                    Text(music.tongues.first { $0.id == music.tongue }?.name ?? "").foregroundStyle(.secondary).lineLimit(1)
                }
            }
        }
    }

    private var about: some View {
        Section {
            Button { music.updateOn() } label: {
                HStack {
                    Badge(icon: "arrow.clockwise", color: .gray, name: music.say("Обновления", "Updates", "Оновлення", "Updates", "Aktualizacje"))
                    Spacer()
                    if music.update == "Checking" { ProgressView() } else { Text(state).foregroundStyle(.secondary).lineLimit(1) }
                }
            }
            if music.update == "Downloading" { ProgressView(value: music.updated) }
        } footer: {
            Text("AkeHook \(music.version). " + music.say("Экраны и всё, что их рисует, — фоны, стекло, кнопки, анимации — написаны на Swift.", "These screens and all that draws them — backgrounds, glass, buttons, motion — are written in Swift.", "Екрани й усе, що їх малює, — фони, скло, кнопки, анімації — написані на Swift.", "Diese Ansichten und alles, was sie zeichnet — Hintergründe, Glas, Tasten, Bewegung — sind in Swift geschrieben.", "Te ekrany i wszystko, co je rysuje — tła, szkło, przyciski, ruch — napisano w Swift."))
        }
    }

    private var state: String {
        switch music.update {
        case "Available": music.say("Скачать", "Download", "Завантажити", "Laden", "Pobierz") + " " + (music.newVersion ?? "")
        case "Downloading": "\(Int(music.updated * 100)) %"
        case "ReadyToInstall": music.say("Установить", "Install", "Встановити", "Installieren", "Zainstaluj")
        case "UpToDate": music.say("Последняя версия", "Up to date", "Остання версія", "Aktuell", "Aktualna wersja")
        case "Error": music.say("Не получилось", "Did not work", "Не вийшло", "Fehlgeschlagen", "Nie udało się")
        default: music.version
        }
    }
}

struct TongueScreen: View {
    let music: Music

    var body: some View {
        List {
            Section {
                Picker("", selection: Binding(get: { music.tongue }, set: { music.tongue = $0 })) {
                    ForEach(music.tongues) { t in Text(t.name).tag(t.id) }
                }
                .pickerStyle(.inline)
            }
        }
        .navigationTitle(music.say("Язык", "Language", "Мова", "Sprache", "Język"))
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Five bands, presets, and the deep tones.
struct EqualizerScreen: View {
    let music: Music
    private let names = ["60", "230", "910", "3.6k", "14k"]

    private var presets: [String] {
        [
            music.say("Обычный", "Flat", "Звичайний", "Normal", "Płaski"), music.say("Бас", "Bass", "Бас", "Bass", "Bas"), music.say("Рок", "Rock", "Рок", "Rock", "Rock"), music.say("Поп", "Pop", "Поп", "Pop", "Pop"),
            music.say("Джаз", "Jazz", "Джаз", "Jazz", "Jazz"), music.say("Классика", "Classical", "Класика", "Klassik", "Klasyka"), music.say("Электронная", "Electronic", "Електронна", "Elektronisch", "Elektronika"), music.say("Вокал", "Vocal", "Вокал", "Gesang", "Wokal"),
        ]
    }

    var body: some View {
        List {
            Section {
                Toggle(music.say("Эквалайзер", "Equalizer", "Еквалайзер", "Equalizer", "Korektor"), isOn: Binding(get: { music.tones }, set: { music.tones = $0 }))
                Picker(music.say("Набор", "Preset", "Набір", "Voreinstellung", "Ustawienie"), selection: Binding(get: { music.tonePreset }, set: { music.tonePreset = $0 })) {
                    if music.tonePreset < 0 { Text(music.say("Свой", "Own", "Свій", "Eigene", "Własne")).tag(-1) }
                    ForEach(0..<8) { i in Text(presets[i]).tag(i) }
                }
            }
            Section {
                HStack(spacing: 0) {
                    ForEach(0..<5) { i in
                        ToneBar(level: music.bands[i], name: names[i]) { music.turn(band: i, to: $0) }.frame(maxWidth: .infinity)
                    }
                }
                .padding(.vertical, 8)
            } header: { Text(music.say("Частоты, Гц", "Frequencies, Hz", "Частоти, Гц", "Frequenzen, Hz", "Częstotliwości, Hz")) }
                .disabled(!music.tones)
            Section(music.say("Низкие", "Deep tones", "Низькі", "Tiefen", "Niskie")) {
                Slider(value: Binding(get: { music.bass }, set: { music.bass = $0 }), in: 0...1, step: 0.05)
            }
            .disabled(!music.tones)
        }
        .navigationTitle(music.say("Эквалайзер", "Equalizer", "Еквалайзер", "Equalizer", "Korektor"))
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// One band: a bar which fills upwards or downwards from its middle.
struct ToneBar: View {
    let level: Double
    let name: String
    let turn: (Double) -> Void
    @State private var held = false

    var body: some View {
        let tall = 170.0
        let far = tall / 2 * level / 12
        return VStack(spacing: 8) {
            Text(level == 0 ? "0" : String(format: "%+.0f", level)).font(.caption).monospacedDigit().foregroundStyle(held ? .primary : .secondary)
            ZStack {
                Capsule().fill(Color("fill")).frame(width: 44, height: tall)
                Rectangle().fill(.tint).frame(width: 44, height: max(3, abs(far))).offset(y: -far / 2)
            }
            .frame(width: 44, height: tall)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .scaleEffect(held ? 1.05 : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.7), value: held)
            .highPriorityGesture(DragGesture(minimumDistance: 0)
                .onChanged { g in
                    held = true
                    let v = max(-12, min(12, ((tall / 2 - g.location.y) / (tall / 2) * 12).rounded()))
                    if v != level { turn(v) }
                }
                .onEnded { _ in held = false })
            Text(name).font(.caption).foregroundStyle(.secondary)
        }
    }
}
