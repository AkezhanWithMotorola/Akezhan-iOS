import SwiftUI

// The colours of the system and how a style becomes one. The values are those of OpenSwiftUI (Graphic/Color/SystemColors.swift, MIT).

/// A colour: red, green, blue from 0 to 1 and how much of it there is.
final class Tone {
    let r: Double
    let g: Double
    let b: Double
    let a: Double

    init(_ r: Double, _ g: Double, _ b: Double, _ a: Double = 1) {
        self.r = r
        self.g = g
        self.b = b
        self.a = a
    }

    var argb: Int { (part(a) << 24) | (part(r) << 16) | (part(g) << 8) | part(b) }
    var luminance: Double { 0.299 * r + 0.587 * g + 0.114 * b }

    private func part(_ v: Double) -> Int { Int(max(0, min(1, v)) * 255 + 0.5) }

    func faded(_ by: Double) -> Tone { by == 1 ? self : Tone(r, g, b, a * by) }

    func mixed(_ o: Tone, _ t: Double) -> Tone {
        Tone(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t, a + (o.a - a) * t)
    }

    func same(_ o: Tone) -> Bool { r == o.r && g == o.g && b == o.b && a == o.a }

    static let white = Tone(1, 1, 1)
    static let black = Tone(0, 0, 0)
    static let clear = Tone(0, 0, 0, 0)
}

func tone(hex: Int, _ a: Double = 1) -> Tone {
    Tone(Double((hex >> 16) & 255) / 255, Double((hex >> 8) & 255) / 255, Double(hex & 255) / 255, a)
}

func hueTone(_ h: Double, _ s: Double, _ v: Double, _ a: Double) -> Tone {
    let six = (h - floor(h)) * 6
    let i = Int(floor(six)) % 6
    let f = six - floor(six)
    let p = v * (1 - s)
    let q = v * (1 - s * f)
    let t = v * (1 - s * (1 - f))
    switch i {
    case 0: return Tone(v, t, p, a)
    case 1: return Tone(q, v, p, a)
    case 2: return Tone(p, v, t, a)
    case 3: return Tone(p, q, v, a)
    case 4: return Tone(t, p, v, a)
    default: return Tone(v, p, q, a)
    }
}

/// What a surface is painted with: a colour, colours which run into each other or frosted glass.
final class Ink {
    let kind: Int
    let tones: [Tone]
    var from = "top"
    var to = "bottom"
    var near = 0.0
    var far = 0.0

    static let plain = 0
    static let linear = 1
    static let radial = 2
    static let frost = 3

    init(_ t: Tone) {
        kind = Ink.plain
        tones = [t]
    }

    init(kind: Int, _ tones: [Tone]) {
        self.kind = kind
        self.tones = tones
    }

    var tone: Tone { tones[0] }

    func faded(_ by: Double) -> Ink {
        if kind == Ink.plain { return Ink(tone.faded(by)) }
        let i = Ink(kind: kind, tones.map { $0.faded(by) })
        i.from = from
        i.to = to
        i.near = near
        i.far = far
        return i
    }

    func same(_ o: Ink) -> Bool {
        if kind != o.kind || tones.count != o.tones.count { return false }
        for i in 0..<tones.count where !tones[i].same(o.tones[i]) { return false }
        return from == o.from && to == o.to
    }
}

func systemTone(_ name: String, _ look: Look) -> Tone {
    let dark = look.dark
    switch name {
    case "red": return dark ? tone(hex: 0xFF453A) : tone(hex: 0xFF3B30)
    case "orange": return dark ? tone(hex: 0xFF9F0A) : tone(hex: 0xFF9500)
    case "yellow": return dark ? tone(hex: 0xFFD60A) : tone(hex: 0xFFCC00)
    case "green": return dark ? tone(hex: 0x30D158) : tone(hex: 0x34C759)
    case "mint": return dark ? tone(hex: 0x63E6E2) : tone(hex: 0x00C7BE)
    case "teal": return dark ? tone(hex: 0x40C8E0) : tone(hex: 0x30B0C7)
    case "cyan": return dark ? tone(hex: 0x64D2FF) : tone(hex: 0x32ADE6)
    case "blue": return dark ? tone(hex: 0x0A84FF) : tone(hex: 0x007AFF)
    case "indigo": return dark ? tone(hex: 0x5E5CE6) : tone(hex: 0x5856D6)
    case "purple": return dark ? tone(hex: 0xBF5AF2) : tone(hex: 0xAF52DE)
    case "pink": return dark ? tone(hex: 0xFF375F) : tone(hex: 0xFF2D55)
    case "brown": return dark ? tone(hex: 0xAC8E68) : tone(hex: 0xA2845E)
    case "gray": return tone(hex: 0x8E8E93)
    case "white": return Tone.white
    case "black": return Tone.black
    case "clear": return Tone.clear
    case "shadow": return Tone(0, 0, 0, 0.33)
    case "accent": return look.tint
    case "primary": return look.base?.tone ?? (dark ? Tone.white : Tone.black)
    case "secondary": return label(look, 0.6)
    case "tertiary": return label(look, 0.3)
    case "quaternary": return label(look, dark ? 0.16 : 0.18)
    case "label": return dark ? Tone.white : Tone.black
    case "secondaryLabel": return dark ? tone(hex: 0xEBEBF5, 0.6) : tone(hex: 0x3C3C43, 0.6)
    case "secondarySystemFill": return Tone(120.0 / 255, 120.0 / 255, 128.0 / 255, dark ? 0.32 : 0.16)
    case "systemFill": return Tone(120.0 / 255, 120.0 / 255, 128.0 / 255, dark ? 0.36 : 0.2)
    case "fill": return Tone(120.0 / 255, 120.0 / 255, 128.0 / 255, dark ? 0.32 : 0.16)
    case "faintFill", "tertiarySystemFill": return dark ? Tone(118.0 / 255, 118.0 / 255, 128.0 / 255, 0.24) : Tone(120.0 / 255, 120.0 / 255, 128.0 / 255, 0.12)
    case "ground", "systemBackground": return look.dark ? Tone.black : Tone.white
    case "groupedGround", "systemGroupedBackground": return dark ? Tone.black : tone(hex: 0xF2F2F7)
    case "card", "secondarySystemGroupedBackground": return dark ? tone(hex: 0x1C1C1E) : Tone.white
    case "secondarySystemBackground": return dark ? tone(hex: 0x1C1C1E) : tone(hex: 0xF2F2F7)
    case "tertiarySystemGroupedBackground": return dark ? tone(hex: 0x2C2C2E) : tone(hex: 0xF2F2F7)
    case "raised": return dark ? tone(hex: 0x2C2C2E) : Tone.white
    /// What lies in front in a row of choices.
    case "thumb": return dark ? tone(hex: 0x636366) : Tone.white
    case "separator": return dark ? tone(hex: 0x545458, 0.6) : tone(hex: 0x3C3C43, 0.29)
    default: return look.tint
    }
}

/// `.secondary` and the like: a part of the colour which was set, or the label colours of the system.
private func label(_ look: Look, _ part: Double) -> Tone {
    if let base = look.base { return base.tone.faded(part) }
    return look.dark ? Tone(235.0 / 255, 235.0 / 255, 245.0 / 255, part) : Tone(60.0 / 255, 60.0 / 255, 67.0 / 255, part)
}

func tone(of n: Node?, _ look: Look) -> Tone { n == nil ? look.tint : ink(of: n!, look).tone }

func ink(of n: Node, _ look: Look) -> Ink {
    switch n.kind {
    case "Color":
        let name = n.text(0) ?? "primary"
        if name == "thin" || name == "regular" || name == "thick" {
            let much = name == "thin" ? 0.55 : name == "regular" ? 0.7 : 0.85
            return Ink(kind: Ink.frost, [(look.dark ? tone(hex: 0x252527) : tone(hex: 0xF6F6F8)).faded(much)])
        }
        return Ink(systemTone(name, look))
    case "Color+": return ink(of: n.node(0)!, look).faded(n.number(1) ?? 1)
    case "ColorredGreenBlueOpacity": return Ink(Tone(n.number(0)!, n.number(1)!, n.number(2)!, n.number(3)!))
    case "ColorhueSaturationBrightnessOpacity": return Ink(hueTone(n.number(0)!, n.number(1)!, n.number(2)!, n.number(3)!))
    case "Colorwhite": return Ink(Tone(n.number(0)!, n.number(0)!, n.number(0)!))
    case "LinearGradientcolorsStartPointEndPoint":
        let i = Ink(kind: Ink.linear, n.nodes(0).map { ink(of: $0, look).tone })
        i.from = n.text(1) ?? "top"
        i.to = n.text(2) ?? "bottom"
        return i
    case "RadialGradientcolorsCenterStartRadiusEndRadius":
        let i = Ink(kind: Ink.radial, n.nodes(0).map { ink(of: $0, look).tone })
        i.from = n.text(1) ?? "center"
        i.near = n.number(2) ?? 0
        i.far = n.number(3) ?? 100
        return i
    default: return Ink(look.tint)
    }
}

func isStyle(_ kind: String) -> Bool { kind.hasPrefix("Color") || kind.hasPrefix("LinearGradient") || kind.hasPrefix("RadialGradient") }

/// Where a point of the unit square lies: 0, a half or 1 of the width.
func across(_ a: String) -> Double {
    if a == "leading" || a == "topLeading" || a == "bottomLeading" { return 0 }
    return a == "trailing" || a == "topTrailing" || a == "bottomTrailing" ? 1 : 0.5
}
func down(_ a: String) -> Double {
    if a == "top" || a == "topLeading" || a == "topTrailing" { return 0 }
    return a == "bottom" || a == "bottomLeading" || a == "bottomTrailing" ? 1 : 0.5
}

func paint(_ p: Paper, _ t: Trace, _ i: Ink, _ w: Double, _ h: Double) {
    if i.kind == Ink.plain || i.kind == Ink.frost {
        if i.tone.a > 0 { p.fill(t, i.tone.argb) }
        return
    }
    let n = i.tones.count
    let colours = Wholes(max(2, n))
    let places = Reals(max(2, n))
    for k in 0..<max(2, n) {
        colours[k] = i.tones[min(k, n - 1)].argb
        places[k] = Double(k) / Double(max(1, max(2, n) - 1))
    }
    if i.kind == Ink.linear {
        p.shade(t, colours, places, across(i.from) * w, down(i.from) * h, across(i.to) * w, down(i.to) * h)
    } else {
        if i.far > 0 { for k in 0..<max(2, n) { places[k] = (i.near + (i.far - i.near) * places[k]) / i.far } }
        p.glow(t, colours, places, across(i.from) * w, down(i.from) * h, max(1, i.far))
    }
}
