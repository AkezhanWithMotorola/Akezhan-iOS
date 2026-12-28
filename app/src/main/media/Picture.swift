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

    /** @param clock the second which is heard now. */
    init(_ make: () -> MediaDataSource, clock: () -> Double, runs: () -> Bool) { self.make = make; self.clock = clock; self.runs = runs }

    func start(on s: Surface, at: Double) {
        goal = at
        let t = Thread {
            let what = tries { self.show(s) }
            if let what, !self.closed { let f = self.failed; DispatchQueue.main.async { f?(what.text) } }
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
            var late = clock() - time
            while info.size > 0 && !still && late < -0.02 {
                gate.lock()
                _ = gate.wait(for: runs() ? min(0.05, -late) : 0.05)
                let stop = closed || goal >= 0
                gate.unlock()
                if stop { break }
                late = clock() - time
            }
            // What comes too late is left out, so that the picture catches up with the sound.
            if info.size > 0 && late < 0.06 { c.show(i, clock_gettime_nsec_np(CLOCK_MONOTONIC)); still = false } else { c.done(i) }
        }
    }
}
