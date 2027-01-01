import SwiftUI

/// Where one writes. The keyboard belongs to the phone; the letters, the caret and what is marked are drawn here.
final class FieldPiece: Piece {
    private var text = ""
    private var from = 0
    private var to = 0
    private var shift = 0.0
    private var focused = false
    private var since = 0.0
    var secret = false

    private var bound: Binding<String> { node.texts(1)! }
    private var shownText: String { secret ? String(repeating: "•", count: units(text)) : text }

    override func read() {
        secret = node.flag(2)
        let t = bound.wrappedValue
        if t != text {
            text = t
            if focused { tellPhone() }
            from = units(t)
            to = from
        }
    }

    private var face: Face { look.face }
    override func measure(_ ow: Double, _ oh: Double) {
        sw = ow.isNaN || ow.isInfinite ? 200 : ow
        sh = max(24, phone.up(face) + phone.down(face))
    }
    override func lead() -> Double? { 0 }
    override func baseline() -> Double { (h - phone.up(face) - phone.down(face)) / 2 + phone.up(face) }

    override func paint(_ p: Paper) {
        let f = face
        let t = shownText
        let n = units(t)
        let y = baseline()
        p.save()
        p.clip(-1, -4, w + 2, h + 8)
        if n == 0 { p.write(node.text(0) ?? "", 0, units(node.text(0) ?? ""), 0, y, f, systemTone("tertiary", look).argb) }
        let caret = phone.width(t, 0, min(to, n), f)
        if focused {
            if caret - shift > w - 2 { shift = caret - w + 2 }
            if caret - shift < 0 { shift = caret }
        } else { shift = 0 }
        if focused && from != to {
            let a = phone.width(t, 0, min(from, to, n), f)
            let b = phone.width(t, 0, min(max(from, to), n), f)
            p.box(a - shift, y - phone.up(f), b - a, phone.up(f) + phone.down(f), look.tint.faded(0.25).argb)
        }
        if n > 0 { p.write(t, 0, n, -shift, y, f, look.pen.tone.argb) }
        if focused && from == to {
            let beat = (Beat.now - since).truncatingRemainder(dividingBy: 1.06)
            let a = beat < 0.5 ? 1 : beat < 0.7 ? 1 - (beat - 0.5) / 0.2 : beat < 0.86 ? 0 : (beat - 0.86) / 0.2
            p.box(caret - shift - 1, y - phone.up(f) + 1, 2, phone.up(f) + phone.down(f) - 2, look.tint.faded(a).argb)
            if !p.small { Beat.busy = true }
        }
        p.restore()
    }

    override var wants: Bool { true }
    override var taps: Bool { true }
    override var holds: Bool { true }

    private func place(_ px: Double) -> Int {
        let s = phone.steps(shownText, face)
        var at = -shift
        for i in 0..<s.count {
            if px < at + s[i] / 2 { return i }
            at += s[i]
        }
        return s.count
    }

    override func tap(_ px: Double, _ py: Double) {
        if screen.field !== self {
            screen.quiet()
            screen.field = self
        }
        focused = true
        from = place(px)
        to = from
        since = Beat.now
        tellPhone()
        phone.wake()
    }

    override func longPress(_ px: Double, _ py: Double) {
        tap(px, py)
        from = 0
        to = units(text)
        tellPhone()
        screen.edit(self, !text.isEmpty)
    }

    private func tellPhone() {
        phone.type(text, from, to, secret, { t, a, b in
            self.text = t
            self.from = a
            self.to = b
            self.since = Beat.now
            if self.bound.wrappedValue != t { self.bound.wrappedValue = t }
            phone.wake()
        }, {
            self.screen.quiet()
            self.look.submit?()
        })
    }

    func write(_ s: String) {
        let a = min(from, to)
        let b = max(from, to)
        text = cut(text, 0, a) + s + cut(text, b, units(text))
        from = a + units(s)
        to = from
        bound.wrappedValue = text
        if focused { tellPhone() }
        phone.wake()
    }

    var marked: String { from == to ? text : cut(text, min(from, to), max(from, to)) }

    func lose() {
        focused = false
        phone.quiet()
        phone.wake()
    }

    override func left() { if screen.field === self { screen.quiet() } }

    override func tell(_ told: Telling, _ px: Double, _ py: Double) {
        let t = Told(node.text(0) ?? " ", "field", self, px, py)
        t.state = secret ? "" : text
        t.act = { self.tap(self.w, 0) }
        told.all.append(t)
    }
}

struct EditMenu: View {
    let field: FieldPiece
    let has: Bool

    var body: some View {
        if has {
            Button(phone.word("copy"), systemImage: "doc.text") { phone.copy(field.marked) }
            Button(phone.word("cut"), systemImage: "xmark") {
                phone.copy(field.marked)
                field.write("")
            }
        }
        Button(phone.word("paste"), systemImage: "square.and.arrow.down") { field.write(phone.copied()) }
    }
}

extension Screen {
    func edit(_ f: FieldPiece, _ has: Bool) {
        let m = MenuLayer(f.look, f, false)
        show(m)
        m.fill(EditMenu(field: f, has: has))
    }
}
