import SwiftUI

// Buttons, switches, sliders: they are SwiftUI views themselves, as in OpenSwiftUI (View/Toggle/SwitchToggleStyle_Portable.swift, View/Control/Slider/PortableSlider.swift,
// View/Control/Button/BorderedButton*.swift, MIT).

/// A button, and all that behaves like one: a link, a menu, a way to another page.
final class PressPiece: Piece {
    private var on = false
    private let dim = Glide(1)

    /// It gives itself to the row it stands in.
    private var plainInRow: Bool { look.row != nil && look.button as? String == "automatic" }

    private var style: String { look.button as? String ?? "" }
    private var role: String? { node.kind == "Button" ? node.text(1) : nil }

    override func read() {
        let l = look.copy()
        let row = look.row
        l.row = nil
        // A menu beside a button leaves the row to the button.
        if let r = row, plainInRow || node.kind == "Menu" && (r.main == nil || r.main === self) { r.main = self }
        let dresser = look.button as? Dresser
        let red = role == "destructive"
        if red { l.ink = Ink(systemTone("red", l)) } else if style == "borderedProminent" { l.ink = Ink(Tone.white) } else if style == "menu" || plainInRow && !(node.any(0) is String && node.kind == "Button") {
            l.ink = nil
        } else if style != "plain" && dresser == nil { l.ink = Ink(l.tint) }
        l.button = "automatic"
        let label = node.view(0)
        var v: View = label ?? Node.one("Text", "")
        if node.kind == "NavigationLink" && plainInRow { v = LinkRow(label: v) }
        if let d = dresser { v = d.body(v, on) } else {
            let fill = red ? systemTone("red", l) : l.tint
            switch style {
            case "bordered": v = Bordered(label: v, fill: colour(fill.faded(look.dark ? 0.25 : 0.18)))
            case "borderedProminent": v = Bordered(label: v, fill: colour(fill))
            case "glass": v = GlassLabel(label: v)
            case "menu": v = MenuRow(label: v)
            case "tool": v = ToolLabel(label: v)
            default: break
            }
        }
        if !look.on { v = Node.upon(v, "opacity", 0.4) }
        hold(v, l)
    }

    override func left() { if let r = look.row, r.main === self { r.main = nil } }

    override func paint(_ p: Paper) {
        let a = dim.now
        if a < 0.99 { p.layer(-20, -20, w + 40, h + 40, a) }
        paintKids(p)
        if a < 0.99 { p.restore() }
    }

    override var solid: Bool { true }
    override var wants: Bool { true }
    override var taps: Bool { true }

    override func press(_ down: Bool) {
        if on == down { return }
        on = down
        if let r = look.row, plainInRow { r.press(down) } else if look.button is Dresser { screen.outdated(self) } else if style != "plain" || down == false {
            dim.go(down ? (style == "menu" ? 0.6 : 0.45) : 1, down ? nil : Motion("easeOut", 0.25))
        }
    }

    override func tap(_ px: Double, _ py: Double) { go() }

    func go() {
        if !look.on { return }
        phone.buzz("tick")
        let l = look
        switch node.kind {
        case "NavigationLink": l.nav?.push(node.views(1), l)
        case "Menu": screen.menu(self, node.views(1), l, false)
        case "Linkdestination": phone.open(node.text(1) ?? "")
        default: node.act(2)?()
        }
        if node.kind != "Menu" { l.after?() }
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) { tellAsOne(self, "button", to, px, py) { self.go() } }
}

func colour(_ t: Tone) -> Color { Color(red: t.r, green: t.g, blue: t.b, opacity: t.a) }

/// The padding of a bordered button is that of OpenSwiftUI's BorderedButtonSpec.
struct Bordered: View {
    let label: View
    let fill: Color
    var body: some View { VStack { label }.padding(.horizontal, 14).padding(.vertical, 8).background(fill, in: Capsule()) }
}

struct GlassLabel: View {
    let label: View
    var body: some View { VStack { label }.padding(.horizontal, 16).padding(.vertical, 10).glassEffect() }
}

struct ToolLabel: View {
    let label: View
    var body: some View { HStack { label }.font(.system(size: 17, weight: .medium)).frame(minWidth: 44, minHeight: 44) }
}

struct LinkRow: View {
    let label: View
    var body: some View {
        HStack(spacing: 8) {
            label
            Spacer()
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(.tertiary)
        }
    }
}

struct MenuRow: View {
    let label: View
    var body: some View { HStack(spacing: 0) { label; Spacer(minLength: 16) }.font(.system(size: 17)).lineLimit(2).padding(.horizontal, 18).padding(.vertical, 11) }
}

/// Label: an icon and words. In a list the icons stand below each other.
struct LabelView: View {
    let title: View
    let icon: View
    let listed: Bool
    let only: Bool

    var body: some View {
        if only { icon } else if listed {
            HStack(spacing: 14) { icon.foregroundStyle(.tint).frame(width: 26); title }
        } else { HStack(spacing: 7) { icon; title } }
    }
}

struct SwitchRow: View {
    let label: View
    @Binding var isOn: Bool
    let hidden: Bool
    let tint: Color?

    var body: some View {
        if hidden { Switch(isOn: $isOn, tint: tint) } else {
            HStack(spacing: 8) {
                label
                Spacer()
                Switch(isOn: $isOn, tint: tint)
            }
        }
    }
}

/// The switch: the knob of glass grows under the finger and can be pulled across.
struct Switch: View {
    @Binding var isOn: Bool
    let tint: Color?
    @State private var held = false
    @State private var pulled: Double?

    var body: some View {
        let far = 22.0
        let at = pulled ?? (isOn ? far : 0)
        ZStack(alignment: .leading) {
            Capsule().fill(isOn ? (tint ?? .green) : Color("fill"))
            Capsule().fill(.white.opacity(held ? 0.85 : 1))
                .frame(width: 38, height: 24)
                .scaleEffect(held ? 1.22 : 1)
                .shadow(color: .black.opacity(0.18), radius: 4, y: 1)
                .offset(x: 2 + at)
        }
        .frame(width: 64, height: 28)
        .animation(.spring(response: 0.32, dampingFraction: 0.8), value: "\(isOn) \(held) \(pulled != nil)")
        .gesture(DragGesture(minimumDistance: 0)
            .onChanged { g in
                held = true
                let start = isOn ? far : 0
                if abs(g.translation.width) > 3 { pulled = min(far, max(0, start + g.translation.width)) }
            }
            .onEnded { g in
                let new = abs(g.translation.width) > 3 ? (pulled ?? 0) > far / 2 : !isOn
                held = false
                pulled = nil
                if new != isOn {
                    phone.buzz(new ? "on" : "off")
                    isOn = new
                }
            })
    }
}

/// The slider of OpenSwiftUI: a capsule in a GeometryReader and a finger that is followed at once.
struct SliderView: View {
    let value: Binding<Double>
    let low: Double
    let high: Double
    let step: Double?
    let editing: ((Bool) -> Void)?
    let on: Bool
    /// `.sliderThumbVisibility(.hidden)`: a bar which swells under the finger and moves with it, from wherever it is touched.
    let bare: Bool
    @State private var held = false
    @State private var began = 0.0

    var body: some View { bare ? smooth : knob }

    private var part: Double { high > low ? min(1, max(0, (value.wrappedValue - low) / (high - low))) : 0 }

    private var smooth: some View {
        GeometryReader { room in
            let wide = room.size.width
            let thick = held ? 14.0 : 7.0
            ZStack(alignment: .leading) {
                Rectangle().fill(Color("fill"))
                Rectangle().fill(.tint).opacity(held ? 1 : 0.7).frame(width: wide * part)
            }
            .frame(width: wide, height: thick)
            .clipShape(Capsule())
            .frame(width: wide, height: 32)
            .scaleEffect(held ? 1.025 : 1)
            .animation(.spring(response: 0.32, dampingFraction: 0.75), value: held)
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { g in
                    if !held {
                        held = true
                        began = part
                        editing?(true)
                    }
                    value.wrappedValue = low + (high - low) * min(1, max(0, began + g.translation.width / max(1, wide)))
                }
                .onEnded { _ in
                    held = false
                    editing?(false)
                })
        }
        .frame(height: 32)
        .opacity(on ? 1 : 0.35)
    }

    private var knob: some View {
        GeometryReader { room in
            let wide = room.size.width
            let part = high > low ? min(1, max(0, (value.wrappedValue - low) / (high - low))) : 0
            let thick = held ? 9.0 : 6.0
            ZStack(alignment: .leading) {
                Capsule().fill(Color("fill")).frame(width: wide, height: thick)
                Capsule().fill(.tint).frame(width: max(thick, wide * part), height: thick)
                Capsule().fill(.white)
                    .frame(width: 32, height: 20)
                    .shadow(color: .black.opacity(0.25), radius: 4, y: 1)
                    .scaleEffect(held ? 1.2 : 1)
                    .offset(x: (wide - 32) * part)
            }
            .frame(width: wide, height: 32)
            .animation(.spring(response: 0.3, dampingFraction: 0.8), value: held)
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { g in
                    if !held {
                        held = true
                        editing?(true)
                    }
                    let at = min(1, max(0, (g.location.x - 16) / max(1, wide - 32)))
                    var v = low + (high - low) * at
                    if let s = step, s > 0 { v = min(high, low + ((v - low) / s).rounded() * s) }
                    if v != value.wrappedValue {
                        if step != nil { phone.buzz("tick") }
                        value.wrappedValue = v
                    }
                }
                .onEnded { _ in
                    held = false
                    editing?(false)
                })
        }
        .frame(height: 32)
        .opacity(on ? 1 : 0.35)
    }
}

struct StepperView: View {
    let title: View
    let value: Binding<Int>
    let low: Int?
    let high: Int?
    let step: Int

    var body: some View {
        HStack(spacing: 8) {
            title
            Spacer()
            HStack(spacing: 0) {
                part("minus", -step)
                Rectangle().fill(Color("separator")).frame(width: 1, height: 18)
                part("plus", step)
            }
            .buttonStyle(.borderless)
            .background(Color("fill"), in: Capsule())
        }
    }

    private func part(_ icon: String, _ by: Int) -> some View {
        let new = value.wrappedValue + by
        let can = new >= (low ?? Int.min) && new <= (high ?? Int.max)
        return Button { value.wrappedValue = new } label: {
            Image(systemName: icon).font(.system(size: 15, weight: .medium)).foregroundStyle(.primary).frame(width: 47, height: 32)
        }
        .disabled(!can)
    }
}

/// One of the things a Picker offers.
final class Choice {
    let label: View
    let tag: Any?

    init(_ label: View, _ tag: Any?) {
        self.label = label
        self.tag = tag
    }

    static func all(_ s: Seat?) -> [Choice] {
        Slots(s).all.map { Choice($0.view, modifier($0.view, "tag")?.any(0) ?? $0.n) }
    }
}

struct PickerView: View {
    let title: View
    let chosen: Binding<Any?>
    let all: [Choice]
    let style: String
    let hidden: Bool

    var body: some View {
        let at = all.firstIndex { same($0.tag, chosen.wrappedValue) }
        if style == "segmented" { Segments(chosen: chosen, all: all, at: at ?? -1) } else if style == "wheel" {
            Node.one("Wheel", Reel(all, at ?? 0) { chosen.wrappedValue = all[$0].tag })
        } else if style == "inline" {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(0..<all.count) { i in
                    Button { chosen.wrappedValue = all[i].tag } label: {
                        HStack { all[i].label; Spacer(); if i == at { Image(systemName: "checkmark").foregroundStyle(.tint) } }.padding(.vertical, 10)
                    }
                    .buttonStyle(.plain)
                }
            }
        } else {
            HStack(spacing: 8) {
                if !hidden {
                    title
                    Spacer()
                }
                Menu {
                    ForEach(0..<all.count) { i in
                        Button { chosen.wrappedValue = all[i].tag } label: {
                            HStack(spacing: 10) {
                                Image(systemName: "checkmark").font(.system(size: 15, weight: .semibold)).opacity(i == at ? 1 : 0)
                                all[i].label
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        if let i = at { all[i].label }
                        Image(systemName: "chevron.up.chevron.down").font(.system(size: 13, weight: .medium))
                    }
                    .foregroundStyle(.secondary)
                }
                .buttonStyle(.borderless)
            }
        }
    }
}

struct Segments: View {
    let chosen: Binding<Any?>
    let all: [Choice]
    let at: Int

    var body: some View {
        GeometryReader { room in
            let each = (room.size.width - 4) / Double(max(1, all.count))
            ZStack(alignment: .leading) {
                Capsule().fill(Color("faintFill"))
                if at >= 0 {
                    Capsule().fill(Color("thumb"))
                        .shadow(color: .black.opacity(0.12), radius: 4, y: 1)
                        .frame(width: each, height: 32)
                        .offset(x: 2 + each * Double(at))
                        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: at)
                }
                HStack(spacing: 0) {
                    ForEach(0..<all.count) { i in
                        all[i].label
                            .font(.system(size: 14, weight: i == at ? .semibold : .medium))
                            .lineLimit(1)
                            .frame(width: each, height: 36)
                            .onTapGesture { chosen.wrappedValue = all[i].tag }
                    }
                }
                .padding(.leading, 2)
            }
        }
        .frame(height: 36)
    }
}

/// The wheel which turns while one waits: eight petals, each a little paler than the one before.
struct Waiting: View {
    let side: Double

    var body: some View {
        TimelineView(.animation(minimumInterval: 0.09)) { t in
            let n = Int(t.date.timeIntervalSinceReferenceDate / 0.1) % 8
            ZStack {
                ForEach(0..<8) { i in
                    Capsule().fill(.primary.opacity(0.18 + 0.5 * Double((i + 8 - n) % 8) / 7))
                        .frame(width: side * 0.11, height: side * 0.3)
                        .offset(y: -side * 0.33)
                        .rotationEffect(.degrees(Double(i) * 45))
                }
            }
            .frame(width: side, height: side)
        }
    }
}

struct Bar: View {
    let part: Double

    var body: some View {
        GeometryReader { room in
            ZStack(alignment: .leading) {
                Capsule().fill(Color("fill"))
                Capsule().fill(.tint).frame(width: max(5, room.size.width * part)).animation(.easeOut(duration: 0.3), value: part)
            }
        }
        .frame(height: 5)
    }
}

struct Disclosure: View {
    let title: String
    let content: Seat
    @State private var open = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button { withAnimation(.spring(response: 0.4, dampingFraction: 0.9)) { open.toggle() } } label: {
                HStack {
                    Text(title)
                    Spacer()
                    Image(systemName: "chevron.right").font(.system(size: 14, weight: .semibold)).foregroundStyle(.tint).rotationEffect(.degrees(open ? 90 : 0))
                }
            }
            .buttonStyle(.plain)
            if open { given(content) }
        }
    }
}

/// A view which was handed over in braces.
func given(_ s: Seat?) -> View { Node.one("Group", s) }

/// What a control is made of.
final class ControlPiece: Piece {
    override func read() { hold(view(), look) }

    private func title(_ i: Int) -> View { node.view(i) ?? Node.plain("EmptyView") }

    private func view() -> View {
        let n = node
        switch n.kind {
        case "LabelsystemImage": return LabelView(title: title(0), icon: Node.one("ImagesystemName", n.text(1)), listed: look.row != nil, only: look.noLabels)
        case "LabeltitleIcon": return LabelView(title: title(0), icon: title(1), listed: look.row != nil, only: false)
        case "ToggleisOn":
            let own = look.tint.same(screen.tint(look.dark)) ? nil : colour(look.tint)
            return SwitchRow(label: title(0), isOn: n.bools(1)!, hidden: look.noLabels, tint: own)
        case "Slider": return SliderView(value: n.numbers(0)!, low: n.low(1), high: n.high(1), step: n.number(2), editing: n.tells(3), on: look.on, bare: look.noThumb)
        case "Stepper": return StepperView(title: title(0), value: counting(n, 1), low: n.any(2) == nil ? nil : Int(n.low(2)), high: n.any(2) == nil ? nil : Int(n.high(2)), step: n.whole(3) ?? 1)
        case "Picker": return PickerView(title: title(0), chosen: n.anys(1)!, all: Choice.all(n.views(2)), style: look.picker, hidden: look.noLabels)
        case "ProgressView":
            if let v = n.number(1) { return Bar(part: min(1, max(0, v / max(0.000001, n.number(2) ?? 1)))) }
            return n.any(0) == nil ? Waiting(side: 26) : VStack(spacing: 8) { Waiting(side: 26); Text(n.text(0)!).font(.footnote).foregroundStyle(.secondary) }
        case "DisclosureGroupcontent": return Disclosure(title: n.text(0) ?? "", content: n.views(1)!)
        case "TextField": return FieldBox(field: Node.three("Field", n.text(0), n.any(1), n.flag(2)), framed: look.field == "roundedBorder")
        default: return Node.plain("EmptyView")
        }
    }

    override func arrange() {
        for k in kids {
            k.size(w, h)
            k.put((w - k.sw) / 2, (h - k.sh) / 2, k.sw, k.sh)
        }
    }

    override func tell(_ to: Telling, _ px: Double, _ py: Double) {
        let n = node
        if n.kind == "ToggleisOn" {
            tellAsOne(self, "switch", to, px, py) { n.bools(1)!.wrappedValue = !n.bools(1)!.wrappedValue }
            to.all.last!.state = n.bools(1)!.wrappedValue ? "on" : "off"
        } else if n.kind == "Slider" {
            let t = Told(" ", "slider", self, px, py)
            let part = (n.numbers(0)!.wrappedValue - n.low(1)) / max(0.000001, n.high(1) - n.low(1))
            t.state = "\(Int(part * 100)) %"
            to.all.append(t)
        } else { super.tell(to, px, py) }
    }
}

func counting(_ n: Node, _ i: Int) -> Binding<Int> { Binding(get: { wholeOf(n.anys(i)!.wrappedValue) }, set: { n.anys(i)!.wrappedValue = $0 }) }
func wholeOf(_ v: Any?) -> Int { v as? Int ?? 0 }

struct FieldBox: View {
    let field: View
    let framed: Bool

    var body: some View {
        if framed { field.padding(.horizontal, 10).padding(.vertical, 8).background(Color("faintFill"), in: RoundedRectangle(cornerRadius: 10)) } else { field }
    }
}
