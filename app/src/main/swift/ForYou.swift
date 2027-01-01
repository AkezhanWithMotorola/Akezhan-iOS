// The first thing on the page of the songs: what the listener may like, as large cards. Under them lie the songs of the card which stands in front.
import SwiftUI

struct Mix: Identifiable {
    let id: String
    let title: String
    let songs: [Song]

    var names: String {
        var all: [String] = []
        for s in songs {
            let n = leader(s.artist)
            if !n.isEmpty && !all.contains(n) { all.append(n) }
            if all.count == 4 { break }
        }
        return all.joined(separator: ", ")
    }
}

/// The one who comes first: "A feat. B", "A, C" are A.
func leader(_ artist: String) -> String {
    var name = artist
    for sign in [", ", " & ", " feat", " ft.", "; ", " x ", " / "] {
        if let r = name.range(of: sign) { name = String(name[..<r.lowerBound]) }
    }
    return name.trimmingCharacters(in: .whitespaces)
}

/// What the app tells about it, and what it wants to hear.
@Observable final class ForYou {
    var mixes: [Mix] = []
    var now: String?
    var isPlaying = false
    /// New ones are looked for.
    var isFilling = false
    /// Songs which bear the mark [E].
    var explicit: Set<String> = []
    /// The colour of the app.
    var tint = 0xFF375F
    var language: Any?
    private var picked: String?
    @ObservationIgnored var play: (Mix, Int) -> Void = { _, _ in }
    @ObservationIgnored var more: (Song) -> Void = { _ in }
    @ObservationIgnored var refresh: () -> Void = {}

    var front: Mix? { mixes.first { $0.id == picked } ?? mixes.first }
    func pick(_ m: Mix) { withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) { picked = m.id } }

    func song(_ id: String) -> Song? {
        for m in mixes { if let s = m.songs.first(where: { $0.id == id }) { return s } }
        return nil
    }

    func plays(_ m: Mix) -> Bool { now != nil && m.songs.contains { $0.id == now } }

    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String { said(language, ru, en, uk, de, pl) }
}

struct ForYouView: View {
    let model: ForYou

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if model.mixes.isEmpty {
                HStack(spacing: 12) {
                    ProgressView()
                    Text(model.say("Подбираю музыку под твой вкус", "Looking for music you may like", "Добираю музику під твій смак", "Suche Musik nach deinem Geschmack", "Dobieram muzykę do twojego gustu")).font(.subheadline).foregroundStyle(.secondary)
                }
                .padding(.horizontal, 18)
                .frame(height: 72)
            } else {
                heading.padding(.horizontal, 18).frame(height: 48)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        ForEach(model.mixes) { mix in MixCard(model: model, mix: mix) }
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 4)
                    .padding(.bottom, 22)
                }
                if let mix = model.front { SongShelf(model: model, mix: mix) }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .tint(Color(hex: model.tint))
    }

    private var heading: some View {
        HStack {
            Text(model.say("Миксы", "Mixes", "Мікси", "Mixe", "Miksy")).font(.title2.bold())
            Spacer()
            if model.isFilling { ProgressView().frame(width: 40, height: 40) } else {
                Button { model.refresh() } label: { Image(systemName: "arrow.clockwise").font(.system(size: 17, weight: .semibold)).foregroundStyle(.secondary).frame(width: 40, height: 40) }
                    .buttonStyle(Sinking())
                    .accessibilityLabel(model.say("Подобрать заново", "Choose again", "Підібрати знову", "Neu auswählen", "Dobierz ponownie"))
            }
        }
    }
}

/// A mix as a large card: its covers, and its name on them.
struct MixCard: View {
    let model: ForYou
    let mix: Mix

    var body: some View {
        let front = model.front?.id == mix.id
        return Button { model.pick(mix) } label: {
            ZStack(alignment: .bottomLeading) {
                VStack(spacing: 0) {
                    Mosaic(songs: mix.songs, size: 226, radius: 0)
                    Rectangle().fill(.black).frame(width: 226, height: 54)
                }
                LinearGradient(colors: [.clear, .clear, .clear, .black.opacity(0.4), .black, .black], startPoint: .top, endPoint: .bottom)
                HStack(alignment: .bottom, spacing: 10) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(mix.title).font(.system(size: mix.title.count > 24 ? 17 : 21, weight: .bold)).lineLimit(3)
                        Text(mix.names).font(.footnote).opacity(0.75).lineLimit(1)
                    }
                    Spacer()
                    Button { model.play(mix, 0) } label: {
                        ZStack {
                            if model.plays(mix) { Dancing(on: model.isPlaying, height: 16) } else { Image(systemName: "play.fill").font(.system(size: 18)) }
                        }
                        .frame(width: 42, height: 42)
                        .background(.white.opacity(0.24), in: Circle())
                    }
                    .buttonStyle(Sinking())
                    .accessibilityLabel(model.say("Слушать", "Play", "Слухати", "Spielen", "Odtwórz") + ": " + mix.title)
                }
                .foregroundStyle(.white)
                .padding(14)
            }
            .frame(width: 226, height: 280)
            .clipShape(RoundedRectangle(cornerRadius: 24))
            .shadow(color: .black.opacity(front ? 0.26 : 0.12), radius: front ? 14 : 7, y: front ? 7 : 3)
            .scaleEffect(front || model.mixes.count == 1 ? 1 : 0.95)
        }
        .buttonStyle(Sinking())
    }
}

/// The songs of the card in front.
struct SongShelf: View {
    let model: ForYou
    let mix: Mix

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 12) {
                ForEach(Array(mix.songs.prefix(20).enumerated()), id: \.offset) { i, song in
                    let on = model.now == song.id
                    Button { model.play(mix, i) } label: {
                        VStack(alignment: .leading, spacing: 1) {
                            Cover(song: song, size: 132, radius: 16)
                                .overlay {
                                    if on {
                                        ZStack {
                                            RoundedRectangle(cornerRadius: 16).fill(.black.opacity(0.42))
                                            Dancing(on: model.isPlaying, height: 26)
                                        }
                                    }
                                }
                                .padding(.bottom, 6)
                            HStack(spacing: 5) {
                                Text(song.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(on ? .tint : .primary)
                                if model.explicit.contains(song.id) { ExplicitMark() }
                            }
                            Text(song.artist).font(.footnote).foregroundStyle(.secondary)
                        }
                        .lineLimit(1)
                        .frame(width: 132, alignment: .leading)
                    }
                    .buttonStyle(Sinking())
                    .onLongPressGesture { model.more(song) }
                }
            }
            .padding(.horizontal, 18)
        }
        .id(mix.id)
    }
}

/// The mark [E] beside a name.
struct ExplicitMark: View {
    var body: some View {
        Text("E").font(.system(size: 9, weight: .bold)).foregroundStyle(.secondary)
            .frame(width: 14, height: 14)
            .background(.primary.opacity(0.14), in: RoundedRectangle(cornerRadius: 3.5))
            .accessibilityLabel("Explicit")
    }
}
