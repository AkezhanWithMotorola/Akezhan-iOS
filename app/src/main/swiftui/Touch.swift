import SwiftUI

/// A finger on the glass, from the moment it comes down until it leaves.
final class Touching {
    /// Those under the finger who may want it, the innermost first.
    var chain: [Piece] = []
    let fromX: Double
    let fromY: Double
    var x: Double
    var y: Double
    var vx = 0.0
    var vy = 0.0
    let began: Double
    var owner: Piece?
    var pressed: Piece?
    /// It has moved too far for a tap, was held or has stopped a list which rolled.
    var spent = false
    private var times: [Double] = []
    private var xs: [Double] = []
    private var ys: [Double] = []

    init(_ x: Double, _ y: Double, _ t: Double) {
        fromX = x
        fromY = y
        self.x = x
        self.y = y
        began = t
        note(t)
    }

    func note(_ t: Double) {
        times.append(t)
        xs.append(x)
        ys.append(y)
        while times.count > 2 && t - times[0] > 0.08 {
            times.removeFirst()
            xs.removeFirst()
            ys.removeFirst()
        }
        let d = t - times[0]
        vx = d > 0.004 ? (x - xs[0]) / d : 0
        vy = d > 0.004 ? (y - ys[0]) / d : 0
    }

    var scrolls: Bool { chain.contains { $0 is ScrollPiece || $0 is ListPiece } }
    /// Someone who does not leave it to the list he lies in.
    var first: Bool { chain.contains { ($0 as? DragPiece)?.first ?? false } }
    var tapper: Piece? { chain.first { $0.taps } }
    var holder: Piece? { chain.first { $0.holds } }
    /// Where the finger is within a piece.
    func within(_ p: Piece) -> CGPoint { CGPoint(x: x - p.ax, y: y - p.ay) }
}

extension Screen {
    /// `what`: 0 comes down, 1 moves, 2 leaves, 3 was taken away.
    func touch(_ what: Int, _ x: Double, _ y: Double, _ time: Double) {
        Beat.now = seconds()
        phone.wake()
        if what == 0 {
            if let t = finger { letGo(t, false) }
            let t = Touching(x, y, time)
            finger = t
            hit(x, y, t)
            for p in t.chain { if let r = p.rolls, r.stop() { t.spent = true } }
            if !t.scrolls || t.first { press(t) }
            return
        }
        guard let t = finger else { return }
        t.x = x
        t.y = y
        t.note(time)
        if what == 1 {
            if let o = t.owner { o.dragged(t) } else if hypot(x - t.fromX, y - t.fromY) > 8 {
                release(t)
                t.spent = true
                if let o = t.chain.first(where: { $0.grabs(x - t.fromX, y - t.fromY, t) }) { own(t, o) }
            }
            return
        }
        letGo(t, what == 2)
    }

    private func own(_ t: Touching, _ p: Piece) {
        t.owner = p
        t.spent = true
        phone.keep()
        p.dragBegan(t)
        p.dragged(t)
    }

    /// Shows that a button is touched, or lets a slider follow at once.
    private func press(_ t: Touching) {
        if t.spent || t.pressed != nil || t.owner != nil { return }
        if let p = t.chain.first(where: { $0.taps || $0.grabsAtOnce }) {
            if p.grabsAtOnce { own(t, p) } else {
                t.pressed = p
                p.press(true)
            }
        }
    }

    private func release(_ t: Touching) {
        t.pressed?.press(false)
        t.pressed = nil
    }

    private func letGo(_ t: Touching, _ good: Bool) {
        // A quick tap on a switch is over before it was given the finger.
        if good { press(t) }
        finger = nil
        if let o = t.owner {
            o.dropped(t)
            return
        }
        for p in t.chain { p.rolls?.settle() }
        if good && !t.spent, let p = t.tapper {
            let at = t.within(p)
            p.tap(at.x, at.y)
            p.press(false)
        } else if good && !t.spent { quiet() }
        release(t)
    }

    /// What happens while the finger rests.
    func rest() {
        guard let t = finger, t.owner == nil, !t.spent else { return }
        let held = Beat.now - pressedAt(t)
        if held > 0.07 { press(t) }
        if held > 0.45, let h = t.holder {
            release(t)
            t.spent = true
            phone.buzz("snap")
            let at = t.within(h)
            h.longPress(at.x, at.y)
        }
        Beat.busy = true
    }

    private func pressedAt(_ t: Touching) -> Double {
        if t !== restOf {
            restOf = t
            restFrom = Beat.now
        }
        return restFrom
    }
}

final class TapPiece: Wrap {
    override var wants: Bool { true }
    override var taps: Bool { true }
    override func tap(_ px: Double, _ py: Double) {
        phone.buzz("tick")
        node.act(0)?()
    }
    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        let inner = Telling()
        for k in kids { k.tell(inner, px + k.x, py + k.y) }
        // A ground with buttons on it is not a button itself.
        if inner.all.contains(where: { $0.act != nil }) { to.all.append(contentsOf: inner.all) } else { tellAsOne(self, "button", to, px, py) { self.node.act(0)?() } }
    }
}

final class HoldPiece: Wrap {
    override var wants: Bool { true }
    override var holds: Bool { true }
    override func longPress(_ px: Double, _ py: Double) { node.act(0)?() }
}

/// `.contextMenu`
final class ContextPiece: Wrap {
    override var wants: Bool { true }
    override var holds: Bool { true }
    override func longPress(_ px: Double, _ py: Double) { screen.menu(self, node.views(0), look, true) }
}

/// `.gesture(DragGesture())`
final class DragPiece: Wrap {
    /// `.highPriorityGesture`: before the list, whichever way the finger goes.
    private(set) var first = false
    private var least = 10.0
    private var changed: ((Drag) -> Void)?
    private var ended: ((Drag) -> Void)?

    override func read() {
        changed = nil
        ended = nil
        first = node.flag(1)
        var g: Node? = node.node(0)
        while let n = g {
            if n.kind == "onChanged" { changed = n.drags(0) } else if n.kind == "onEnded" { ended = n.drags(0) } else { least = n.number(0) ?? 10 }
            g = n.of as? Node
        }
        super.read()
    }

    override var wants: Bool { true }
    override var grabsAtOnce: Bool { least == 0 }
    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { first || abs(mx) >= abs(my) || !t.scrolls }

    private func value(_ t: Touching) -> Drag {
        let p = t.within(self)
        return Drag(p.x, p.y, p.x - (t.x - t.fromX), p.y - (t.y - t.fromY), t.vx, t.vy)
    }
    override func dragged(_ t: Touching) { changed?(value(t)) }
    override func dropped(_ t: Touching) { ended?(value(t)) }
}

/// A button speaks for all that is in it.
func tellAsOne(_ p: Piece, _ role: String, _ to: Telling, _ px: Double, _ py: Double, _ act: @escaping () -> Void) {
    let inner = Telling()
    for k in p.kids { k.tell(inner, px + k.x, py + k.y) }
    // A button within a button stands for itself.
    let silent = inner.all.filter { $0.act == nil }
    let apart = silent.isEmpty ? [] : inner.all.filter { $0.act != nil }
    let words = (silent.isEmpty ? inner.all : silent).map { $0.label }.filter { !$0.isEmpty }.joined(separator: ", ")
    let t = Told(words, role, p, px, py)
    t.state = inner.all.map { $0.state }.filter { !$0.isEmpty }.joined(separator: ", ")
    t.act = act
    to.all.append(t)
    to.all.append(contentsOf: apart)
}

/// `.accessibilityLabel`
final class NamePiece: Wrap {
    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        let inner = Telling()
        for k in kids { k.tell(inner, px + k.x, py + k.y) }
        let t = Told(node.text(0) ?? "", inner.all.first?.role ?? "text", self, px, py)
        t.act = inner.all.first { $0.act != nil }?.act
        to.all.append(t)
    }
}
