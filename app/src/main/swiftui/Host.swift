import SwiftUI

/**
 * The view of Android in which the interface lives: an empty canvas, the widths of letters, touches, the keyboard and the clock.
 * There is no look of anything in here: whatever is seen is drawn by the other files.
 */
final class Host: AndroidView, Phone {
    /** What the app does for the interface: a tap for the hand, words in its language, covers of songs. */
    var buzzes: (String) -> Void = { _ in }
    var words: (String) -> String = { $0 }
    var covers: (String, Int, @escaping (Bitmap?) -> Void) -> Bitmap? = { _, _, _ in nil }
    /** The colours of the bars of the phone. */
    var shade: (Bool) -> Void = { _ in }

    private let dots: Double
    let font: Typeface
    private let sheet: Sheet
    private var screen: Screen!
    private var dark: Bool
    private var insetTop = 0.0
    private var insetBottom = 0.0
    private var keys = 0.0
    private var shown: Bool? = nil
    private var napping = false
    private var nap: Work!
    private var watcher: Watcher!
    private var changed: Changed!
    private var stale: [ObjectIdentifier: () -> Void] = [:]
    private var pens: [Face: Pen] = [:]
    private var came: [String: Bitmap] = [:]
    private var ears: Ears!

    // the keyboard
    let typed = Editable()
    private var writes = false
    private var hides = false
    private var tells: ((String, Int, Int) -> Void)? = nil
    private var ends: (() -> Void)? = nil

    init(app: any View, dark: Bool, close: @escaping () -> Void) {
        dots = Double(AndroidView.made.density)
        font = AndroidView.made.letters ?? .plain
        sheet = Sheet()
        self.dark = dark
        takesFocus()
        sheet.pens = { [unowned self] f in self.pen(f) }
        nap = Work { [unowned self] in self.invalidate() }
        watcher = Watcher { f in if isMain { f() } else { onMain(f) } }
        changed = Changed { [unowned self] who in self.mine { self.stale[ObjectIdentifier(who as AnyObject)]?() } }
        phone = self
        ears = Ears(self)
        screen = Screen(app, dark, close)
    }

    /** Several places of the app may be drawn in Swift at once: what is done here is meant for this one. */
    private func mine(_ f: () -> Void) {
        let other = phone
        phone = self
        f()
        phone = other
    }

    // ---- frames ----

    /** Tests wind it by hand. */
    static var clock: () -> Double = { nanoClock() }
    func second() -> Double { Host.clock() }
    func wake() { if isMain { postInvalidateOnAnimation() } else { onMain { self.postInvalidateOnAnimation() } } }

    func nap(_ seconds: Double) {
        if napping { return }
        napping = true
        after(nap, max(1, Int((seconds - 0.006) * 1000)))
    }

    func fit(_ top: Double, _ bottom: Double, _ keys: Double, _ dark: Bool) {
        insetTop = top; insetBottom = bottom; self.keys = keys; self.dark = dark
        resize()
    }

    private func resize() {
        guard pixelsWide > 0 else { return }
        phone = self
        screen.resize(Double(pixelsWide) / dots, Double(pixelsHigh) / dots, insetTop, insetBottom, keys, dark)
    }

    override func onSizeChanged(_ w: Int32, _ h: Int32, _ ow: Int32, _ oh: Int32) { resize() }

    override func onDraw(_ canvas: Canvas) {
        napping = false
        cancel(nap)
        phone = self
        tellChanges()
        canvas.save()
        canvas.zoom(dots, dots)
        sheet.on(canvas, false, 0, 0)
        screen.frame(sheet)
        tellNew()
        canvas.restore()
        let d = screen.isDark
        if d != shown { shown = d; shade(d) }
        ears.look()
    }

    /** While it was away nothing was watched, so all is read once more. */
    override func onAttachedToWindow() {
        super.onAttachedToWindow()
        watcher.start()
        mine { for f in Array(stale.values) { f() } }
        invalidate()
    }
    override func onDetachedFromWindow() { watcher.stop(); super.onDetachedFromWindow() }

    // ---- what the views have read ----

    func watch(_ who: Any, _ stale: @escaping () -> Void, _ body: @escaping () -> Void) {
        self.stale[ObjectIdentifier(who as AnyObject)] = stale
        watcher.reads(who, changed, body)
    }

    func forget(_ who: Any) {
        stale[ObjectIdentifier(who as AnyObject)] = nil
        watcher.forget(who)
    }

    // ---- fingers ----

    override func onTouchEvent(_ e: MotionEvent) -> Bool {
        phone = self
        let action = e.action // down, up, move, cancel
        if action == 2 {
            for i in 0..<e.past { screen.touch(1, e.pastX(i) / dots, e.pastY(i) / dots, Double(e.pastTime(i)) / 1000) }
        }
        if action >= 0 && action <= 3 { screen.touch(action == 0 ? 0 : action == 2 ? 1 : action == 1 ? 2 : 3, e.x / dots, e.y / dots, Double(e.time) / 1000) }
        tellChanges()
        return true
    }

    override func dispatchHoverEvent(_ e: MotionEvent) -> Bool { ears.hovers(e) || super.dispatchHoverEvent(e) }

    /** The way back: false when there is nothing left to leave. */
    func back() -> Bool {
        phone = self
        let done = screen.back()
        tellChanges()
        return done
    }

    func lean(_ part: Double) { phone = self; screen.lean(part) }
    func buzz(_ kind: String) { buzzes(kind) }
    func keep() { keepFinger() }

    // ---- letters ----

    private func pen(_ f: Face) -> Pen {
        if let p = f.made as? Pen { return p }
        if let p = pens[f] { f.made = p; return p }
        let p = Pen.letters()
        let own = f.design != "monospaced" && f.design != "serif"
        p.face(f.design == "monospaced" ? .even : f.design == "serif" ? .book : font)
        if own { p.vary("'wght' \(f.weight)") } else if f.weight >= 600 { p.thicken() }
        p.size(f.size)
        p.spacing(f.size >= 20 ? -0.022 : f.size >= 13 ? -0.012 : 0)
        if f.slants { p.slant(-0.2) }
        if f.digits { p.features("'tnum'") }
        p.under(f.under)
        p.through(f.through)
        pens[f] = p
        f.made = p
        return p
    }

    func width(_ text: String, _ from: Int, _ to: Int, _ face: Face) -> Double { to <= from ? 0 : pen(face).measure(text, from, to) }

    func steps(_ text: String, _ face: Face) -> Reals {
        let n = units(text)
        let r = Reals(n)
        if n == 0 { return r }
        let f = Floats(n)
        pen(face).widths(text, f)
        for i in 0..<n { r[i] = f[i] }
        return r
    }

    func up(_ face: Face) -> Double { -pen(face).ascent }
    func down(_ face: Face) -> Double { pen(face).descent }

    // ---- pictures ----

    func picture(_ name: String, _ side: Double, _ ready: @escaping () -> Void) -> Picture? {
        if let b = came[name] { return Loaded(b) }
        let b = covers(name, Int(side * dots)) { got in
            guard let got else { return }
            onMain {
                // the engine asks once more at once and finds it here
                self.came[name] = got
                self.mine(ready)
                self.came[name] = nil
                self.wake()
            }
        }
        return b.map { Loaded($0) }
    }

    func paint(_ p: Pixels, _ scale: Double, _ x: Double, _ y: Double) -> Paper {
        let b = bitmap(p)
        b.wipe()
        let c = Canvas(b)
        c.zoom(scale, scale)
        c.move(x, y)
        let s = Sheet()
        s.pens = sheet.pens
        s.on(c, true, 0, 0)
        return s
    }

    func dry(_ p: Pixels) { bitmap(p).give(p); p.isFresh = true }

    // ---- the rest of the phone ----

    func open(_ url: String) { _ = tries { self.context.show(url) } }
    func copy(_ text: String) { context.clips.put(text) }
    func copied() -> String {
        guard let c = context.clips.clip, c.count > 0 else { return "" }
        return c.text(0, context)
    }
    func later(_ f: @escaping () -> Void) { onMain { self.mine(f) } }
    func word(_ name: String) -> String { words(name) }
    func say(_ aloud: String) { announce(aloud) }

    // ---- the keyboard ----

    func type(_ text: String, _ from: Int, _ to: Int, _ secret: Bool, _ changed: @escaping (String, Int, Int) -> Void, _ done: @escaping () -> Void) {
        tells = changed
        ends = done
        let fresh = !writes || typed.text != text || hides != secret
        writes = true
        hides = secret
        if typed.text != text { typed.unmark(); typed.put(0, typed.count, text) }
        typed.select(min(max(from, 0), typed.count), min(max(to, 0), typed.count))
        _ = requestFocus()
        if fresh { context.keyboard.again(self) } else { marks() }
        context.keyboard.show(self)
    }

    func quiet() {
        if !writes { return }
        writes = false
        tells = nil
        ends = nil
        context.keyboard.hide(self)
        context.keyboard.again(self)
    }

    private func marks() { context.keyboard.tell(self, typed.from, typed.to, typed.markedFrom, typed.markedTo) }

    func told() {
        marks()
        phone = self
        tells?(typed.text, max(typed.from, 0), max(typed.to, 0))
        tellChanges()
    }

    func finished() { phone = self; ends?(); tellChanges() }

    override func onCheckIsTextEditor() -> Bool { writes }

    override func onCreateInputConnection(_ out: EditorInfo) -> InputConnection? {
        if !writes { return nil }
        phone = self
        out.kind = hides ? 0x81 : 0x4001 // text: a password, or sentences which begin with a capital
        out.options = 6 | 0x2000000 // done, never the whole screen
        out.from = typed.from
        out.to = typed.to
        return Typist(self)
    }

    override func onKeyDown(_ code: Int32, _ e: KeyEvent) -> Bool {
        if !writes { return super.onKeyDown(code, e) }
        let a = max(min(typed.from, typed.to), 0)
        let b = max(typed.from, typed.to, 0)
        switch Int(code) {
        case 66: finished()
        case 67:
            if a != b { typed.cut(a, b) } else if a > 0 { typed.cut(typed.before(a), a) }
            told()
        case 21: typed.select(max(a - 1, 0), max(a - 1, 0)); told()
        case 22: typed.select(min(b + 1, typed.count), min(b + 1, typed.count)); told()
        default:
            if e.letter == 0 || e.withControl { return super.onKeyDown(code, e) }
            typed.put(a, b, letters(e.letter))
            told()
        }
        return true
    }

    // ---- for those who listen instead of looking ----

    func elements() -> [Told] { phone = self; return screen.elements() }
    var density: Double { dots }
}

/** What the engine drew before it is kept as a picture of the phone. */
func bitmap(_ p: Pixels) -> Bitmap {
    if let b = p.made as? Bitmap { return b }
    let b = Bitmap(p.width, p.height)
    p.made = b
    return b
}

final class Loaded: Picture {
    let bitmap: Bitmap
    /** What lies behind glass is painted without the graphics chip, which cannot read pictures kept there. */
    lazy var soft: Bitmap? = bitmap.liesInChip ? bitmap.soft() : bitmap
    init(_ b: Bitmap) { bitmap = b }
    func width() -> Double { bitmap.width }
    func height() -> Double { bitmap.height }
}

/** Takes what the keyboard writes. */
final class Typist: BaseInputConnection {
    private let host: Host
    private var deep = 0
    init(_ h: Host) { host = h }

    private func after(_ r: Bool) -> Bool {
        if deep == 0 { host.told() }
        return r
    }
    private func plain(_ t: Letters?) -> Letters { Letters.of((t?.text ?? "").replacingOccurrences(of: "\n", with: " ")) }

    override func getEditable() -> Editable? { host.typed }
    override func beginBatchEdit() -> Bool { deep += 1; return true }
    override func endBatchEdit() -> Bool {
        if deep > 0 { deep -= 1; if deep == 0 { host.told() } }
        return deep > 0
    }
    override func commitText(_ t: Letters?, _ at: Int32) -> Bool { after(super.commitText(plain(t), at)) }
    override func setComposingText(_ t: Letters?, _ at: Int32) -> Bool { after(super.setComposingText(t, at)) }
    override func finishComposingText() -> Bool { after(super.finishComposingText()) }
    override func deleteSurroundingText(_ a: Int32, _ b: Int32) -> Bool { after(super.deleteSurroundingText(a, b)) }
    override func setSelection(_ a: Int32, _ b: Int32) -> Bool { after(super.setSelection(a, b)) }
    override func performEditorAction(_ a: Int32) -> Bool { host.finished(); return true }
}

/** Tells TalkBack what is on the screen. */
final class Ears: Explorer {
    private let host: Host
    private var all: [Told] = []
    private var last = 0

    init(_ h: Host) { host = h; listen(h) }

    /** After a frame, but not more often than needed. */
    func look() {
        if !host.context.isListenedTo { return }
        let n = uptime()
        if n - last < 400 { return }
        last = n
        changed()
    }

    override func getVirtualViewAt(_ x: Float, _ y: Float) -> Int32 {
        all = host.elements()
        let px = Double(x) / host.density, py = Double(y) / host.density
        let i = all.lastIndex { t in px >= t.x && py >= t.y && px <= t.x + t.w && py <= t.y + t.h }
        return Int32(i ?? -1)
    }

    override func getVisibleVirtualViews(_ ids: Numbers32?) {
        all = host.elements()
        for i in 0..<all.count { ids?.add(i) }
    }

    override func onPopulateNodeForVirtualView(_ id: Int32, _ n: HeardNode) {
        let i = Int(id)
        guard i >= 0 && i < all.count else { n.says(" "); n.lies(0, 0, 1, 1); return }
        let t = all[i], d = host.density
        let x = Int(t.x * d), y = Int(t.y * d)
        n.says(t.label.isEmpty ? " " : t.label)
        n.lies(x, y, x + max(Int(t.w * d), 1), y + max(Int(t.h * d), 1))
        switch t.role {
        case "button": n.looksLike("android.widget.Button")
        case "switch": n.looksLike("android.widget.Switch")
        case "slider": n.looksLike("android.widget.SeekBar")
        case "field": n.looksLike("android.widget.EditText")
        default: n.looksLike("android.widget.TextView")
        }
        if t.role == "switch" { n.turns(t.state == "on") } else if !t.state.isEmpty { n.stands(t.state) }
        if t.act != nil { n.acts() }
    }

    override func onPerformActionForVirtualView(_ id: Int32, _ action: Int32, _ more: Bundle?) -> Bool {
        let i = Int(id)
        guard action == 16, i >= 0 && i < all.count, let act = all[i].act else { return false }
        phone = host
        act()
        tellChanges()
        host.wake()
        return true
    }
}

/** A canvas which measures in points. */
final class Sheet: Paper {
    var pens: (Face) -> Pen = { _ in Pen.letters() }
    private var c: Canvas!
    private var tiny = false
    private let fill = Pen.filling()
    private let stroke = Pen.filling()
    private let image = Pen.pictures()
    private let frame = Frame()
    // where the corner is and how large a point is there
    private var at = Reals(96)
    private var n = 0

    init() { stroke.strokes() }

    func on(_ canvas: Canvas, _ tiny: Bool, _ x: Double, _ y: Double) {
        c = canvas
        self.tiny = tiny
        n = 0
        at[0] = x; at[1] = y; at[2] = 1
    }

    private func push() {
        n += 3
        if n + 3 > at.count {
            let more = Reals(at.count * 2)
            for i in 0..<at.count { more[i] = at[i] }
            at = more
        }
        at[n] = at[n - 3]; at[n + 1] = at[n - 2]; at[n + 2] = at[n - 1]
    }

    /** For what measures in the dots of the screen itself. */
    func dotted(_ dots: Double, _ f: (Canvas) -> Void) {
        c.save()
        c.zoom(1 / dots, 1 / dots)
        f(c)
        c.restore()
    }
    func small() -> Bool { tiny }
    func x() -> Double { at[n] }
    func y() -> Double { at[n + 1] }
    func save() { c.save(); push() }
    func layer(_ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double) { c.layer(x, y, x + w, y + h, whole(alpha)); push() }
    func restore() { c.restore(); n -= 3 }
    func move(_ x: Double, _ y: Double) { c.move(x, y); at[n] = at[n] + x * at[n + 2]; at[n + 1] = at[n + 1] + y * at[n + 2] }
    func zoom(_ x: Double, _ y: Double) { c.zoom(x, y); at[n + 2] = at[n + 2] * x }
    func turn(_ degrees: Double) { c.turn(degrees) }
    func clip(_ x: Double, _ y: Double, _ w: Double, _ h: Double) { c.clip(x, y, x + w, y + h) }
    func clipTo(_ t: Trace) { c.clip(outline(t)) }
    func sees(_ x: Double, _ y: Double, _ w: Double, _ h: Double) -> Bool { !c.misses(x, y, x + w, y + h) }

    func box(_ x: Double, _ y: Double, _ w: Double, _ h: Double, _ colour: Int) { fill.colour(colour); c.box(x, y, x + w, y + h, fill) }
    func fill(_ t: Trace, _ colour: Int) { fill.colour(colour); c.draw(outline(t), fill) }

    func stroke(_ t: Trace, _ colour: Int, _ width: Double, _ from: Double, _ to: Double) {
        stroke.colour(colour)
        stroke.wide(width)
        if from <= 0 && to >= 1 { c.draw(outline(t), stroke); return }
        let whole = OutlineLength(outline(t)), part = Outline()
        whole.part(whole.length * from, whole.length * to, part)
        c.draw(part, stroke)
    }

    private func shaded(_ t: Trace, _ s: Shader) { fill.colour(0xFF000000); fill.shade(s); c.draw(outline(t), fill); fill.shade(nil) }
    private func floats(_ r: Reals) -> Floats {
        let f = Floats(r.count)
        for i in 0..<r.count { f[i] = r[i] }
        return f
    }
    func shade(_ t: Trace, _ colours: Wholes, _ places: Reals, _ ax: Double, _ ay: Double, _ bx: Double, _ by: Double) { shaded(t, .line(ax, ay, bx, by, colours, floats(places))) }
    func glow(_ t: Trace, _ colours: Wholes, _ places: Reals, _ x: Double, _ y: Double, _ r: Double) { shaded(t, .round(x, y, r, colours, floats(places))) }

    func write(_ text: String, _ from: Int, _ to: Int, _ x: Double, _ y: Double, _ face: Face, _ colour: Int) {
        if to <= from { return }
        let p = pens(face)
        p.colour(colour)
        c.write(text, from, to, x, y, p)
    }

    private func whole(_ alpha: Double) -> Int { Int(min(max(alpha, 0), 1) * 255) }
    private func draw(_ b: Bitmap, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double) {
        image.alpha(whole(alpha))
        frame.set(x, y, x + w, y + h)
        c.draw(b, frame, image)
    }

    func pixels(_ p: Pixels, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double) {
        let b = bitmap(p)
        if p.isFresh { b.take(p); p.isFresh = false }
        draw(b, x, y, w, h, alpha)
    }

    func picture(_ p: Picture, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double) {
        guard let l = p as? Loaded, let b = tiny ? l.soft : l.bitmap, !b.isGone else { return }
        draw(b, x, y, w, h, alpha)
    }

    /** The phone keeps what it made of a line. */
    private func outline(_ t: Trace) -> Outline {
        if let o = t.made as? Outline { return o }
        let o = Outline()
        var i = 0
        for k in 0..<t.count {
            switch t.step(k) {
            case 0: o.move(t.at(i), t.at(i + 1)); i += 2
            case 1: o.line(t.at(i), t.at(i + 1)); i += 2
            case 2: o.curve(t.at(i), t.at(i + 1), t.at(i + 2), t.at(i + 3), t.at(i + 4), t.at(i + 5)); i += 6
            default: o.close()
            }
        }
        t.made = o
        return o
    }
}

// ---- values which the app watches, and what stays when it is closed ----

final class ComposeBox<T>: Box {
    private let v: Watched
    init(_ first: T) { v = Watched(first) }
    func get() -> T { _as(v.value) }
    func set(_ n: T) { v.value = n }
}
final class ComposeBoxes: BoxMaker { func make<T>(_ first: T) -> Box<T> { ComposeBox<T>(first) } }

final class Kept: Shelf {
    private let drawer: Drawer
    init(_ c: Context) { drawer = Drawer(c) }

    func read(_ key: String) -> Any? {
        guard let s = drawer.read(key) as? String else { return drawer.read(key) }
        return s.hasPrefix("d:") ? Double(String(s.dropFirst(2))) : String(s.dropFirst(s.hasPrefix("s:") ? 2 : 0))
    }

    func write(_ key: String, _ v: Any?) {
        guard let v else { drawer.empty(key); return }
        if let i = v as? Int { drawer.write(key, i) }
        else if let b = v as? Bool { drawer.write(key, b) }
        else if let d = v as? Double { drawer.write(key, "d:\(d)") }
        else { drawer.write(key, "s:\(v)") }
    }
}

/** Before anything of Swift is made. */
func connect(_ c: Context) {
    boxes = ComposeBoxes()
    shelf = Kept(c)
    printToLog()
}
