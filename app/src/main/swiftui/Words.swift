import SwiftUI

/// Letters. Where a line ends is worked out here; the phone only says how wide each letter is.
final class TextPiece: Piece {
    var text = ""
    private var face = Face(17, 400, "", false, false, false, false)
    private var steps = Reals(0)
    private var count = 0
    private var starts: [Int] = []
    private var ends: [Int] = []
    private var cuts = false
    private var widest = 0.0
    private var forW = -1.0
    private var forLines = -1
    private var dye: Dye?

    override var reads: Bool { false }

    override func read() {
        let t = node.text(0) ?? ""
        let f = look.face
        if t != text || f != face || count == 0 {
            text = t
            face = f
            count = units(t)
            steps = phone.steps(t, f)
            forW = -1
        }
        let d = dye ?? Dye(look.pen)
        d.go(look.pen, motion)
        dye = d
    }

    private var tall: Double { phone.up(face) + phone.down(face) }

    /// Ends the lines so that none is wider than `room`.
    private func cutLines(_ room: Double, _ most: Int) {
        if forW == room && forLines == most { return }
        forW = room
        forLines = most
        starts = []
        ends = []
        cuts = false
        widest = 0
        var from = 0
        while from <= count {
            if from == count && count > 0 { break }
            var at = from
            var wide = 0.0
            var chance = -1
            var next = -1
            while at < count {
                let c = unit(text, at)
                if c == 10 {
                    chance = at
                    next = at + 1
                    break
                }
                let s = steps[at]
                if wide + s > room + 0.5 && at > from && c != 32 {
                    if chance < 0 {
                        var a = at
                        while a > from + 1 && steps[a] == 0 { a -= 1 }
                        chance = a
                        next = a
                    }
                    break
                }
                wide += s
                at += 1
                if c == 32 {
                    chance = at
                    next = at
                } else if (c == 45 || c >= 0x2E80 && c < 0xD7B0) && at < count {
                    chance = at
                    next = at
                }
            }
            if at >= count {
                chance = count
                next = count
            }
            var end = chance
            while end > from && unit(text, end - 1) == 32 { end -= 1 }
            starts.append(from)
            ends.append(end)
            if starts.count == most && next < count {
                cuts = true
                shorten(room)
                break
            }
            widest = max(widest, width(from, end))
            if next <= from { break }
            from = next
        }
        if starts.isEmpty {
            starts = [0]
            ends = [0]
        }
    }

    /// The last line gets three dots.
    private func shorten(_ room: Double) {
        let dots = phone.width("…", 0, 1, face)
        let i = starts.count - 1
        let from = starts[i]
        var at = from
        var wide = 0.0
        while at < count && unit(text, at) != 10 && wide + steps[at] + dots <= room + 0.5 {
            wide += steps[at]
            at += 1
        }
        while at > from && (steps[min(at, count - 1)] == 0 || unit(text, at - 1) == 32) { at -= 1 }
        ends[i] = at
        widest = max(widest, width(from, at) + dots)
    }

    private func width(_ a: Int, _ b: Int) -> Double {
        var s = 0.0
        var i = a
        while i < b {
            s += steps[i]
            i += 1
        }
        return s
    }

    private func most(_ oh: Double) -> Int {
        let l = look.lines ?? 100000
        if oh.isNaN || oh.isInfinite { return max(1, l) }
        return max(1, min(l, Int(floor((oh + look.between + 1) / (tall + look.between)))))
    }

    override func measure(_ ow: Double, _ oh: Double) {
        cutLines(ow.isNaN ? Double.infinity : max(0, ow), most(oh))
        sw = min(ceil(widest * 2) / 2, ow.isNaN ? Double.infinity : max(0, ow))
        sh = Double(starts.count) * (tall + look.between) - look.between
    }

    override func arrange() { cutLines(w, most(h)) }
    override func baseline() -> Double { phone.up(face) }
    override func lead() -> Double? { 0 }

    override func paint(_ p: Paper) {
        let colour = dye!.now
        if colour.a <= 0 { return }
        cutLines(w, most(h))
        let up = phone.up(face)
        for i in 0..<starts.count {
            let dots = cuts && i == starts.count - 1
            let wide = look.align == "leading" ? 0 : width(starts[i], ends[i]) + (dots ? phone.width("…", 0, 1, face) : 0)
            let left = (w - wide) * (look.align == "leading" ? 0 : look.align == "center" ? 0.5 : 1)
            let y = Double(i) * (tall + look.between) + up
            p.write(text, starts[i], ends[i], left, y, face, colour.argb)
            if dots { p.write("…", 0, 1, left + width(starts[i], ends[i]), y, face, colour.argb) }
        }
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { if !text.isEmpty { to.all.append(Told(text, "text", self, px, py)) } }
}

/// A colour on its way to another one.
final class Dye {
    private(set) var goal: Ink
    private var from: Tone?
    private let t = Glide(1)

    init(_ i: Ink) { goal = i }

    func go(_ i: Ink, _ m: Motion?) {
        if i.same(goal) { return }
        if let m = m {
            from = now
            t.set(0)
            t.go(1, m)
        }
        goal = i
    }

    var now: Tone {
        guard let f = from else { return goal.tone }
        let v = t.now
        if !t.moves {
            from = nil
            return goal.tone
        }
        return f.mixed(goal.tone, max(0, min(1, v)))
    }

    var ink: Ink { goal.kind == Ink.plain ? Ink(now) : goal }
}
