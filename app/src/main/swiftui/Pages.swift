import SwiftUI

/// NavigationStack: pages which slide over each other and can be pulled back.
final class NavPiece: Piece {
    private var pages: [PagePiece] = []

    override var whole: Bool { true }

    override func read() {
        if pages.isEmpty { pages.append(PagePiece(look, self, 0)) }
        let l = look.copy()
        l.nav = self
        pages[0].above = self
        pages[0].give(node.views(0), l)
        for p in pages where p !== pages[0] {
            p.look.bottom = look.bottom
            p.look.top = look.top
            p.loosen()
        }
        kids = pages.map { $0 }
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN ? screen.w : ow
        sh = oh.isNaN ? screen.h : oh
    }

    func push(_ s: Seat?, _ from: Look) {
        if let p = pages.last, p.slide.moves && p.n > 0 { return }
        let l = from.fresh()
        l.nav = self
        l.top = look.top
        l.bottom = look.bottom
        l.leave = { _ = self.pop() }
        let p = PagePiece(l, self, pages.count)
        p.above = self
        pages.append(p)
        kids = pages.map { $0 }
        p.give(s, l)
        p.slide.set(1)
        p.slide.go(0, Motion.page)
        loosen()
        phone.wake()
    }

    private var topPage: PagePiece { pages.last { !$0.leaving } ?? pages[0] }

    override func pop() -> Bool {
        let p = topPage
        if p.n == 0 { return false }
        screen.quiet()
        p.leaving = true
        p.slide.go(1, Motion("spring", 0.42, 1))
        phone.wake()
        return true
    }

    override func lean(_ part: Double) -> Bool {
        let p = topPage
        if p.n == 0 { return false }
        if part <= 0 { p.slide.go(0, Motion.gentle) } else { p.slide.set(part * 0.3) }
        return true
    }

    override func paint(_ p: Paper) {
        for i in 0..<pages.count {
            let page = pages[i]
            let next = i + 1 < pages.count ? pages[i + 1] : nil
            let over = next == nil ? 1 : max(0, min(1, next!.slide.now))
            if next != nil && over < 0.001 { continue }
            p.save()
            p.move(page.slide.now * w - (1 - over) * w * 0.28, 0)
            page.draw(p)
            if over < 1 { p.box(0, 0, w, h, Tone(0, 0, 0, 0.16 * (1 - over)).argb) }
            p.restore()
            if page.slide.now > 0.001 && page.slide.now < 0.999 {
                let c = Wholes(2)
                let r = Reals(2)
                c[1] = Tone(0, 0, 0, 0.14).argb
                r[1] = 1
                let x = page.slide.now * w
                p.save()
                p.move(x - 14, 0)
                p.shade(outline(nil, 14, h), c, r, 0, 0, 14, 0)
                p.restore()
            }
        }
        if !p.small {
            let gone = pages.filter { $0.leaving && $0.slide.now > 0.995 }
            if !gone.isEmpty {
                for g in gone { g.end() }
                pages = pages.filter { $0.alive }
                kids = pages.map { $0 }
            }
        }
    }

    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool { topPage.hit(px, py, to) }
    override var wants: Bool { true }
    override func grabs(_ mx: Double, _ my: Double, _ t: Touching) -> Bool { topPage.n > 0 && mx > abs(my) * 1.2 }
    override func dragged(_ t: Touching) { topPage.slide.set(max(0, min(1, (t.x - t.fromX) / max(1, w)))) }
    override func dropped(_ t: Touching) {
        let p = topPage
        if p.n > 0 && (t.vx > 350 || p.slide.now > 0.45 && t.vx > -200) {
            screen.quiet()
            p.leaving = true
            p.slide.throwTo(1, Motion("spring", 0.36, 1), t.vx / max(1, w))
        } else { p.slide.throwTo(0, Motion("spring", 0.36, 1), t.vx / max(1, w)) }
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { topPage.tell(to, px, py) }
}

final class PagePiece: Piece {
    let n: Int
    let slide = Glide(0, 0.0015)
    var leaving = false
    var title = ""
    var small = false
    var tools: Node?
    var toolLook: Look?
    var search: Node?
    var searchLook: Look?
    private let nav: NavPiece
    private var seat: Seat?
    private var head: HeadPiece?

    init(_ look: Look, _ nav: NavPiece, _ n: Int) {
        self.nav = nav
        self.n = n
        super.init(look)
    }

    func give(_ s: Seat?, _ l: Look) {
        seat = s
        l.page = self
        take(Node.plain("Page"), l)
    }

    override func read() {
        let h: HeadPiece = head ?? HeadPiece(look, self)
        kids = kids.filter { $0 !== h }
        hold(seat, look)
        h.above = self
        if head == nil {
            head = h
            h.take(Node.plain("Head"), look.fresh())
        }
        kids.append(h)
    }

    private func changed() { if let h = head { screen.outdated(h) } }

    func setTitle(_ t: String) {
        if t != title {
            title = t
            changed()
        }
    }
    func setSmall(_ s: Bool) {
        if s != small {
            small = s
            changed()
        }
    }
    func setTools(_ t: Node, _ l: Look) {
        tools = t
        toolLook = l
        changed()
    }
    func setSearch(_ s: Node, _ l: Look) {
        search = s
        searchLook = l
        changed()
    }

    var big: Bool { !small && !title.isEmpty }
    /// Where the bar with the buttons ends.
    var barEnds: Double { look.top + (title.isEmpty && n == 0 && tools == nil ? 0 : 48) }
    var searchTall: Double { search == nil ? 0 : 54 }
    var roll: Roller? { kids.isEmpty || kids[0] is HeadPiece ? nil : kids[0].roller() }
    /// How far the page was rolled.
    var rolled: Double {
        guard let r = roll else { return 0 }
        return r.at - r.base
    }

    override func arrange() {
        let up = barEnds + (big ? 50 : 0) + searchTall
        let low = max(look.bottom, screen.keys + 8)
        for k in kids {
            if k is HeadPiece { k.put(0, 0, w, h) } else if let r = k.roller() {
                r.fit(up, low, r.view, r.content)
                k.put(0, 0, w, h)
                r.fit(up, low, r.view, r.content)
            } else {
                k.size(w, h - up - low)
                k.put((w - k.sw) / 2, up + (h - up - low - k.sh) / 2, k.sw, k.sh)
            }
        }
    }

    override func paint(_ p: Paper) {
        p.box(0, 0, w, h, systemTone("ground", look).argb)
        paintKids(p)
    }
    override var solid: Bool { true }
}

/// What stands above a page: its title, the way back, buttons, the search.
final class HeadPiece: Piece {
    private let page: PagePiece

    init(_ look: Look, _ page: PagePiece) {
        self.page = page
        super.init(look)
    }

    override func read() {
        var all: [Slot] = []
        let l = look.fresh()
        l.top = page.look.top
        l.ink = Ink(systemTone("primary", l))
        if page.big { all.append(Slot("big", Node.one("Text", page.title), 0)) }
        if let s = page.search { all.append(Slot("search", SearchBox(field: Node.three("Field", s.text(1), s.any(0), false), text: s.texts(0)!), 0)) }
        if !page.title.isEmpty { all.append(Slot("small", Node.one("Text", page.title), 0)) }
        if page.n > 0 {
            all.append(Slot("back", BackButton { _ = self.pop1() }, 0))
        }
        if let t = page.tools {
            let left = Slots()
            let right = Slots()
            for s in Slots(t.views(0)).all {
                if let i = s.view as? Node, i.kind == "ToolbarItem" {
                    let place = i.text(0) ?? ""
                    let to = place.hasSuffix("Leading") || place == "cancellationAction" ? left : right
                    to.add(i.views(1), s.key)
                } else { right.all.append(s) }
            }
            if !left.all.isEmpty { all.append(Slot("left", Tools(items: Node.one("Pack2", left)), 0)) }
            if !right.all.isEmpty { all.append(Slot("right", Tools(items: Node.one("Pack2", right)), 0)) }
        }
        fit(all, l)
        for k in kids {
            if k.key == "big" { style(k, 34, 700) } else if k.key == "small" { style(k, 17, 600) }
        }
    }

    private func pop1() -> Bool { page.look.nav?.pop() ?? false }

    private func style(_ k: Piece, _ size: Double, _ weight: Int) {
        let l = look.fresh()
        l.size = size
        l.weight = weight
        l.lines = 1
        k.take(k.node, l)
    }

    private func by(_ key: String) -> Piece? { kids.first { $0.key == key } }

    override func arrange() {
        let bar = page.look.top
        var left = 16.0
        var right = 16.0
        for k in kids {
            if k.key == "back" || k.key == "left" {
                k.size(w / 2, 44)
                k.put(left, bar + (48 - k.sh) / 2, k.sw, k.sh)
                left += k.sw + 8
            } else if k.key == "right" {
                k.size(w / 2, 44)
                k.put(w - right - k.sw, bar + (48 - k.sh) / 2, k.sw, k.sh)
                right += k.sw + 8
            }
        }
        for k in kids {
            if k.key == "small" {
                let side = max(left, right)
                k.size(max(0, w - side * 2), 44)
                k.put((w - k.sw) / 2, bar + (48 - k.sh) / 2, k.sw, k.sh)
            } else if k.key == "big" {
                k.size(w - 40, free)
                k.put(20, page.barEnds + (50 - k.sh) / 2 - 2, k.sw, k.sh)
            } else if k.key == "search" {
                k.size(w - 32, 44)
                k.put(16, page.barEnds + (page.big ? 50 : 0) + 2, w - 32, 42)
            }
        }
    }

    /// The large title and the search roll away with the page.
    private func rolls(_ k: Piece) -> Bool { k.key == "big" || k.key == "search" }

    override func paint(_ p: Paper) {
        let c = page.rolled
        let ends = page.barEnds
        let tall = ends + 14
        let veil = min(1, max(0, c / 16)) * (page.big || page.search != nil ? min(1, max(0, (c - 20) / 30)) : 1)
        if veil > 0.01 {
            // Below the bar the page grows pale instead of ending at a line.
            let g = systemTone("ground", look)
            let n = 6
            let colours = Wholes(n)
            let places = Reals(n)
            for i in 0..<n {
                let t = Double(i) / Double(n - 1)
                colours[i] = g.faded(veil * 0.94 * (1 - t * t * t)).argb
                places[i] = t
            }
            p.shade(outline(nil, w, tall), colours, places, 0, 0, 0, tall)
        }
        for k in kids {
            if rolls(k) {
                let hides = min(1, max(0, 1 - (c - 30) / 24))
                if hides <= 0.01 && c > 0 && k.key == "big" { continue }
                p.save()
                p.clip(0, c > 0 ? page.look.top + 20 : -400, w, h + 400)
                p.move(0, -c)
                if k.key == "big" && c < 0 {
                    let z = 1 + min(0.12, -c / 900)
                    p.move(20, k.y + k.h)
                    p.zoom(z, z)
                    p.move(-20, -k.y - k.h)
                }
                k.draw(p)
                p.restore()
            } else if k.key == "small" {
                let a = page.big ? min(1, max(0, (c - 34) / 14)) : 1
                if a > 0.01 {
                    if a < 0.99 { p.layer(0, 0, w, ends, a) }
                    k.draw(p)
                    if a < 0.99 { p.restore() }
                }
            } else { k.draw(p) }
        }
    }

    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool {
        for k in kids where !rolls(k) && k.key != "small" { if k.hit(px - k.x, py - k.y, to) { return true } }
        if let s = by("search"), py > page.look.top + 40 { return s.hit(px - s.x, py - s.y + page.rolled, to) }
        return false
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { for k in kids where k.key != "small" || !page.big { k.tell(to, px + k.x, py + k.y) } }
}

struct BackButton: View {
    let act: () -> Void
    var body: some View {
        Button { act() } label: { Image(systemName: "chevron.left").font(.system(size: 20, weight: .medium)).foregroundStyle(.primary).frame(width: 44, height: 44) }
            .glassEffect()
            .accessibilityLabel(phone.word("back"))
    }
}

struct Tools: View {
    let items: View
    var body: some View { items.buttonStyle(ToolStyle()).glassEffect() }
}
struct ToolStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.system(size: 18, weight: .medium)).foregroundStyle(.primary).padding(.horizontal, 11).frame(minWidth: 44, minHeight: 44).opacity(configuration.isPressed ? 0.5 : 1)
    }
}

struct SearchBox: View {
    let field: View
    let text: Binding<String>

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").font(.system(size: 16, weight: .medium)).foregroundStyle(.secondary)
            field
            if !text.wrappedValue.isEmpty {
                Button { text.wrappedValue = "" } label: { Image(systemName: "xmark.circle.fill").font(.system(size: 16)).foregroundStyle(.secondary) }.buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 13)
        .frame(height: 42)
        .background(Color("faintFill"), in: Capsule())
    }
}

/// One page of a TabView.
final class Tab {
    let slot: Slot
    let tag: Any?
    let label: Seat?
    let count: Int

    init(_ s: Slot, _ i: Int) {
        slot = s
        tag = modifier(s.view, "tag")?.any(0) ?? i
        label = modifier(s.view, "tabItemlabel")?.views(0)
        count = modifier(s.view, "badge")?.whole(0) ?? 0
    }
}

final class TabsPiece: Piece {
    private var tabs: [Tab] = []
    private var at = 0
    private var own = 0
    private var opened: [String] = []

    override var whole: Bool { true }

    override func read() {
        tabs = []
        for (i, s) in Slots(node.views(1)).all.enumerated() { tabs.append(Tab(s, i)) }
        let chosen = node.any(0) == nil ? nil : node.anys(0)
        at = chosen == nil ? own : tabs.firstIndex { same($0.tag, chosen!.wrappedValue) } ?? 0
        if at < tabs.count && !opened.contains(tabs[at].slot.key) { opened.append(tabs[at].slot.key) }
        let l = look.copy()
        let extra = Slots(look.extra)
        l.extra = nil
        l.bottom = max(screen.bottom, 14) + 62 + (extra.all.isEmpty || inRow ? 0 : 56) + 10
        var all: [Slot] = []
        for t in tabs where opened.contains(t.slot.key) { all.append(t.slot) }
        fit(all + [Slot("!bar", TabBar(tabs: tabs, at: at) { self.choose($0) }, 0)] + (extra.all.isEmpty ? [] : [Slot("!extra", Extra(items: Node.one("Pack", extra)), 0)]), l)
    }

    /// On a wide screen what plays stands beside the tabs, not above them.
    private var inRow: Bool { screen.w >= 600 }

    private func choose(_ i: Int) {
        if i == at { return }
        phone.buzz("tick")
        screen.quiet()
        if node.any(0) == nil {
            own = i
            screen.outdated(self)
        } else { node.anys(0)!.wrappedValue = tabs[i].tag }
    }

    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN ? screen.w : ow
        sh = oh.isNaN ? screen.h : oh
    }

    override func arrange() {
        let low = h - max(screen.bottom, 14)
        for k in kids {
            if k.key == "!bar" {
                let long = inRow ? min(460, (w - 54) / 2) : w - 42
                k.put(!inRow ? 21 : kids.contains { $0.key == "!extra" } ? w - 21 - long : (w - long) / 2, low - 62, long, 62)
            } else if k.key == "!extra" {
                if inRow { k.put(21, low - 55, w - 54 - min(460, (w - 54) / 2), 48) } else { k.put(21, low - 62 - 56, w - 42, 48) }
            } else if k.whole { k.put(0, 0, w, h) } else {
                k.put(0, look.top, w, h - look.top - k.look.bottom)
            }
        }
    }

    private func shows(_ k: Piece) -> Bool { k.key.hasPrefix("!") || at < tabs.count && k.key == tabs[at].slot.key }

    override func paint(_ p: Paper) {
        // Behind the bar the page grows pale.
        for k in kids where !k.key.hasPrefix("!") && shows(k) { k.draw(p) }
        let g = systemTone("ground", look)
        let tall = look.extraTall(self)
        let colours = Wholes(2)
        let places = Reals(2)
        colours[0] = g.faded(0).argb
        colours[1] = g.faded(0.9).argb
        places[1] = 1
        p.save()
        p.move(0, h - tall)
        p.shade(outline(nil, w, tall), colours, places, 0, 0, 0, tall)
        p.restore()
        for k in kids where k.key.hasPrefix("!") { k.draw(p) }
        for g in ghosts { g.draw(p) }
    }

    override func hitKids(_ px: Double, _ py: Double, _ to: Touching) -> Bool {
        var i = kids.count - 1
        while i >= 0 {
            let k = kids[i]
            if shows(k) && k.hit(px - k.x, py - k.y, to) { return true }
            i -= 1
        }
        return false
    }

    override func pop() -> Bool {
        for k in kids where shows(k) && !k.key.hasPrefix("!") { if k.pop() { return true } }
        if node.any(0) != nil && at != 0 {
            choose(0)
            return true
        }
        return false
    }

    override func lean(_ part: Double) -> Bool {
        for k in kids where shows(k) && !k.key.hasPrefix("!") { return k.lean(part) }
        return false
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        for k in kids where shows(k) {
            if k.key != "!bar" {
                k.tell(to, px + k.x, py + k.y)
                continue
            }
            // Its names are texts; what they do is choose a page.
            let names = Telling()
            k.tell(names, px + k.x, py + k.y)
            for (i, t) in names.all.enumerated() {
                t.role = "tab"
                t.state = i == at ? "on" : ""
                t.act = { self.choose(i) }
                to.all.append(t)
            }
        }
    }
}

extension Look {
    func extraTall(_ t: TabsPiece) -> Double { max(screen.bottom, 14) + 62 + 24 }
}

struct Extra: View {
    let items: View
    var body: some View { items.frame(maxWidth: .infinity, maxHeight: .infinity).glassEffect() }
}

/// The bar of tabs: glass, and a brighter drop which runs to the chosen one.
struct TabBar: View {
    let tabs: [Tab]
    let at: Int
    let choose: (Int) -> Void
    @State private var held = false

    var body: some View {
        GeometryReader { room in
            let each = (room.size.width - 8) / Double(max(1, tabs.count))
            ZStack(alignment: .leading) {
                Capsule().fill(Color("fill"))
                    .frame(width: each, height: 54)
                    .scaleEffect(held ? 1.08 : 1)
                    .offset(x: 4 + each * Double(at))
                    .animation(.spring(response: 0.4, dampingFraction: 0.78), value: "\(at) \(held)")
                HStack(spacing: 0) {
                    ForEach(0..<tabs.count) { i in
                        TabLabel(tab: tabs[i], on: i == at).frame(width: each, height: 62)
                    }
                }
                .padding(.leading, 4)
            }
            .frame(width: room.size.width, height: 62, alignment: .leading)
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { g in
                    held = true
                    choose(min(tabs.count - 1, max(0, Int(floor((g.location.x - 4) / each)))))
                }
                .onEnded { _ in held = false })
        }
        .glassEffect()
    }
}

struct TabLabel: View {
    let tab: Tab
    let on: Bool

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Stacked(label: tab.label)
                .foregroundStyle(on ? .tint : .primary)
                .animation(.easeInOut(duration: 0.2), value: on)
            if tab.count > 0 {
                Text("\(tab.count)").font(.system(size: 11, weight: .semibold)).foregroundStyle(.white).padding(.horizontal, 5).padding(.vertical, 1).background(.red, in: Capsule()).offset(x: 10, y: -2)
            }
        }
    }
}

/// The label of a tab: the icon above its name.
struct Stacked: View {
    let label: Seat?

    var body: some View {
        VStack(spacing: 3) {
            ForEach(0..<Slots(label).all.count) { i in
                let v = Slots(label).all[i].view
                if let n = v as? Node, n.kind == "LabelsystemImage" {
                    Image(systemName: n.text(1) ?? "").font(.system(size: 20, weight: .medium))
                    Text(n.text(0) ?? "").font(.system(size: 10, weight: .semibold)).lineLimit(1)
                } else { v.font(.system(size: 10, weight: .semibold)) }
            }
        }
    }
}
