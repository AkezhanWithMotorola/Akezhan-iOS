import SwiftUI

/// What a wheel offers and what it does with the choice.
final class Reel {
    let all: [Choice]
    let at: Int
    let pick: (Int) -> Void

    init(_ all: [Choice], _ at: Int, _ pick: @escaping (Int) -> Void) {
        self.all = all
        self.at = at
        self.pick = pick
    }
}

/// `.pickerStyle(.wheel)`: a drum with the names on it. It turns with the finger, runs on when it lets go and comes to rest on a name; the hand feels every one that goes by.
final class WheelPiece: Piece {
    /// How high a name is where the drum looks at us, and by how much the drum turns from one to the next.
    static let row = 34.0
    private static let step = Double.pi / 9.5
    private static let round = row / (2 * tan(step / 2))

    private var reel: Reel { node.any(0) as! Reel }
    private let at = Glide(0, 0.004)
    private var known = false
    private var from = 0.0
    private var held = false
    private var passed = 0

    override func read() {
        let r = reel
        let l = look.copy()
        l.size = 23
        l.lines = 1
        l.align = "center"
        fit(r.all.enumerated().map { i, c in Slot("\(i)", c.label, i) }, l)
        if !known {
            known = true
            at.set(Double(r.at))
            passed = r.at
        } else if !held && Int(at.goal) != r.at { at.go(Double(r.at), Motion("spring", 0.5, 1)) }
    }

    override func measure(_ ow: Double, _ oh: Double) {
        var wide = 0.0
        for k in kids {
            k.size(free, WheelPiece.row)
            wide = max(wide, k.sw)
        }
        sw = ow.isNaN || ow.isInfinite ? wide + 36 : ow
        sh = oh.isNaN || oh.isInfinite ? 200 : min(oh, 216)
    }

    override func arrange() {
        for k in kids {
            k.size(max(0, w - 12), WheelPiece.row)
            k.put((w - k.sw) / 2, -k.sh / 2, k.sw, k.sh)
        }
    }

    override func paint(_ p: Paper) {
        let now = at.now
        if !look.bare {
            let band = Trace()
            rounded(band, 9, h / 2 - WheelPiece.row / 2, w - 18, WheelPiece.row, 10, 0.6)
            p.fill(band, systemTone("faintFill", look).argb)
        }
        p.save()
        p.clip(0, 0, w, h)
        let near = Int(now.rounded())
        for i in max(0, near - 5)..<min(kids.count, near + 6) {
            let turn = (Double(i) - now) * WheelPiece.step
            if abs(turn) >= 1.5 { continue }
            let flat = cos(turn)
            let y = h / 2 + WheelPiece.round * sin(turn)
            // Beside the middle the names lie in the shade of the drum.
            let off = min(1, abs(Double(i) - now))
            let light = (1 - 0.52 * off) * pow(flat, 1.6)
            if light < 0.02 { continue }
            p.save()
            p.move(w / 2, y)
            p.zoom(0.9 + 0.1 * flat, flat)
            p.move(-w / 2, 0)
            p.layer(0, -WheelPiece.row, w, WheelPiece.row * 2, look.on ? light : light * 0.4)
            kids[i].draw(p)
            p.restore()
            p.restore()
        }
        p.restore()
        if !p.small && near != passed && near >= 0 && near < kids.count {
            passed = near
            if held || at.moves { phone.buzz("tick") }
        }
    }

    override var solid: Bool { true }
    override var wants: Bool { true }
    override var taps: Bool { true }

    /// The finger stops a wheel which still runs.
    override func press(_ on: Bool) {
        if on { if at.moves { at.set(at.now) } } else if !held && !at.moves && at.now != at.now.rounded() { rest(at.now, 0) }
    }

    override func tap(_ px: Double, _ py: Double) {
        let turn = asin(min(1, max(-1, (py - h / 2) / WheelPiece.round))) / WheelPiece.step
        rest(at.now + turn, 0)
    }

    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { abs(my) >= abs(mx) }

    override func dragBegan(_ t: Touching) {
        held = true
        at.set(at.now)
        from = at.now + (t.y - t.fromY) / WheelPiece.row
    }

    override func dragged(_ t: Touching) {
        let to = from - (t.y - t.fromY) / WheelPiece.row
        let last = Double(kids.count - 1)
        at.set(to < 0 ? to * 0.3 : to > last ? last + (to - last) * 0.3 : to)
    }

    override func dropped(_ t: Touching) {
        held = false
        let v = max(-60, min(60, -t.vy / WheelPiece.row))
        rest(at.now + v * 0.32, v)
    }

    private func rest(_ to: Double, _ v: Double) {
        if kids.isEmpty { return }
        let i = min(kids.count - 1, max(0, Int(to.rounded())))
        let far = abs(Double(i) - at.now)
        at.throwTo(Double(i), Motion("spring", min(1.5, 0.42 + far * 0.055), 1), v)
        phone.wake()
        if i != reel.at { reel.pick(i) }
    }

    private func name(_ i: Int) -> String {
        if i < 0 || i >= kids.count { return "" }
        let t = Telling()
        kids[i].tell(t, 0, 0)
        return t.all.map { $0.label }.joined(separator: ", ")
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        let r = reel
        let t = Told(name(r.at), "picker", self, px, py)
        // Those who listen go on by one with every tap, and begin anew after the last.
        t.act = { self.rest(Double(r.at + 1 < r.all.count ? r.at + 1 : 0), 0) }
        to.all.append(t)
    }
}

