// What the engine of the interface (src/main/swift/UI) is given by the phone: a canvas, the font, the clock. Everything on the screen is drawn in Swift.

/** What SwiftUI code becomes: a kind and what it was given. */
@java("Node", "Node") final class Node: View {
    @code("$self.kind") var kind: String { get }
    @code("$self.of") var of: View? { get }
    @code("(long) $self.args.length") var count: Int { get }
    func any(_ i: Int) -> Any?
    func text(_ i: Int) -> String?
    func number(_ i: Int) -> Double?
    func whole(_ i: Int) -> Int?
    func flag(_ i: Int) -> Bool
    func node(_ i: Int) -> Node?
    func view(_ i: Int) -> View?
    func views(_ i: Int) -> Seat?
    func act(_ i: Int) -> (() -> Void)?
    func hears(_ i: Int) -> ((Any?, Any?) -> Void)?
    func tells(_ i: Int) -> ((Bool) -> Void)?
    func place(_ i: Int) -> ((IndexSet) -> Void)?
    func drags(_ i: Int) -> ((Drag) -> Void)?
    func bools(_ i: Int) -> Binding<Bool>?
    func numbers(_ i: Int) -> Binding<Double>?
    func texts(_ i: Int) -> Binding<String>?
    func anys(_ i: Int) -> Binding<Any?>?
    func nodes(_ i: Int) -> [Node]
    func low(_ i: Int) -> Double
    func high(_ i: Int) -> Double
    /** ForEach: how many there are, who they are and what stands for each. */
    func many() -> Int
    func who(_ n: Int) -> Any?
    func each(_ n: Int) -> [Item]
    /** GeometryReader and the like. */
    func with(_ given: Any) -> [Item]
    func dress(_ v: View) -> View
    func again(_ v: View) -> Node
    @code("Node.of($0)") static func plain(_ kind: String) -> Node
    @code("Node.of($0, $1)") static func one(_ kind: String, _ a: Any?) -> Node
    @code("Node.of($0, $1, $2)") static func two(_ kind: String, _ a: Any?, _ b: Any?) -> Node
    @code("Node.of($0, $1, $2, $3)") static func three(_ kind: String, _ a: Any?, _ b: Any?, _ c: Any?) -> Node
    @code("Node.mod($0, $1, $2)") static func upon(_ v: View, _ kind: String, _ a: Any?) -> Node
}
/** The braces of a view builder. */
@java("Content0", "Content0") final class Seat { @code("Views.all($self)") func items() -> [Item] }
@java("Views.Item", "Views.Item") final class Item {
    @code("$self.key") var key: Any { get }
    @code("$self.view") var view: View { get }
}
@java("Drag", "Drag") final class Drag {
    @code("new Drag($0, $1, $2, $3, $4, $5)") init(_ x: Double, _ y: Double, _ fromX: Double, _ fromY: Double, _ vx: Double, _ vy: Double)
}

/** Keeps what a view remembers. */
@java("Keeper", "Keeper") final class Keeper {
    @code("new Keeper()") init()
    /** Reads the body; `look` answers for \.colorScheme and the like. */
    func read(_ v: View, _ objects: [Any], _ look: (String) -> Any?) -> View
}
@java("ButtonStyle", "ButtonStyle") final class Dresser { @code("$self.makeBodyConfiguration(new ButtonStyleConfiguration($0, $1))") func body(_ label: View, _ pressed: Bool) -> View }

@java("Face", "Face") final class Face: Hashable {
    @code("new Face($0, $1, $2, $3, $4, $5, $6)") init(_ size: Double, _ weight: Int, _ design: String, _ slants: Bool, _ digits: Bool, _ under: Bool, _ through: Bool)
    @code("$self.size") var size: Double { get }
    @code("$self.weight") var weight: Int { get }
    @code("$self.design") var design: String { get }
    @code("$self.slants") var slants: Bool { get }
    @code("$self.digits") var digits: Bool { get }
    @code("$self.under") var under: Bool { get }
    @code("$self.through") var through: Bool { get }
    /** What the phone made of it. */
    @code("$self.made", "$self.made = $value") var made: Any? { get set }
}
/** A line which is drawn: the canvas keeps what it made of it. */
@java("Trace", "Trace") final class Trace {
    @code("new Trace()") init()
    func move(_ x: Double, _ y: Double)
    func line(_ x: Double, _ y: Double)
    func curve(_ ax: Double, _ ay: Double, _ bx: Double, _ by: Double, _ x: Double, _ y: Double)
    func close()
    @code("$self.made", "$self.made = $value") var made: Any? { get set }
    @code("(long) $self.count") var count: Int { get }
    /** 0 move, 1 line, 2 curve, 3 close */
    @code("(long) $self.steps[(int) ($0)]") func step(_ i: Int) -> Int
    @code("$self.at[(int) ($0)]") func at(_ i: Int) -> Double
}
/** Points of 0xAABBGGRR, the alpha multiplied in. */
@java("Pixels", "Pixels") final class Pixels {
    @code("new Pixels($0, $1)") init(_ width: Int, _ height: Int)
    @code("$self.width") var width: Int { get }
    @code("$self.height") var height: Int { get }
    @code("$self.at[(int) (long) ($0)]", "$self.at[(int) (long) ($0)] = (int) (long) ($value)") subscript(i: Int) -> Int { get set }
    @code("$self.made", "$self.made = $value") var made: Any? { get set }
    @code("$self.fresh", "$self.fresh = $value") var isFresh: Bool { get set }
    /** What was drawn here has changed. */
    func changed()
    func wipe()
}
@java("Reals", "Reals") final class Reals {
    @code("new Reals($0)") init(_ count: Int)
    @code("$self.count") var count: Int { get }
    @code("$self.at[(int) (long) ($0)]", "$self.at[(int) (long) ($0)] = ($value)") subscript(i: Int) -> Double { get set }
}
@java("Wholes", "Wholes") final class Wholes {
    @code("new Wholes($0)") init(_ count: Int)
    @code("$self.count") var count: Int { get }
    @code("$self.at[(int) (long) ($0)]", "$self.at[(int) (long) ($0)] = (int) (long) ($value)") subscript(i: Int) -> Int { get set }
}

@face @java("Paper", "Paper") protocol Paper {
    func save()
    func restore()
    func move(_ x: Double, _ y: Double)
    func zoom(_ x: Double, _ y: Double)
    func turn(_ degrees: Double)
    /** Until `restore` everything becomes one picture, which is shown with this alpha. */
    func layer(_ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double)
    func clip(_ x: Double, _ y: Double, _ w: Double, _ h: Double)
    func clipTo(_ t: Trace)
    func sees(_ x: Double, _ y: Double, _ w: Double, _ h: Double) -> Bool
    func box(_ x: Double, _ y: Double, _ w: Double, _ h: Double, _ colour: Int)
    func fill(_ t: Trace, _ colour: Int)
    func stroke(_ t: Trace, _ colour: Int, _ width: Double, _ from: Double, _ to: Double)
    func shade(_ t: Trace, _ colours: Wholes, _ places: Reals, _ ax: Double, _ ay: Double, _ bx: Double, _ by: Double)
    func glow(_ t: Trace, _ colours: Wholes, _ places: Reals, _ x: Double, _ y: Double, _ r: Double)
    func write(_ text: String, _ from: Int, _ to: Int, _ x: Double, _ y: Double, _ face: Face, _ colour: Int)
    func pixels(_ p: Pixels, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double)
    func picture(_ p: Picture, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ alpha: Double)
    /** Paints the pixels only: no glass, no blur of its own. */
    @code("$self.small()") var small: Bool { get }
    /** Where its corner lies on the screen just now. */
    @code("$self.x()") var x: Double { get }
    @code("$self.y()") var y: Double { get }
}
@face @java("Picture", "Picture") protocol Picture {
    @code("$self.width()") var width: Double { get }
    @code("$self.height()") var height: Double { get }
}

@face @java("Phone", "Phone") protocol Phone {
    func width(_ text: String, _ from: Int, _ to: Int, _ face: Face) -> Double
    /** How far the pen goes for every char, zero for those which belong to the one before. */
    func steps(_ text: String, _ face: Face) -> Reals
    func up(_ face: Face) -> Double
    func down(_ face: Face) -> Double
    /** Runs `body` and calls `stale` once when something changes which it has read. */
    func watch(_ who: Any, _ stale: () -> Void, _ body: () -> Void)
    func forget(_ who: Any)
    func nap(_ seconds: Double)
    func wake()
    func picture(_ name: String, _ side: Double, _ ready: () -> Void) -> Picture?
    /** A canvas which paints into the pixels, `scale` of them for one point; `dry` puts them there. */
    func paint(_ p: Pixels, _ scale: Double, _ x: Double, _ y: Double) -> Paper
    func dry(_ p: Pixels)
    func buzz(_ kind: String)
    /// The finger belongs to this place: whatever it lies in must not take it away.
    func keep()
    func open(_ url: String)
    func type(_ text: String, _ from: Int, _ to: Int, _ secret: Bool, _ changed: (String, Int, Int) -> Void, _ done: () -> Void)
    func quiet()
    func copy(_ text: String)
    func copied() -> String
    func later(_ f: () -> Void)
    /** "back", "cancel", "delete", "copy", "paste", "done" in the language of the app. */
    func word(_ name: String) -> String
    func say(_ aloud: String)
}
@java("Element", "Element") final class Element {
    @code("new Element($0, $1, $2, $3, $4, $5, $6, $7)") init(_ id: Int, _ label: String, _ role: String, _ state: String, _ x: Double, _ y: Double, _ w: Double, _ h: Double)
}
@code("Phones.phone", "Phones.phone = $value") var phone: Phone { get set }
@code("Phones.second()") func seconds() -> Double
@code("Anim.now()") func animationNow() -> Node?
@code("Views.sort($0)") func sort(of v: View) -> String
@code("Rt.eq($0, $1)") func same(_ a: Any?, _ b: Any?) -> Bool
@code("Views.job($0)") func job(_ n: Node) -> Task
@code("new CGSize($0, $1)") func extent(_ w: Double, _ h: Double) -> CGSize
@code("new GeometryProxy($0, $1)") func proxy(_ w: Double, _ h: Double) -> Any
@code("new TimelineContext($0)") func moment(_ t: Double) -> Any
@code("Views.reader($0)") func proxy(_ go: (Any?, String?) -> Void) -> Any
@code("Views.shaped($0)") func plainText(_ v: Any?) -> String
@code("(long) $0.charAt((int) (long) ($1))") func unit(_ s: String, _ i: Int) -> Int
@code("(long) $0.length()") func units(_ s: String) -> Int
@code("$0.substring((int) (long) ($1), (int) (long) ($2))") func cut(_ s: String, _ from: Int, _ to: Int) -> String
@code("SwiftArray.of($0)") func places(_ n: Int) -> IndexSet
