import SwiftUI

let free = Double.nan

/// What stands on the screen for a view. It stays there when the view is made anew, so what moves goes on moving.
class Piece {
    var sort = ""
    var key = ""
    var node: Node = Node.plain("")
    var look: Look
    weak var above: Piece?
    var kids: [Piece] = []
    /// Those which have left and are still fading.
    var ghosts: [Piece] = []
    var x = 0.0
    var y = 0.0
    var w = 0.0
    var h = 0.0
    /// The answer of `size`.
    var sw = 0.0
    var sh = 0.0
    var priority = 0.0
    var z = 0.0
    var alive = true
    var old = false
    var fits = false
    private var laid = false
    private let seen = Reals(16)
    private var kept = 0
    private var next = 0
    private var slipX: Glide?
    private var slipY: Glide?
    private var growW: Glide?
    private var growH: Glide?
    var shown: Glide?

    init(_ look: Look) { self.look = look }

    var screen: Screen { look.screen }
    var motion: Motion? { look.movesAt == look.screen.pass ? look.moves : look.screen.motion }

    // What it is

    /// Does it look into braces? Then it is told when something changes that was read there.
    var reads: Bool { true }

    func take(_ v: View, _ l: Look) {
        look = l
        if let n = v as? Node { node = n }
        renew()
    }

    func renew() {
        old = false
        if reads {
            let s = screen
            phone.watch(self, { s.outdated(self) }, { self.read() })
        } else { read() }
        loosen()
    }

    func read() {}

    func loosen() {
        var p: Piece? = self
        while let q = p {
            q.fits = false
            q.kept = 0
            p = q.above
        }
        screen.loose = true
    }

    func end() {
        if !alive { return }
        alive = false
        if reads { phone.forget(self) }
        left()
        for k in kids { k.end() }
        for g in ghosts { g.end() }
    }

    func left() {}

    var depth: Int {
        var n = 0
        var p = above
        while let q = p {
            n += 1
            p = q.above
        }
        return n
    }

    /// Brings the pieces in line with the views: who was there stays, others come and go.
    func fit(_ slots: [Slot], _ l: Look) {
        let before = kids
        let used = Set<String>()
        var now: [Piece] = []
        var stays = used
        for (i, s) in slots.enumerated() {
            let p = Peeled(s.view, l)
            let sort = sortOf(p.view)
            var piece: Piece?
            if i < before.count && before[i].key == s.key && before[i].sort == sort { piece = before[i] } else {
                piece = before.first { $0.key == s.key && $0.sort == sort }
            }
            let name = s.key + sort
            if piece != nil && stays.contains(name) { piece = nil }
            stays.insert(name)
            let isNew = piece == nil
            let q = piece ?? make(p.view, p.look)
            q.above = self
            q.key = s.key
            q.sort = sort
            q.priority = modifier(s.view, "layoutPriority")?.number(0) ?? (sort.hasPrefix("Spacer") ? -Double.infinity : 0)
            q.z = modifier(s.view, "zIndex")?.number(0) ?? 0
            q.take(p.view, p.look)
            if isNew && laid {
                if let m = motion {
                    let g = Glide(0)
                    g.go(1, m)
                    q.shown = g
                }
            }
            now.append(q)
        }
        for o in before where !stays.contains(o.key + o.sort) || !now.contains(where: { $0 === o }) {
            if let m = motion, laid {
                let g = o.shown ?? Glide(1)
                g.go(0, m)
                o.shown = g
                ghosts.append(o)
            } else { o.end() }
        }
        kids = now
    }

    func fit(_ s: Seat?, _ l: Look) { fit(Slots(s).all, l) }

    /// Exactly one piece: several views lie upon each other.
    func hold(_ v: View?, _ l: Look) { hold(Slots(v), l) }
    func hold(_ s: Seat?, _ l: Look) { hold(Slots(s), l) }
    private func hold(_ s: Slots, _ l: Look) {
        if s.all.count <= 1 { fit(s.all, l) } else { fit([Slot("pack", Node.one("Pack", s), 0)], l) }
    }

    // Where it is

    /// How large it would like to be when it is offered this much. `free`: as much as it needs.
    func size(_ ow: Double, _ oh: Double) {
        let a = ow.isNaN ? -1 : ow
        let b = oh.isNaN ? -1 : oh
        for i in 0..<kept where seen[i * 4] == a && seen[i * 4 + 1] == b {
            sw = seen[i * 4 + 2]
            sh = seen[i * 4 + 3]
            return
        }
        measure(ow, oh)
        let i = kept < 4 ? kept : next
        if kept < 4 { kept += 1 } else { next = (next + 1) % 4 }
        seen[i * 4] = a
        seen[i * 4 + 1] = b
        seen[i * 4 + 2] = sw
        seen[i * 4 + 3] = sh
    }

    /// As large as its content.
    func measure(_ ow: Double, _ oh: Double) {
        sw = 0
        sh = 0
        for k in kids {
            k.size(ow, oh)
            sw = max(sw, k.sw)
            sh = max(sh, k.sh)
        }
    }

    func put(_ nx: Double, _ ny: Double, _ nw: Double, _ nh: Double) {
        let moved = laid && (abs(nx - x) > 0.1 || abs(ny - y) > 0.1 || abs(nw - w) > 0.1 || abs(nh - h) > 0.1)
        if moved, let m = motion {
            slipX = slide(slipX, x, nx, m)
            slipY = slide(slipY, y, ny, m)
            growW = slide(growW, w, nw, m)
            growH = slide(growH, h, nh, m)
        } else if moved {
            slipX?.follow(nx)
            slipY?.follow(ny)
            growW?.follow(nw)
            growH?.follow(nh)
        }
        x = nx
        y = ny
        if !fits || nw != w || nh != h {
            w = nw
            h = nh
            arrange()
            fits = true
        }
        laid = true
    }

    private func slide(_ g: Glide?, _ from: Double, _ to: Double, _ m: Motion) -> Glide? {
        if from == to { return g }
        let s = g ?? Glide(from, 0.2)
        s.go(to, m)
        return s
    }

    func arrange() { for k in kids { k.put(0, 0, w, h) } }

    var ax: Double { x + (above?.ax ?? 0) - (above?.scrolledX ?? 0) }
    var ay: Double { y + (above?.ay ?? 0) - (above?.scrolledY ?? 0) }
    var scrolledX: Double { 0 }
    var scrolledY: Double { 0 }

    /// Where the letters stand, measured from above.
    func baseline() -> Double { kids.isEmpty ? h : kids[0].y + kids[0].baseline() }

    /// Where the first letters begin, for the line between two rows.
    func lead() -> Double? {
        for k in kids { if let l = k.lead() { return k.x + l } }
        return nil
    }

    /// The list or scroll view which fills the page.
    func roller() -> Roller? { kids.count == 1 ? kids[0].roller() : nil }

    var rolls: Roller? { nil }
    /// Does it take the whole screen and keep clear of the bars itself?
    var whole: Bool { kids.count == 1 && kids[0].whole }

    /// Goes one page back, if there is one.
    /// What lies in front is asked first; an overlay with nothing to close leaves the word to what is under it.
    func pop() -> Bool {
        for k in kids.reversed() { if k.pop() { return true } }
        return false
    }

    func lean(_ part: Double) -> Bool {
        for k in kids.reversed() { if k.lean(part) { return true } }
        return false
    }

    // How it looks

    var dx: Double { slipX?.now ?? x }
    var dy: Double { slipY?.now ?? y }
    var dw: Double { growW?.now ?? w }
    var dh: Double { growH?.now ?? h }

    func draw(_ p: Paper) {
        let s = screen
        if s.halted { return }
        // Glass has seen all that lies behind it; itself it does not see.
        if s.stopAt != nil && s.stopAt === self {
            s.halted = true
            return
        }
        let alpha = shown?.now ?? 1
        let px = dx
        let py = dy
        if alpha <= 0.004 || !p.sees(px - 60, py - 60, max(w, dw) + 120, max(h, dh) + 120) { return }
        p.save()
        p.move(px, py)
        if alpha < 0.996 { p.layer(-60, -60, w + 120, h + 120, alpha) }
        paint(p)
        if alpha < 0.996 { p.restore() }
        p.restore()
    }

    func paint(_ p: Paper) { paintKids(p) }

    func paintKids(_ p: Paper) {
        if !ghosts.isEmpty {
            for g in ghosts { g.draw(p) }
            if !p.small { leaveGhosts() }
        }
        if kids.contains(where: { $0.z != 0 }) {
            for k in kids.sorted(by: { $0.z < $1.z }) { k.draw(p) }
        } else { for k in kids { k.draw(p) } }
    }

    private func leaveGhosts() {
        let gone = ghosts.filter { ($0.shown?.now ?? 0) < 0.01 }
        for g in gone { g.end() }
        if !gone.isEmpty { ghosts = ghosts.filter { $0.alive } }
    }

    // Fingers

    /// Gathers who may want the finger at this point, the innermost first. False: nobody is there.
    func hit(_ px: Double, _ py: Double, _ to: Touching) -> Bool {
        if !inside(px, py) { return false }
        let inner = hitKids(px, py, to)
        if wants && look.on { to.chain.append(self) }
        return inner || solid || (wants && look.on)
    }

    func inside(_ px: Double, _ py: Double) -> Bool { px >= -4 && py >= -4 && px <= w + 4 && py <= h + 4 }

    func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool {
        var i = kids.count - 1
        while i >= 0 {
            let k = kids[i]
            if k.hit(px - k.dx, py - k.dy, to) { return true }
            i -= 1
        }
        return false
    }

    /// Nothing behind it is reached.
    var solid: Bool { false }
    var wants: Bool { false }
    var taps: Bool { false }
    var holds: Bool { false }
    func press(_ on: Bool) {}
    func tap(_ px: Double, _ py: Double) {}
    func longPress(_ px: Double, _ py: Double) {}
    /// Does it follow a finger which has gone this way? `at` once: before it has moved at all.
    func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { false }
    var grabsAtOnce: Bool { false }
    func dragBegan(_ t: Touching) {}
    func dragged(_ t: Touching) {}
    func dropped(_ t: Touching) {}

    /// A row of a list came into sight or left it.
    func seen(_ on: Bool) { for k in kids { k.seen(on) } }

    // For those who listen instead of looking

    func tell(_ to: Telling, _ px: Double, _ py: Double) {
        for k in kids { k.tell(to, px + k.x, py + k.y) }
    }
}

func sortOf(_ v: View) -> String { sort(of: v) }

/// What was said below a piece, in one piece.
final class Telling {
    var all: [Told] = []
}

final class Told {
    var label: String
    var role: String
    var state = ""
    let x: Double
    let y: Double
    let w: Double
    let h: Double
    var act: (() -> Void)?

    init(_ label: String, _ role: String, _ p: Piece, _ px: Double, _ py: Double) {
        self.label = label
        self.role = role
        x = px
        y = py
        w = p.w
        h = p.h
    }

    init(_ label: String, _ role: String, _ p: Piece, _ px: Double, _ py: Double, _ w: Double, _ h: Double) {
        self.label = label
        self.role = role
        x = px
        y = py
        self.w = w
        self.h = h
    }
}

/// One view around another one.
class Wrap: Piece {
    var inner: Piece? { kids.isEmpty ? nil : kids[0] }
    override var reads: Bool { false }
    override func read() { hold(node.of, look) }
}
