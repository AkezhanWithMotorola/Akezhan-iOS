import Darwin
import Foundation

// The players of iOS under their own names, over the bus. Who writes `import AVFoundation` gets these: see avfoundation.swift of the translator.

/** A moment: so many parts of a second. */
struct CMTime: Hashable {
    let value: Int
    let timescale: Int32
    init(value: Int, timescale: Int32) { self.value = value; self.timescale = timescale }
    init(seconds: Double, preferredTimescale: Int32) {
        value = seconds.isFinite ? Int((seconds * Double(preferredTimescale)).rounded()) : 0
        timescale = seconds.isFinite ? preferredTimescale : 0
    }
    /** Not a number as long as nobody knows. */
    var seconds: Double { timescale == 0 ? Double.nan : Double(value) / Double(timescale) }
    var isValid: Bool { timescale != 0 }
}

/** What opens an address. Only tests put something else here. */
enum Recordings {
    static var opens: ((URL) -> Decoder)?
    static var count = 0

    /** Files are read by the kernel, everything else comes over the network. */
    static func item(_ url: URL, _ bus: Bus) -> Item {
        count += 1
        let id = "\(count)"
        if let f = opens { return Item(id, { f(url) }, bus: bus) }
        if url.isFileURL { return Item(id, { PhoneDecoder(FileSource(path: url.path)) }, bus: bus) }
        let line = Line(url, NSTemporaryDirectory() + "av-\(getpid())-\(id).part")
        let i = Item(id, { line.open() }, bus: bus)
        i.cancel = { line.stop() }
        return i
    }
}

/** One song on its way through the network, which may be given up while it is being opened. */
private final class Line {
    private let url: URL
    private let path: String
    private let gate = NSLock()
    private var source: NetSource?
    private var stopped = false
    init(_ url: URL, _ path: String) { self.url = url; self.path = path }
    func open() -> Decoder {
        let u = url.absoluteString
        let s = NetSource(path: path) { Address(url: u, agent: "") }
        gate.lock()
        source = s
        let late = stopped
        gate.unlock()
        if late { s.close() }
        return PhoneDecoder(s)
    }
    func stop() {
        gate.lock()
        stopped = true
        let s = source
        gate.unlock()
        s?.close()
    }
}

enum AVPlayerItemStatus { case unknown, readyToPlay, failed }
enum AVPlayerStatus { case unknown, readyToPlay, failed }
enum AVPlayerTimeControlStatus { case paused, waitingToPlayAtSpecifiedRate, playing }

final class AVPlayerItem {
    let url: URL
    fileprivate(set) var status = AVPlayerItemStatus.unknown
    fileprivate(set) var length = Double.nan
    fileprivate(set) var why: String?
    init(url: URL) { self.url = url }
    var duration: CMTime { CMTime(seconds: length, preferredTimescale: 1000) }
}

/** AVPlayer and AVQueuePlayer: the songs of the second one follow each other without a gap. */
class AVPlayer {
    private let bus: Bus
    private let track: Track
    private var list: [AVPlayerItem] = []
    /** What the track calls the first song of the list, and the one behind it. */
    private var here = ""
    private var behind = ""
    private var wanted = 0.0
    private var loud = 1.0
    private var watchers: [Int: Watcher] = [:]
    private var number = 0
    /** Called when a song has been heard to its end. iOS sends a notification then. */
    var didPlayToEnd: ((AVPlayerItem) -> Void)?

    init(items: [AVPlayerItem] = [], bus: Bus = Home.bus()) {
        self.bus = bus
        track = Track(bus: bus)
        track.changed = { [weak self] in self?.look() }
        list = items
        if !items.isEmpty { begin(0) }
    }

    var currentItem: AVPlayerItem? { list.first }
    func items() -> [AVPlayerItem] { list }
    func replaceCurrentItem(with item: AVPlayerItem?) {
        if !list.isEmpty { list.removeFirst() }
        if let item { list.insert(item, at: 0) }
        begin(0)
    }
    func insert(_ item: AVPlayerItem) {
        list.append(item)
        if list.count == 1 { begin(0) } else if list.count == 2 { follow() }
    }
    func removeAllItems() { list = []; begin(0) }
    func advanceToNextItem() {
        if !list.isEmpty { list.removeFirst() }
        begin(0)
    }

    func play() { rate = 1 }
    func pause() { rate = 0 }
    /** 0 is silence, 2 twice as fast and as high as before. */
    var rate: Float {
        get { Float(wanted) }
        set {
            wanted = Double(newValue)
            if wanted > 0 { track.pace(wanted); track.play() } else { track.pause() }
            for w in watchers.values { w.wake() }
        }
    }
    var volume: Float {
        get { Float(loud) }
        set { loud = Double(newValue); track.volume(isMuted ? 0 : loud) }
    }
    var isMuted = false { didSet { track.volume(isMuted ? 0 : loud) } }

    func currentTime() -> CMTime { CMTime(seconds: track.position, preferredTimescale: 1000) }
    func seek(to t: CMTime) { if t.isValid { track.seek(t.seconds) } }
    func seek(to t: CMTime, completionHandler: @escaping (Bool) -> Void) {
        seek(to: t)
        DispatchQueue.main.async { completionHandler(true) }
    }

    var status: AVPlayerStatus {
        guard let i = list.first else { return .unknown }
        switch i.status {
        case .unknown: return .unknown
        case .readyToPlay: return .readyToPlay
        case .failed: return .failed
        }
    }
    var timeControlStatus: AVPlayerTimeControlStatus {
        if wanted <= 0 || list.isEmpty { return .paused }
        switch track.phase {
        case .ready: return .playing
        case .waiting: return .waitingToPlayAtSpecifiedRate
        case .idle, .over: return .paused
        }
    }

    /** Told again and again while it plays, on the main thread. */
    func addPeriodicTimeObserver(forInterval every: CMTime, using block: @escaping (CMTime) -> Void) -> Int {
        number += 1
        let w = Watcher(self, max(0.01, every.seconds), block)
        watchers[number] = w
        w.wake()
        return number
    }
    func removeTimeObserver(_ n: Int) { watchers.removeValue(forKey: n)?.stop() }

    /** iOS does this when nobody holds the player any more. Here it is said. */
    func close() {
        for w in watchers.values { w.stop() }
        watchers = [:]
        list = []
        track.close()
    }

    var isRunning: Bool { wanted > 0 && track.phase == .ready }

    private func begin(_ at: Double) {
        behind = ""
        guard let i = list.first else { here = ""; track.open(nil, at: 0); return }
        let r = Recordings.item(i.url, bus)
        here = r.id
        track.open(r, at: at)
        if wanted > 0 { track.play() }
        follow()
    }
    private func follow() {
        guard list.count > 1 else { behind = ""; track.follow(nil); return }
        let r = Recordings.item(list[1].url, bus)
        behind = r.id
        track.follow(r)
    }
    private func look() {
        if !behind.isEmpty && track.id == behind {
            let old = list.removeFirst()
            here = behind
            behind = ""
            follow()
            didPlayToEnd?(old)
        }
        guard let i = list.first, track.id == here else { return }
        if track.duration > 0 { i.length = track.duration }
        switch track.phase {
        case .ready: i.status = .readyToPlay
        case .idle:
            if let t = track.trouble, i.status != .failed { i.status = .failed; i.why = t.text; wanted = 0 }
        case .over:
            if wanted > 0 {
                wanted = 0
                track.pause()
                didPlayToEnd?(i)
            }
        case .waiting: break
        }
        for w in watchers.values { w.wake() }
    }
}

private final class Watcher {
    private weak var player: AVPlayer?
    private let every: Double
    private let block: (CMTime) -> Void
    private var runs = false
    private var stopped = false
    init(_ p: AVPlayer, _ every: Double, _ block: @escaping (CMTime) -> Void) { player = p; self.every = every; self.block = block }
    func wake() { if !runs && !stopped { runs = true; tick() } }
    func stop() { stopped = true }
    private func tick() {
        DispatchQueue.main.async {
            guard let p = self.player, !self.stopped else { self.runs = false; return }
            self.block(p.currentTime())
            if p.isRunning { DispatchQueue.main.asyncAfter(deadline: .now() + self.every) { self.tick() } } else { self.runs = false }
        }
    }
}

protocol AVAudioPlayerDelegate: AnyObject {
    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool)
}

/** One sound from a file, as often as wished. */
final class AVAudioPlayer {
    let url: URL
    private let player: AVPlayer
    private var item: AVPlayerItem
    private var left = 0
    weak var delegate: AVAudioPlayerDelegate?
    /** How often it comes again: 0 not at all, less than nothing without end. */
    var numberOfLoops = 0
    var enableRate = false
    private var speed: Float = 1

    init(contentsOf url: URL, bus: Bus = Home.bus()) {
        self.url = url
        item = AVPlayerItem(url: url)
        player = AVPlayer(items: [item], bus: bus)
        player.didPlayToEnd = { [weak self] _ in self?.end() }
    }
    func prepareToPlay() -> Bool { item.status != .failed }
    func play() -> Bool {
        if item.status == .failed { return false }
        if !isPlaying { left = numberOfLoops }
        player.rate = enableRate ? speed : 1
        return true
    }
    func pause() { player.pause() }
    func stop() { player.pause() }
    var isPlaying: Bool { player.rate > 0 }
    var currentTime: Double {
        get { player.currentTime().seconds }
        set { player.seek(to: CMTime(seconds: newValue, preferredTimescale: 1000)) }
    }
    var duration: Double { item.length.isNaN ? 0 : item.length }
    var volume: Float { get { player.volume } set { player.volume = newValue } }
    var rate: Float {
        get { speed }
        set { speed = newValue; if isPlaying && enableRate { player.rate = newValue } }
    }
    func close() { player.close() }

    private func end() {
        player.seek(to: CMTime(value: 0, timescale: 1))
        if left != 0 {
            if left > 0 { left -= 1 }
            player.rate = enableRate ? speed : 1
        } else { delegate?.audioPlayerDidFinishPlaying(self, successfully: true) }
    }
}

/** Whether the app may be heard now. */
final class AVAudioSession {
    static let shared = AVAudioSession()
    private var focus: Focus?
    /** 1 play, 0 pause until told, -1 stop, -2 more quietly, -3 the headphones were pulled out. iOS sends notifications then. */
    var interruption: ((Int) -> Void)?
    func setActive(_ on: Bool) {
        guard let c = Home.context else { return }
        if focus == nil { focus = Focus(c) { [weak self] n in self?.interruption?(n) } }
        if on { _ = focus?.ask() } else { focus?.leave() }
    }
}

/** The phone it runs on. The app says once which one. */
enum Home {
    static var context: Context?
    /** The bus of the app, with the speaker of the phone at its end. */
    static func bus() -> Bus {
        let b = Bus.shared
        if b.speaker == nil, let c = context { b.speaker = PhoneSpeaker(session: newSession(c)) }
        return b
    }
    static var session: Int { (Bus.shared.speaker as? PhoneSpeaker)?.session ?? 0 }
}
