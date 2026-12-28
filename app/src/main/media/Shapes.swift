/** Holds sound until somebody takes it: pairs of values. */
final class Pipe {
    private(set) var data: Samples
    private var from = 0
    private(set) var count = 0
    init(_ room: Int) { data = Samples(room * 2) }

    var start: Int { from }

    /** Room for so many frames more behind the last one; says where they go. */
    func room(_ frames: Int) -> Int {
        if (from + count + frames) * 2 > data.count {
            let to = (count + frames) * 2 > data.count ? Samples((count + frames) * 3) : data
            data.copy(from * 2, to, 0, count * 2)
            data = to
            from = 0
        }
        return from + count
    }
    func added(_ frames: Int) { count += frames }
    func drop(_ frames: Int) { from += frames; count -= frames; if count == 0 { from = 0 } }
    func empty() { from = 0; count = 0 }
}

/**
 * Plays faster or slower without another pitch: pieces of the sound are laid over each other where they fit best. At its own speed the sound passes as it is, and the change
 * between both is not heard.
 */
final class Stretch {
    private let input = Pipe(8192)
    private var piece = 0
    private var search = 0
    private var overlap = 0
    /** Where the sound that was given last goes on in the input, and where the next piece should come from. */
    private var tail = 0
    private var cursor = 0.0
    private var working = false

    init(_ rate: Int) {
        piece = rate * 60 / 1000
        search = rate * 18 / 1000
        overlap = rate * 10 / 1000
    }

    /** Frames of the recording which are here and were not given on. */
    var waiting: Double { Double(input.count) - (working ? cursor : 0) }

    func empty() { input.empty(); tail = 0; cursor = 0; working = false }

    func feed(_ s: Samples, _ frames: Int, _ speed: Double, _ out: Pipe) {
        let at = input.room(frames)
        s.copy(0, input.data, at * 2, frames * 2)
        input.added(frames)
        if speed == 1 { straight(out) } else { work(speed, out) }
    }

    /** The sound is over: what is left goes out as it is. */
    func finish(_ out: Pipe) { straight(out) }

    private func straight(_ out: Pipe) {
        if working { input.drop(min(tail, input.count)); working = false; tail = 0; cursor = 0 }
        let n = input.count
        if n == 0 { return }
        let at = out.room(n)
        input.data.copy(input.start * 2, out.data, at * 2, n * 2)
        out.added(n)
        input.drop(n)
    }

    private func work(_ speed: Double, _ out: Pipe) {
        if !working { working = true; tail = 0; cursor = 0 }
        while true {
            // As often before the place as behind it: on the whole the sound keeps the time.
            let want = max(0, Int(cursor) - search / 2)
            if max(want + search, tail) + piece > input.count { return }
            let best = fitting(want)
            let give = piece - overlap
            let at = out.room(give)
            let a = input.data
            let b = out.data
            let from = (input.start + best) * 2
            let old = (input.start + tail) * 2
            let to = at * 2
            for i in 0..<overlap {
                let share = Float(i) / Float(overlap)
                for c in 0..<2 {
                    let k = i * 2 + c
                    b[to + k] = a[old + k] * (1 - share) + a[from + k] * share
                }
            }
            a.copy(from + overlap * 2, b, to + overlap * 2, (give - overlap) * 2)
            out.added(give)
            tail = best + give
            cursor += Double(give) * speed
            let spent = min(tail, Int(cursor) - search / 2)
            if spent > 0 { input.drop(spent); tail -= spent; cursor -= Double(spent) }
        }
    }

    /** Where near [want] the sound is most like the one which would have come next. */
    private func fitting(_ want: Int) -> Int {
        var best = want
        var top = -Double.infinity
        var i = 0
        while i < search { let v = likeness(want + i, 4); if v > top { top = v; best = want + i }; i += 6 }
        let middle = best
        for k in max(want, middle - 5)...min(want + search - 1, middle + 5) { let v = likeness(k, 2); if k == max(want, middle - 5) || v > top { top = v; best = k } }
        return best
    }

    private func likeness(_ at: Int, _ step: Int) -> Double {
        let a = input.data
        let x = (input.start + tail) * 2
        let y = (input.start + at) * 2
        var both: Float = 0
        var size: Float = 0.000001
        var i = 0
        let end = overlap * 2
        while i < end {
            let p = a[x + i] + a[x + i + 1]
            let q = a[y + i] + a[y + i + 1]
            both += p * q
            size += q * q
            i += step * 2
        }
        return Double(both) / sqrt(Double(size))
    }
}

/** Brings sound of one rate to another. */
final class Rates {
    private let half = 16
    private let turns = 256
    private let table: Samples
    private let step: Double
    private var past = 0.0
    private let input = Pipe(4096)

    init(from: Int, to: Int) {
        step = Double(from) / Double(to)
        let cut = min(1, 1 / step) * 0.94
        let size = half * 2
        let t = Samples((turns + 1) * size)
        for p in 0...turns {
            var sum = 0.0
            let row = Doubles(size)
            for i in 0..<size {
                let x = Double(i - half + 1) - Double(p) / Double(turns)
                let y = Double.pi * x * cut
                let wave = abs(y) < 0.000000001 ? 1.0 : sin(y) / y
                let w = abs(x) >= Double(half) ? 0.0 : 0.42 + 0.5 * cos(Double.pi * x / Double(half)) + 0.08 * cos(2 * Double.pi * x / Double(half))
                row[i] = wave * w
                sum += row[i]
            }
            for i in 0..<size { t[p * size + i] = Float(row[i] / sum) }
        }
        table = t
        empty()
    }

    func empty() { input.empty(); let at = input.room(half - 1); input.data.hush(at * 2, (at + half - 1) * 2); input.added(half - 1); past = 0 }

    /** Frames of the source which are here and were not given on. */
    var waiting: Double { Double(input.count - half + 1) - past }

    /** Takes all of [source] and gives as much as can be made of it. */
    func feed(_ source: Pipe, _ out: Pipe) {
        let n = source.count
        let at = input.room(n)
        source.data.copy(source.start * 2, input.data, at * 2, n * 2)
        input.added(n)
        source.drop(n)
        let size = half * 2
        let can = Int((Double(input.count - size) - past) / step) + 1
        if can <= 0 { return }
        let to = out.room(can)
        let a = input.data
        let b = out.data
        let base = input.start
        var made = 0
        while made < can {
            let whole = Int(past)
            if whole + size > input.count { break }
            let place = (past - Double(whole)) * Double(turns)
            let row = Int(place)
            let share = Float(place - Double(row))
            let one = row * size
            var left: Float = 0
            var right: Float = 0
            var k = (base + whole) * 2
            for i in 0..<size {
                let w = table[one + i] + (table[one + size + i] - table[one + i]) * share
                left += a[k] * w
                right += a[k + 1] * w
                k += 2
            }
            b[(to + made) * 2] = left
            b[(to + made) * 2 + 1] = right
            made += 1
            past += step
        }
        out.added(made)
        let spent = min(Int(past), input.count)
        input.drop(spent)
        past -= Double(spent)
    }
}
