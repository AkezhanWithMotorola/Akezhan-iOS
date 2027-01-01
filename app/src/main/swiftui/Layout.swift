import SwiftUI

// How stacks, frames and paddings share the room. The rules are those of OpenSwiftUI (Layout/Stack/StackLayout.swift, FrameLayout.swift, PaddingLayout.swift,
// AspectRatioLayout.swift, MIT): the least flexible view chooses first, the others share what is left.

final class StackPiece: Piece {
    private let upright: Bool
    private var gap = 8.0
    private var align = "center"
    private var major = Reals(0)
    private var minor = Reals(0)
    private var total = 0.0

    init(_ look: Look, _ upright: Bool) {
        self.upright = upright
        super.init(look)
    }

    override func read() {
        if node.kind == "Column" { fit(node.views(0), look) } else if node.kind == "Pack2" {
            gap = 0
            fit((node.any(0) as! Slots).all, look)
        } else if node.kind == "RunV" || node.kind == "RunH" {
            align = look.side
            gap = look.gap
            fit((node.any(0) as! Slots).all, look)
        } else {
            align = node.text(0) ?? "center"
            gap = node.number(1) ?? 8
            fit(node.views(2), look.within(upright ? "RunV" : "RunH", align, gap))
        }
        for k in kids {
            if let s = k as? SpacerPiece { s.upright = upright }
            if let d = k as? LinePiece { d.upright = !upright }
        }
        major = Reals(kids.count)
        minor = Reals(kids.count)
    }

    private func distance(_ i: Int) -> Double {
        if i == 0 || (node.kind != "Pack2" && node.number(1) == nil && (kids[i] is SpacerPiece || kids[i - 1] is SpacerPiece)) { return 0 }
        return gap
    }

    private func ask(_ i: Int, _ along: Double, _ cross: Double) -> Double {
        let k = kids[i]
        k.size(upright ? cross : along, upright ? along : cross)
        return upright ? k.sh : k.sw
    }

    private func settle(_ i: Int, _ along: Double, _ cross: Double) {
        major[i] = ask(i, along, cross)
        minor[i] = upright ? kids[i].sw : kids[i].sh
    }

    private func share(_ along: Double, _ cross: Double) {
        let n = kids.count
        var gaps = 0.0
        for i in 0..<n { gaps += distance(i) }
        if along.isNaN || along.isInfinite {
            for i in 0..<n { settle(i, along, cross) }
        } else {
            let least = Reals(n)
            let give = Reals(n)
            for i in 0..<n {
                least[i] = ask(i, 0, cross)
                let most = ask(i, Double.infinity, cross)
                give[i] = most.isInfinite ? 1e9 - least[i] : most - least[i]
            }
            var order: [Int] = []
            for i in 0..<n { order.append(i) }
            order.sort { a, b in
                if kids[a].priority != kids[b].priority { return kids[a].priority > kids[b].priority }
                return give[a] == give[b] ? a < b : give[a] < give[b]
            }
            var left = along - gaps
            for i in 0..<n { left -= least[i] }
            var at = 0
            while at < n {
                var end = at
                while end < n && kids[order[end]].priority == kids[order[at]].priority {
                    left += least[order[end]]
                    end += 1
                }
                for j in at..<end {
                    let i = order[j]
                    settle(i, max(0, left / Double(end - j)), cross)
                    left -= major[i]
                }
                at = end
            }
        }
        total = gaps
        for i in 0..<n { total += major[i] }
    }

    override func measure(_ ow: Double, _ oh: Double) {
        share(upright ? oh : ow, upright ? ow : oh)
        var wide = 0.0
        for i in 0..<kids.count { wide = max(wide, minor[i]) }
        if !upright && align == "firstTextBaseline" { wide = lineUp() + deepest() }
        sw = upright ? wide : total
        sh = upright ? total : wide
    }

    private func line(_ k: Piece, _ kw: Double, _ kh: Double) -> Double {
        k.put(k.x, k.y, kw, kh)
        return k.baseline()
    }
    private func lineUp() -> Double {
        var m = 0.0
        for i in 0..<kids.count { m = max(m, line(kids[i], major[i], minor[i])) }
        return m
    }
    private func deepest() -> Double {
        var m = 0.0
        for i in 0..<kids.count { m = max(m, minor[i] - line(kids[i], major[i], minor[i])) }
        return m
    }

    override func arrange() {
        share(upright ? h : w, upright ? w : h)
        var at = max(0, ((upright ? h : w) - total) / 2)
        let base = !upright && align == "firstTextBaseline" ? lineUp() : 0
        for i in 0..<kids.count {
            at += distance(i)
            if upright {
                kids[i].put((w - minor[i]) * across(align), at, minor[i], major[i])
            } else {
                let y = align == "firstTextBaseline" ? base - line(kids[i], major[i], minor[i]) : (h - minor[i]) * down(align)
                kids[i].put(at, y, major[i], minor[i])
            }
            at += major[i]
        }
    }
}

/// ZStack, and what lies upon each other without being asked to.
final class PilePiece: Piece {
    private var align = "center"

    override func read() {
        if node.kind == "Pack" {
            fit((node.any(0) as! Slots).all, look)
        } else {
            align = node.text(0) ?? "center"
            fit(node.views(1), look.within("", "", 0))
        }
    }

    override func arrange() {
        for k in kids {
            k.size(w, h)
            k.put((w - k.sw) * across(align), (h - k.sh) * down(align), k.sw, k.sh)
        }
    }
}

final class SpacerPiece: Piece {
    var upright: Bool?

    override var reads: Bool { false }
    override func measure(_ ow: Double, _ oh: Double) {
        let least = node.number(0) ?? 8
        sw = upright == true ? 0 : ow.isNaN ? least : max(least, ow)
        sh = upright == false ? 0 : oh.isNaN ? least : max(least, oh)
    }
}

final class LinePiece: Piece {
    var upright = false

    override var reads: Bool { false }
    override func measure(_ ow: Double, _ oh: Double) {
        sw = upright ? 0.5 : ow.isNaN ? 10 : ow
        sh = upright ? (oh.isNaN ? 10 : oh) : 0.5
    }
    override func paint(_ p: Paper) { p.box(0, 0, w, max(0.5, h), systemTone("separator", look).argb) }
}

final class PadPiece: Wrap {
    private var l = 0.0
    private var t = 0.0
    private var r = 0.0
    private var b = 0.0

    override func read() {
        let e = node.text(0) ?? "all"
        let v = node.number(1) ?? 16
        let all = e == "all"
        l = all || e == "horizontal" || e == "leading" ? v : 0
        r = all || e == "horizontal" || e == "trailing" ? v : 0
        t = all || e == "vertical" || e == "top" ? v : 0
        b = all || e == "vertical" || e == "bottom" ? v : 0
        super.read()
    }

    override func measure(_ ow: Double, _ oh: Double) {
        super.measure(ow.isNaN ? ow : max(0, ow - l - r), oh.isNaN ? oh : max(0, oh - t - b))
        sw += l + r
        sh += t + b
    }

    override func arrange() { for k in kids { k.put(l, t, max(0, w - l - r), max(0, h - t - b)) } }
}

final class FramePiece: Wrap {
    override func measure(_ ow: Double, _ oh: Double) {
        let fw = node.number(0)
        let fh = node.number(1)
        super.measure(fw ?? ow, fh ?? oh)
        sw = fw ?? sw
        sh = fh ?? sh
    }

    override func arrange() { center(self, node.text(2) ?? "center") }
}

private func center(_ p: Piece, _ align: String) {
    for k in p.kids {
        k.size(p.w, p.h)
        k.put((p.w - k.sw) * across(align), (p.h - k.sh) * down(align), k.sw, k.sh)
    }
}

final class FlexPiece: Wrap {
    private func clamp(_ v: Double, _ least: Double?, _ most: Double?) -> Double {
        v.isNaN ? v : min(max(v, least ?? -Double.infinity), most ?? Double.infinity)
    }

    private func side(_ offered: Double, _ least: Double?, _ most: Double?, _ given: Double, _ kid: Double) -> Double {
        if let a = least, let b = most { return min(max(offered.isNaN ? kid : offered, a), b) }
        if let a = least { return max(min(given.isNaN ? Double.infinity : given, kid), a) }
        if let b = most { return min(max(given.isNaN ? -Double.infinity : given, kid), b) }
        return kid
    }

    override func measure(_ ow: Double, _ oh: Double) {
        let a = node.number(0)
        let b = node.number(1)
        let c = node.number(2)
        let d = node.number(3)
        let gw = clamp(ow, a, b)
        let gh = clamp(oh, c, d)
        super.measure(gw, gh)
        sw = side(ow, a, b, gw, sw)
        sh = side(oh, c, d, gh, sh)
    }

    override func arrange() { center(self, node.text(4) ?? "center") }
}

final class RatioPiece: Wrap {
    override func measure(_ ow: Double, _ oh: Double) {
        super.measure(free, free)
        let ratio = node.number(0) ?? (sh > 0 ? sw / sh : 1)
        if ow.isNaN && oh.isNaN { return }
        let a = ow.isNaN ? oh * ratio : ow
        let b = oh.isNaN ? ow / ratio : oh
        let fill = node.text(1) == "fill"
        let byWidth = fill ? a / ratio >= b : a / ratio <= b
        sw = byWidth ? a : b * ratio
        sh = byWidth ? a / ratio : b
    }
}

final class FixedPiece: Wrap {
    override func measure(_ ow: Double, _ oh: Double) { super.measure(free, free) }
}

/// Grows to the edge of the screen where it touches the edge of what bars leave free.
final class EdgePiece: Wrap {
    override func arrange() {
        let s = screen
        let l = ax
        let t = ay
        let left = l < 1 ? l : 0
        let up = t <= s.top + 1 ? t : 0
        let right = l + w > s.w - 1 ? s.w - l - w : 0
        let low = t + h >= s.h - s.bottom - 1 ? s.h - t - h : 0
        for k in kids { k.put(-left, -up, w + left + right, h + up + low) }
    }
}

final class GridPiece: Piece {
    private var columns = 1
    private var wide = Reals(1)

    override func read() { fit(node.views(2), look) }

    private var gap: Double { node.number(1) ?? 8 }

    private func share(_ ow: Double) {
        let room = ow.isNaN || ow.isInfinite ? screen.w : ow
        var sizes: [Double] = []
        var taken = 0.0
        for c in node.nodes(0) {
            let s = c.node(0)!
            if s.kind == "fixed" {
                sizes.append(s.number(0)!)
                taken += s.number(0)!
            } else if s.kind == "adaptive" {
                let n = max(1, Int(floor((room + gap) / (s.number(0)! + gap))))
                for _ in 0..<n { sizes.append(-1) }
            } else { sizes.append(-1) }
        }
        let open = sizes.filter { $0 < 0 }.count
        let each = open == 0 ? 0 : max(0, (room - taken - gap * Double(sizes.count - 1)) / Double(open))
        columns = max(1, sizes.count)
        wide = Reals(columns)
        for i in 0..<sizes.count { wide[i] = sizes[i] < 0 ? each : sizes[i] }
    }

    private func go(_ put: Bool) -> Double {
        var y = 0.0
        var i = 0
        while i < kids.count {
            if i > 0 { y += gap }
            var tall = 0.0
            for c in 0..<columns where i + c < kids.count {
                kids[i + c].size(wide[c], free)
                tall = max(tall, kids[i + c].sh)
            }
            if put {
                var x = 0.0
                for c in 0..<columns where i + c < kids.count {
                    let k = kids[i + c]
                    k.size(wide[c], free)
                    k.put(x + (wide[c] - k.sw) / 2, y + (tall - k.sh) / 2, k.sw, k.sh)
                    x += wide[c] + gap
                }
            }
            y += tall
            i += columns
        }
        return y
    }

    override func measure(_ ow: Double, _ oh: Double) {
        share(ow)
        sh = go(false)
        sw = gap * Double(columns - 1)
        for i in 0..<columns { sw += wide[i] }
    }

    override func arrange() {
        share(w)
        _ = go(true)
    }
}

/// GeometryReader: its content is made when its size is known.
final class RoomPiece: Piece {
    private var forW = -1.0
    private var forH = -1.0

    override func read() {
        if forW < 0 { return }
        let s = Slots()
        for i in node.with(proxy(forW, forH)) { s.add(i.view, plainText(i.key), 0) }
        fit(s.all, look)
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? 10 : ow
        sh = oh.isNaN || oh.isInfinite ? 10 : oh
    }

    override func arrange() {
        if forW != w || forH != h {
            forW = w
            forH = h
            renew()
        }
        for k in kids {
            k.size(w, h)
            k.put(0, 0, k.sw, k.sh)
        }
    }
}
