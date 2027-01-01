// The words of a song, which light up as they are sung. Everything that moves on the page of the lyrics moves in here; the app gives a canvas, the clock and the finger.
import SwiftUI

/// The place in the song between two reports of the player, which come ten times a second: it runs on evenly and is only pulled towards what is reported.
final class SongClock {
    private(set) var now: Int
    private var exact: Double
    private var told: Int
    private var since = 0.0

    init(_ first: Int) {
        now = first
        exact = Double(first)
        told = first
    }

    func tell(_ position: Int) {
        if position != told {
            told = position
            since = 0
        }
    }

    func move(_ milliseconds: Double, _ speed: Double) {
        since += milliseconds
        // The player has stopped to load: nobody sings meanwhile.
        if since > 600 { return }
        let real = Double(told) + since * speed
        exact += milliseconds * speed
        let off = real - exact
        exact = abs(off) > 350 ? real : exact + off * min(milliseconds / 260, 1)
        now = Int(exact)
    }

    func rest() {
        exact = Double(told)
        since = 0
        now = told
    }
}

// MARK: - Words

private func isGap(_ c: Int) -> Bool { c == 32 || (c >= 9 && c <= 13) }

/// The words of a text: where each of them begins and ends.
private func parts(_ s: String) -> [(Int, Int)] {
    var all: [(Int, Int)] = []
    let n = units(s)
    var i = 0
    while i < n {
        if isGap(unit(s, i)) { i += 1; continue }
        let from = i
        while i < n && !isGap(unit(s, i)) { i += 1 }
        all.append((from, i))
    }
    return all
}

/// When every word of a line is sung. Without times of the words they are guessed from their length. `next`: when the next line begins.
func wordsOf(_ line: LyricLine, _ next: Int) -> [LyricSpan] {
    let length = units(line.text)
    let spans = line.spans
    if !spans.isEmpty {
        var all: [LyricSpan] = []
        for (i, s) in spans.enumerated() where s.from < s.to && s.to <= length {
            all.append(LyricSpan(s.from, s.to, s.at, max(s.at + 1, s.end ?? (i + 1 < spans.count ? spans[i + 1].at : next))))
        }
        return all
    }
    // Nobody sings the words of a short line slowly because the next one comes late.
    let all = parts(line.text)
    let sung = max(1, min(next - line.at, all.count * 420 + 700))
    return all.map { from, to in LyricSpan(from, to, line.at + sung * from / length, line.at + sung * to / length) }
}

/// When the last word of a line is over, the choir's too; 0 when nobody has written it down.
func over(_ line: LyricLine) -> Int { max(line.spans.last?.end ?? 0, line.behind?.spans.last?.end ?? 0) }

/// Whether a word is held so long that it shines.
func held(_ word: LyricSpan) -> Bool { (word.end ?? word.at) - word.at >= 900 && word.to - word.from >= 1 && word.to - word.from <= 9 }

/// How many letters of a line have been sung; a word which is being sung counts in part.
func litLetters(_ words: [LyricSpan], _ now: Int) -> Double {
    guard let word = words.last(where: { $0.at <= now }) else { return 0 }
    let length = max(1, (word.end ?? word.at + 300) - word.at)
    return Double(word.from) + Double(word.to - word.from) * min(max(Double(now - word.at) / Double(length), 0), 1)
}

// MARK: - Springs

/// The lines of a song move one after the other, as if they hung on springs: the page jumps to its new place at once, every line is held where it was, and is let go a moment later than
/// the one above it.
final class LineSprings {
    private let count: Int
    private let place: Reals
    private let speed: Reals
    private let rest: Reals
    private let until: Reals
    private var clock = 0.0
    private(set) var moves = false

    init(_ count: Int) {
        self.count = count
        place = Reals(count)
        speed = Reals(count)
        rest = Reals(count)
        until = Reals(count)
    }

    func at(_ line: Int) -> Double { line >= 0 && line < count ? place[line] : 0 }

    /// The page has moved up by `distance`; `first` is the line that shall go first.
    func jump(_ distance: Double, _ first: Int) {
        for i in 0..<count {
            place[i] = place[i] + distance
            rest[i] = place[i]
            until[i] = clock + Double(min(max(i - first, -1), 9) + 1) * 0.038
        }
        moves = true
    }

    func forget() {
        for i in 0..<count {
            place[i] = 0
            speed[i] = 0
            rest[i] = 0
        }
        moves = false
    }

    /// Whether something still moves.
    func move(_ seconds: Double) -> Bool {
        if !moves { return false }
        var left = min(max(seconds, 0), 0.1)
        while left > 0 {
            let step = min(left, 1.0 / 240)
            left -= step
            clock += step
            moves = false
            for i in 0..<count {
                let goal = clock < until[i] ? rest[i] : 0
                var p = place[i]
                var v = speed[i]
                if p != goal || v != 0 {
                    v += (95 * (goal - p) - 16.5 * v) * step
                    p += v * step
                    if abs(p - goal) < 0.3 && abs(v) < 4 {
                        p = goal
                        v = 0
                    } else { moves = true }
                    place[i] = p
                    speed[i] = v
                }
                if goal != 0 { moves = true }
            }
        }
        return moves
    }
}

// MARK: - A line, laid out

/// A piece of a word within one row, as it is painted.
private final class Bit {
    let from: Int
    let to: Int
    let left: Double
    let top: Double
    let right: Double
    let bottom: Double
    let backwards: Bool
    /// The share of the word which stands here.
    let a: Double
    let b: Double
    /// Between two rows nothing may reach over: it would show the edge of the other row a second time.
    let over: Double
    let under: Double

    init(_ w: LyricSpan, _ from: Int, _ to: Int, _ row: Int, _ t: Written) {
        self.from = from
        self.to = to
        let r = t.rows
        left = min(t.left(from), t.left(to - 1))
        right = max(t.right(from), t.right(to - 1))
        top = r.top(row)
        bottom = r.bottom(row)
        backwards = r.letterBackwards(from)
        let n = Double(w.to - w.from)
        a = Double(from - w.from) / n
        b = Double(to - w.from) / n
        over = row == 0 ? t.em * 0.25 : 0
        under = row == r.count - 1 ? t.em * 0.25 : 0
    }
}

/// A text with its rows and the place of every letter.
private final class Written {
    let text: String
    let pen: Pen
    let em: Double
    let rows: Rows
    /// The letters stand between these two.
    let begin: Double
    let end: Double
    private let lefts: Reals
    private let rights: Reals
    private var bits: [[Bit]] = []

    init(_ text: String, _ pen: Pen, _ em: Double, _ most: Int, _ side: Int, _ line: Double, _ count: Int = 10_000) {
        self.text = text
        self.pen = pen
        self.em = em
        let r = Rows(text, pen, most, side, line - (pen.descent - pen.ascent), count)
        rows = r
        begin = (0..<r.count).map { r.left($0) }.min() ?? 0
        end = (0..<r.count).map { r.right($0) }.max() ?? 0
        let n = units(text)
        lefts = Reals(n)
        rights = Reals(n)
        for i in 0..<n { find(i) }
    }

    private func find(_ i: Int) {
        let row = rows.row(i)
        let back = rows.backwards(row)
        let letter = rows.letterBackwards(i)
        let last = i + 1 >= rows.end(row)
        // Where the letter begins, and where it ends: there the next one begins, or the row is over.
        let begin = back == letter ? rows.place(i) : rows.otherPlace(i)
        let end = last ? (letter ? rows.left(row) : rows.right(row)) : back == letter ? rows.place(i + 1) : rows.otherPlace(i + 1)
        lefts[i] = min(begin, end)
        rights[i] = max(begin, end)
    }

    func left(_ i: Int) -> Double { lefts[i] }
    func right(_ i: Int) -> Double { rights[i] }

    /// A word may be broken over two rows when it is a very long one.
    func bits(_ words: [LyricSpan]) -> [[Bit]] {
        if bits.count != words.count {
            bits = words.map { w in
                var all: [Bit] = []
                var from = w.from
                while from < w.to {
                    let row = rows.row(from)
                    var to = from + 1
                    while to < w.to && rows.row(to) == row { to += 1 }
                    all.append(Bit(w, from, to, row, self))
                    from = to
                }
                return all
            }
        }
        return bits
    }

    func draw(_ c: Canvas, _ colour: Int) {
        pen.colour(colour)
        rows.draw(c)
    }

    /// `colours` run from one place to the other.
    func shade(_ from: Double, _ to: Double, _ first: Int, _ second: Int) {
        let colours = Wholes(2)
        colours[0] = first
        colours[1] = second
        pen.colour(0xFF000000)
        pen.shade(.line(from, 0, to, 0, colours, Written.ends))
    }
    private static let ends: Floats = {
        let f = Floats(2)
        f[1] = 1
        return f
    }()
}

private func white(_ alpha: Double) -> Int { Int(min(max(alpha, 0), 1) * 255 + 0.5) << 24 | 0xFFFFFF }

/// How far a word is lifted: 0 to 1 while it is sung and more after it.
private func lift(_ t: Double) -> Double { Motion.standard(t) }

private let dimmest = 0.34

/// One line. Each word lifts a little while it is sung, and one which is held long grows and shines, letter by letter. `lit`: 0 for a line which waits or is over, 1 for the one which is sung.
private func sing(_ c: Canvas, _ t: Written, _ words: [LyricSpan], _ now: Int, _ lit: Double, _ pale: Double) {
    let dim = dimmest * pale
    if words.isEmpty {
        t.draw(c, white(dim + (0.78 - dim) * lit))
        return
    }
    if lit <= 0.01 {
        t.draw(c, white(dim))
        return
    }
    let bright = white(dim + (1 - dim) * lit)
    let dark = white(dim + 0.1 * lit)
    let rise = t.em * 0.055 * lit
    for (w, bits) in zip(words, t.bits(words)) {
        let begin = w.at
        let length = Double(max(1, (w.end ?? begin + 300) - begin))
        let gone = Double(now - begin)
        let done = min(max(gone / length, 0), 1)
        let shines = held(w)
        for b in bits {
            let here = min(max((done - b.a) / (b.b - b.a), 0), 1)
            let edge = min(t.em * 0.7, max(b.right - b.left, 1))
            let way = (b.right - b.left + edge) * here
            if done <= 0 { t.pen.colour(dark) } else if done >= 1 { t.pen.colour(bright) }
            else if b.backwards { t.shade(b.right - way, b.right - way + edge, dark, bright) } else { t.shade(b.left + way - edge, b.left + way, bright, dark) }
            if !shines || b.to - b.from > 24 {
                paint(c, t, b, b.left, b.right, lift(gone / max(length, 350)) * rise, 1)
            } else {
                // The light of a held word glows and goes out before the next one comes.
                let s = sin(min(max(gone / (length + 250), 0), 1) * Double.pi)
                let glow = s * s * lit
                if glow > 0.02 { shine(c, t, b, rise, glow) }
                let letters = b.to - b.from
                for k in 0..<letters {
                    let left = t.left(b.from + k), right = t.right(b.from + k)
                    if right <= left { continue }
                    let at = (gone - length * 0.55 * Double(k) / Double(letters)) / (length * 0.45)
                    let swell = at <= 0 || at >= 1.6 ? 0 : sin(at / 1.6 * Double.pi)
                    paint(c, t, b, left, right, lift(at) * rise + swell * t.em * 0.035 * lit, 1 + 0.07 * swell * lit)
                }
            }
            t.pen.shade(nil)
        }
    }
}

private func paint(_ c: Canvas, _ t: Written, _ b: Bit, _ left: Double, _ right: Double, _ up: Double, _ grow: Double) {
    c.save()
    c.move(0, -up)
    if grow != 1 { c.grow(grow, (left + right) / 2, b.bottom - t.em * 0.25) }
    c.clip(left, b.top - b.over, right, b.bottom + b.under)
    t.rows.draw(c)
    c.restore()
}

/// The light alone: the letters themselves are written after it.
private func shine(_ c: Canvas, _ t: Written, _ b: Bit, _ up: Double, _ glow: Double) {
    let p = Pen.like(t.pen)
    p.shade(nil)
    p.colour(white(0.02))
    p.shines(t.em * 0.42, white(min(glow * 0.75, 0.99)))
    c.write(t.text, b.from, b.to, b.left, t.rows.base(t.rows.row(b.from)) - up, p)
}

// MARK: - The page

/// How the lines look: white on the colours of the cover. Sizes in points, `anchor`: where the line stands which is sung, as a share of the height.
final class LyricFace {
    let letters: Typeface
    let size: Double
    let small: Double
    let anchor: Double
    let dots: Double
    let mist: Bool
    /// How heavy the letters are, for a face which holds all weights; 0 leaves it as it is.
    var weight = 0

    init(_ letters: Typeface, _ size: Double, _ small: Double, _ anchor: Double, _ dots: Double, _ mist: Bool) {
        self.letters = letters
        self.size = size
        self.small = small
        self.anchor = anchor
        self.dots = dots
        self.mist = mist && androidVersion >= 31
    }

    func pen(_ size: Double) -> Pen {
        let p = Pen.letters()
        p.face(letters)
        if weight > 0 { p.vary("'wght' \(weight)") }
        p.size(size)
        p.spacing(-0.012)
        return p
    }
}

/// A line on the page and all of it that moves.
private final class LyricRow {
    let line: LyricLine
    let words: [LyricSpan]
    let choir: [LyricSpan]
    let next: Int
    /// When its last word is over, if the next line begins before that; else 0.
    let late: Int
    var text: Written?
    var behind: Written?

    let light = Glide(0)
    let pale = Glide(1)
    let mist = Glide(0, 0.01)
    let size = Glide(0.965, 0.0005)
    let near = Glide(0)
    let open = Glide(0)
    var top = 0.0
    var tall = 0.0
    var slide: Slide?
    private var blurred = 0.0
    private var drawn = Reals(5)
    private var isNew = true

    init(_ lines: [LyricLine], _ i: Int, _ length: Int) {
        line = lines[i]
        let me = lines[i]
        let following = lines[(i + 1)...].first { !$0.translates }
        let after = lines[(i + 1)...].first { !$0.translates && $0.at > me.at }?.at
        next = after ?? (length > me.at ? length : me.at + 3500)
        let end = over(me)
        if !me.rests, let f = following, end - f.at > 350 { late = end } else { late = 0 }
        words = me.translates || me.rests ? [] : wordsOf(me, next)
        choir = me.behind.map { [next] in wordsOf($0, next) } ?? []
    }

    func lay(_ width: Double, _ f: LyricFace, _ large: Pen, _ small: Pen) {
        isNew = true
        if line.rests { return }
        let d = f.dots
        let side = line.second ? 2 : 0
        let most = max(1, Int(width - (52 + (line.second ? 44 : 28)) * d))
        let em = line.translates ? f.small : f.size
        text = Written(line.text, line.translates ? small : large, em, most, side, em * 1.2)
        behind = line.behind.map { Written($0.text, small, f.small, most, side, f.small * 1.2) }
    }

    func high(_ d: Double, _ opened: Double) -> Double {
        if line.rests { return max(d, 62 * d * min(max(opened, 0), 1)) }
        return (line.translates ? 4 : 24) * d + (text?.rows.height ?? 0) + (behind.map { $0.rows.height + 5 * d } ?? 0)
    }

    /// `far`: how many lines away it stands from the one which is sung.
    func aim(_ now: Bool, _ far: Double, _ reading: Bool, _ mists: Bool, _ quick: Bool) {
        go(light, now ? 1 : 0, Motion("standard", now ? 0.26 : 0.48), quick)
        go(pale, reading ? 1 : 1 - min(max(far - 1, 0), 5) * 0.075, LyricRow.slow, quick)
        go(mist, mists && !reading ? min(far * 1.15, 5) : 0, LyricRow.slow, quick)
        go(size, now ? 1 : 0.965, LyricRow.bouncing, quick)
        go(near, now ? 1 : 0, LyricRow.stepping, quick)
        go(open, now ? 1 : 0, LyricRow.opening, quick)
    }
    private func go(_ g: Glide, _ to: Double, _ m: Motion, _ quick: Bool) { if quick { g.set(to) } else { g.go(to, m) } }
    private static let slow = Motion("standard", 0.42)
    private static let bouncing = Motion("spring", 0.4967, 0.8)
    private static let stepping = Motion("spring", 0.4558, 0.72)
    private static let opening = Motion("spring", 0.4056, 0.85)

    /// `y`: where it stands on the canvas.
    func draw(_ c: Canvas, _ y: Double, _ width: Double, _ f: LyricFace, _ now: Int, _ dots: Pen) {
        let d = f.dots
        let pivot = line.second ? width - 26 * d : 26 * d
        let grow = size.now
        guard c.isFast && androidVersion >= 29 else {
            c.save()
            c.move(0, y)
            c.grow(grow, pivot, tall / 2)
            content(c, width, f, now, dots)
            c.restore()
            return
        }
        let s = slide ?? Slide()
        slide = s
        s.stand(y)
        s.hang(pivot, tall / 2)
        s.grow(grow)
        if f.mist {
            var soft = mist.now * d
            if soft < 0.6 { soft = 0 }
            if abs(soft - blurred) > 0.05 || (soft == 0) != (blurred == 0) {
                blurred = soft
                s.mist(soft)
            }
        }
        if changed(now) || !s.isDrawn {
            s.fit(Int(width), Int(tall + 0.5))
            content(s.begin(), width, f, now, dots)
            s.end()
        }
        c.show(s)
    }

    /// Whether it has to be drawn anew.
    private func changed(_ now: Int) -> Bool {
        let a = light.now, b = pale.now, n = behind == nil ? 0 : near.now, o = line.rests ? open.now : 0
        let sung = a > 0.01 && (!words.isEmpty || line.rests)
        if !isNew && !sung && a == drawn[0] && b == drawn[1] && n == drawn[2] && o == drawn[3] && tall == drawn[4] { return false }
        isNew = false
        drawn[0] = a
        drawn[1] = b
        drawn[2] = n
        drawn[3] = o
        drawn[4] = tall
        return true
    }

    private func content(_ c: Canvas, _ width: Double, _ f: LyricFace, _ now: Int, _ dots: Pen) {
        let d = f.dots
        guard let t = text else {
            rest(c, d, now, dots)
            return
        }
        let lit = light.now
        let p = pale.now
        c.save()
        c.move(line.second ? width - 26 * d - t.end : 26 * d - t.begin, (line.translates ? 2 : 12) * d)
        sing(c, t, words, now, lit, p)
        c.restore()
        if let b = behind {
            // It steps forward when its line is sung.
            let n = near.now
            c.save()
            c.move(line.second ? width - 26 * d - b.end : 26 * d - b.begin, 12 * d + t.rows.height + 5 * d + (n - 1) * 7 * d)
            c.grow(0.86 + 0.14 * n, line.second ? b.end : b.begin, 0)
            sing(c, b, choir, now, lit * 0.8, p * (0.55 + 0.45 * n))
            c.restore()
        }
    }

    /// Three dots for a rest: they breathe, fill one after the other, and close when somebody sings again.
    private func rest(_ c: Canvas, _ d: Double, _ now: Int, _ p: Pen) {
        let o = open.now
        if o <= 0.004 { return }
        let gone = Double(now - line.at)
        let left = Double(next - now)
        let done = min(max(gone / max(Double(next - line.at) - 500, 400), 0), 1)
        // They breathe, take one deep breath before the end, and are gone.
        let breath = 1 + 0.07 * sin(gone / 640) + (left >= 0 && left <= 700 ? 0.28 * sin((700 - left) / 700 * Double.pi) : 0)
        let scale = min(max(breath * o, 0), 1.4)
        let r = 5.5 * d, gap = 19 * d
        c.save()
        c.clip(0, 0, 1_000_000, tall)
        for i in 0..<3 {
            p.colour(white((0.28 + 0.72 * min(max(done * 3 - Double(i), 0), 1)) * min(max(o, 0), 1)))
            c.dot(26 * d + gap + r * 1.4 + Double(i - 1) * gap * scale, 31 * d, r * scale, p)
        }
        c.restore()
    }
}

/// Lyrics which run with the song: the line which is sung is bright and sharp, its words fill with light from left to right, and everything around it lies in the mist.
final class RunningWords {
    let clock: SongClock
    private let rows: [LyricRow]
    private let face: LyricFace
    private let springs: LineSprings
    private let large: Pen
    private let small: Pen
    private let dots = Pen.filling()
    private let fade = Pen.filling()

    private var width = 0.0
    private var height = 0.0
    /// What has gone over the upper edge.
    private var at = 0.0
    private var active = -1
    private var still: [Int] = []
    private var placed = false
    private var goal = -1

    private var plays = false
    private var speed = 1.0
    private var time = 0.0
    // Whoever scrolls wants to read: the mist lifts, and for a while nothing pulls the lines away.
    private(set) var isReading = false
    private var held = false
    private var touched = 0.0

    init(_ lines: [LyricLine], _ length: Int, _ face: LyricFace, _ position: Int) {
        clock = SongClock(position)
        self.face = face
        rows = lines.indices.map { LyricRow(lines, $0, length) }
        springs = LineSprings(lines.count)
        large = face.pen(face.size)
        small = face.pen(face.small)
        fade.keeps()
    }

    func fit(_ w: Double, _ h: Double) {
        if w == width && h == height || w <= 0 { return }
        if w != width { for r in rows { r.lay(w, face, large, small) } }
        width = w
        height = h
        shadeEdges()
        placed = false
        Beat.now = time
        look()
        follow()
        stack()
    }

    /// The lines come out of nothing at the upper edge and go into nothing at the lower one.
    private func shadeEdges() {
        let d = face.dots
        let top = min(height * 0.13, 90 * d), low = min(height * 0.3, 170 * d)
        let colours = Wholes(5), places = Floats(5)
        colours[1] = 0xFF000000
        colours[2] = 0xFF000000
        places[1] = top / height
        places[2] = 1 - low / height
        places[3] = 1 - low * 0.25 / height
        places[4] = 1
        fade.colour(0xFF000000)
        fade.shade(.line(0, 0, 0, height, colours, places))
    }

    func turn(_ plays: Bool, _ speed: Double) {
        self.plays = plays
        self.speed = speed
        if !plays { clock.rest() }
    }

    func tell(_ position: Int) {
        clock.tell(position)
        if !plays { clock.rest() }
    }

    /// Goes on to this moment. False: nothing moves any more.
    func frame(_ now: Double) -> Bool {
        let step = time == 0 ? 0 : now - time
        time = now
        Beat.now = now
        Beat.busy = false
        if plays { clock.move(step * 1000, speed) }
        let moving = springs.move(step)
        if isReading && !held && now - touched > 2.6 {
            isReading = false
            goal = -1
            look(true)
        } else { look() }
        follow()
        stack()
        return plays || moving || Beat.busy || isReading || rows.contains { $0.light.moves || $0.open.moves || $0.pale.moves }
    }

    /// Which lines are sung now.
    private func look(_ anew: Bool = false) {
        // A line comes to its place a moment before it is sung.
        let now = clock.now
        let a = rows.lastIndex { !$0.line.translates && $0.line.at <= now + 220 } ?? -1
        // Two may sing at once: the line which began earlier stays bright until it is over, and the page waits for it.
        let s = a < 1 ? [] : (max(0, a - 3)..<a).filter { rows[$0].late > now }
        if !anew && placed && a == active && s == still { return }
        active = a
        still = s
        aim()
    }

    private func aim() {
        let from = at - 300, to = at + height + 300
        for (i, r) in rows.enumerated() {
            let mine = r.line.translates && i > 0 ? i - 1 : i
            let now = i == active || still.contains(i) || mine == active || still.contains(mine)
            // Two lines above are as far away as three below.
            let far = isReading || now ? 0 : i > active ? Double(i - active) : Double(active - i) * 1.4
            r.aim(now, far, isReading, face.mist, !placed || (r.top + r.tall < from || r.top > to) && !now)
        }
    }

    /// Where a line will stand when all rests have opened or closed.
    private func place(_ line: Int) -> Double {
        var y = 0.0
        for i in 0..<line { y += rows[i].high(face.dots, rows[i].open.goal) }
        return y
    }

    private func follow() {
        if rows.isEmpty || isReading || width <= 0 { return }
        let g = max(0, still.first ?? active)
        if placed && g == goal { return }
        let to = place(g) - height * face.anchor
        if placed && abs(to - at) < height * 1.5 { if abs(to - at) >= 1 { springs.jump(to - at, g - 1) } } else { springs.forget() }
        at = to
        goal = g
        placed = true
    }

    private func stack() {
        var y = 0.0
        for r in rows {
            r.top = y
            r.tall = r.high(face.dots, r.open.now)
            y += r.tall
        }
    }

    func draw(_ c: Canvas) {
        if width <= 0 { return }
        Beat.now = time
        c.save()
        c.clip(0, 0, width, height)
        c.layer(0, 0, width, height, 255)
        for (i, r) in rows.enumerated() {
            let y = r.top - at + springs.at(i)
            if y > height || y + r.tall < 0 { continue }
            r.draw(c, y, width, face, clock.now, dots)
        }
        c.box(0, 0, width, height, fade)
        c.restore()
        c.restore()
    }

    // The finger

    func hold(_ on: Bool) {
        held = on
        touched = time
    }

    /// Moves the page by hand. Returns how far it went.
    func scroll(_ by: Double) -> Double {
        touched = time
        if !isReading {
            isReading = true
            springs.forget()
            look(true)
        }
        let before = at
        let least = -height * face.anchor
        let most = max(least, (rows.last?.top ?? 0) - height * face.anchor)
        at = min(max(at - by, min(least, at)), max(most, at))
        return before - at
    }

    /// A line was chosen: the page follows the song again.
    func choose() {
        if !isReading { return }
        isReading = false
        goal = -1
        Beat.now = time
        look(true)
    }

    // For those who listen instead of looking, and for the finger: where the lines are which can be seen.
    var highest: Int { rows.firstIndex { $0.top + $0.tall > at } ?? 0 }
    var lowest: Int { rows.lastIndex { $0.top < at + height } ?? -1 }
    func top(_ i: Int) -> Double { rows[i].top - at }
    func tall(_ i: Int) -> Double { rows[i].tall }
}

// MARK: - The bar under the player

/// One or two centred rows whose words fill with light as they are sung. Lyrics without times are simply written there.
final class SungBar {
    private let t: Written
    private let words: [LyricSpan]
    private let colour: Int
    private let paler: Int
    private let wide: Double
    var tall: Double { t.rows.height }

    init(_ line: LyricLine, _ words: [LyricSpan], _ letters: Typeface, _ size: Double, _ width: Int, _ colour: Int) {
        self.words = words
        self.colour = colour
        paler = Int(Double(colour >> 24 & 255) * 0.42) << 24 | colour & 0xFFFFFF
        let pen = Pen.filling()
        pen.face(letters)
        // A long line gets smaller letters and a second row, both as high as one row of large ones: the page over the bar must not jump.
        var part = 1.0
        for p in [1.0, 0.92, 0.84] {
            part = p
            pen.size(size * p)
            if Rows.width(line.text, pen) <= width { break }
        }
        t = Written(line.text, pen, size * part, width, 1, size * part * 1.18, part == 0.84 ? 2 : 1)
        wide = Double(width)
    }

    func draw(_ c: Canvas, _ now: Int) {
        if words.isEmpty {
            t.draw(c, colour)
            return
        }
        let lit = litLetters(words, now)
        for row in 0..<t.rows.count {
            let from = Double(t.rows.start(row)), to = Double(t.rows.seenEnd(row))
            if lit <= from || to <= from { t.pen.colour(paler) } else if lit >= to { t.pen.colour(colour) } else {
                let i = min(Int(lit), units(t.text) - 1)
                let x = t.left(i) + (t.right(i) - t.left(i)) * (lit - Double(Int(lit)))
                let back = t.rows.backwards(row)
                t.shade(x - t.em * 0.5, x + t.em * 0.5, back ? paler : colour, back ? colour : paler)
            }
            c.save()
            c.clip(0, t.rows.top(row), wide, t.rows.bottom(row))
            t.rows.draw(c)
            c.restore()
            t.pen.shade(nil)
        }
    }
}

/// The line which is sung now, for the bar.
final class LineNow {
    let clock: SongClock
    let lines: [LyricLine]
    let isTimed: Bool
    private let nobody = LyricLine(0, "...", true)

    init(_ lines: [LyricLine], _ position: Int) {
        self.lines = lines
        clock = SongClock(position)
        isTimed = lines.contains { $0.at > 0 }
    }

    /// Nil when there are no lyrics; before the first line somebody plays.
    var line: LyricLine? {
        if !isTimed { return lines.first { !$0.translates } }
        let now = clock.now
        return lines.last { !$0.translates && $0.at <= now + 180 } ?? nobody
    }

    /// The line which has these words: while two of them change places the old one is still seen.
    func of(_ time: Int, _ text: String) -> LyricLine { lines.first { $0.at == time && $0.text == text && !$0.translates } ?? LyricLine(time, text, false) }

    func words(_ line: LyricLine) -> [LyricSpan] {
        if !isTimed { return [] }
        return wordsOf(line, lines.first { !$0.translates && $0.at > line.at }?.at ?? line.at + 6000)
    }
}

// MARK: - On a page written in Swift

/// The running words as a view: `Lyrics` with the lines, where the song is (to set it is to go there), whether it plays and how fast.
final class LyricsPiece: Piece {
    private var words: RunningWords?
    private var lines: [LyricLine] = []
    private var speed = 0.0
    private var last = 0.0

    private var dots: Double { (phone as? Host)?.density ?? 1 }

    override func read() {
        guard let h = phone as? Host else { return }
        let all = _as(node.any(0)) as [LyricLine]
        let now = Int(node.numbers(1)!.wrappedValue * 1000)
        if words == nil || !same(all, lines) {
            lines = all
            let letters = LyricFace(h.font, 31 * dots, 18 * dots, 0.3, dots, true)
            letters.weight = 700
            words = RunningWords(all, Int((node.number(4) ?? 0) * 1000), letters, now)
            if w > 0 { fitWords() }
        }
        words!.tell(now)
        words!.turn(node.flag(2), node.number(3) ?? 1)
        phone.wake()
    }

    /// Ten times a second it learns where the song is: nothing around it has to be laid out for that.
    override func loosen() { if w <= 0 { super.loosen() } }

    private func fitWords() {
        let t = Beat.now, b = Beat.busy
        words?.fit(w * dots, h * dots)
        Beat.now = t
        Beat.busy = b
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? 320 : ow
        sh = oh.isNaN || oh.isInfinite ? 400 : oh
    }
    override func arrange() { fitWords() }

    override func paint(_ p: Paper) {
        guard let r = words, let s = p as? Sheet, !p.small else { return }
        let t = Beat.now, b = Beat.busy
        let step = min(0.05, t - last)
        last = t
        if speed != 0 {
            if r.scroll(speed * step * dots) == 0 { speed = 0 }
            speed *= exp(-2.4 * step)
            if abs(speed) < 12 {
                speed = 0
                r.hold(false)
            }
        }
        let more = r.frame(t)
        s.dotted(dots) { r.draw($0) }
        Beat.now = t
        Beat.busy = b || more || speed != 0
    }

    override var solid: Bool { true }
    override var wants: Bool { true }
    override var taps: Bool { true }
    private var lastY = 0.0
    override func press(_ on: Bool) { if on && speed != 0 { speed = 0 } }
    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { abs(my) > abs(mx) }
    override func dragBegan(_ t: Touching) {
        speed = 0
        lastY = t.y
        words?.hold(true)
    }
    override func dragged(_ t: Touching) {
        _ = words?.scroll((t.y - lastY) * dots)
        lastY = t.y
    }
    override func dropped(_ t: Touching) {
        speed = abs(t.vy) < 60 ? 0 : max(-5000, min(5000, t.vy))
        if speed == 0 { words?.hold(false) }
        phone.wake()
    }

    private func go(_ i: Int) {
        words?.choose()
        node.numbers(1)!.wrappedValue = Double(lines[i].at) / 1000
        phone.wake()
    }

    override func tap(_ px: Double, _ py: Double) {
        guard let r = words, r.lowest >= 0 else { return }
        for i in r.highest...max(r.highest, r.lowest) where i < lines.count && py * dots >= r.top(i) && py * dots < r.top(i) + r.tall(i) {
            phone.buzz("tick")
            go(i)
            return
        }
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        guard let r = words, r.lowest >= 0 else { return }
        for i in r.highest...max(r.highest, r.lowest) where i < lines.count && !lines[i].text.isEmpty {
            let t = Told(lines[i].text, "button", self, px, py + r.top(i) / dots, w, r.tall(i) / dots)
            t.act = { self.go(i) }
            to.all.append(t)
        }
    }
}
