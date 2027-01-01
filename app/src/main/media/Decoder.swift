import Darwin
import Foundation

/** A piece of sound: pairs of values, and where in the recording it begins, in seconds. */
final class Block {
    var data = Samples(16384)
    var frames = 0
    var time = 0.0
    func room(_ n: Int) { if data.count < n * 2 { data = Samples(n * 2) } }
}

/** Makes sound of a recording. Only the thread which reads it asks. */
protocol Decoder: AnyObject {
    var rate: Int { get }
    var channels: Int { get }
    /** Seconds; less than 0 when nobody knows. */
    var duration: Double { get }
    /** Part of it that is here already, 0 to 1. */
    var loaded: Double { get }
    /** What it is, for example audio/flac. */
    var kind: String { get }
    /** Bits in a second and in a sample; 0 when nobody says so. */
    var bitrate: Int { get }
    var bits: Int { get }
    /** Goes to this second or a little before it. */
    func seek(_ to: Double)
    /** False when it is over. A block without frames only means that it takes longer. */
    func next(_ b: Block) -> Bool
    func close()
}

/** MediaExtractor finds the sound in the file, MediaCodec decodes it. */
final class PhoneDecoder: Decoder {
    private let source: MediaDataSource
    private let extractor = MediaExtractor()
    private var codec: MediaCodec?
    private let info = BufferInfo()
    private(set) var rate = 0
    private(set) var channels = 0
    private(set) var duration = -1.0
    private(set) var kind = ""
    private(set) var bitrate = 0
    private(set) var bits = 0
    private var encoding = 2
    private var fed = false
    private var fresh = true
    private var shorts = Shorts(16384)
    private var many = Samples(16384)

    init(_ source: MediaDataSource) {
        self.source = source
        extractor.open(source)
        var found = -1
        for i in 0..<extractor.count where found < 0 && extractor.format(i).mime.hasPrefix("audio/") { found = i }
        if found < 0 { close(); fail("no sound in it") }
        let f = extractor.format(found)
        kind = f.mime
        if f.has("durationUs") { duration = Double(f.long("durationUs")) / 1e6 }
        if f.has("bitrate") { bitrate = f.whole("bitrate") }
        if f.has("bits-per-sample") { bits = f.whole("bits-per-sample") }
        shape(f)
        extractor.select(found)
        let what = tries { let c = MediaCodec.decoder(self.kind); self.codec = c; c.configure(f, nil); c.start() }
        if let what { close(); fail("no decoder for \(kind): \(what.text)") }
    }

    var loaded: Double { (source as? NetSource)?.loaded ?? 1 }

    private func shape(_ f: MediaFormat) {
        rate = f.whole("sample-rate")
        channels = f.whole("channel-count")
        encoding = f.has("pcm-encoding") ? f.whole("pcm-encoding") : 2
    }

    func seek(_ to: Double) {
        extractor.seek(max(0, Int(to * 1e6)))
        // A decoder which has not got anything yet must not be flushed on some phones.
        if !fresh { codec?.flush() }
        fresh = true
        fed = false
    }

    func next(_ b: Block) -> Bool {
        b.frames = 0
        guard let c = codec else { return false }
        while !fed {
            let i = c.wantsInput(0)
            if i < 0 { break }
            fresh = false
            let n = extractor.read(c.input(i))
            if n < 0 { c.end(i); fed = true } else { c.give(i, n, extractor.time); _ = extractor.advance() }
        }
        let i = c.hasOutput(info, 10_000)
        if i == -2 { shape(c.format) }
        if i < 0 { return true }
        if info.size > 0 { take(c.output(i), b) }
        let last = info.isLast
        c.done(i)
        return !last
    }

    private func take(_ m: Memory, _ b: Block) {
        let bytes = encoding == 2 ? 2 : encoding == 21 ? 3 : encoding == 3 ? 1 : 4
        let count = info.size / bytes
        let n = count / channels
        b.room(n)
        b.frames = n
        b.time = Double(info.time) / 1e6
        let d = b.data
        if encoding == 2 {
            if shorts.count < count { shorts = Shorts(count) }
            m.shorts(info.offset, count, shorts)
            let s = shorts
            let one: Float = 1.0 / 32768
            if channels == 2 { for i in 0..<count { d[i] = s[i] * one }; return }
            if many.count < count { many = Samples(count) }
            for i in 0..<count { many[i] = s[i] * one }
        } else {
            if many.count < count { many = Samples(count) }
            m.floats(info.offset, count, many, encoding)
        }
        fold(many, d, n)
    }

    /** One channel goes to both ears; of more, the middle and the back go to both sides more quietly. */
    private func fold(_ a: Samples, _ d: Samples, _ n: Int) {
        let c = channels
        if c == 1 { for i in 0..<n { d[i * 2] = a[i]; d[i * 2 + 1] = a[i] }; return }
        if c == 2 { a.copy(0, d, 0, n * 2); return }
        let k: Float = 0.7071
        // left, right, middle, bass, then pairs
        let size: Float = c >= 6 ? 1 / (1 + 2 * k) : 1 / (1 + k)
        for i in 0..<n {
            let p = i * c
            var l = a[p]
            var r = a[p + 1]
            if c == 3 || c >= 5 { l += a[p + 2] * k; r += a[p + 2] * k }
            var x = c >= 6 ? 4 : c == 4 ? 2 : 3
            while x + 1 < c { l += a[p + x] * k; r += a[p + x + 1] * k; x += 2 }
            d[i * 2] = l * size
            d[i * 2 + 1] = r * size
        }
    }

    func close() {
        if let c = codec { codec = nil; _ = tries { c.stop() }; c.release() }
        extractor.release()
        source.close()
    }
}

/** One recording on its way: a thread decodes it ahead of the bus. */
final class Item {
    let id: String
    private let make: () -> Decoder
    private let gate: NSCondition
    /** Sound which was not taken yet. With the gate, like everything here that both threads see. */
    private let ring = Pipe(32768)
    private var first = 0.0
    private(set) var rate = 0
    private(set) var channels = 0
    private(set) var kind = ""
    private(set) var bitrate = 0
    private(set) var bits = 0
    private(set) var duration = -1.0
    private(set) var over = false
    private(set) var trouble: Trouble?
    private var reach = 0.0
    private var goal = -1.0
    private var dead = false
    /** Ends what the thread may be waiting for. */
    var cancel: (() -> Void)?
    private var closed = false
    private var started = false
    private var decoder: Decoder?
    /** It has to wait until there is more. */
    private(set) var starving = true
    private var least = 0.25
    /** Seconds which lie ready at most. */
    static let store = 4.0

    init(_ id: String, _ make: () -> Decoder, bus: Bus = Bus.shared) { self.id = id; self.make = make; gate = bus.gate }

    /** With the gate. */
    func start(at: Double) {
        goal = at
        first = at
        if started { return }
        started = true
        let t = Thread { self.read() }
        t.name = "Decoder"
        t.start()
    }

    /** With the gate. */
    func seek(_ to: Double) {
        if dead { return }
        ring.empty()
        over = false
        starving = true
        least = 0.12
        first = to
        goal = to
        gate.broadcast()
    }

    /** With the gate. */
    func close() {
        if closed { return }
        closed = true
        ring.empty()
        gate.broadcast()
        if let f = cancel { DispatchQueue.global().async { f() } }
    }

    /** With the gate. Seconds of sound lying here. */
    var stored: Double { rate == 0 ? 0 : Double(ring.count) / Double(rate) }
    var isEmpty: Bool { ring.count == 0 }
    /** The second up to which it is loaded. */
    var buffered: Double { max(first + stored, duration > 0 ? reach * duration : 0) }

    /** With the gate. Hands over up to so many frames; b.time is where they begin. */
    func take(_ b: Block, _ most: Int) {
        let n = min(most, ring.count)
        b.room(n)
        b.frames = n
        b.time = first
        if n == 0 { if !over { starving = true; least = 0.6 }; return }
        let full = stored >= Item.store
        ring.data.copy(ring.start * 2, b.data, 0, n * 2)
        ring.drop(n)
        first += Double(n) / Double(rate)
        if full || stored < Item.store / 2 { gate.broadcast() }
    }

    // ---- its thread ----

    private func read() {
        _ = setpriority(PRIO_PROCESS, 0, -4)
        var d: Decoder?
        let what = tries {
            let made = self.make()
            d = made
            self.decode(made)
        }
        if let d { _ = tries { d.close() } }
        gate.lock()
        dead = true
        if !closed { trouble = what; over = true; starving = false }
        gate.broadcast()
        gate.unlock()
    }

    private func decode(_ d: Decoder) {
        gate.lock()
        decoder = d
        duration = d.duration
        kind = d.kind
        bitrate = d.bitrate
        bits = d.bits
        gate.unlock()
        let b = Block()
        var skip = -1.0
        while true {
            gate.lock()
            while !closed && goal < 0 && (over || stored >= Item.store) {
                reach = d.loaded
                _ = gate.wait(for: 0.5)
            }
            if closed { gate.unlock(); return }
            let to = goal
            goal = -1
            gate.unlock()
            if to >= 0 { skip = to; if to > 0 || !fresh { d.seek(to) }; fresh = false }
            let more = d.next(b)
            var from = 0
            if skip >= 0 && b.frames > 0 && d.rate > 0 {
                // The file is read from the last place where that is possible; what lies before the wanted one is not for the ear.
                from = min(b.frames, max(0, Int(((skip - b.time) * Double(d.rate)).rounded())))
                if from < b.frames { skip = -1 }
            }
            gate.lock()
            if goal < 0 && !closed {
                if b.frames > from {
                    if rate != d.rate && rate != 0 {
                        // Another rate in the middle: first the rest of the old one is played.
                        while !closed && goal < 0 && ring.count > 0 { gate.wait() }
                    }
                    rate = d.rate
                    channels = d.channels
                    if ring.count == 0 { first = b.time + Double(from) / Double(rate) }
                    let n = b.frames - from
                    let at = ring.room(n)
                    b.data.copy(from * 2, ring.data, at * 2, n * 2)
                    ring.added(n)
                }
                reach = d.loaded
                if !more { over = true; if duration <= 0 { duration = first + stored } }
                if starving && (over || stored >= least) { starving = false; gate.broadcast() }
            }
            gate.unlock()
        }
    }
    private var fresh = true
}
