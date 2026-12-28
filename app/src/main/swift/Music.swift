// What the screens know about music. The app implements `Music` in Kotlin, see swiftui/SwiftMusic.kt.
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

struct Shelf: Identifiable {
    let id: String
    let title: String
    let tracks: [Track]
}

protocol Music: AnyObject {
    var songs: [Track] { get }
    var loved: [Track] { get }
    var recent: [Track] { get }
    var shelves: [Shelf] { get }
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

    /// The words in the language of the app.
    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String
}

func clock(_ seconds: Double) -> String {
    let s = Int(max(0, seconds))
    return String(format: "%d:%02d", s / 60, s % 60)
}
