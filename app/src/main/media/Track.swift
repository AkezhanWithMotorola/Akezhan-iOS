import Darwin
import Foundation

/** Changes the sound on its way, block by block. It may keep some of it back until the next block. */
protocol SoundChain: AnyObject {
    /** Begins anew: another recording, or another place in it. */
    func shape(rate: Int)
    /** [end] is the second of the recording where the block ends. */
    func process(_ b: Block, _ end: Double)
    /** Frames which it keeps back now. */
    var held: Int { get }
    /** Nothing more comes: b gets what was kept back. */
    func finish(_ b: Block)
}

/** Where a track stands. */
enum Phase { case idle, waiting, ready, over }

/**
 * One player on the bus: a recording, and the one which follows it without a gap. All calls come from the main thread, only [render] from the one of the bus.
 */
final class Track {
    private let bus: Bus
    private let gate: NSCondition
    /** On the main thread: something about it has changed. */
    var changed: (() -> Void)?
    var chain: SoundChain?

    // With the gate.
    private var item: Item?
    private var next: Item?
    /** The one which is heard: behind [item] for as long as sound is on its way. */
    private var shown: Item?
    private(set) var playing = false
    private var speed = 1.0
    private var gain: Float = 1
    private var round = 0
    private var empty = true
    /** Everything went out and nothing follows. */
    private var spent = false
    /** Everything went out, and the next one is not ready. */
    private var waits = false
    private var asked = 0.0
    private var said = ""

    // Marks: this frame of the bus is that second of the recording. The oldest are written over.
    private let room = 512
    private let frames = Wholes(512)
    private let times = Doubles(512)
    private let speeds = Doubles(512)
    private var whose: [Item?] = Array(repeating: nil, count: 512)
    private var marks = 0
    private var end = 0

    // Only the thread of the bus.
    private let block = Block()
    private var stretch: Stretch?
    private var rates: Rates?
    private var from = 0
    private var to = 0
    private let middle = Pipe(8192)
    private let out = Pipe(8192)
    private var loud: Float = -1
    private var taken = 0.0
    private var flushed = false

    init(bus: Bus = Bus.shared) { self.bus = bus; gate = bus.gate }

    // ---- what the main thread asks for ----

    /** Plays this one from that second on instead of whatever there was. */
    func open(_ i: Item?, at: Double) {
        gate.lock()
        defer { gate.unlock() }
        for old in [item, next, shown] { if let old, old !== i { old.close() } }
        forget()
        next = nil
        item = i
        shown = i
        asked = at
        i?.start(at: at)
        if i == nil { bus.leave(self) } else { bus.join(self) }
    }

    /** What comes when this one is over. */
    func follow(_ i: Item?) {
        gate.lock()
        defer { gate.unlock() }
        if next === i { return }
        if let n = next { n.close() }
        next = nil
        if let a = item, let s = shown, a !== s {
            // It went on already, only nobody has heard it yet.
            if a === i { return }
            a.close()
            forget()
            item = i
            shown = i
            asked = 0
        } else { next = i }
        i?.start(at: 0)
        gate.broadcast()
    }
    /** The one behind it begins now. */
    func skip() {
        gate.lock()
        defer { gate.unlock() }
        guard let n = next else { return }
        shown?.close()
        next = nil
        forget()
        item = n
        shown = n
        asked = 0
        bus.join(self)
    }
    func isNext(_ id: String) -> Bool {
        gate.lock()
        defer { gate.unlock() }
        return next?.id == id || (item !== shown && item?.id == id)
    }

    func seek(_ second: Double) {
        gate.lock()
        defer { gate.unlock() }
        guard let s = shown else { return }
        if let a = item, a !== s {
            // The next one had begun already: it has to wait for its turn again.
            next?.close()
            a.seek(0)
            next = a
            item = s
        }
        forget()
        asked = max(0, second)
        s.seek(asked)
        bus.join(self)
    }

    func play() {
        gate.lock()
        defer { gate.unlock() }
        if playing { return }
        playing = true
        gate.broadcast()
    }

    func pause() {
        gate.lock()
        defer { gate.unlock() }
        if !playing { return }
        playing = false
        bus.paused()
    }

    func close() {
        open(nil, at: 0)
        gate.lock()
        playing = false
        bus.leave(self)
        gate.unlock()
    }

    func pace(_ v: Double) { gate.lock(); speed = max(0.1, min(8, v)); gate.unlock() }
    func volume(_ v: Double) { gate.lock(); gain = Float(max(0, v)); gate.unlock() }

    /** With the gate. */
    private func forget() {
        round += 1
        empty = true
        spent = false
        waits = false
        marks = 0
        _ = bus.clear(for: self)
    }

    // ---- what it says ----

    var phase: Phase { gate.lock(); defer { gate.unlock() }; return now() }
    private func now() -> Phase {
        guard let s = shown, bus.trouble == nil else { return .idle }
        if marks == 0 && s.trouble != nil && s.isEmpty { return .idle }
        if spent && item === s && bus.place() >= end { return s.trouble == nil ? .over : .idle }
        if s === item && s.starving && (marks == 0 || bus.place() >= end) { return .waiting }
        return .ready
    }
    var trouble: Trouble? { gate.lock(); defer { gate.unlock() }; return now() == .idle ? bus.trouble ?? shown?.trouble : nil }
    var isBroken: Bool { gate.lock(); defer { gate.unlock() }; return bus.trouble != nil }
    var id: String { gate.lock(); defer { gate.unlock() }; return shown?.id ?? "" }
    var duration: Double { gate.lock(); defer { gate.unlock() }; return shown?.duration ?? -1 }
    var buffered: Double { gate.lock(); defer { gate.unlock() }; return shown?.buffered ?? 0 }
    var sampleRate: Int { gate.lock(); defer { gate.unlock() }; return shown?.rate ?? 0 }
    var channels: Int { gate.lock(); defer { gate.unlock() }; return shown?.channels ?? 0 }
    var bitrate: Int { gate.lock(); defer { gate.unlock() }; return shown?.bitrate ?? 0 }
    var bits: Int { gate.lock(); defer { gate.unlock() }; return shown?.bits ?? 0 }
    var kind: String { gate.lock(); defer { gate.unlock() }; return shown?.kind ?? "" }

    /** The second which is heard now. */
    var position: Double { gate.lock(); defer { gate.unlock() }; return place() }
    private func place() -> Double {
        let at = bus.place()
        guard let m = mark(at) else { return asked }
        // The next one is heard already, and [look] has not said so yet: this one is at its end.
        if whose[m] !== shown { return max(0, shown?.duration ?? asked) }
        let t = times[m] + Double(min(at, end) - frames[m]) * speeds[m]
        guard let d = shown?.duration, d > 0 else { return max(0, t) }
        return max(0, min(t, d))
    }

    /** With the gate. The last mark which was heard. */
    private func mark(_ at: Int) -> Int? {
        var i = marks - 1
        while i >= 0 && i >= marks - room {
            if frames[i % room] <= at { return i % room }
            i -= 1
        }
        return nil
    }

    /** With the gate, from the bus: tells the main thread when something is different. */
    func look() {
        if let m = mark(bus.place()), let w = whose[m], w !== shown {
            shown?.close()
            shown = w
        }
        let s = "\(now()) \(shown?.id ?? "") \(shown?.rate ?? 0) \(shown?.duration ?? 0)"
        if s != said { said = s; tell() }
    }
    private func tell() { let f = changed; if let f { DispatchQueue.main.async { f() } } }

    // ---- the thread of the bus ----

    /** With the gate. */
    var canGive: Bool {
        guard let i = item, !spent else { return false }
        if waits, let n = next { return !n.starving }
        return !i.starving
    }
    /** With the gate. */
    var rate: Int { let r = item?.rate ?? 0; return r > 0 ? r : 44100 }

    /** Adds itself to [mix] and says for how many frames. Without the gate. */
    func render(_ mix: Samples, _ wanted: Int, _ rate: Int, _ at: Int) -> Int {
        gate.lock()
        let mine = round
        guard playing && canGive else { gate.unlock(); return 0 }
        if empty { empty = false; stretch?.empty(); rates?.empty(); middle.empty(); out.empty(); loud = -1; flushed = false; from = 0; turns.removeAll() }
        waits = false
        let v = speed
        let g = gain
        gate.unlock()

        if to != rate { to = rate; from = 0 }
        var last = false
        while out.count < wanted {
            gate.lock()
            guard round == mine, let i = item else { gate.unlock(); return 0 }
            i.take(block, 512)
            let r = i.rate
            var done = false
            if block.frames == 0 {
                if i.over {
                    if let n = next, i.trouble == nil, !n.starving {
                        // The next one goes on right here, in the middle of a block.
                        item = n
                        next = nil
                        gate.unlock()
                        // What is changed on its way goes on without a break, too, as long as the rate is the same.
                        let same = n.rate == from
                        if same { stretch?.finish(middle); push() } else { close(v) }
                        let behind = same ? Double(chain?.held ?? 0) / Double(from) / v * Double(rate) : 0
                        if !same { from = 0 }
                        gate.lock()
                        turns.append(Turn(at: out.count + Int(behind), item: n))
                        gate.unlock()
                        continue
                    }
                    done = true
                }
            }
            gate.unlock()
            if block.frames == 0 { if done { if !flushed { flushed = true; close(v) }; last = true }; break }
            flushed = false
            if from != r { begin(r) }
            taken = block.time + Double(block.frames) / Double(r)
            chain?.process(block, taken)
            if block.frames > 0 { stretch?.feed(block.data, block.frames, v, middle) }
            push()
        }
        let n = min(wanted, out.count)
        if n == 0 { if last { rest(mine) }; return 0 }
        if loud < 0 { loud = g }
        let a = out.data
        let base = out.start * 2
        let step = (g - loud) / Float(n)
        var k = loud
        for i in 0..<n {
            k += step
            mix[i * 2] += a[base + i * 2] * k
            mix[i * 2 + 1] += a[base + i * 2 + 1] * k
        }
        loud = g
        let late = (stretch?.waiting ?? 0) + Double(chain?.held ?? 0)
        let behind = rates?.waiting ?? 0
        let r = Double(max(1, from))
        let time = taken - late / r - (behind / r + Double(out.count) / Double(rate)) * v
        out.drop(n)
        gate.lock()
        if round == mine { note(at, n, time, v, rate) }
        gate.unlock()
        return n
    }

    /** Nothing is left. It waits for the one behind it, if somebody is there. */
    private func rest(_ mine: Int) {
        gate.lock()
        if round == mine { if next == nil || item?.trouble != nil { spent = true } else { waits = true } }
        gate.unlock()
    }

    private struct Turn { var at: Int; var item: Item }
    private var turns: [Turn] = []
    private var speaks: Item?

    /** With the gate. */
    private func note(_ at: Int, _ n: Int, _ time: Double, _ v: Double, _ rate: Int) {
        if marks == 0 { speaks = turns.isEmpty ? item : shown }
        // While the old one is still going out, [time] speaks of the new one.
        var old = time
        if !turns.isEmpty { let m = (marks - 1) % room; old = marks == 0 ? asked : times[m] + Double(at - frames[m]) * speeds[m] }
        write(at, old, v, rate, speaks)
        while let t = turns.first, t.at < n {
            speaks = t.item
            write(at + t.at, time + Double(t.at) / Double(rate) * v, v, rate, t.item)
            turns.removeFirst()
        }
        for i in turns.indices { turns[i].at -= n }
        end = at + n
    }
    private func write(_ at: Int, _ time: Double, _ v: Double, _ rate: Int, _ i: Item?) {
        let k = marks % room
        frames[k] = at
        times[k] = time
        speeds[k] = v / Double(rate)
        whose[k] = i
        marks += 1
    }

    private func begin(_ r: Int) {
        from = r
        stretch = Stretch(r)
        rates = r == to ? nil : Rates(from: r, to: to)
        chain?.shape(rate: r)
    }
    /** What is still on its way inside comes out. */
    private func close(_ v: Double) {
        if let c = chain, from > 0 { block.frames = 0; c.finish(block); if block.frames > 0 { stretch?.feed(block.data, block.frames, v, middle); block.frames = 0 } }
        stretch?.finish(middle)
        push()
    }
    private func push() {
        if let r = rates { r.feed(middle, out) } else if middle.count > 0 {
            let at = out.room(middle.count)
            middle.data.copy(middle.start * 2, out.data, at * 2, middle.count * 2)
            out.added(middle.count)
            middle.empty()
        }
    }
}
