import SwiftUI

/// Something which opens above the interface.
class LayerPiece: Piece {
    let open = Glide(0, 0.0015)
    var leaving = false
    var closed: (() -> Void)?
    let pull = Glide(0, 0.3)

    /// `.preferredColorScheme` of what is in it.
    var scheme: String?
    var isDark: Bool { scheme == nil ? look.dark : scheme == "dark" }

    var gone: Bool { leaving && open.now < 0.004 }
    var covers: Bool { false }
    /// Nothing below it can be seen now.
    var hides: Bool { false }
    override var wants: Bool { true }
    override var solid: Bool { true }

    func appear(_ m: Motion) { open.go(1, m) }

    func dismiss() {
        if leaving { return }
        leaving = true
        screen.quiet()
        open.go(0, Motion("spring", 0.38, 1))
        closed?()
        phone.wake()
    }

    /// Goes back within it. False: it is closed itself.
    func back() -> Bool { pop() }
    override func pop() -> Bool { kids.isEmpty ? false : kids[0].pop() }

    override func draw(_ p: Paper) {
        if screen.halted { return }
        paint(p)
    }
}

/// `.sheet` and `.fullScreenCover`
final class SheetLayer: LayerPiece {
    private var seat: Seat?
    private let full: Bool
    /// `.presentationDetents`: the heights at which it may rest, and at which of them it does.
    private var detents: [Node] = []
    private var stop = 0
    /// One which does not fill the page floats a little above its edges.
    private let rim = Glide(0, 0.05)
    var grip = true

    init(_ look: Look, _ full: Bool) {
        self.full = full
        super.init(look)
    }

    override var covers: Bool { full }
    override var hides: Bool { full && !leaving && open.now > 0.9995 && pull.now < 0.5 }

    func give(_ s: Seat?, _ from: Look) {
        seat = s
        let l = from.fresh()
        l.top = full ? screen.top : 14
        l.bottom = screen.bottom
        l.leave = { self.dismiss() }
        l.layer = self
        take(Node.plain("Layer"), l)
    }

    func stand(_ d: [Node]) {
        if d.count == detents.count && !d.indices.contains(where: { !same(d[$0], detents[$0]) }) { return }
        detents = d
        loosen()
    }

    override func read() { hold(seat, look) }

    private var most: Double { h - screen.top - 12 }
    private var heights: [Double] {
        if full { return [h] }
        if detents.isEmpty { return [most] }
        return detents.map { d in
            let v = d.number(0) ?? 1
            // A height is meant without the edge where the phone has its own buttons.
            return d.kind == "detentheight" ? min(most, v + max(0, screen.bottom - 20)) : v >= 1 ? most : (h - screen.top) * v
        }.sorted()
    }
    private var tall: Double {
        let a = heights
        return a[min(stop, a.count - 1)]
    }
    private var floats: Bool { !full && tall < most - 30 }
    private var low: Double { floats ? 8 + screen.keys : 0 }
    private var from: Double { full ? 0 : max(screen.top + 12, h - low - tall) }
    var grows: Bool { !full && stop < heights.count - 1 }

    override func arrange() {
        let f = from
        let under = floats ? max(12, screen.bottom - 8) : look.bottom
        let room = h - low - f
        rim.go(floats ? 8 : 0, open.now < 0.02 ? nil : Motion.gentle)
        for k in kids {
            if k.whole { k.put(0, f, w, room) } else if k.roller() != nil && !full {
                k.put(0, f + 20, w, room - 20)
            } else { k.put(0, f + look.top, w, room - look.top - under) }
        }
    }

    override func paint(_ p: Paper) {
        let o = open.now
        let f = from
        let shift = (1 - o) * (h - f) + pull.now
        let far = min(1, max(0, 1 - max(0, shift) / max(1, h - f)))
        if !(full && shift < 0.5) { p.box(0, 0, w, h, Tone(0, 0, 0, (full ? 0.5 : 0.32) * far).argb) }
        p.save()
        p.move(0, shift)
        let t = Trace()
        let side = rim.now
        let r = full ? min(44, max(0, shift) * 0.6) : 38
        let end = side > 0.05 ? h - side - screen.keys + max(0, -shift) : h + 60
        rounded(t, side, f, w - side * 2, end - f, r, 0.6)
        if r > 0.5 { p.clipTo(t) }
        let l = look.copy()
        l.dark = isDark
        p.box(0, f, w, h + 60, systemTone(full ? "ground" : isDark ? "card" : "groupedGround", l).argb)
        paintKids(p)
        if !full && grip {
            let g = Trace()
            rounded(g, w / 2 - 18, f + 6, 36, 5, 2.5, 0)
            p.fill(g, systemTone("tertiary", l).argb)
        }
        p.restore()
    }

    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { my > abs(mx) || grows && -my > abs(mx) }
    override func dragged(_ t: Touching) {
        let d = t.y - t.fromY
        if d >= 0 { pull.set(max(0, d - 8)) } else {
            let room = heights.last! - tall
            let up = min(0, d + 8)
            pull.set(-up <= room ? up : -room - (-up - room) * 0.2)
        }
    }
    override func dropped(_ t: Touching) {
        let at = pull.now
        let all = heights
        let ends = tall - at - t.vy * 0.14
        if at > 0 && ends < all[0] * (full || detents.isEmpty ? 0.72 : 0.6) && t.vy > -200 {
            pull.set(0)
            open.set(1 - at / max(1, h - from))
            leaving = true
            screen.quiet()
            open.throwTo(0, Motion("spring", 0.36, 1), -t.vy / max(1, h))
            closed?()
            return
        }
        var best = 0
        for i in 0..<all.count where abs(all[i] - ends) < abs(all[best] - ends) { best = i }
        if best != min(stop, all.count - 1) {
            let before = from
            stop = best
            phone.buzz("tick")
            loosen()
            pull.set(at + before - from)
        }
        pull.throwTo(0, Motion("spring", 0.36, 1), t.vy)
    }

    override func tap(_ px: Double, _ py: Double) { if !full && (py < from || py > h - low) { dismiss() } }
    override var taps: Bool { !full }
    override func tell(_ to: Telling, _ px: Double, _ py: Double) { for k in kids { k.tell(to, px + k.x, py + k.y) } }
}

/// `.confirmationDialog`: what can be done, in a card which comes from below.
final class ActionLayer: LayerPiece {
    private var what: Node = Node.plain("")

    func give(_ n: Node, _ from: Look) {
        what = n
        let l = from.fresh()
        l.after = { self.dismiss() }
        take(Node.plain("Layer"), l)
    }

    override func read() {
        let title = what.text(4) == "hidden" ? "" : what.text(0) ?? ""
        fit([Slot("card", ActionCard(title: title, text: what.any(3) == nil ? nil : given(what.views(3)), actions: Slots(what.views(2)).all) { self.dismiss() }, 0)], look)
    }

    override func arrange() {
        for k in kids {
            let wide = min(w - 16, 420)
            k.size(wide, free)
            k.put((w - wide) / 2, h - max(8, screen.bottom) - k.sh, wide, k.sh)
        }
    }

    override func paint(_ p: Paper) {
        let o = open.now
        guard let k = kids.first else { return }
        p.box(0, 0, w, h, Tone(0, 0, 0, 0.3 * max(0, min(1, o))).argb)
        p.save()
        p.move(0, (1 - o) * (h - k.y + 20) + max(0, pull.now))
        paintKids(p)
        p.restore()
    }

    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { my > abs(mx) }
    override func dragged(_ t: Touching) { pull.set(max(0, t.y - t.fromY - 8)) }
    override func dropped(_ t: Touching) { if pull.now > 70 && t.vy > -200 || t.vy > 700 { dismiss() } else { pull.throwTo(0, Motion("spring", 0.36, 1), t.vy) } }
    override var taps: Bool { true }
    override func tap(_ px: Double, _ py: Double) { if let k = kids.first, py < k.y { dismiss() } }
}

struct ActionCard: View {
    let title: String
    let text: View?
    let actions: [Slot]
    let leave: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            if !title.isEmpty || text != nil {
                VStack(spacing: 4) {
                    if !title.isEmpty { Text(title).font(.system(size: 15, weight: .semibold)) }
                    if let t = text { t.font(.system(size: 13)).foregroundStyle(.secondary) }
                }
                .multilineTextAlignment(.center)
                .padding(.horizontal, 14)
                .padding(.top, 6)
                .padding(.bottom, 8)
            }
            ForEach(0..<others.count) { i in others[i].view }
            if let c = cancels.first { c.view } else { Button(phone.word("cancel"), role: .cancel) { leave() } }
        }
        .buttonStyle(AlertButton())
        .padding(14)
        .glassEffect(.regular.tint(Color("card").opacity(0.84)), in: RoundedRectangle(cornerRadius: 38))
    }

    private func isCancel(_ s: Slot) -> Bool {
        guard let n = s.view as? Node, n.kind == "Button" else { return false }
        return n.text(1) == "cancel"
    }
    private var others: [Slot] { actions.filter { !isCancel($0) } }
    private var cancels: [Slot] { actions.filter { isCancel($0) } }
}

final class AlertLayer: LayerPiece {
    private var what: Node = Node.plain("")

    func give(_ n: Node, _ from: Look) {
        what = n
        let l = from.fresh()
        l.after = { self.dismiss() }
        take(Node.plain("Layer"), l)
    }

    override func read() {
        fit([Slot("card", AlertCard(title: what.text(0) ?? "", text: what.any(3) == nil ? nil : given(what.views(3)), actions: Slots(what.views(2)).all), 0)], look)
    }

    override func arrange() {
        for k in kids {
            let wide = min(w - 56, 320)
            k.size(wide, free)
            k.put((w - wide) / 2, (h - screen.keys - k.sh) / 2, wide, k.sh)
        }
    }

    override func paint(_ p: Paper) {
        let o = max(0, min(1, open.now))
        p.box(0, 0, w, h, Tone(0, 0, 0, 0.28 * o).argb)
        p.save()
        if o < 0.996 { p.layer(0, 0, w, h, o) }
        let z = leaving ? 1 : 1.16 - 0.16 * open.now
        p.move(w / 2, h / 2)
        p.zoom(z, z)
        p.move(-w / 2, -h / 2)
        paintKids(p)
        if o < 0.996 { p.restore() }
        p.restore()
    }
}

struct AlertCard: View {
    let title: String
    let text: View?
    let actions: [Slot]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title).font(.system(size: 17, weight: .semibold)).padding(.horizontal, 8)
            if let t = text { t.font(.system(size: 15)).foregroundStyle(.secondary).padding(.horizontal, 8).padding(.top, 8) }
            ForEach(0..<fields.count) { i in
                fields[i].view.font(.system(size: 16)).padding(.horizontal, 14).frame(height: 44).background(Color("fill"), in: Capsule()).padding(.top, 14)
            }
            buttons.buttonStyle(AlertButton()).padding(.top, 22)
        }
        .padding(16)
        .glassEffect(.regular.tint(Color("card").opacity(0.84)), in: RoundedRectangle(cornerRadius: 34))
    }

    private func isField(_ s: Slot) -> Bool { (s.view as? Node)?.kind == "TextField" }
    private var fields: [Slot] { actions.filter { isField($0) } }
    private var buttons: View {
        let all = actions.filter { !isField($0) }
        if all.count == 2 { return HStack(spacing: 8) { ForEach(0..<2) { i in all[i].view } } }
        return VStack(spacing: 8) { ForEach(0..<all.count) { i in all[i].view } }
    }
}

struct AlertButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 17, weight: .medium))
            .lineLimit(1)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(Color("fill").opacity(configuration.isPressed ? 1.6 : 1), in: Capsule())
    }
}

/// A menu of glass which grows out of what was touched.
final class MenuLayer: LayerPiece {
    private let from: Piece
    private let lifts: Bool
    private var items: View?
    private var seat: Seat?
    private var fx = 0.0
    private var fy = 0.0

    init(_ look: Look, _ from: Piece, _ lifts: Bool) {
        self.from = from
        self.lifts = lifts
        let l = look.fresh()
        super.init(l)
        // A menu within a menu: what is chosen closes both.
        let outer = look.after
        l.after = {
            self.dismiss()
            outer?()
        }
        l.nav = look.nav
        l.button = "menu"
        fx = from.ax
        fy = from.ay
        open.go(1, Motion("spring", 0.34, 0.82))
    }

    func fill(_ s: Seat?) {
        seat = s
        take(Node.plain("Layer"), look)
    }
    func fill(_ v: View) {
        items = v
        take(Node.plain("Layer"), look)
    }

    override func read() {
        let v: View = items ?? given(seat)
        fit([Slot("menu", MenuCard(items: v), 0)], look)
    }

    override func arrange() {
        for k in kids {
            k.size(260, h - screen.top - screen.bottom - 24)
            let mid = fx + from.w / 2
            let x = min(max(12, mid > w * 0.6 ? fx + from.w - k.sw : mid < w * 0.4 ? fx : mid - k.sw / 2), w - k.sw - 12)
            let under = fy + from.h + 8
            let fits1 = under + k.sh < h - screen.bottom - 12
            let y = fits1 ? under : max(screen.top + 12, fy - k.sh - 8)
            k.put(x, fits1 || fy - k.sh - 8 > screen.top + 12 ? y : max(screen.top + 12, h - screen.bottom - 12 - k.sh), k.sw, k.sh)
        }
    }

    override func paint(_ p: Paper) {
        let o = max(0, min(1, open.now))
        if lifts {
            p.box(0, 0, w, h, Tone(0, 0, 0, 0.3 * o).argb)
            p.save()
            p.move(fx + from.w / 2, fy + from.h / 2)
            p.zoom(1 + 0.03 * o, 1 + 0.03 * o)
            p.move(-from.w / 2, -from.h / 2)
            let t = Trace()
            rounded(t, -10, -8, from.w + 20, from.h + 16, 20, 0.6)
            p.fill(t, systemTone("raised", look).faded(o).argb)
            from.paint(p)
            p.restore()
        }
        guard let k = kids.first else { return }
        let cx = fx + from.w / 2
        let cy = k.y > fy ? k.y : k.y + k.h
        p.save()
        if o < 0.996 { p.layer(0, 0, w, h, min(1, o * 1.6)) }
        let z = 0.25 + 0.75 * open.now
        p.move(cx, cy)
        p.zoom(z, z)
        p.move(-cx, -cy)
        k.draw(p)
        if o < 0.996 { p.restore() }
        p.restore()
    }

    override var taps: Bool { true }
    override func tap(_ px: Double, _ py: Double) { dismiss() }
    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        super.tell(to, px, py)
        let t = Told(phone.word("cancel"), "button", self, px, py)
        t.act = { self.dismiss() }
        to.all.append(t)
    }
}

struct MenuCard: View {
    let items: View
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { items }
            .padding(.vertical, 8)
            .frame(width: 260)
            .glassEffect(.regular.tint(Color("raised").opacity(0.72)), in: RoundedRectangle(cornerRadius: 30))
    }
}

/// `.sheet`, `.fullScreenCover`, `.alert`, `.confirmationDialog`: watches whether it is wanted.
final class PresentPiece: Wrap {
    private var layer: LayerPiece?

    override var reads: Bool { true }

    override func read() {
        super.read()
        let asks = node.kind == "alert" || node.kind == "dialog"
        let i = asks ? 1 : 0
        let want = node.bools(i)!.wrappedValue
        if want {
            if let l = layer, !l.leaving { give(l) } else {
                let l: LayerPiece = node.kind == "alert" ? AlertLayer(look) : asks ? ActionLayer(look) : SheetLayer(look, node.kind == "cover")
                let b = node.bools(i)!
                l.closed = { b.wrappedValue = false }
                layer = l
                give(l)
                let s = screen
                s.then {
                    s.quiet()
                    s.show(l)
                    l.appear(l is AlertLayer ? Motion("spring", 0.36, 0.86) : Motion("spring", 0.46, 1))
                }
            }
        } else if let l = layer {
            if !l.leaving { l.dismiss() }
            layer = nil
        }
    }

    private func give(_ l: LayerPiece) {
        if let a = l as? AlertLayer { a.give(node, look) } else if let a = l as? ActionLayer { a.give(node, look) } else if let s = l as? SheetLayer { s.give(node.views(1), look) }
    }
}
