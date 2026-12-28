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
    @Environment(\.dismiss) private var dismiss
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
                Section(music.say("Воспроизведение", "Playback", "Відтворення", "Wiedergabe", "Odtwarzanie")) {
                    Toggle(isOn: Binding(get: { music.shuffles }, set: { music.shuffles = $0 })) { Badge(icon: "shuffle", color: .orange, name: music.say("Вперемешку", "Shuffle", "Упереміш", "Zufall", "Losowo")) }
                    Toggle(isOn: Binding(get: { music.goesOn }, set: { music.goesOn = $0 })) { Badge(icon: "infinity", color: .purple, name: music.say("Продолжать похожим", "Go on with similar songs", "Продовжувати схожим", "Ähnlich weiter", "Kontynuuj podobnymi")) }
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Badge(icon: "speedometer", color: .blue, name: music.say("Скорость", "Speed", "Швидкість", "Tempo", "Szybkość"))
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
                    Toggle(isOn: Binding(get: { music.snows }, set: { music.snows = $0 })) { Badge(icon: "snowflake", color: .cyan, name: music.say("Снег", "Snow", "Сніг", "Schnee", "Śnieg")) }
                } header: { Text(music.say("Вид", "Look", "Вигляд", "Aussehen", "Wygląd")) } footer: {
                    Text(music.say("Снег идёт в основном интерфейсе AkeHook.", "It snows in the main interface of AkeHook.", "Сніг іде в основному інтерфейсі AkeHook.", "Es schneit in der normalen Oberfläche von AkeHook.", "Śnieg pada w głównym interfejsie AkeHook."))
                }
                Section {
                    Badge(icon: "swift", color: .orange, name: music.say("Написано на Swift", "Written in Swift", "Написано на Swift", "In Swift geschrieben", "Napisane w Swift"))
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
