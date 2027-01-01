import Darwin
import Foundation

/** The way to a speaker. Frames are pairs of values, left and right. */
protocol Speaker: AnyObject {
    /** Opens it, and says how many frames lie between it and the ear at most. */
    func open(rate: Int) -> Int
    /** Waits until there is room. So many frames were taken; fewer when it was stopped meanwhile. */
    func write(_ s: Samples, _ from: Int, _ frames: Int) -> Int
    func start()
    func hold()
    /** Forgets what was not heard yet. */
    func clear()
    func shut()
    /** Frames which were heard since it was opened or cleared. */
    var heard: Int { get }
}

/**
 * The bus of the player: the tracks which play are mixed here, and one stream goes to the phone. So two tracks run by the same clock, to the sample: what lies together
 * in a mix stays together. A thread of its own does the work, the calls come from the main one.
 */
final class Bus {
    static let shared = Bus()

    /** Guards what both threads see: this bus, and of the tracks what is marked so there. */
    let gate = NSCondition()
    var speaker: Speaker?
    /** Frames mixed at a time: about 12 milliseconds. */
    static let step = 512

    private(set) var rate = 0
    private var tracks: [Track] = []
    private var worker: Thread?
    /** Frames which were given to the speaker altogether, and how many of them before it was cleared last. */
    private(set) var written = 0
    private var before = 0
    private var held = true
    private var frozen = 0
    /** Changes whenever what was mixed is not to be heard any more. */
    private var round = 0
    private var idle = 0.0
    private var fails = 0
    private var level: Float = 1
    private var turn = 0

    // ---- the tracks ----

    /** With the gate. */
    func join(_ t: Track) {
        if !tracks.contains(where: { $0 === t }) { tracks.append(t) }
        wake()
    }

    /** With the gate. What is mixed already is still heard while others play. */
    func leave(_ t: Track) {
        tracks.removeAll { $0 === t }
        if !tracks.contains(where: { $0.playing }) { stop() }
    }

    /** With the gate. One of them has stopped. */
    func paused() { if !tracks.contains(where: { $0.playing }) { stop() } }

    /** With the gate. */
    private func look() { for t in tracks { t.look() } }

    /** With the gate. */
    func wake() {
        if worker == nil && trouble == nil {
            let w = Thread { self.run() }
            w.name = "Bus"
            worker = w
            w.start()
        }
        gate.broadcast()
    }

    /** With the gate. Nobody plays any more: silence at once, and what is on its way waits. */
    func stop() {
        guard !held else { return }
        frozen = place()
        held = true
        speaker?.hold()
    }

    /** With the gate. True when nothing of others is on its way: then the sound of [t] can be thrown away at once. */
    func clear(for t: Track) -> Bool {
        if tracks.contains(where: { $0 !== t && $0.playing }) { return false }
        speaker?.hold()
        speaker?.clear()
        held = true
        before = written
        frozen = written
        round += 1
        return true
    }

    /** With the gate. The frame which is heard now. */
    func place() -> Int { held ? frozen : min(before + (speaker?.heard ?? 0), written) }

    /** Frames which were mixed and are not heard yet. */
    var ahead: Int { written - place() }

    // ---- the work ----

    /** What has ended the work for good: then nothing more will be heard from here. */
    private(set) var trouble: Trouble?

    private func run() {
        let what = tries { self.work() }
        letGo(gate)
        gate.lock()
        trouble = what
        worker = nil
        stop()
        look()
        gate.unlock()
    }

    private func work() {
        // As the phone's own sound threads. When it says no, this one goes on as it is.
        _ = setpriority(PRIO_PROCESS, 0, -16)
        let mix = Samples(Bus.step * 2)
        while true {
            gate.lock()
            while !tracks.contains(where: { $0.playing && $0.canGive }) {
                look()
                if !held && place() >= written { stop(); look() }
                // While something is heard still, its end is looked for. When nothing plays, the phone may sleep.
                if !held { _ = gate.wait(for: 0.03) } else if idle < 5 { if !gate.wait(for: 0.25) { idle += 0.25 } } else {
                    if rate != 0 && place() >= written { rate = 0; speaker?.shut() }
                    gate.wait()
                }
            }
            let list = tracks
            idle = 0
            turn += 1
            if turn % 6 == 0 { look() }
            prepare(list)
            let now = round
            let at = written
            gate.unlock()

            if rate == 0 {
                fails += 1
                if fails > 5 { fail("no way to the speaker") }
                usleep(100_000)
                continue
            }
            fails = 0
            mix.hush(0, mix.count)
            var most = 0
            for t in list { most = max(most, t.render(mix, Bus.step, rate, at)) }
            if most == 0 { continue }
            limit(mix, most * 2)
            send(mix, most, now)
        }
    }

    /** The speaker runs at the rate of what is to be heard, as long as nobody else is there who needs another one. */
    private func prepare(_ list: [Track]) {
        guard let s = speaker else { return }
        let wanted = list.first { $0.playing && $0.canGive }?.rate ?? 44100
        if rate != 0 && (rate == wanted || place() < written || list.filter { $0.playing }.count > 1) { return }
        if rate != 0 { s.shut() }
        before = written
        frozen = written
        held = true
        rate = s.open(rate: wanted) > 0 ? wanted : 0
    }

    /** Below full volume everything passes as it is. Only two tracks together get louder than that: then the mix is turned down at once and comes back slowly. */
    private func limit(_ s: Samples, _ count: Int) {
        var top: Float = 0
        for i in 0..<count { let v = s[i]; if v > top { top = v } else if -v > top { top = -v } }
        let wanted: Float = top > 1 ? 1 / top : 1
        if wanted == 1 && level == 1 { return }
        let from = level
        let to = min(wanted, level + 0.004)
        level = to
        let soft = 128
        for i in 0..<count {
            let k = i < soft ? from + (to - from) * Float(i) / Float(soft) : to
            s[i] = max(-1, min(1, s[i] * k))
        }
    }

    private func send(_ s: Samples, _ frames: Int, _ now: Int) {
        var done = 0
        while done < frames {
            gate.lock()
            // Somebody has stopped it: the rest waits here, too.
            while round == now && !tracks.contains(where: { $0.playing }) && !tracks.isEmpty { look(); gate.wait() }
            if round != now || tracks.isEmpty { gate.unlock(); return }
            if held { held = false; speaker?.start() }
            gate.unlock()
            let n = speaker?.write(s, done, frames - done) ?? -1
            gate.lock()
            if n < 0 {
                // The speaker is gone, for example with its headphones: a new one is opened.
                before = written; frozen = written; held = true; round += 1; rate = 0
                speaker?.shut()
                gate.unlock()
                return
            }
            if round == now { written += n; done += n } else if held { speaker?.clear() }
            gate.unlock()
            if n == 0 { usleep(2000) }
        }
    }
}
