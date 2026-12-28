import Darwin
import Foundation

/** The picture of a video: MediaCodec draws it on a surface, and every frame waits until its sound is heard. */
final class Picture {
    private let make: () -> MediaDataSource
    private let clock: () -> Double
    private let runs: () -> Bool
    private let gate = NSCondition()
    private var goal = -1.0
    private var closed = false
    private(set) var width = 0
    private(set) var height = 0
    var sized: ((Int, Int) -> Void)?
    var failed: ((String) -> Void)?
    /** Whether the place still belongs to it, and who wants to know when it does not any more. */
    private(set) var draws = false
    var gone: (() -> Void)?

    /** @param clock the second which is heard now. */
    init(_ make: () -> MediaDataSource, clock: () -> Double, runs: () -> Bool) { self.make = make; self.clock = clock; self.runs = runs }

    func start(on s: Surface, at: Double) {
        goal = at
        draws = true
        let t = Thread {
            let what = tries { self.show(s) }
            let bad = !self.closed
            DispatchQueue.main.async {
                self.draws = false
                if let what, bad { self.failed?(what.text) }
                self.gone?()
            }
        }
        t.name = "Picture"
        t.start()
    }
    func seek(_ to: Double) { gate.lock(); goal = to; gate.broadcast(); gate.unlock() }
    func close() { gate.lock(); closed = true; gate.broadcast(); gate.unlock() }

    private func show(_ s: Surface) {
        let source = make()
        let extractor = MediaExtractor()
        var codec: MediaCodec?
        defer {
            if let c = codec { _ = tries { c.stop() }; c.release() }
            extractor.release()
            source.close()
        }
        extractor.open(source)
        var found = -1
        for i in 0..<extractor.count where found < 0 && extractor.format(i).mime.hasPrefix("video/") { found = i }
        if found < 0 { return }
        let f = extractor.format(found)
        extractor.select(found)
        width = f.whole("width")
        height = f.whole("height")
        if f.has("rotation-degrees") && f.whole("rotation-degrees") % 180 != 0 { let w = width; width = height; height = w }
        let w = width, h = height
        DispatchQueue.main.async { self.sized?(w, h) }
        let c = MediaCodec.decoder(f.mime)
        codec = c
        c.configure(f, s)
        c.start()
        let info = BufferInfo()
        var fed = false
        var over = false
        var fresh = true
        // The first frame after a jump is shown even when nothing plays.
        var still = true
        var from = 0.0
        while true {
            gate.lock()
            while over && goal < 0 && !closed { gate.wait() }
            let to = goal
            goal = -1
            let end = closed
            gate.unlock()
            if end { return }
            if to >= 0 {
                extractor.seek(Int(to * 1e6))
                if !fresh { c.flush() }
                fresh = true; fed = false; over = false; still = true
                from = to - 0.001
            }
            while !fed {
                let i = c.wantsInput(0)
                if i < 0 { break }
                fresh = false
                let n = extractor.read(c.input(i))
                if n < 0 { c.end(i); fed = true } else { c.give(i, n, extractor.time); _ = extractor.advance() }
            }
            let i = c.hasOutput(info, 10_000)
            if i < 0 { continue }
            if info.isLast { over = true }
            let time = Double(info.time) / 1e6
            // It has to begin at a whole picture, and that lies before the wanted place.
            if info.size == 0 || time < from { c.done(i); continue }
            var late = clock() - time
            var stop = false
            while !stop && !still && late < -0.02 {
                gate.lock()
                _ = gate.wait(for: runs() ? min(0.05, -late) : 0.05)
                stop = closed || goal >= 0
                gate.unlock()
                late = clock() - time
            }
            // What comes too late is left out, so that the picture catches up with the sound.
            if !stop && (still || late < 0.06) { c.show(i, clock_gettime_nsec_np(CLOCK_MONOTONIC)); still = false } else { c.done(i) }
        }
    }
}

/** A film: its sound goes to the bus, and its picture keeps to the sound. */
final class Film {
    private let make: () -> MediaDataSource
    private let track: Track
    private var picture: Picture?
    private var ended = false
    private(set) var wanted = false
    private(set) var width = 0
    private(set) var height = 0
    /** On the main thread, whenever something about it is different. */
    var changed: (() -> Void)?
    /** What is wrong with it; then nothing more comes from here. */
    private(set) var trouble: String?

    init(_ make: @escaping () -> MediaDataSource, at: Double, bus: Bus = Home.bus()) {
        self.make = make
        track = Track(bus: bus)
        track.changed = { [weak self] in self?.look() }
        track.open(Item("film", { PhoneDecoder(make()) }, bus: bus), at: at)
    }

    /** Draws there from now on; nil when that place is gone. */
    func show(on s: Surface?) {
        picture?.close()
        picture = nil
        guard let s else { return }
        let t = track
        let p = Picture(make, clock: { t.position }, runs: { t.playing && t.phase == .ready })
        p.sized = { [weak self] w, h in self?.width = w; self?.height = h; self?.changed?() }
        p.failed = { [weak self] what in self?.fails(what) }
        picture = p
        p.start(on: s, at: t.position)
    }
    func play() {
        if ended { seek(0) }
        wanted = true
        track.play()
        changed?()
    }
    func pause() { wanted = false; track.pause(); changed?() }
    func seek(_ to: Double) { ended = false; track.seek(to); picture?.seek(to) }
    func volume(_ v: Double) { track.volume(v) }
    /** [then] comes when somebody else may draw at the same place. */
    func close(then: @escaping () -> Void) {
        track.close()
        let p = picture
        picture = nil
        if let p, p.draws { p.gone = then; p.close() } else { then() }
    }

    var position: Double { track.position }
    var duration: Double { max(0, track.duration) }
    var isPlaying: Bool { wanted && track.phase == .ready }

    private func fails(_ what: String) {
        if trouble != nil { return }
        trouble = what
        changed?()
    }
    private func look() {
        switch track.phase {
        case .over: if !ended { ended = true; wanted = false; track.pause() }
        case .idle: if let t = track.trouble { fails(t.text) }
        case .ready, .waiting: break
        }
        changed?()
    }
}
