import SwiftUI

// What is done to points: blur, colour, and the bending of light at the edge of glass. A point is 0xAABBGGRR, its colours are multiplied by its alpha.

/// Three boxes one after the other come close to the bell curve.
func blur(_ p: Pixels, _ sigma: Double) {
    if sigma < 0.3 { return }
    let r = max(1, Int(sigma * 1.0 + 0.5))
    let w = p.width
    let h = p.height
    let t = Wholes(w * h)
    for _ in 0..<(sigma < 1 ? 2 : 3) {
        smear(p, t, w, h, r, true)
        smear(p, t, w, h, r, false)
    }
    p.changed()
}

/// One box along the rows or the columns. Within the numbers of one colour two share a word, which halves the work.
private func smear(_ p: Pixels, _ t: Wholes, _ w: Int, _ h: Int, _ r: Int, _ rows: Bool) {
    let n = rows ? w : h
    let m = rows ? h : w
    let step = rows ? 1 : w
    let next = rows ? w : 1
    let size = r + r + 1
    let part = (65536 + r) / size
    for j in 0..<m {
        let start = j * next
        var a = 0
        var b = 0
        var i = -r
        while i <= r {
            let c = p[start + min(max(i, 0), n - 1) * step]
            a += c & 0x00FF00FF
            b += (c >> 8) & 0x00FF00FF
            i += 1
        }
        i = 0
        while i < n {
            let a0 = min(255, ((a & 0xFFFF) * part + 32768) >> 16)
            let a1 = min(255, ((a >> 16) * part + 32768) >> 16)
            let b0 = min(255, ((b & 0xFFFF) * part + 32768) >> 16)
            let b1 = min(255, ((b >> 16) * part + 32768) >> 16)
            t[start + i * step] = a0 | (b0 << 8) | (a1 << 16) | (b1 << 24)
            let gone = p[start + max(i - r, 0) * step]
            let come = p[start + min(i + r + 1, n - 1) * step]
            a += (come & 0x00FF00FF) - (gone & 0x00FF00FF)
            b += ((come >> 8) & 0x00FF00FF) - ((gone >> 8) & 0x00FF00FF)
            i += 1
        }
    }
    let all = w * h
    var k = 0
    while k < all {
        p[k] = t[k]
        k += 1
    }
}

/// Every point becomes this colour, as strong as it was covered.
func dyeAll(_ p: Pixels, _ c: Tone) {
    let n = p.width * p.height
    var i = 0
    while i < n {
        let a = Double((p[i] >> 24) & 255) * c.a
        p[i] = (Int(a) << 24) | (Int(a * c.b) << 16) | (Int(a * c.g) << 8) | Int(a * c.r)
        i += 1
    }
    p.changed()
}

/// How colourful the points are, and how bright.
func saturate(_ p: Pixels, _ v: Double, _ more: Double) {
    let n = p.width * p.height
    let k = Int(v * 256)
    let add = Int(more * 255)
    var i = 0
    while i < n {
        let c = p[i]
        let a = (c >> 24) & 255
        let r = c & 255
        let g = (c >> 8) & 255
        let b = (c >> 16) & 255
        let grey = (r * 77 + g * 151 + b * 28) >> 8
        let m = add * a / 255
        let r2 = min(a, max(0, grey + ((r - grey) * k >> 8) + m))
        let g2 = min(a, max(0, grey + ((g - grey) * k >> 8) + m))
        let b2 = min(a, max(0, grey + ((b - grey) * k >> 8) + m))
        p[i] = (a << 24) | (b2 << 16) | (g2 << 8) | r2
        i += 1
    }
    p.changed()
}

/// Glass: shows what lies behind it, softened, more colourful and bent at its edge, where the glass is round.
final class GlassPiece: Wrap {
    private var back: Pixels?
    private var bent: Pixels?
    /// For every point of the glass: from where the light comes, and how bright the edge is there.
    private var map: Wholes?
    private var forW = -1.0
    private var forH = -1.0
    private var trace = Trace()
    private let scale = 0.34
    private let edge = 16.0

    private var shape: Node { node.node(1) ?? Node.plain("Capsule") }
    private var tinted: Tone? {
        guard let g = node.node(0), g.kind == "Glass+", let c = g.node(1) else { return nil }
        return tone(of: c, look)
    }

    override func paint(_ p: Paper) {
        let a = dw
        let b = dh
        if a < 2 || b < 2 { return }
        if forW != a || forH != b {
            forW = a
            forH = b
            trace = outline(shape, a, b)
            map = nil
        }
        let veil = tinted ?? (look.dark ? tone(hex: 0x1E1E20, 0.55) : tone(hex: 0xFFFFFF, 0.6))
        if p.small {
            p.fill(trace, veil.argb)
            paintKids(p)
            return
        }
        ground(p, a, b)
        p.fill(trace, veil.argb)
        // Light falls from above: the edge is bright there and once more below.
        p.save()
        p.clipTo(trace)
        p.stroke(trace, Tone(1, 1, 1, look.dark ? 0.16 : 0.75).argb, 1.6, 0, 1)
        p.restore()
        if !look.dark { p.stroke(trace, Tone(0, 0, 0, 0.07).argb, 0.5, 0, 1) }
        paintKids(p)
    }

    private func ground(_ p: Paper, _ a: Double, _ b: Double) {
        let pw = Int(ceil((a + edge * 2) * scale))
        let ph = Int(ceil((b + edge * 2) * scale))
        if back == nil || back!.width != pw || back!.height != ph {
            back = Pixels(pw, ph)
            bent = Pixels(pw, ph)
            map = nil
        }
        let px = back!
        let out = bent!
        if !screen.behind(self, px, scale, edge, p) { return }
        blur(px, 5 * scale)
        saturate(px, 1.5, look.dark ? 0 : 0.03)
        let m = map ?? bend(pw, ph, a, b)
        map = m
        let n = pw * ph
        var i = 0
        while i < n {
            out[i] = px[m[i]]
            i += 1
        }
        out.changed()
        p.save()
        p.clipTo(trace)
        p.pixels(out, -edge, -edge, Double(pw) / scale, Double(ph) / scale, 1)
        p.restore()
    }

    /// Near the edge the glass is round, so one sees there what lies further inside.
    private func bend(_ pw: Int, _ ph: Int, _ a: Double, _ b: Double) -> Wholes {
        let m = Wholes(pw * ph)
        let r = radius(shape, a, b)
        let rim = min(18, min(a, b) * 0.4)
        for y in 0..<ph {
            for x in 0..<pw {
                let u = (Double(x) + 0.5) / scale - edge - a / 2
                let v = (Double(y) + 0.5) / scale - edge - b / 2
                let qx = abs(u) - (a / 2 - r)
                let qy = abs(v) - (b / 2 - r)
                let ox = max(qx, 0)
                let oy = max(qy, 0)
                let far = hypot(ox, oy)
                let depth = -(far + min(max(qx, qy), 0) - r)
                var sx = x
                var sy = y
                if depth < rim {
                    let t = 1 - max(0, depth) / rim
                    let push = (1 - sqrt(max(0, 1 - t * t))) * rim * 1.5
                    var nx = far > 0.001 ? ox / far : qx > qy ? 1.0 : 0
                    var ny = far > 0.001 ? oy / far : qx > qy ? 0 : 1.0
                    if u < 0 { nx = -nx }
                    if v < 0 { ny = -ny }
                    sx = min(pw - 1, max(0, Int((u - nx * push + a / 2 + edge) * scale)))
                    sy = min(ph - 1, max(0, Int((v - ny * push + b / 2 + edge) * scale)))
                }
                m[y * pw + x] = sy * pw + sx
            }
        }
        return m
    }

    override var solid: Bool { true }
}

/// `.background(.regularMaterial)`: frosted, without the bent edge.
final class FrostPiece: Piece {
    private var back: Pixels?
    private var trace = Trace()
    private var forW = -1.0
    private var forH = -1.0

    override var reads: Bool { false }
    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN ? 10 : ow
        sh = oh.isNaN ? 10 : oh
    }

    override func paint(_ p: Paper) {
        let i = ink(of: node.node(0)!, look)
        if forW != w || forH != h {
            forW = w
            forH = h
            trace = outline(node.node(1), w, h)
        }
        if !p.small && w > 2 && h > 2 {
            let scale = 0.14
            let edge = 12.0
            let pw = Int(ceil((w + edge * 2) * scale))
            let ph = Int(ceil((h + edge * 2) * scale))
            if back == nil || back!.width != pw || back!.height != ph { back = Pixels(pw, ph) }
            let px = back!
            if screen.behind(self, px, scale, edge, p) {
                blur(px, 20 * scale)
                saturate(px, 1.7, 0)
                p.save()
                p.clipTo(trace)
                p.pixels(px, -edge, -edge, Double(pw) / scale, Double(ph) / scale, 1)
                p.restore()
            }
        }
        p.fill(trace, i.tone.argb)
    }
}
