import SwiftUI

final class SymbolPiece: Piece {
    private var dye: Dye?
    private var name = ""

    override var reads: Bool { false }
    override func read() {
        name = node.text(0) ?? ""
        let d = dye ?? Dye(look.pen)
        d.go(look.pen, motion)
        dye = d
    }

    override func measure(_ ow: Double, _ oh: Double) {
        let side = look.size * 1.22 * look.icon
        sw = side
        sh = side
        if name.hasPrefix("chevron.right") || name.hasPrefix("chevron.left") && name == "chevron.left" { sw = side * 0.62 }
    }

    override func baseline() -> Double { h * 0.8 }
    override func paint(_ p: Paper) {
        let side = min(max(w, h), h)
        Symbol.named(name).draw(p, (w - side) / 2, (h - side) / 2, side, dye!.now.argb, 0.75 + Double(look.weight) / 1600)
    }
}

/// A picture which the phone has to fetch first.
final class PicturePiece: Piece {
    private var name = ""
    private var picture: Picture?
    private var side = 0.0
    private let there = Glide(0)

    override var reads: Bool { false }
    override func read() {
        let n = node.text(0) ?? ""
        if n != name {
            name = n
            picture = nil
            side = 0
            there.set(0)
        }
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? (oh.isNaN || oh.isInfinite ? 100 : oh) : ow
        sh = oh.isNaN || oh.isInfinite ? sw : oh
    }

    private func fetch() {
        let need = max(w, h)
        if name.isEmpty || need <= side { return }
        let first = side == 0
        side = need
        let asked = name
        let s = screen
        picture = phone.picture(name, need) {
            if self.alive && self.name == asked {
                self.picture = phone.picture(asked, need) {}
                self.there.go(1, Motion("easeOut", 0.25))
                self.loosen()
                s.wake()
            }
        } ?? picture
        if picture != nil && first { there.set(1) }
    }

    override func paint(_ p: Paper) {
        fetch()
        let a = there.now
        if a < 1 {
            let t = outline(nil, dw, dh)
            let i = Ink(kind: Ink.linear, look.dark ? [tone(hex: 0x3A3A3E), tone(hex: 0x2A2A2D)] : [tone(hex: 0xE6E6EB), tone(hex: 0xD3D3DA)])
            Pictures.paint(p, t, i, dw, dh)
            let s = min(dw, dh) * 0.46
            Symbol.named("music.note").draw(p, (dw - s) / 2, (dh - s) / 2, s, tone(hex: 0x8E8E93, 0.7).argb)
        }
        if let i = picture, i.width > 0, i.height > 0 {
            let z = max(dw / i.width, dh / i.height)
            let pw = i.width * z
            let ph = i.height * z
            p.save()
            p.clip(0, 0, dw, dh)
            p.picture(i, (dw - pw) / 2, (dh - ph) / 2, pw, ph, a)
            p.restore()
        }
    }
}

/// So that a piece, which has a `paint` of its own, can reach the other one.
struct Pictures {
    static func paint(_ p: Paper, _ t: Trace, _ i: Ink, _ w: Double, _ h: Double) { fillWith(p, t, i, w, h) }
}
func fillWith(_ p: Paper, _ t: Trace, _ i: Ink, _ w: Double, _ h: Double) { paint(p, t, i, w, h) }

/// A shape, a colour or a gradient: fills the room it is given.
final class ShapePiece: Piece {
    private var shape: Node?
    private var fill: Dye?
    private var line: Dye?
    private var pen = 0.0
    private var within = false
    private let from = Glide(0)
    private let to = Glide(1)
    private var trace = Trace()
    private var forW = -1.0
    private var forH = -1.0

    override var reads: Bool { false }

    override func read() {
        var filled: Ink?
        var drawn: Ink?
        var part = false
        var x: Node? = node
        shape = nil
        while let n = x {
            switch n.kind {
            case "fill": filled = ink(of: n.node(0)!, look)
            case "strokelineWidth", "strokeBorderlineWidth":
                drawn = ink(of: n.node(0)!, look)
                pen = n.number(1) ?? 1
                within = n.kind == "strokeBorderlineWidth"
            case "trimfromTo":
                part = true
                from.go(n.number(0)!, motion)
                to.go(n.number(1)!, motion)
            default:
                if isStyle(n.kind) { filled = ink(of: n, look) } else { shape = n }
            }
            x = n.of as? Node
        }
        if !part {
            from.set(0)
            to.set(1)
        }
        if filled == nil && drawn == nil { filled = look.pen }
        fill = turned(fill, filled)
        line = turned(line, drawn)
        forW = -1
    }

    private func turned(_ d: Dye?, _ i: Ink?) -> Dye? {
        guard let i = i else { return nil }
        guard let d = d else { return Dye(i) }
        d.go(i, motion)
        return d
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? (ow.isNaN ? 10 : ow) : ow
        sh = oh.isNaN ? 10 : oh
        if shape?.kind == "Circle" && !ow.isNaN && !oh.isNaN {
            sw = min(ow, oh)
            sh = sw
        }
    }

    override func paint(_ p: Paper) {
        let a = dw
        let b = dh
        if forW != a || forH != b {
            let cut = within ? pen / 2 : 0
            trace = outline(shape, max(0, a - cut * 2), max(0, b - cut * 2))
            forW = a
            forH = b
        }
        if let f = fill { fillWith(p, trace, f.ink, a, b) }
        if let l = line {
            if within {
                p.save()
                p.move(pen / 2, pen / 2)
            }
            p.stroke(trace, l.now.argb, pen, from.now, to.now)
            if within { p.restore() }
        }
    }
}

/// `.background` and `.overlay`: what lies behind or before a view and is as large as it.
final class BackPiece: Piece {
    override func read() {
        var all: [Slot] = [Slot("it", node.of!, 0)]
        let l = look
        switch node.kind {
        case "background":
            if let s = node.node(0) {
                let shape: Node = node.node(1) ?? Node.plain("Rectangle")
                let frost = s.kind == "Color" && ["thin", "regular", "thick"].contains(s.text(0) ?? "")
                let v: View = frost ? Node.two("Frost", s, shape) : Node.upon(shape, "fill", s)
                all.insert(Slot("back", v, 0), at: 0)
            }
        case "backgroundView": all.insert(Slot("back", Node.one("Pack", Slots(node.views(0))), 0), at: 0)
        default: all.append(Slot("back", Node.two("Lay", node.text(0) ?? "center", Slots(node.views(1))), 0))
        }
        fit(all, l)
    }

    private var it: Piece? { kids.first { $0.key == "it" } }

    override func measure(_ ow: Double, _ oh: Double) {
        guard let k = it else {
            sw = 0
            sh = 0
            return
        }
        k.size(ow, oh)
        sw = k.sw
        sh = k.sh
    }

    /// Pages reach under the bars of the phone; what is laid on them keeps clear of those.
    override var whole: Bool { it?.whole ?? false }
    override func arrange() {
        for k in kids { if whole && k.key == "back" && node.kind == "overlay" { k.put(0, look.top, w, h - look.top - look.bottom) } else { k.put(0, 0, w, h) } }
    }

    override func baseline() -> Double { it?.baseline() ?? h }
    override func roller() -> Roller? { it?.roller() }
}

/// What an overlay lays on a view, at its place.
final class LayPiece: Piece {
    override func read() { hold1() }
    private func hold1() { fit([Slot("pack", Node.one("Pack", node.any(1)), 0)], look) }
    override func arrange() {
        let a = node.text(0) ?? "center"
        for k in kids {
            k.size(w, h)
            k.put((w - k.sw) * across(a), (h - k.sh) * down(a), k.sw, k.sh)
        }
    }
}

final class ClipPiece: Wrap {
    private var trace: Trace?
    private var forW = -1.0
    private var forH = -1.0

    override func read() {
        forW = -1
        super.read()
    }

    override func paint(_ p: Paper) {
        let a = dw
        let b = dh
        if trace == nil || forW != a || forH != b {
            trace = outline(node.node(0), a, b)
            forW = a
            forH = b
        }
        p.save()
        if bare(node.node(0))?.kind == "Rectangle" { p.clip(0, 0, a, b) } else { p.clipTo(trace!) }
        paintKids(p)
        p.restore()
    }
}

final class FadePiece: Wrap {
    private let alpha = Glide(-1)

    override func read() {
        let v = node.kind == "hidden" ? 0 : max(0, min(1, node.number(0) ?? 1))
        if alpha.goal < 0 { alpha.set(v) } else { alpha.go(v, motion) }
        super.read()
    }

    override func paint(_ p: Paper) {
        let a = max(0, min(1, alpha.now))
        if a <= 0.004 { return }
        if a < 0.996 { p.layer(-60, -60, w + 120, h + 120, a) }
        paintKids(p)
        if a < 0.996 { p.restore() }
    }

    override func hit(_ px: Double, _ py: Double, _ to: Touching) -> Bool { alpha.goal > 0 && super.hit(px, py, to) }
    override func tell(_ to: Telling, _ px: Double, _ py: Double) { if alpha.goal > 0 { super.tell(to, px, py) } }
}

/// `.offset`, `.scaleEffect`, `.rotationEffect`: moves what is drawn, not the place it takes.
final class TurnPiece: Wrap {
    private let a = Glide(0, 0.05)
    private let b = Glide(0, 0.05)
    private let zoom = Glide(1, 0.0005)
    private var known = false

    override func read() {
        let m = known ? motion : nil
        switch node.kind {
        case "offset":
            a.go(node.number(0) ?? 0, m)
            b.go(node.number(1) ?? 0, m)
        case "scaleEffect": zoom.go(node.number(0) ?? 1, m)
        default: a.go(node.node(0)?.number(0) ?? 0, m)
        }
        known = true
        super.read()
    }

    override func paint(_ p: Paper) {
        p.save()
        if node.kind == "offset" { p.move(a.now, b.now) } else {
            let from = node.text(1) ?? "center"
            let x = w * across(from)
            let y = h * down(from)
            p.move(x, y)
            if node.kind == "scaleEffect" { p.zoom(zoom.now, zoom.now) } else { p.turn(a.now) }
            p.move(-x, -y)
        }
        paintKids(p)
        p.restore()
    }

    override func hit(_ px: Double, _ py: Double, _ to: Touching) -> Bool {
        node.kind == "offset" ? super.hit(px - a.now, py - b.now, to) : super.hit(px, py, to)
    }
}

/// `.shadow`: what the view covers, blurred and shifted. It is kept until the view changes.
final class ShadowPiece: Wrap {
    private var pixels: Pixels?
    private var stamp = -1.0

    override func read() {
        stamp = -1
        super.read()
    }

    override func arrange() {
        stamp = -1
        super.arrange()
    }

    override func paint(_ p: Paper) {
        let radius = node.number(1) ?? 0
        let colour = tone(of: node.node(0), look)
        if !p.small && radius > 0 && colour.a > 0 && w > 0 && h > 0 {
            let edge = radius * 1.6
            let scale = min(1, 2.6 / radius)
            if stamp != w * 10000 + h {
                stamp = w * 10000 + h
                let px = Pixels(Int(ceil((w + edge * 2) * scale)), Int(ceil((h + edge * 2) * scale)))
                let q = phone.paint(px, scale, edge, edge)
                q.box(0, 0, 0, 0, 0)
                paintKids(q)
                phone.dry(px)
                blur(px, radius * scale * 0.5)
                dyeAll(px, colour)
                pixels = px
            }
            if let px = pixels { p.pixels(px, -edge + (node.number(2) ?? 0), -edge + (node.number(3) ?? 0), Double(px.width) / scale, Double(px.height) / scale, 1) }
        }
        paintKids(p)
    }
}

/// `.blur`, `.saturation`, `.brightness`: the view is painted small, and its points are worked on.
final class FilterPiece: Wrap {
    private let much = Glide(-1, 0.01)
    private var pixels: Pixels?

    override func read() {
        let v = node.number(0) ?? 0
        if much.goal == -1 { much.set(v) } else { much.go(v, motion) }
        super.read()
    }

    override func paint(_ p: Paper) {
        let v = much.now
        let blurs = node.kind == "blurradius"
        if blurs && v < 0.3 || !blurs && abs(v - (node.kind == "saturation" ? 1 : 0)) < 0.01 || p.small && blurs && v < 3 {
            paintKids(p)
            return
        }
        // One blur feeds the filters around it, so they work on the same few points.
        let r = blurs ? v : softness()
        let scale = r > 0 ? min(1, max(0.04, 2.4 / r)) : 0.5
        let edge = blurs ? min(v * 1.5, 60) : 0
        let pw = max(1, Int(ceil((w + edge * 2) * scale)))
        let ph = max(1, Int(ceil((h + edge * 2) * scale)))
        var px: Pixels
        if let o = pixels, o.width == pw, o.height == ph {
            px = o
            px.wipe()
        } else {
            px = Pixels(pw, ph)
            pixels = px
        }
        let q = phone.paint(px, scale, edge, edge)
        paintKids(q)
        phone.dry(px)
        if blurs { blur(px, v * scale) } else if node.kind == "saturation" { saturate(px, v, 0) } else { saturate(px, 1, v) }
        px.changed()
        p.pixels(px, -edge, -edge, Double(pw) / scale, Double(ph) / scale, 1)
    }

    private func softness() -> Double {
        var k = inner
        while let x = k as? FilterPiece {
            if x.node.kind == "blurradius" { return x.much.now }
            k = x.inner
        }
        return 0
    }
}
