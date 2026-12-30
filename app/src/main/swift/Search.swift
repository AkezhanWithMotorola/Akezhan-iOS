import SwiftUI

struct SearchScreen: View {
    let music: Music

    private struct Genre: Identifiable {
        let id: String
        let name: String
        let icon: String
        let from: Int
        let to: Int
    }

    private var genres: [Genre] {
        [
            Genre(id: "pop", name: music.say("Поп", "Pop", "Поп", "Pop", "Pop"), icon: "sparkles", from: 0xFF5E7E, to: 0xE0246A),
            Genre(id: "hip hop", name: music.say("Хип-хоп", "Hip-hop", "Хіп-хоп", "Hip-Hop", "Hip-hop"), icon: "mic.fill", from: 0xF7A23B, to: 0xD9601A),
            Genre(id: "phonk", name: music.say("Фонк", "Phonk", "Фонк", "Phonk", "Phonk"), icon: "speedometer", from: 0x7A5CF5, to: 0x4A24B8),
            Genre(id: "rock", name: music.say("Рок", "Rock", "Рок", "Rock", "Rock"), icon: "bolt.fill", from: 0xE5484D, to: 0x8F1D2C),
            Genre(id: "electronic", name: music.say("Электроника", "Electronic", "Електроніка", "Elektronisch", "Elektronika"), icon: "waveform", from: 0x2AB7CA, to: 0x136F92),
            Genre(id: "k-pop", name: "K-pop", icon: "star.fill", from: 0xF178B6, to: 0xA63A92),
            Genre(id: "lo-fi", name: music.say("Лоу-фай", "Lo-fi", "Лоу-фай", "Lo-Fi", "Lo-fi"), icon: "headphones", from: 0x5B8C7B, to: 0x2C5A50),
            Genre(id: "kazakh music", name: music.say("Казахская", "Kazakh", "Казахська", "Kasachisch", "Kazachska"), icon: "sun.max.fill", from: 0x3FA9F5, to: 0x1466B8),
            Genre(id: "workout music", name: music.say("Тренировка", "Workout", "Тренування", "Training", "Trening"), icon: "flame.fill", from: 0xFF7A45, to: 0xC22F2F),
            Genre(id: "sleep music", name: music.say("Для сна", "Sleep", "Для сну", "Schlaf", "Do snu"), icon: "moon.fill", from: 0x4C5FD7, to: 0x27307E),
        ]
    }

    var body: some View {
        let near = music.query.isEmpty ? [] : Array(matching(music.songs, music.query).prefix(3))
        return NavigationStack {
            List {
                if music.query.isEmpty { tiles } else {
                    Picker("", selection: Binding(get: { music.place }, set: { music.place = $0 })) {
                        Text("YouTube Music").tag(0)
                        Text("SoundCloud").tag(1)
                    }
                    .pickerStyle(.segmented)
                    .padding(.vertical, 6)
                    .listRowSeparator(.hidden)
                    if !near.isEmpty {
                        Section(music.say("В медиатеке", "In your library", "У медіатеці", "In deiner Mediathek", "W twojej bibliotece")) {
                            ForEach(near) { track in TrackRow(music: music, track: track, list: near) }
                        }
                    }
                    if music.isSearching {
                        HStack { Spacer(); ProgressView(); Spacer() }.padding(.vertical, 30).listRowSeparator(.hidden)
                    } else if music.found.isEmpty && near.isEmpty {
                        Nothing(icon: "magnifyingglass", title: music.say("Ничего не нашлось", "Nothing found", "Нічого не знайдено", "Nichts gefunden", "Nic nie znaleziono"), text: "«\(music.query)»").listRowSeparator(.hidden)
                    } else if !music.found.isEmpty {
                        Section(music.place == 1 ? "SoundCloud" : "YouTube Music") {
                            ForEach(music.found) { track in TrackRow(music: music, track: track, list: music.found) }
                        }
                    }
                }
            }
            .listStyle(.plain)
            .navigationTitle(music.say("Поиск", "Search", "Пошук", "Suche", "Szukaj"))
            .searchable(text: Binding(get: { music.query }, set: { music.query = $0 }), prompt: music.say("Песни, артисты, альбомы", "Songs, artists, albums", "Пісні, артисти, альбоми", "Titel, Künstler, Alben", "Utwory, wykonawcy, albumy"))
        }
    }

    @ViewBuilder private var tiles: some View {
        Text(music.say("По жанрам", "By genre", "За жанрами", "Nach Genre", "Według gatunku")).font(.title2.bold()).padding(.top, 8).listRowSeparator(.hidden)
        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
            ForEach(genres) { g in
                Button { music.query = g.id } label: {
                    ZStack(alignment: .bottomLeading) {
                        LinearGradient(colors: [Color(hex: g.from), Color(hex: g.to)], startPoint: .topLeading, endPoint: .bottomTrailing)
                        Image(systemName: g.icon).font(.system(size: 62)).opacity(0.28).rotationEffect(.degrees(-14)).offset(x: 104, y: -22)
                        Text(g.name).font(.system(size: 17, weight: .bold)).padding(12)
                    }
                    .foregroundStyle(.white)
                    .frame(height: 104)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                }
                .buttonStyle(Sinking())
            }
        }
        .listRowSeparator(.hidden)
    }
}
