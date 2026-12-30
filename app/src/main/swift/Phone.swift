// The player of the app as the screens know it. Whatever is read here is watched, so the screens follow it.
import SwiftUI

@Observable final class PhoneMusic: Music {
    @ObservationIgnored let player: Player
    @ObservationIgnored private let context: Context
    @ObservationIgnored private let loudness: Loudness
    @ObservationIgnored private var known: [String: Song] = [:]
    @ObservationIgnored private let settled: Settled
    /** Android itself asks whether a file may go; the page which holds this one knows how. */
    @ObservationIgnored var eraser: (Song) -> Void = { _ in }
    @ObservationIgnored var goodbye: () -> Void = {}

    /** The words follow this: the language of the app. */
    var language: Any?
    private var typed = ""
    private var loud = 0.0
    private var continues: Bool
    private var source = 0
    private var blends: Bool
    private var toned: Bool
    private var preset: Int
    private(set) var bands: [Double]
    private var deepness: Double
    var notice: Notice?
    var light = 0x6E6E78
    var deep = 0x2A2A32

    @ObservationIgnored private var songsNow: Kept<[Track]>!
    @ObservationIgnored private var lovedNow: Kept<[Track]>!
    @ObservationIgnored private var recentNow: Kept<[Track]>!
    @ObservationIgnored private var shelvesNow: Kept<[Shelf]>!
    @ObservationIgnored private var playlistsNow: Kept<[Shelf]>!
    @ObservationIgnored private var albumsNow: Kept<[Shelf]>!
    @ObservationIgnored private var artistsNow: Kept<[Shelf]>!
    @ObservationIgnored private var queueNow: Kept<[Track]>!
    @ObservationIgnored private var foundNow: Kept<[Track]>!
    @ObservationIgnored private var foundThereNow: Kept<[Track]>!

    init(player: Player, context: Context, language: Any?) {
        self.player = player
        self.context = context
        self.language = language
        loudness = Loudness(context)
        continues = suggestionsGoOn(context)
        blends = blending(context)
        settled = Settled(context)
        let t = Tones(settled)
        toned = t.on
        preset = t.preset
        bands = (0..<5).map { Double(t.band($0)) / 100 }
        deepness = Double(t.bass) / 1000
        songsNow = Kept { [unowned self] in
            let hidden = player.hidden
            return self.tracks(self.everything().filter { !hidden.contains($0.id) })
        }
        lovedNow = Kept { [unowned self] in
            let a = player.loved, b = player.lovedHere, c = player.lovedYt, d = player.lovedSc
            return self.tracks(self.everything().filter { s in a.contains(s.id) || b.contains(s.id) || c.contains(s.id) || d.contains(s.id) })
        }
        recentNow = Kept { [unowned self] in
            var pool: [String: Song] = [:]
            for s in player.recommended + self.everything() { pool[s.id] = s }
            return self.tracks(Array(player.playedIds.compactMap { pool[$0] }.prefix(24)))
        }
        shelvesNow = Kept { [unowned self] in
            let own = suggested.enumerated().map { i, r in Shelf(id: "own \(i)", title: r.title(player), tracks: self.tracks(r.songs)) }
            return own + player.mixes.enumerated().map { i, m in Shelf(id: "\(i) \(m.title)", title: m.title, tracks: self.tracks(m.songs)) }
        }
        playlistsNow = Kept { [unowned self] in player.playlists.map { Shelf(id: $0.id, title: $0.name, tracks: self.tracks($0.songs)) } }
        albumsNow = Kept { [unowned self] in gatherAlbums(self.songsNow.value) }
        artistsNow = Kept { [unowned self] in gatherArtists(self.songsNow.value) }
        queueNow = Kept { [unowned self] in self.tracks(player.queue) }
        foundNow = Kept { [unowned self] in self.tracks(player.found) }
        foundThereNow = Kept { [unowned self] in self.tracks(player.foundThere) }
        loud = level()
    }

    private func everything() -> [Song] { player.allSongs + player.savedYt + player.savedSc }

    private func track(_ s: Song) -> Track {
        known[s.id] = s
        return Track(id: s.id, title: s.title, artist: s.artist, album: s.album, seconds: Double(s.milliseconds) / 1000)
    }
    private func tracks(_ all: [Song]) -> [Track] {
        var seen = Set<String>(), list: [Track] = []
        for s in all where seen.insert(s.id).inserted { list.append(track(s)) }
        return list
    }

    var songs: [Track] { songsNow.value }
    var loved: [Track] { lovedNow.value }
    var recent: [Track] { recentNow.value }
    var shelves: [Shelf] { shelvesNow.value }
    var playlists: [Shelf] { playlistsNow.value }
    var albums: [Shelf] { albumsNow.value }
    var artists: [Shelf] { artistsNow.value }
    var queue: [Track] { queueNow.value }
    var words: [SungLine] { player.lyrics }
    var found: [Track] { source == 1 ? foundThereNow.value : foundNow.value }

    var now: Track? { player.song.map { track($0) } }
    var isPlaying: Bool { player.isPlaying }
    var position: Double { Double(player.position) / 1000 }
    var length: Double { Double(player.duration) / 1000 }
    var formats: [String] {
        guard let s = player.song else { return [] }
        return listed(s)
    }

    private func level() -> Double { Double(loudness.step) / Double(max(1, loudness.most)) }
    /** The keys at the side of the phone turn it, too. */
    func hear() {
        let v = level()
        if abs(v - loud) > 0.6 / Double(max(1, loudness.most)) { loud = v }
    }
    var volume: Double {
        get { loud }
        set {
            loud = newValue
            let step = Int((newValue * Double(loudness.most)).rounded())
            if step != loudness.step { loudness.set(step) }
        }
    }
    var speed: Double {
        get { (player.speed * 100).rounded() / 100 }
        set { player.setSpeed(newValue) }
    }
    var shuffles: Bool {
        get { player.shuffles }
        set { if newValue != player.shuffles { player.turnShuffle() } }
    }
    var goesOn: Bool {
        get { continues }
        set { continues = newValue; player.setGoesOn(newValue) }
    }
    var snows: Bool {
        get { player.snows }
        set { player.setSnows(newValue) }
    }
    var sleepLeft: Int? { player.sleepLeft }
    var sleepTotal: Int { player.sleepTotal }
    func sleep(_ minutes: Int?) { player.setSleep(minutes ?? 0) }
    var repeats: Int {
        switch player.repeats {
        case "OFF": 0
        case "ONE": 1
        default: 2
        }
    }

    var query: String {
        get { typed }
        set { typed = newValue; ask() }
    }
    var place: Int {
        get { source }
        set { source = newValue; ask() }
    }
    private func ask() { if source == 1 { player.searchThere(typed) } else { player.search(typed) } }
    var isSearching: Bool { source == 1 ? player.searchesThere : player.searches }

    var isRefreshing: Bool { suggests || player.feeds || player.scans }
    func refresh() { onMain { self.player.suggest(); self.player.refreshFeed(); self.player.scan() } }

    var theme: Int {
        get { player.theme }
        set { player.setTheme(newValue) }
    }
    var tongue: String {
        get { player.tongue.code }
        set { if let t = allTongues.first(where: { $0.code == newValue }) { player.setTongue(t) } }
    }
    var tongues: [Name] { allTongues.map { Name(id: $0.code, name: $0.code == "system" ? say("Как в телефоне", "As the phone", "Як у телефоні", "Wie das Handy", "Jak w telefonie") : $0.name) } }

    var mixes: Bool {
        get { blends }
        set { blends = newValue; setBlending(context, newValue) }
    }
    var tones: Bool {
        get { toned }
        set { toned = newValue; setTones(newValue, settled) }
    }
    var tonePreset: Int {
        get { preset }
        set {
            if newValue < 0 { return }
            setPreset(newValue, settled)
            hearTones()
            if !toned { tones = true }
        }
    }
    private func hearTones() {
        let t = Tones(settled)
        preset = t.preset
        bands = (0..<5).map { Double(t.band($0)) / 100 }
    }
    func turn(band: Int, to level: Double) {
        setTone(band, Int(level * 100), settled)
        hearTones()
    }
    var bass: Double {
        get { deepness }
        set { deepness = newValue; setBass(Int(newValue * 1000), settled) }
    }

    var radioPlays: Bool { stationPlays }
    var radioTunes: Bool { player.tunes }
    var radioSays: String? { stationSays }
    func turnRadio() { if radioPlays { player.stopRadio() } else { player.startRadio() } }

    var version: String { appVersion }
    var update: String { player.update }
    var updated: Double { player.updated }
    var newVersion: String? { player.newVersion }
    func updateOn() {
        switch player.update {
        case "Available": player.fetchUpdate()
        case "ReadyToInstall": player.install()
        case "Checking", "Downloading": break
        default: player.look()
        }
    }
    func leave() { goodbye() }

    func song(_ id: String) -> Song? { known[id] }
    func play(_ track: Track, from list: [Track]) {
        let all = list.compactMap { known[$0.id] }
        if let at = all.firstIndex(where: { $0.id == track.id }) { player.play(all, at) }
    }
    func toggle() { player.toggle() }
    func next() { player.next() }
    func back() { player.back() }
    func seek(to seconds: Double) { player.seek(Int(seconds * 1000)) }
    func turnRepeat() { player.turnRepeat() }
    func likes(_ track: Track) -> Bool { player.likes(track.id) }
    func like(_ track: Track) { if let s = known[track.id] { player.like(s) } }
    func playNext(_ track: Track) { if let s = known[track.id] { player.playNext(s) } }
    func leaveQueue(at index: Int) { player.leaveQueue(index) }
    func makePlaylist(_ name: String, with track: Track?) { player.makePlaylist(name, track.flatMap { known[$0.id] }.map { [$0] } ?? []) }
    func add(_ track: Track, to list: Shelf) { if let s = known[track.id] { player.add(list.id, s) } }
    func remove(_ track: Track, from list: Shelf) { player.remove(list.id, track.id) }
    func drop(_ list: Shelf) { player.drop(list.id) }
    func isHere(_ track: Track) -> Bool { known[track.id]?.isHere ?? false }
    func isComing(_ track: Track) -> Bool { player.coming.contains(track.id) }
    func fetch(_ track: Track) {
        guard let s = known[track.id] else { return }
        if s.isFromSoundCloud { player.fetchThere(s) } else { player.fetch(s) }
    }
    func hide(_ track: Track) { if let s = known[track.id] { player.hide(s) } }
    func erase(_ track: Track) { if let s = known[track.id] { eraser(s) } }

    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String { said(language, ru, en, uk, de, pl) }
}
