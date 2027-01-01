import SwiftUI

/// The line around a shape which fills `w` by `h`.
func outline(_ shape: Node?, _ w: Double, _ h: Double) -> Trace {
    let t = Trace()
    guard let n = bare(shape) else {
        box(t, 0, 0, w, h)
        return t
    }
    switch n.kind {
    case "Circle":
        let d = min(w, h)
        oval(t, (w - d) / 2, (h - d) / 2, d, d)
    case "Ellipse": oval(t, 0, 0, w, h)
    case "Capsule": rounded(t, 0, 0, w, h, min(w, h) / 2, 0)
    case "RoundedRectangle": rounded(t, 0, 0, w, h, n.number(0) ?? 0, 0.6)
    default: box(t, 0, 0, w, h)
    }
    return t
}

/// The shape itself without what was asked of it.
func bare(_ n: Node?) -> Node? {
    var x = n
    while let m = x, let inner = m.of { x = inner as? Node }
    return x
}

func isShape(_ kind: String) -> Bool { kind == "Rectangle" || kind == "Circle" || kind == "Capsule" || kind == "Ellipse" || kind == "RoundedRectangle" }

func radius(_ shape: Node?, _ w: Double, _ h: Double) -> Double {
    guard let n = bare(shape) else { return 0 }
    switch n.kind {
    case "Circle", "Capsule", "Ellipse": return min(w, h) / 2
    case "RoundedRectangle": return min(n.number(0) ?? 0, min(w, h) / 2)
    default: return 0
    }
}

private func box(_ t: Trace, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
    t.move(x, y)
    t.line(x + w, y)
    t.line(x + w, y + h)
    t.line(x, y + h)
    t.close()
}

private func oval(_ t: Trace, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
    let a = w / 2
    let b = h / 2
    let k = 0.5522847498
    let mx = x + a
    let my = y + b
    t.move(mx, y)
    t.curve(mx + a * k, y, x + w, my - b * k, x + w, my)
    t.curve(x + w, my + b * k, mx + a * k, y + h, mx, y + h)
    t.curve(mx - a * k, y + h, x, my + b * k, x, my)
    t.curve(x, my - b * k, mx - a * k, y, mx, y)
    t.close()
}

/// A rectangle with round corners. `smooth` lets the straight line run into the arc bit by bit, so that there is no edge where the bend begins.
func rounded(_ t: Trace, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ radius: Double, _ smooth: Double) {
    let half = min(w, h) / 2
    let r = min(radius, half)
    if r <= 0.01 {
        box(t, x, y, w, h)
        return
    }
    let s = max(0, min(smooth, half / r - 1))
    let p = (1 + s) * r
    let beta = Double.pi / 4 * s
    let arc = Double.pi / 2 * (1 - s)
    let chord = sin(arc / 2) * r * sqrt(2)
    let c = r * tan(beta / 2) * cos(beta)
    let d = c * tan(beta)
    let b = (p - chord - c - d) / 3
    let a = 2 * b
    let k = 4.0 / 3 * tan(arc / 4) * r
    // The corner at the top right; the others are the same, turned.
    t.move(x + w - p, y)
    for q in 0..<4 {
        let turn = Corner(q, x, y, w, h)
        if s > 0 { turn.curve(t, p - a, 0, p - a - b, 0, p - a - b - c, d) }
        let sx = s > 0 ? p - a - b - c : p
        let sy = s > 0 ? d : 0
        turn.curve(t, sx - k * cos(beta), sy + k * sin(beta), sx - chord + k * sin(beta), sy + chord - k * cos(beta), sx - chord, sy + chord)
        if s > 0 { turn.curve(t, 0, p - a - b, 0, p - a, 0, p) }
        if q == 0 { t.line(x + w, y + h - p) } else if q == 1 { t.line(x + p, y + h) } else if q == 2 { t.line(x, y + p) }
    }
    t.close()
}

/// Turns the numbers of the top right corner to where they are needed: `u` is how far it is from the corner along the edge one comes on, `v` along the other.
private struct Corner {
    let q: Int
    let x: Double
    let y: Double
    let w: Double
    let h: Double

    init(_ q: Int, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
        self.q = q
        self.x = x
        self.y = y
        self.w = w
        self.h = h
    }

    private func px(_ u: Double, _ v: Double) -> Double { q == 0 ? x + w - u : q == 1 ? x + w - v : q == 2 ? x + u : x + v }
    private func py(_ u: Double, _ v: Double) -> Double { q == 0 ? y + v : q == 1 ? y + h - u : q == 2 ? y + h - v : y + u }

    func curve(_ t: Trace, _ au: Double, _ av: Double, _ bu: Double, _ bv: Double, _ u: Double, _ v: Double) {
        t.curve(px(au, av), py(au, av), px(bu, bv), py(bu, bv), px(u, v), py(u, v))
    }
}
