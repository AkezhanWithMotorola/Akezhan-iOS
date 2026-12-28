// What the screens know about music. Phone.swift gives it to them from the player of the app.
import SwiftUI

struct Track: Identifiable, Hashable {
    let id: String
    let title: String
    let artist: String
    let album: String
    let seconds: Double
}

struct Line: Identifiable, Hashable {
    let id: Int
    let start: Double
    let text: String
}

/// Songs which belong together: an album, an artist, a playlist, a mix.
struct Shelf: Identifiable {
    let id: String
    let title: String
    let tracks: [Track]

    var artist: String { tracks.first?.artist ?? "" }
    var seconds: Double { tracks.reduce(0) { $0 + $1.seconds } }
}

protocol Music: AnyObject {
    var songs: [Track] { get }
    var loved: [Track] { get }
    var recent: [Track] { get }
    var shelves: [Shelf] { get }
    var playlists: [Shelf] { get }
    var albums: [Shelf] { get }
    var artists: [Shelf] { get }
    var queue: [Track] { get }

    var now: Track? { get }
    var isPlaying: Bool { get }
    var position: Double { get }
    var length: Double { get }
    var lines: [Line] { get }
    /// The two colours of the cover, 0xRRGGBB.
    var light: Int { get }
    var deep: Int { get }
    /// In which formats the album exists, the best first: "Lossless", "Dolby Atmos".
    var formats: [String] { get }

    var volume: Double { get set }
    var speed: Double { get set }
    var shuffles: Bool { get set }
    var goesOn: Bool { get set }
    var snows: Bool { get set }
    var sleep: Int { get set }
    var repeats: Int { get }

    var query: String { get set }
    var found: [Track] { get }
    var isSearching: Bool { get }

    func play(_ track: Track, from list: [Track])
    func toggle()
    func next()
    func back()
    func seek(to seconds: Double)
    func turnRepeat()
    func likes(_ track: Track) -> Bool
    func like(_ track: Track)
    func playNext(_ track: Track)
    func leaveQueue(at index: Int)
    func makePlaylist(_ name: String, with track: Track?)
    func add(_ track: Track, to list: Shelf)
    func remove(_ track: Track, from list: Shelf)

    /// The words in the language of the app.
    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String
}

func clock(_ seconds: Double) -> String {
    let s = Int(max(0, seconds))
    return String(format: "%d:%02d", s / 60, s % 60)
}

/// Songs in groups by a name, in the order in which the names first appear. Those without a name are left out.
private func grouped(_ all: [Track], _ kind: String, by name: (Track) -> String) -> [Shelf] {
    var order: [String] = []
    var names: [String: String] = [:]
    var groups: [String: [Track]] = [:]
    for t in all {
        let n = name(t).trimmingCharacters(in: .whitespaces)
        let key = n.lowercased()
        if key.isEmpty || key.hasPrefix("<unknown") || key == "unknown" { continue }
        if groups[key] == nil {
            order.append(key)
            names[key] = n
        }
        groups[key, default: []].append(t)
    }
    return order.map { Shelf(id: kind + $0, title: names[$0]!, tracks: groups[$0]!) }
}

func gatherAlbums(_ all: [Track]) -> [Shelf] { grouped(all, "album ") { $0.album } }

/// A song of two artists stands with the one named first.
func gatherArtists(_ all: [Track]) -> [Shelf] {
    grouped(all, "artist ") { leader($0.artist) }.sorted { $0.title.lowercased() < $1.title.lowercased() }
}

func leader(_ names: String) -> String { names.components(separatedBy: ", ").first ?? names }

extension Music {
    func count(_ n: Int) -> String {
        let one = n % 10 == 1 && n % 100 != 11
        let few = (2...4).contains(n % 10) && !(12...14).contains(n % 100)
        return "\(n) " + say(one ? "песня" : few ? "песни" : "песен", n == 1 ? "song" : "songs", one ? "пісня" : few ? "пісні" : "пісень", "Titel", n == 1 ? "utwór" : few ? "utwory" : "utworów")
    }

    func minutes(_ seconds: Double) -> String {
        let m = max(1, Int(seconds / 60))
        let short = say("мин", "min", "хв", "Min.", "min")
        return m < 60 ? "\(m) \(short)" : "\(m / 60) " + say("ч", "h", "год", "Std.", "godz.") + " \(m % 60) \(short)"
    }

    func start(_ all: [Track], mixed: Bool = false) {
        let list = mixed ? all.shuffled() : all
        if let first = list.first { play(first, from: list) }
    }
}
