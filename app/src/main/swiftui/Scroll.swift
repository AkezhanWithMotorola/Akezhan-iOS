import SwiftUI

/// Where a list stands, and how it rolls on when the finger lets go.
final class Roller {
    var top = 0.0
    var bottom = 0.0
    var view = 0.0
    var content = 0.0
    private(set) var at = 0.0
    private var raw = 0.0
    /// 0 rests, 1 follows the finger, 2 rolls, 3 goes to a place.
    private(set) var mode = 0
    private let glide = Glide(0, 0.3)
    private var began = 0.0
    private var start = 0.0
    private var speed = 0.0
    private var barUntil = 0.0

    static let brake = 2.002

    /// Room above the first row while a list is made anew.
    var extra = 0.0
    var base: Double { -top }
    var least: Double { -top - extra }
    var most: Double { max(-top, content + bottom - view) }

    /// What the list holds or how much of it is covered has changed.
    func fit(_ top: Double, _ bottom: Double, _ view: Double, _ content: Double) {
        let atTop = at <= least + 0.5
        self.top = top
        self.bottom = bottom
        self.view = view
        self.content = content
        if atTop && mode == 0 { at = least }
        if mode == 0 { at = min(max(at, least), most) }
    }

    /// Rows above have turned out to be taller than was thought: nothing on the screen may move.
    func shift(_ by: Double) {
        at += by
        raw += by
        start += by
        if mode == 3 { glide.throwTo(glide.goal + by, nil, 0) }
        if mode == 3 { mode = 0 }
    }

    func stop() -> Bool {
        let rolled = mode == 2
        if mode != 0 { mode = 0 }
        raw = at
        return rolled
    }

    func settle() {
        if mode == 0 && (at < least - 0.5 || at > most + 0.5) { spring(0) }
    }

    func begin() {
        mode = 1
        raw = at
    }

    func move(_ by: Double) {
        raw -= by
        at = raw < least ? least - rubber(least - raw) : raw > most ? most + rubber(raw - most) : raw
    }

    private func rubber(_ far: Double) -> Double { (1 - 1 / (far * 0.55 / max(1, view) + 1)) * max(1, view) }

    func fling(_ v: Double) {
        if at < least || at > most {
            spring(-v)
            return
        }
        if abs(v) < 40 {
            mode = 0
            return
        }
        mode = 2
        speed = -max(-7000, min(7000, v))
        start = at
        began = Beat.now
    }

    private func spring(_ v: Double) {
        mode = 3
        glide.set(at)
        glide.throwTo(at < least ? least : at > most ? most : v < 0 ? least : most, Motion("spring", 0.45, 1), v)
    }

    func go(_ to: Double, _ m: Motion?) {
        let goal = min(max(to, least), most)
        if let m = m {
            glide.set(at)
            glide.throwTo(goal, m, 0)
            mode = 3
        } else {
            at = goal
            mode = 0
        }
    }

    func step() {
        if mode == 2 {
            let t = Beat.now - began
            let e = exp(-Roller.brake * t)
            at = start + speed / Roller.brake * (1 - e)
            let v = speed * e
            if at < least || at > most {
                at = at < least ? least : most
                mode = 3
                glide.set(at)
                glide.throwTo(at, Motion("spring", 0.45, 1), v)
            } else if abs(v) < 6 { mode = 0 }
        } else if mode == 3 {
            at = glide.now
            if !glide.moves { mode = 0 }
        }
        if mode != 0 {
            barUntil = Beat.now + 0.9
            Beat.busy = true
        }
    }

    /// The thin bar at the side, while it moves.
    func bar(_ p: Paper, _ look: Look, _ w: Double) {
        let left = barUntil - Beat.now
        if left <= 0 || most <= least { return }
        Beat.busy = true
        let room = view - top - bottom - 6
        let long = max(36, room * room / max(room, content))
        let y = top + 3 + (room - long) * max(0, min(1, (at - least) / (most - least)))
        let t = Trace()
        rounded(t, w - 5.5, y, 3, long, 1.5, 0)
        p.fill(t, (look.dark ? Tone.white : Tone.black).faded(0.35 * min(1, left / 0.3)).argb)
    }
}

/// Pull to refresh: the petals come one after the other while the list is pulled, and turn until the work is done.
final class Refresher {
    private let roller: Roller
    private(set) var works = false
    private var ready = true

    init(_ r: Roller) { roller = r }

    func paint(_ p: Paper, _ look: Look, _ w: Double) {
        guard let what = look.refresh else { return }
        let pulled = roller.base - roller.at
        if pulled <= 1 && !works { ready = true }
        if roller.mode == 1 && pulled > 86 && !works && ready { begin(what) }
        if pulled <= 4 { return }
        let top = look.page != nil && look.page!.roll === roller ? look.page!.barEnds : 0
        let part = works ? 1 : min(1, max(0, (pulled - 18) / 68))
        let side = 28.0
        let turn = Int(Beat.now / 0.1) % 8
        p.save()
        p.move(w / 2, top + min(pulled, 60) / 2)
        for i in 0..<8 {
            let come = works ? 1 : min(1, max(0, part * 8 - Double(i)))
            if come <= 0 { continue }
            let light = works ? 0.18 + 0.5 * Double((i + 8 - turn) % 8) / 7 : 0.55 * come
            p.save()
            p.turn(Double(i) * 45)
            let t = Trace()
            rounded(t, -side * 0.055, -side * 0.48, side * 0.11, side * 0.3, side * 0.055, 0)
            p.fill(t, systemTone("primary", look).faded(light * min(1, pulled / 30)).argb)
            p.restore()
        }
        p.restore()
        if works { Beat.busy = true }
    }

    private func begin(_ what: Node) {
        works = true
        ready = false
        roller.extra = 58
        phone.buzz("snap")
        let done: () -> Void = {
            phone.later {
                self.works = false
                self.roller.extra = 0
                self.roller.settle()
                phone.wake()
            }
        }
        let act = what.act(0)
        _ = Task {
            act?()
            done()
        }
    }
}

/// A sheet which can still grow takes the finger before what is in it rolls.
func sheetGrows(_ my: Double, _ t: Touching) -> Bool {
    if my > 0 { return false }
    for p in t.chain { if let s = p as? SheetLayer { return s.grows } }
    return false
}

final class ScrollPiece: Piece {
    let rolling = Roller()
    private var pulls: Refresher!
    private var flat = false

    override func read() {
        flat = node.text(0) == "horizontal"
        if pulls == nil { pulls = Refresher(rolling) }
        var l = look
        if l.refresh != nil {
            l = l.copy()
            l.refresh = nil
        }
        fit([Slot("pack", Node.one("Column", node.views(1)), 0)], l)
    }

    override var rolls: Roller? { rolling }
    override func roller() -> Roller? { flat ? nil : rolling }
    override var scrolledX: Double { flat ? rolling.at : 0 }
    override var scrolledY: Double { flat ? 0 : rolling.at }

    override func measure(_ ow: Double, _ oh: Double) {
        for k in kids {
            if flat {
                k.size(free, oh)
                sw = ow.isNaN || ow.isInfinite ? k.sw : ow
                sh = k.sh
            } else {
                k.size(ow, free)
                sw = ow.isNaN || ow.isInfinite ? k.sw : ow
                sh = oh.isNaN || oh.isInfinite ? k.sh : oh
            }
        }
    }

    override func arrange() {
        for k in kids {
            if flat {
                k.size(free, h)
                k.put(0, (h - k.sh) / 2, k.sw, k.sh)
                rolling.fit(0, 0, w, k.sw)
            } else {
                k.size(w, free)
                k.put((w - k.sw) / 2, 0, k.sw, k.sh)
                rolling.fit(rolling.top, rolling.bottom, h, k.sh)
            }
        }
    }

    override func paint(_ p: Paper) {
        if !p.small { rolling.step() }
        p.save()
        if flat { p.clip(-0.5, -60, w + 1, h + 120) } else { p.clip(0, 0, w, h) }
        p.move(flat ? -rolling.at : 0, flat ? 0 : -rolling.at)
        paintKids(p)
        p.restore()
        if !flat && !p.small { pulls.paint(p, look, w) }
        if !flat && !p.small && node.flag(2) { rolling.bar(p, look, w) }
    }

    override var wants: Bool { true }
    override func inside(_ px: Double, _ py: Double) -> Bool { px >= 0 && py >= 0 && px <= w && py <= h }
    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool { super.hitKids(px + scrolledX, py + scrolledY, to) }

    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool {
        if flat { return abs(mx) > abs(my) && rolling.most > rolling.least }
        if abs(my) <= abs(mx) || (look.stiff && rolling.most <= rolling.least + 0.5) || sheetGrows(my, t) { return false }
        return !(my > 0 && rolling.at <= rolling.least + 0.5 && t.chain.contains { $0 is LayerPiece })
    }
    private var lastX = 0.0
    private var lastY = 0.0
    override func dragBegan(_ t: Touching) {
        rolling.begin()
        lastX = t.x
        lastY = t.y
    }
    override func dragged(_ t: Touching) {
        rolling.move(flat ? t.x - lastX : t.y - lastY)
        lastX = t.x
        lastY = t.y
    }
    override func dropped(_ t: Touching) { rolling.fling(flat ? t.vx : t.vy) }

    func show(_ id: String, _ anchor: String?, _ m: Motion?) {
        guard let p = named(self, id) else { return }
        let a = down(anchor ?? "center")
        rolling.go(p.ay + scrolledY - ay - (h - p.h) * a, m)
    }
    private func named(_ p: Piece, _ id: String) -> Piece? {
        for k in p.kids {
            if k.key == "#" + id || k.key.hasSuffix("." + id) { return k }
            if let x = named(k, id) { return x }
        }
        return nil
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { super.tell(to, px - scrolledX, py - scrolledY) }
}

/// A row of a list which may not be on the screen yet.
final class Row {
    let key: String
    /// 0 the title of a section, 1 a row, 2 what stands below a section.
    let kind: Int
    let slot: Slot?
    let text: String?
    let seat: Seat?
    var first = false
    var last = false
    var tall = 56.0
    var known = false
    var y = 0.0
    var there = true
    var piece: RowPiece?

    init(_ key: String, _ kind: Int, _ slot: Slot?, _ text: String?, _ seat: Seat?) {
        self.key = key
        self.kind = kind
        self.slot = slot
        self.text = text
        self.seat = seat
        if kind != 1 { tall = 38 }
    }
}

final class ListPiece: Piece {
    let roller1 = Roller()
    private var pulls: Refresher!
    private var rows: [Row] = []
    private var ends = 0.0
    private var flows = false

    override var rolls: Roller? { roller1 }
    override func roller() -> Roller? { roller1 }
    override var scrolledY: Double { roller1.at }
    var plain: Bool { look.list == "plain" || look.list == "inset" }

    override func read() {
        if pulls == nil { pulls = Refresher(roller1) }
        if !screen.lists.contains(where: { $0 === self }) { screen.lists.append(self) }
        var before: [String: Row] = [:]
        for r in rows { before[r.key] = r }
        var now: [Row] = []
        var loose: [Slot] = []
        var n = 0
        for s in Slots(node.view(0)).all {
            var core = s.view as? Node
            while let c = core, let d = c.of { core = d as? Node }
            if let c = core, c.kind == "Section" {
                section(&now, "s\(n)", nil, nil, loose)
                loose = []
                n += 1
                section(&now, s.key, c, s, Slots(c.views(1)).all)
            } else { loose.append(s) }
        }
        section(&now, "s\(n)", nil, nil, loose)
        for r in now {
            if let o = before[r.key], o.kind == r.kind {
                r.tall = o.tall
                r.known = o.known
                r.there = o.there
                r.piece = o.piece
                before.removeValue(forKey: r.key)
                r.piece?.give(r, look)
            }
        }
        for o in before.values { o.piece?.end() }
        rows = now
        flows = motion != nil
        place()
    }

    private func section(_ to: inout [Row], _ key: String, _ s: Node?, _ slot: Slot?, _ all: [Slot]) {
        if all.isEmpty && s == nil { return }
        if let c = s, c.any(0) != nil { to.append(Row(key + "^", 0, nil, c.text(0), c.views(0))) }
        for (i, x) in all.enumerated() {
            let r = Row(key + "|" + x.key, 1, x, nil, nil)
            r.first = i == 0
            r.last = i == all.count - 1
            to.append(r)
        }
        if let c = s, c.any(2) != nil { to.append(Row(key + "_", 2, nil, nil, c.views(2))) }
    }

    private func place() {
        var y = plain ? 0 : 8.0
        var shown: [Piece] = []
        for r in rows {
            r.y = y
            y += r.tall
            if r.last && !plain { y += 22 }
            if let p = r.piece { shown.append(p) }
        }
        ends = y
        kids = shown
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? 320 : ow
        sh = oh.isNaN || oh.isInfinite ? min(ends, 2000) : oh
    }

    override func arrange() {
        for r in rows { r.known = false }
        settle()
    }

    /// Makes the rows which can be seen and lets those go which are far away.
    func settle() {
        if w <= 0 { return }
        for _ in 0..<4 {
            roller1.fit(roller1.top, roller1.bottom, h, ends)
            let a = roller1.at - 120
            let b = roller1.at + h + 120
            var changed = false
            for r in rows where r.y + r.tall >= a && r.y <= b {
                if r.piece == nil {
                    let p = RowPiece(look, self)
                    p.above = self
                    r.piece = p
                    p.give(r, look)
                    changed = true
                }
                let p = r.piece!
                if !r.known || !p.fits {
                    p.size(w, free)
                    r.known = true
                    if abs(p.sh - r.tall) > 0.01 {
                        if r.y + r.tall <= roller1.at && roller1.mode != 3 { roller1.shift(p.sh - r.tall) }
                        r.tall = p.sh
                        changed = true
                    }
                }
            }
            if !changed { break }
            place()
        }
        var gone = false
        for r in rows {
            guard let p = r.piece else { continue }
            if (r.y + r.tall < roller1.at - 900 || r.y > roller1.at + h + 900) && !p.pulls {
                p.end()
                r.piece = nil
                gone = true
            } else {
                p.put(0, r.y, w, r.tall)
                let there = r.y + r.tall > roller1.at + roller1.top && r.y < roller1.at + h
                if there != r.there {
                    r.there = there
                    p.seen(there)
                }
            }
        }
        if gone { place() }
        fits = true
    }

    override func paint(_ p: Paper) {
        if !look.bare { p.box(0, 0, w, h, systemTone(plain ? "ground" : "groupedGround", look).argb) }
        p.save()
        p.clip(0, 0, w, h)
        p.move(0, -roller1.at)
        paintKids(p)
        p.restore()
        if !p.small {
            pulls.paint(p, look, w)
            roller1.bar(p, look, w)
        }
    }

    override var wants: Bool { true }
    override func inside(_ px: Double, _ py: Double) -> Bool { px >= 0 && py >= 0 && px <= w && py <= h }
    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool { super.hitKids(px, py + roller1.at, to) }

    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool {
        abs(my) > abs(mx) && !sheetGrows(my, t) && !(my > 0 && roller1.at <= roller1.least + 0.5 && t.chain.contains { $0 is LayerPiece })
    }
    private var lastY = 0.0
    override func dragBegan(_ t: Touching) {
        closeRows(nil)
        roller1.begin()
        lastY = t.y
    }
    override func dragged(_ t: Touching) {
        roller1.move(t.y - lastY)
        lastY = t.y
    }
    override func dropped(_ t: Touching) { roller1.fling(t.vy) }

    func closeRows(_ but: RowPiece?) { for k in kids { if let r = k as? RowPiece, r !== but { r.shut() } } }

    func show(_ id: String, _ anchor: String?, _ m: Motion?) {
        guard let r = rows.first(where: { $0.key.hasSuffix("." + id) || $0.key.hasSuffix("#" + id) }) else { return }
        roller1.go(r.y - (h - r.tall) * down(anchor ?? "center"), m)
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { super.tell(to, px, py - roller1.at) }
}

/// What a row can do when it is pulled aside.
final class Deed {
    let name: String
    let icon: String
    let tone: Tone
    let act: () -> Void

    init(_ name: String, _ icon: String, _ tone: Tone, _ act: @escaping () -> Void) {
        self.name = name
        self.icon = icon
        self.tone = tone
        self.act = act
    }
}

final class RowPiece: Piece {
    /// The button which the whole row stands for.
    var main: PressPiece?
    private let list: ListPiece
    private var row: Row?
    private let lit = Glide(0)
    private let pull = Glide(0, 0.3)
    private var deeds: [Deed] = []
    private var from = 0.0
    private var open = false
    private var back: Ink?
    private var line = true

    init(_ look: Look, _ list: ListPiece) {
        self.list = list
        super.init(look)
    }

    var pulls: Bool { open || pull.moves }

    func give(_ r: Row, _ l: Look) {
        row = r
        take(Node.plain("Row"), l)
    }

    override func read() {
        guard let r = row else { return }
        let l = look.copy()
        l.row = nil
        l.refresh = nil
        deeds = []
        back = nil
        line = true
        if r.kind != 1 {
            l.size = r.kind == 0 ? (list.plain ? 17 : 15) : 13
            l.weight = r.kind == 0 ? 600 : 400
            l.ink = Ink(systemTone(r.kind == 0 && list.plain ? "primary" : "secondary", l))
            if let t = r.text { fit([Slot("t", Node.one("Text", t), 0)], l) } else { hold(r.seat, l) }
            return
        }
        l.row = self
        let s = r.slot!
        if let b = modifier(s.view, "listRowBackground")?.node(0) { back = ink(of: b, l) }
        line = modifier(s.view, "listRowSeparator")?.text(0) != "hidden"
        if let d = modifier(s.view, "onDeleteperform") {
            deeds.append(Deed(phone.word("delete"), "trash.fill", systemTone("red", l)) { d.place(0)?(places(s.n)) })
        }
        if let w = modifier(s.view, "swipeActions") {
            for x in Slots(w.views(0)).all {
                let q = Peeled(x.view, l)
                guard let b = q.view as? Node, b.kind == "Button" else { continue }
                let name = b.node(0)
                let bad = b.text(1) == "destructive"
                let c = modifier(x.view, "tint") == nil ? systemTone(bad ? "red" : "gray", l) : q.look.tint
                deeds.append(Deed(b.text(0) ?? name?.text(0) ?? "", name?.text(1) ?? "", c) { b.act(2)?() })
            }
        }
        if deeds.isEmpty && open { shut() }
        hold(s.view, l)
    }

    private var left: Double { list.plain ? 20 : 16 + 16 }
    private var least: Double { list.plain ? 44 : 52 }
    private var above1: Double { row!.kind == 0 ? (list.plain ? 14 : 6) : row!.kind == 2 ? 0 : 8 }
    private var below: Double { row!.kind == 0 ? 8 : row!.kind == 2 ? 14 : 8 }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow
        sh = 0
        for k in kids {
            k.size(max(0, ow - left * 2), free)
            sh = k.sh
        }
        sh += above1 + below
        if row!.kind == 1 { sh = max(least, sh) }
    }

    override func arrange() {
        for k in kids {
            k.size(max(0, w - left * 2), free)
            k.put(left, row!.kind == 1 ? (h - k.sh) / 2 : above1, k.sw, k.sh)
        }
    }

    override func paint(_ p: Paper) {
        guard let r = row else { return }
        if r.kind != 1 {
            paintKids(p)
            return
        }
        let shift = pull.now
        let x = list.plain ? 0 : 16.0
        let wide = w - x * 2
        let t = card(x, wide, r)
        if shift < -0.5 {
            p.save()
            if !list.plain { p.clipTo(t) }
            paintDeeds(p, x + wide, shift)
            p.restore()
        }
        p.save()
        if !list.plain { p.clipTo(t) }
        p.move(shift, 0)
        if let b = back { fillWith(p, t, b, w, h) } else if !list.plain { p.fill(t, systemTone("card", look).argb) }
        let on = lit.now
        if on > 0.01 { p.fill(t, systemTone("fill", look).faded(on).argb) }
        p.restore()
        p.save()
        p.move(shift, 0)
        paintKids(p)
        p.restore()
        if line && !r.last {
            let from = left + (kids.first?.lead() ?? 0)
            p.box(from, h - 0.5, w - from - (list.plain ? 0 : 32), 0.5, systemTone("separator", look).argb)
        }
    }

    private func card(_ x: Double, _ wide: Double, _ r: Row) -> Trace {
        let t = Trace()
        let c = 22.0
        if list.plain || (!r.first && !r.last) {
            t.move(x, 0)
            t.line(x + wide, 0)
            t.line(x + wide, h)
            t.line(x, h)
            t.close()
            return t
        }
        if r.first && r.last {
            rounded(t, x, 0, wide, h, c, 0.6)
            return t
        }
        // Round only where the section begins or ends.
        let e = min(c * 1.25, h)
        let k = e * 0.62
        t.move(x + wide, r.first ? h : 0)
        if r.first {
            t.line(x + wide, e)
            t.curve(x + wide, e - k, x + wide - e + k, 0, x + wide - e, 0)
            t.line(x + e, 0)
            t.curve(x + e - k, 0, x, e - k, x, e)
            t.line(x, h)
        } else {
            t.line(x + wide, h - e)
            t.curve(x + wide, h - e + k, x + wide - e + k, h, x + wide - e, h)
            t.line(x + e, h)
            t.curve(x + e - k, h, x, h - e + k, x, h - e)
            t.line(x, 0)
        }
        t.close()
        return t
    }

    private func paintDeeds(_ p: Paper, _ right: Double, _ shift: Double) {
        let each = 74.0
        let far = -shift
        for (i, d) in deeds.enumerated() {
            let lone = i == 0 && far > each * Double(deeds.count) + 40
            let side = lone ? far - 12 : 52
            let grown = min(1, far / (each * Double(deeds.count)))
            let x = right - (lone ? far - 6 : (Double(i) + 0.5) * each * grown + 26)
            if !lone && far > each * Double(deeds.count) + 40 { continue }
            let t = Trace()
            rounded(t, x, max(3, h / 2 - 22), side, min(44, h - 6), 22, 0)
            p.fill(t, d.tone.faded(grown).argb)
            Symbol.named(d.icon.isEmpty ? "ellipsis" : d.icon).draw(p, lone ? x + 14 : x + 15, h / 2 - 11, 22, Tone.white.faded(grown).argb)
        }
    }

    override var wants: Bool { main != nil || !deeds.isEmpty }
    override var taps: Bool { main != nil || open }
    override func press(_ on: Bool) { lit.go(on && !open ? 1 : 0, on ? nil : Motion("easeOut", 0.35)) }
    override func tap(_ px: Double, _ py: Double) {
        if open {
            let i = Int(floor((w - px - (list.plain ? 0 : 16)) / 74))
            let d = i >= 0 && i < deeds.count ? deeds[i] : nil
            shut()
            if let d = d {
                phone.buzz("tick")
                d.act()
            }
        } else { main?.go() }
    }

    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool { open ? false : super.hitKids(px, py, to) }
    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { !deeds.isEmpty && abs(mx) > abs(my) && (mx < 0 || open) }
    override func dragBegan(_ t: Touching) {
        list.closeRows(self)
        from = pull.now
    }
    override func dragged(_ t: Touching) { pull.set(min(0, from + t.x - t.fromX)) }
    override func dropped(_ t: Touching) {
        let all = 74.0 * Double(deeds.count)
        if -pull.now > w * 0.55 {
            let d = deeds[0]
            shut()
            phone.buzz("snap")
            d.act()
        } else if -pull.now > all / 2 && t.vx < 300 || t.vx < -400 {
            open = true
            pull.throwTo(-all, Motion.quick, t.vx)
        } else { shut() }
    }

    func shut() {
        open = false
        if pull.goal != 0 || pull.now != 0 { pull.go(0, Motion.gentle) }
        phone.wake()
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        let inner = Telling()
        super.tell(inner, px, py)
        if let m = main, inner.all.filter({ $0.act != nil }).count < 2 { tellAsOne(self, "button", to, px, py) { m.go() } } else { to.all.append(contentsOf: inner.all) }
    }
}
