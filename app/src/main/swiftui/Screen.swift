import SwiftUI

/// The whole picture: the interface, what lies above it, the finger, and what has to be drawn next.
final class Screen {
    var w = 0.0
    var h = 0.0
    var top = 0.0
    var bottom = 0.0
    /// How much the keyboard covers.
    var keys = 0.0
    var loose = true
    /// Counts how often something was brought up to date.
    var pass = 0
    var motion: Motion?
    /// While glass looks at what is behind it: how far it may look.
    var stopAt: Piece?
    var halted = false
    var finger: Touching?
    var restOf: Touching?
    var restFrom = 0.0
    var field: FieldPiece?
    var layers: [LayerPiece] = []
    var lists: [ListPiece] = []
    private var root: Piece?
    private let view: View
    private let close: () -> Void
    private var dark: Bool
    private var waiting: [Piece] = []
    private var afterwards: [() -> Void] = []
    private var tintDark = Tone(1, 55.0 / 255, 95.0 / 255)
    private var tintLight = Tone(1, 45.0 / 255, 85.0 / 255)

    var scheme: String?

    init(_ view: View, _ dark: Bool, _ close: @escaping () -> Void) {
        self.view = view
        self.dark = dark
        self.close = close
    }

    func tint(_ dark: Bool) -> Tone { dark ? tintDark : tintLight }

    func resize(_ w: Double, _ h: Double, _ top: Double, _ bottom: Double, _ keys: Double, _ dark: Bool) {
        if keys == self.keys && w == self.w && h == self.h && top == self.top && bottom == self.bottom && dark == self.dark { return }
        let shade = dark != self.dark || top != self.top || bottom != self.bottom
        self.w = w
        self.h = h
        self.top = top
        self.bottom = bottom
        self.dark = dark
        self.keys = keys
        if shade, let r = root { r.take(view, look()) }
        root?.loosen()
        for l in layers { l.loosen() }
        phone.wake()
    }

    private func look() -> Look {
        let l = Look(self)
        l.scheme(dark ? "dark" : "light")
        l.top = top
        l.bottom = bottom
        l.leave = close
        return l
    }

    func outdated(_ p: Piece) {
        if p.old || !p.alive { return }
        p.old = true
        waiting.append(p)
        phone.wake()
    }

    func wake() { phone.wake() }
    func then(_ f: @escaping () -> Void) { afterwards.append(f) }

    /// Brings all in line with what has changed. False: nothing was left to do.
    private func update() -> Bool {
        pass += 1
        motion = Motion.of(animationNow())
        if root == nil {
            let r = RootPiece(look())
            r.above = nil
            root = r
            r.take(view, r.look)
        }
        let all = waiting
        waiting = []
        for p in all.sorted(by: { $0.depth < $1.depth }) where p.alive && p.old { p.renew() }
        if loose {
            loose = false
            root!.put(0, 0, w, h)
            for l in layers { l.put(0, 0, w, h) }
        }
        for l in lists where l.alive { l.settle() }
        let f = afterwards
        afterwards = []
        for g in f { g() }
        return !waiting.isEmpty || loose || !afterwards.isEmpty
    }

    func frame(_ p: Paper) {
        Beat.now = seconds()
        Beat.busy = false
        if w <= 0 { return }
        rest()
        for l in lists { l.roller1.step() }
        for _ in 0..<8 { if !update() { break } }
        paintAll(p)
        let gone = layers.filter { $0.gone }
        for l in gone { l.end() }
        if !gone.isEmpty { layers = layers.filter { $0.alive } }
        lists = lists.filter { $0.alive }
        if Beat.busy || !waiting.isEmpty || loose { phone.wake() }
    }

    private func paintAll(_ p: Paper) {
        // What a page over the whole window hides need not be drawn.
        let from = layers.lastIndex { $0.hides } ?? -1
        if from < 0 { root?.draw(p) }
        for (i, l) in layers.enumerated() where i >= from { l.draw(p) }
    }

    /// Paints what lies behind a piece into its points. False: it is being looked through itself.
    func behind(_ g: Piece, _ px: Pixels, _ scale: Double, _ edge: Double, _ p: Paper) -> Bool {
        if stopAt != nil { return false }
        px.wipe()
        let q = phone.paint(px, scale, edge - p.x, edge - p.y)
        stopAt = g
        halted = false
        paintAll(q)
        stopAt = nil
        halted = false
        phone.dry(px)
        return true
    }

    func hit(_ x: Double, _ y: Double, _ t: Touching) {
        var i = layers.count - 1
        while i >= 0 {
            let l = layers[i]
            if !l.leaving {
                _ = l.hit(x, y, t)
                return
            }
            i -= 1
        }
        _ = root?.hit(x, y, t)
    }

    func show(_ l: LayerPiece) {
        layers.append(l)
        l.loosen()
        phone.wake()
    }

    func menu(_ from: Piece, _ items: Seat?, _ look: Look, _ lifts: Bool) {
        quiet()
        let m = MenuLayer(look, from, lifts)
        show(m)
        m.fill(items)
    }

    func quiet() {
        field?.lose()
        field = nil
    }

    /// The button or the swipe of the phone which goes back. False: there is nothing to go back to.
    func back() -> Bool {
        Beat.now = seconds()
        phone.wake()
        if field != nil {
            quiet()
            return true
        }
        if let l = layers.last(where: { !$0.leaving }) {
            if l.back() { return true }
            l.dismiss()
            return true
        }
        return root?.pop() ?? false
    }

    /// The page follows a finger which is about to go back.
    func lean(_ part: Double) {
        Beat.now = seconds()
        if let l = layers.last(where: { !$0.leaving }) {
            if !l.lean(part) { l.pull.set(part * 90) }
        } else { _ = root?.lean(part) }
        phone.wake()
    }

    var isDark: Bool { layers.last { !$0.leaving && $0.covers }?.isDark ?? (scheme == nil ? dark : scheme == "dark") }

    func elements() -> [Told] {
        let t = Telling()
        if let l = layers.last(where: { !$0.leaving }) { l.tell(t, 0, 0) } else { root?.tell(t, 0, 0) }
        return t.all.filter { $0.y + $0.h > 0 && $0.y < h && !$0.label.isEmpty }
    }
}

/// The interface itself lies in here.
final class RootPiece: Piece {
    private var view: View?

    override func take(_ v: View, _ l: Look) {
        view = v
        super.take(v, l)
    }

    override func read() { hold(view, look) }
    override func arrange() {
        let s = screen
        for k in kids { if k.whole { k.put(0, 0, w, h) } else { k.put(0, s.top, w, h - s.top - s.bottom) } }
    }
}

/// The body of a view. Its state lives as long as this piece.
final class BodyPiece: Piece {
    private var view: View?
    private let keeper = Keeper()

    override func take(_ v: View, _ l: Look) {
        view = v
        super.take(v, l)
    }

    override func read() {
        let l = look
        let s = Slots(keeper.read(view!, l.objects) { l.value($0) })
        // A view made of several views lays them out as the stack does in which it stands.
        fit(s.all.count < 2 ? s.all : [Slot("pack", Node.one(l.stack.isEmpty ? "Pack" : l.stack, s), 0)], l)
    }

    override func arrange() {
        for k in kids {
            k.size(w, h)
            k.put((w - k.sw) / 2, (h - k.sh) / 2, k.sw, k.sh)
        }
    }
}

/// `.animation(…, value:)`
final class MovesPiece: Wrap {
    private var value: Any?
    private var known = false

    override func read() {
        let v = node.any(1)
        var l = look
        if known && !same(v, value) {
            l = l.copy()
            l.moves = Motion.of(node.node(0))
            l.movesAt = screen.pass
        }
        value = v
        known = true
        hold(node.of, l)
    }
}

/// `.onAppear`, `.onDisappear`, `.onChange`, `.task`
final class EventPiece: Wrap {
    private var value: Any?
    private var known = false
    private var job: Task?

    override func read() {
        super.read()
        if node.kind == "onChange" {
            let v = node.any(0)
            if known && !same(v, value) {
                let before = value
                let f = node.hears(1)
                screen.then { f?(before, v) }
            }
            value = v
        } else if !known {
            if node.kind == "onAppearperform" {
                let f = node.act(0)
                screen.then { f?() }
            } else if node.kind == "task" { job = swift2javaJob(node) }
        }
        known = true
    }

    private var away = false
    override func seen(_ on: Bool) {
        super.seen(on)
        if away != on { return }
        away = !on
        if node.kind == (on ? "onAppearperform" : "onDisappearperform") {
            let f = node.act(0)
            screen.then { f?() }
        }
    }

    override func left() {
        if node.kind == "onDisappearperform" && !away { node.act(0)?() }
        job?.cancel()
    }
}
func swift2javaJob(_ n: Node) -> Task { job(n) }

/// ScrollViewReader
final class ReaderPiece: Piece {
    private var calm = false

    override func read() {
        let s = Slots()
        for i in node.with(proxy { id, anchor in self.go(plainText(id), anchor) }) { s.add(i.view, plainText(i.key), 0) }
        fit([Slot("pack", Node.one("Pack", s), 0)], look)
    }

    private func go(_ id: String, _ anchor: String?) {
        let m = animationNow() == nil && !calm ? nil : Motion.of(animationNow()) ?? Motion("spring", 0.7, 1)
        calm = true
        screen.then { self.find(self, id, anchor, m) }
    }

    private func find(_ p: Piece, _ id: String, _ anchor: String?, _ m: Motion?) {
        if let l = p as? ListPiece { l.show(id, anchor, m) } else if let s = p as? ScrollPiece { s.show(id, anchor, m) } else { for k in p.kids { find(k, id, anchor, m) } }
    }
}

/// TimelineView: made anew with every picture.
final class TimePiece: Piece {
    private var last = 0.0

    override func read() {
        last = Beat.now
        let s = Slots()
        for i in node.with(moment(Beat.now)) { s.add(i.view, plainText(i.key), 0) }
        fit([Slot("pack", Node.one("Pack", s), 0)], look)
    }

    override func paint(_ p: Paper) {
        let plan = node.node(1)
        if !(plan?.flag(1) ?? false) && !p.small {
            let rest = (plan?.number(0) ?? 0) - (Beat.now - last)
            if rest <= 0.004 { screen.outdated(self) } else { phone.nap(rest) }
        }
        paintKids(p)
    }
}
