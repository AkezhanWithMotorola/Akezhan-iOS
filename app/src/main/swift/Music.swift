// What the screens know about music. Phone.swift gives it to them from the player of the app.
import SwiftUI

struct Track: Identifiable, Hashable {
    let id: String
    let title: String
    let artist: String
    let album: String
    let seconds: Double
}

/// Songs which belong together: an album, an artist, a playlist, a mix.
struct Shelf: Identifiable {
    let id: String
    let title: String
    let tracks: [Track]

    var artist: String { tracks.first?.artist ?? "" }
    var seconds: Double { tracks.reduce(0) { $0 + $1.seconds } }
}

protocol Music: Sleeper {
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
    /// The words of the song, with the time of every one of them where it is known.
    var words: [SungLine] { get }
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
    var repeats: Int { get }

    var query: String { get set }
    /// Where it is searched: 0 YouTube Music, 1 SoundCloud.
    var place: Int { get set }
    var found: [Track] { get }
    var isSearching: Bool { get }

    var isRefreshing: Bool { get }
    func refresh()

    /// 0 as the phone, 1 dark, 2 light.
    var theme: Int { get set }
    /// The code of the language and all there are.
    var tongue: String { get set }
    var tongues: [Name] { get }
    var mixes: Bool { get set }
    /// The equalizer: five bands from -12 to 12.
    var tones: Bool { get set }
    var tonePreset: Int { get set }
    var bands: [Double] { get }
    func turn(band: Int, to level: Double)
    var bass: Double { get set }

    var radioPlays: Bool { get }
    var radioTunes: Bool { get }
    var radioSays: String? { get }
    func turnRadio()

    /// What is said for a moment above the page.
    var notice: Notice? { get }
    var version: String { get }
    /// "Idle", "Checking", "Available", "Downloading", "ReadyToInstall", "Error", "UpToDate"
    var update: String { get }
    var updated: Double { get }
    var newVersion: String? { get }
    /// Looks for a new version, loads it, installs it: whatever comes next.
    func updateOn()
    /// Back to the usual interface.
    func leave()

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
    func drop(_ list: Shelf)
    /// Is it a file on this phone?
    func isHere(_ track: Track) -> Bool
    func isComing(_ track: Track) -> Bool
    func fetch(_ track: Track)
    func hide(_ track: Track)
    func erase(_ track: Track)
}

/// Something with a name among which one is chosen.
struct Name: Identifiable, Hashable {
    let id: String
    let name: String
}

struct Notice: Equatable {
    let icon: String
    let title: String
    let text: String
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

extension Music {
    func count(_ n: Int) -> String {
        let one = n % 10 == 1 && n % 100 != 11
        let few = (2...4).contains(n % 10) && !(12...14).contains(n % 100)
        return "\(n) " + say(one ? "песня" : few ? "песни" : "песен", n == 1 ? "song" : "songs", one ? "пісня" : few ? "пісні" : "пісень", "Titel", n == 1 ? "utwór" : few ? "utwory" : "utworów")
    }

    func minutes(_ seconds: Double) -> String {
        let m = seconds > 0 ? max(1, Int(seconds / 60)) : 0
        let short = say("мин", "min", "хв", "Min.", "min")
        return m < 60 ? "\(m) \(short)" : "\(m / 60) " + say("ч", "h", "год", "Std.", "godz.") + " \(m % 60) \(short)"
    }

    func start(_ all: [Track], mixed: Bool = false) {
        let list = mixed ? all.shuffled() : all
        if let first = list.first { play(first, from: list) }
    }
}
