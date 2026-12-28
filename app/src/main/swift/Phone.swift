// The player of the app as the screens know it. Whatever is read here is watched, so the screens follow it.
import SwiftUI

@Observable final class PhoneMusic: Music {
    @ObservationIgnored let player: Player
    @ObservationIgnored private let context: Context
    @ObservationIgnored private let loudness: Loudness
    @ObservationIgnored private var known: [String: Song] = [:]
    @ObservationIgnored let scope = Scope()

    /** The words follow this: the language of the app. */
    var language: Any?
    private var typed = ""
    private var loud = 0.0
    private var continues: Bool
    private var minutes = 0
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
    @ObservationIgnored private var linesNow: Kept<[Line]>!
    @ObservationIgnored private var foundNow: Kept<[Track]>!

    init(player: Player, context: Context, language: Any?) {
        self.player = player
        self.context = context
        self.language = language
        loudness = Loudness(context)
        continues = suggestionsGoOn(context)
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
            player.mixes.enumerated().map { i, m in Shelf(id: "\(i) \(m.title)", title: m.title, tracks: self.tracks(m.songs)) }
        }
        playlistsNow = Kept { [unowned self] in player.playlists.map { Shelf(id: $0.id, title: $0.name, tracks: self.tracks($0.songs)) } }
        albumsNow = Kept { [unowned self] in gatherAlbums(self.songsNow.value) }
        artistsNow = Kept { [unowned self] in gatherArtists(self.songsNow.value) }
        queueNow = Kept { [unowned self] in self.tracks(player.queue) }
        linesNow = Kept {
            player.lyrics.filter { !$0.translates && $0.at > 0 }.enumerated().map { i, l in Line(id: i, start: Double(l.at) / 1000, text: l.text) }
        }
        foundNow = Kept { [unowned self] in self.tracks(player.found) }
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
    var lines: [Line] { linesNow.value }
    var found: [Track] { foundNow.value }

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
    var sleep: Int {
        get { player.fallsAsleep ? minutes : 0 }
        set { minutes = newValue; player.setSleep(newValue) }
    }
    var repeats: Int {
        switch player.repeats {
        case "OFF": 0
        case "ONE": 1
        default: 2
        }
    }

    var query: String {
        get { typed }
        set { typed = newValue; player.search(newValue) }
    }
    var isSearching: Bool { player.searches }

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

    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String { said(language, ru, en, uk, de, pl) }
}

/** The interface in the app: Android gives it a place on the screen. */
final class Door {
    let music: PhoneMusic
    private let context: Context

    init(player: Player, context: Context, language: Any?) {
        self.context = context
        connect(context)
        music = PhoneMusic(player: player, context: context, language: language)
    }

    func host(context: Context, dark: Bool, close: @escaping () -> Void) -> Host {
        give(context)
        let h = Host(app: AkeHookApp(music: music), dark: dark, close: close)
        let music = music, app = self.context
        h.words = { Door.word($0, music) }
        h.buzzes = { [unowned h] kind in feel(h, kind == "on" ? "ON" : kind == "off" ? "OFF" : kind == "snap" ? "SNAP" : "TICK") }
        h.covers = { id, side, ready in
            guard let s = music.song(id) else { return nil }
            return cover(app, music.scope, s, side, ready)
        }
        return h
    }

    func leave() { music.scope.end() }

    /** What the engine itself has to say. */
    private static func word(_ name: String, _ m: Music) -> String {
        switch name {
        case "back": m.say("Назад", "Back", "Назад", "Zurück", "Wstecz")
        case "cancel": m.say("Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj")
        case "delete": m.say("Удалить", "Delete", "Видалити", "Löschen", "Usuń")
        case "copy": m.say("Скопировать", "Copy", "Копіювати", "Kopieren", "Kopiuj")
        case "cut": m.say("Вырезать", "Cut", "Вирізати", "Ausschneiden", "Wytnij")
        default: m.say("Вставить", "Paste", "Вставити", "Einsetzen", "Wklej")
        }
    }
}
