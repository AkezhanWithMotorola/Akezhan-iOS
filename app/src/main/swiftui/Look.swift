import SwiftUI

/// What a view inherits from those around it.
final class Look {
    let screen: Screen
    var dark = false
    var tint = Tone(1, 0.2, 0.4)
    /// Set by `.foregroundStyle`: `.secondary` is a part of it.
    var base: Ink?
    /// What letters are written with; a button sets it, too.
    var ink: Ink?
    var size = 17.0
    var weight = 400
    var design = ""
    var slants = false
    var digits = false
    var under = false
    var through = false
    var icon = 1.0
    var align = "leading"
    var lines: Int?
    var between = 0.0
    var on = true
    var noLabels = false
    var noThumb = false
    var button: Any? = "automatic"
    var picker = "menu"
    var field = "plain"
    var progress = "circular"
    var list = "insetGrouped"
    var bare = false
    /// A page which fits as it is does not give way to the finger: `.scrollBounceBehavior(.basedOnSize)`.
    var stiff = false
    /// `.onSubmit`: what the last key of the keyboard does.
    var submit: (() -> Void)?
    /// `.refreshable`: what a list does which is pulled down.
    var refresh: Node?
    var objects: [Any] = []
    var page: PagePiece?
    var nav: NavPiece?
    var leave: (() -> Void)?
    /// Called when a button in a menu or a question was pressed.
    var after: (() -> Void)?
    /// The layer it opens in; nil is the interface itself.
    var layer: LayerPiece?
    /// The row of a list this stands in.
    var row: RowPiece?
    /// The stack it stands in, upright or not, and its gap: a view made of several views lays them out as that does.
    var stack = ""
    var side = "center"
    var gap = 8.0
    /// `.tabViewBottomAccessory`
    var extra: Seat?
    /// What bars cover above and below.
    var top = 0.0
    var bottom = 0.0
    /// `.animation(…, value:)`: how things move in the pass with this number.
    var moves: Motion?
    var movesAt = -1

    init(_ screen: Screen) { self.screen = screen }

    func copy() -> Look {
        let l = Look(screen)
        l.dark = dark
        l.tint = tint
        l.base = base
        l.ink = ink
        l.size = size
        l.weight = weight
        l.design = design
        l.slants = slants
        l.digits = digits
        l.under = under
        l.through = through
        l.icon = icon
        l.align = align
        l.stack = stack
        l.side = side
        l.gap = gap
        l.lines = lines
        l.stiff = stiff
        l.submit = submit
        l.refresh = refresh
        l.between = between
        l.on = on
        l.noLabels = noLabels
        l.noThumb = noThumb
        l.button = button
        l.picker = picker
        l.field = field
        l.progress = progress
        l.list = list
        l.bare = bare
        l.objects = objects
        l.page = page
        l.nav = nav
        l.leave = leave
        l.after = after
        l.row = row
        l.layer = layer
        l.extra = extra
        l.top = top
        l.bottom = bottom
        l.moves = moves
        l.movesAt = movesAt
        return l
    }

    /// For what opens above all others: nothing of the place it was called from but its colours and objects.
    func fresh() -> Look {
        let l = Look(screen)
        l.scheme(dark ? "dark" : "light")
        l.objects = objects
        return l
    }

    /// For the views in a stack.
    func within(_ stack: String, _ side: String, _ gap: Double) -> Look {
        if stack == self.stack && (stack.isEmpty || side == self.side && gap == self.gap) { return self }
        let l = copy()
        l.stack = stack
        l.side = side
        l.gap = gap
        return l
    }

    var face: Face { Face(size, weight, design, slants, digits, under, through) }
    var pen: Ink { ink ?? base ?? Ink(systemTone("primary", self)) }

    func value(_ name: String) -> Any? {
        if name == "colorScheme" { return dark ? "dark" : "light" }
        let go = leave ?? {}
        return name == "dismiss" ? go as Any : nil
    }

    /// Takes over the colours of a page which is always dark or light.
    func scheme(_ s: String) {
        dark = s == "dark"
        tint = screen.tint(dark)
    }

    func font(_ n: Node) {
        if n.kind == "Font+" {
            font(n.node(0)!)
            switch n.text(1) ?? "" {
            case "weight": weight = weightOf(n.text(2) ?? "regular")
            case "italic": slants = true
            default: digits = true
            }
            return
        }
        design = ""
        slants = false
        if let s = n.number(0) {
            size = s
            weight = weightOf(n.text(1) ?? "regular")
            design = n.text(2) ?? ""
            return
        }
        weight = 400
        switch n.text(0) ?? "body" {
        case "largeTitle": size = 34
        case "title": size = 28
        case "title2": size = 22
        case "title3": size = 20
        case "headline":
            size = 17
            weight = 600
        case "callout": size = 16
        case "subheadline": size = 15
        case "footnote": size = 13
        case "caption": size = 12
        case "caption2": size = 11
        default: size = 17
        }
    }
}

func weightOf(_ s: String) -> Int {
    switch s {
    case "ultraLight": return 200
    case "light": return 300
    case "medium": return 500
    case "semibold": return 600
    case "bold": return 700
    case "heavy": return 800
    case "black": return 900
    default: return 400
    }
}

/// A view without the modifiers which only change what it inherits, and what it inherits then.
final class Peeled {
    var view: View
    var look: Look
    private var own = false

    init(_ v: View, _ l: Look) {
        view = v
        look = l
        while let n = view as? Node, let inner = n.of, apply(n) { view = inner }
    }

    private func mine() -> Look {
        if !own {
            look = look.copy()
            own = true
        }
        return look
    }

    private func apply(_ n: Node) -> Bool {
        switch n.kind {
        case "font": if let f = n.node(0) { mine().font(f) }
        case "fontWeight": mine().weight = weightOf(n.text(0) ?? "regular")
        case "italic": mine().slants = true
        case "underline": mine().under = true
        case "strikethrough": mine().through = n.flag(0)
        case "monospacedDigit": mine().digits = true
        case "foregroundStyle":
            guard let s = n.node(0) else { return true }
            let i = ink(of: s, look)
            let name = s.kind == "Color" ? s.text(0) ?? "" : ""
            mine().ink = i
            if name != "primary" && name != "secondary" && name != "tertiary" { mine().base = i }
        case "tint": if let c = n.node(0) { mine().tint = tone(of: c, look) }
        case "multilineTextAlignment": mine().align = n.text(0) ?? "leading"
        case "lineLimit": mine().lines = n.whole(0)
        case "lineSpacing": mine().between = n.number(0) ?? 0
        case "imageScale":
            let s = n.text(0) ?? "medium"
            mine().icon = s == "small" ? 0.8 : s == "large" ? 1.28 : 1
        case "disabled": if n.flag(0) { mine().on = false }
        case "labelsHidden": mine().noLabels = true
        case "sliderThumbVisibility": mine().noThumb = n.text(0) == "hidden"
        case "listStyle": mine().list = n.text(0) ?? "insetGrouped"
        case "scrollBounceBehavior": mine().stiff = n.text(0) == "basedOnSize"
        case "onSubmit": mine().submit = n.act(0)
        case "refreshable": mine().refresh = n
        case "presentationDetents": (look.layer as? SheetLayer)?.stand(n.nodes(0))
        case "presentationDragIndicator": (look.layer as? SheetLayer)?.grip = n.text(0) != "hidden"
        case "scrollContentBackground": mine().bare = n.text(0) == "hidden"
        case "buttonStyle": mine().button = n.any(0)
        case "pickerStyle": mine().picker = n.text(0) ?? "menu"
        case "textFieldStyle": mine().field = n.text(0) ?? "plain"
        case "progressViewStyle": mine().progress = n.text(0) ?? "circular"
        case "environmentObject": mine().objects.append(n.any(0)!)
        case "preferredColorScheme": if let s = n.text(0) {
            mine().scheme(s)
            if let l = look.layer { l.scheme = s } else { look.screen.scheme = s }
        }
        case "navigationTitle": look.page?.setTitle(n.text(0) ?? "")
        case "navigationBarTitleDisplayMode": look.page?.setSmall(n.text(0) == "inline")
        case "toolbarcontent": look.page?.setTools(n, look)
        case "searchabletextPrompt": look.page?.setSearch(n, look)
        case "tag", "tabItemlabel", "badge", "listRowBackground", "listRowSeparator", "swipeActions", "onDeleteperform", "onMoveperform", "id", "zIndex", "layoutPriority", "transition", "contentShape", "resizable": break
        case "accessory": mine().extra = n.views(0)
        case "modifier":
            view = n.dress(n.of!)
            return apply2()
        default: return false
        }
        return true
    }

    /// A modifier of one's own gives a new view, which may be a modified one again.
    private func apply2() -> Bool {
        let p = Peeled(view, look)
        view = p.view
        look = p.look
        return false
    }
}

/// The nearest modifier of this kind which stands on a view, seen from outside.
func modifier(_ v: View?, _ kind: String) -> Node? {
    var x = v as? Node
    while let n = x, let inner = n.of {
        if n.kind == kind { return n }
        x = inner as? Node
    }
    return nil
}

/// One of the views in the braces of another one. Its key stays the same as long as it is the same one.
final class Slot {
    let key: String
    let view: View
    /// Which one it is in its ForEach.
    let n: Int

    init(_ key: String, _ view: View, _ n: Int) {
        self.key = key
        self.view = view
        self.n = n
    }
}

final class Slots {
    var all: [Slot] = []

    init() {}
    init(_ s: Seat?) { add(s, "") }
    init(_ v: View?) { if let v = v { add(v, "", 0) } }

    func add(_ s: Seat?, _ key: String) {
        guard let s = s else { return }
        for i in s.items() { add(i.view, key + "/" + plainText(i.key), 0) }
    }

    /// Group, ForEach and Section have no body of their own: what is in them stands in the view around them.
    func add(_ v: View, _ key: String, _ n: Int) {
        guard let x = v as? Node else {
            all.append(Slot(key, v, n))
            return
        }
        if let inner = x.of {
            var core: View = inner
            while let c = core as? Node, let d = c.of { core = d }
            let kind = (core as? Node)?.kind ?? ""
            if kind != "Group" && kind != "ForEach" {
                let id = x.kind == "id" ? "#" + plainText(x.any(0)) : key
                all.append(Slot(id, v, n))
                return
            }
            let some = Slots()
            some.add(inner, key, n)
            for s in some.all { all.append(Slot(s.key, x.again(s.view), s.n)) }
            return
        }
        switch x.kind {
        case "Group": add(x.views(0), key)
        case "EmptyView": break
        case "ForEach":
            for i in 0..<x.many() {
                let k = key + "." + plainText(x.who(i))
                let items = x.each(i)
                for j in items { add(j.view, items.count == 1 ? k : k + "/" + plainText(j.key), i) }
            }
        default: all.append(Slot(key, v, n))
        }
    }
}
