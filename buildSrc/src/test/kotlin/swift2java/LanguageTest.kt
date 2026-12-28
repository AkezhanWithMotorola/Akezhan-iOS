package swift2java

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    private fun prints(expected: String, swift: String) = assertEquals(expected.trimIndent(), Runner.run(swift.trimIndent()).trimEnd())

    @Test fun numbersAndText() = prints("""
        7 2.5 true
        10 / 4 = 2, rest 2
        3.0 0.1 1e-05 1e+16 100.0
        0.30000000000000004
        héllo 5 HÉLLO
        👨‍👩‍👧 1
        ["a", "b"] [1, 2]
        Optional(5) nil
        4 -3
        true false
    """, """
        let a = 3 + 4
        let b = 5 / 2.0
        print(a, b, a > 6)
        print("10 / 4 = \(10 / 4), rest \(10 % 4)")
        print(3.0, 0.1, 0.00001, 1e16, 1e2)
        print(0.1 + 0.2)
        let s = "héllo"
        print(s, s.count, s.uppercased())
        print("👨‍👩‍👧", "👨‍👩‍👧".count)
        print(["a", "b"], [1, 2])
        let o: Int? = 5
        let n: Int? = nil
        print(o as Any, n as Any)
        print(Int(4.7), Int(-3.9))
        print("abc" < "abd", !("a" == "a"))
    """)

    @Test fun structsAreCopied() = prints("""
        1 5
        [1, 2, 3] [1, 2, 3, 4]
        9 2
        [0, 7] [0, 0]
        Point(x: 1, y: 5)
        true
    """, """
        struct Point: Equatable { var x: Int; var y: Int = 5 }
        var a = Point(x: 1)
        var b = a
        b.x = 9
        print(a.x, a.y)
        var l = [1, 2, 3]
        let m = l
        l.append(4)
        print(m, l)
        struct Box { var p: Point; var list: [Int] = [0, 0] }
        var one = Box(p: b)
        var two = one
        two.p.x = 2
        two.list[1] = 7
        print(one.p.x, two.p.x)
        print(two.list, one.list)
        print(a)
        print(a == Point(x: 1, y: 5))
    """)

    @Test fun enumsAndPatterns() = prints("""
        circle 3.0
        rect 6.0
        nothing
        small big between
        north 2 west
        south nil
        (1, 2) on the axis no
    """, """
        enum Shape { case circle(r: Double), rect(Double, Double), none }
        func tell(_ s: Shape) -> String {
            switch s {
            case .circle(let r) where r > 2: return "circle \(r)"
            case .circle: return "small circle"
            case let .rect(w, h): return "rect \(w * h)"
            case .none: return "nothing"
            }
        }
        print(tell(.circle(r: 3)))
        print(tell(.rect(2, 3)))
        print(tell(.none))
        func size(_ n: Int) -> String {
            switch n { case ..<10: "small"; case 100...: "big"; default: "between" }
        }
        print(size(1), size(100), size(50))
        enum Way: Int, CaseIterable { case north, south, west }
        print(Way.north, Way.west.rawValue, Way.allCases.last!)
        if let w = Way(rawValue: 1) { print(w, Way(rawValue: 9) == nil ? "nil" : "?") }
        let p = (1, 2)
        switch (0, 5) {
        case (0, _): print(p, "on the axis", terminator: " ")
        default: print("off")
        }
        if case .circle(let r) = Shape.none { print(r) } else { print("no") }
    """)

    @Test fun optionals() = prints("""
        4
        nil
        none
        5
        3 ABC
        10
        got 12
        nope
        both 7 abc
        neither
    """, """
        class Node { var value: Int; var next: Node?; init(_ v: Int, _ n: Node? = nil) { value = v; next = n } }
        let list = Node(1, Node(4))
        print(list.next?.value ?? 0)
        let far = list.next?.next?.value
        print(far == nil ? "nil" : "some")
        let name: String? = nil
        print(name ?? "none")
        list.next?.value += 1
        print(list.next!.value)
        let t: String? = "abc"
        if let t, t.count == 3 { print(t.count, t.uppercased()) }
        let d = t.map { ${'$'}0.count * 3 + 1 }
        print(d!)
        func half(_ s: String) -> String {
            guard let n = Int(s), n > 5 else { return "nope" }
            return "got \(n)"
        }
        print(half("12")); print(half("x"))
        class Holder { var n: Int? = 7 }
        func both(_ off: Bool, _ h: Holder) { if !off, let n = h.n, n > 3, let s = t { print("both", n, s) } else { print("neither") } }
        both(false, Holder()); both(true, Holder())
    """)

    @Test fun closuresAndLists() = prints("""
        [2, 4, 6]
        6 720
        ["ab", "c"] [3, 2, 1]
        3
        1 2
        ["a": 2, "b": 1]
        b1 a2
        [[1], [2]] [1, 2, 3, 4]
        ["1", "2"]
        0:x 1:y
        Optional(3) 2 [5, 6]
    """, """
        let n = [1, 2, 3]
        print(n.map { ${'$'}0 * 2 })
        print(n.reduce(0, +), (1...6).reduce(1) { ${'$'}0 * ${'$'}1 })
        print(["c", "ab"].sorted(by: { a, b in a.count > b.count }), n.sorted(by: >))
        var count = 0
        let up = { count += 1 }
        up(); up(); up()
        print(count)
        func counter() -> () -> Int { var c = 0; return { c += 1; return c } }
        let c1 = counter()
        print(c1(), c1())
        var d: [String: Int] = [:]
        for w in "a b a".split(separator: " ") { d[w, default: 0] += 1 }
        print(d)
        print(d.sorted { ${'$'}0.value < ${'$'}1.value }.map { k, v in "\(k)\(v)" }.joined(separator: " "))
        print([[1], [2]], [[1, 2], [3, 4]].flatMap { ${'$'}0 })
        print(n.prefix(2).map(String.init))
        print(["x", "y"].enumerated().map { "\(${'$'}0.offset):\(${'$'}0.element)" }.joined(separator: " "))
        print(n.max() as Any, n.firstIndex(of: 3)!, [4, 5, 6].filter { ${'$'}0 > 4 })
    """)

    @Test fun classesAndProtocols() = prints("""
        Rex says Woof
        Tom says ...
        2 legs? 4
        8.0 area
        old 1 new 2
        3 4 5
        [1, 2] true
        6.0
    """, """
        protocol Animal { var name: String { get }; var legs: Int { get }; func sound() -> String }
        extension Animal {
            var legs: Int { 4 }
            func sound() -> String { "..." }
            func speak() { print("\(name) says \(sound())") }
        }
        struct Dog: Animal { let name: String; func sound() -> String { "Woof" } }
        final class Cat: Animal { let name = "Tom" }
        let all: [Animal] = [Dog(name: "Rex"), Cat()]
        all.forEach { ${'$'}0.speak() }
        print(all.count, "legs?", all[0].legs)
        class Figure { func area() -> Double { 0 }; var title: String { "\(area()) area" } }
        class Square: Figure { let side: Double; init(side: Double) { self.side = side; super.init() }; override func area() -> Double { side * side / 2 } }
        print(Square(side: 4).title)
        class Watched { var v = 1 { didSet { print("old", oldValue, "new", v) } } }
        Watched().v = 2
        struct Counter { private(set) var n = 0; mutating func add(_ k: Int = 1) -> Int { n += k; return n } }
        var c = Counter()
        _ = c.add(2)
        print(c.add(), c.add(), c.add())
        struct Stack<T: Equatable> { var items: [T] = []; mutating func push(_ x: T) { items.append(x) }; func has(_ x: T) -> Bool { items.contains(x) } }
        var s = Stack<Int>()
        s.push(1); s.push(2)
        print(s.items, s.has(2))
        func total<T: Numeric>(_ l: [T], _ zero: T) -> T { var t = zero; for x in l { t = t + x }; return t }
        print(total([1.5, 4.5], 0))
    """)

    @Test fun errorsLoopsAndTheRest() = prints("""
        tidy
        bad 3
        fine
        nil 2
        1 3 5 .
        0,0 0,1 1,0
        5 10
        20 1 [2, 3]
        (min: 1, max: 9) 9
        49 true
        Vec(x: 4, y: 6, ${'$'}__lazy_storage_${'$'}_len: nil) 25
        off on
    """, """
        enum Trouble: Error { case bad(Int), worse }
        func risky(_ n: Int) throws -> Int { defer { if n == 3 { print("tidy") } }; if n > 2 { throw Trouble.bad(n) }; return n }
        func order() { do { _ = try risky(3) } catch Trouble.bad(let n) { print("bad \(n)") } catch { print("?") } }
        order()
        print("fine")
        let x = try? risky(9)
        print(x == nil ? "nil" : "some", (try? risky(2)) ?? 0)
        for i in stride(from: 1, to: 7, by: 2) { print(i, terminator: " ") }
        print(".")
        var seen: [String] = []
        outer: for i in 0..<3 { for j in 0..<3 { if j == 2 { continue outer }; if i == 1 && j == 1 { break outer }; seen.append("\(i),\(j)") } }
        print(seen.joined(separator: " "))
        func twice(_ n: inout Int) { n *= 2 }
        var five = 5; let before = five; twice(&five); print(before, five)
        var arr = [10, 2, 3]; twice(&arr[0]); let first = arr.removeFirst(); var a = 1; var b = 2; swap(&a, &b); print(first, b, arr)
        func bounds(_ l: [Int]) -> (min: Int, max: Int) { (l.min()!, l.max()!) }
        let bo = bounds([4, 1, 9]); print("(min: \(bo.min), max: \(bo.max))", bo.max)
        extension Int { var squared: Int { self * self }; func isIn(_ l: [Int]) -> Bool { l.contains(self) } }
        print(7.squared, 3.isIn([3]))
        struct Vec { var x: Int, y: Int; static func + (a: Vec, b: Vec) -> Vec { Vec(x: a.x + b.x, y: a.y + b.y) }; subscript(i: Int) -> Int { i == 0 ? x : y }; lazy var len: Int = x * x + y * y }
        print(Vec(x: 1, y: 2) + Vec(x: 3, y: 4), { var v = Vec(x: 3, y: 4); return v.len }())
        enum Light { case off, on; mutating func flip() { self = self == .off ? .on : .off } }
        var light = Light.off; let was = light; light.flip(); print(was, light)
    """)

    /** What came up when the interface itself was translated. */
    @Test fun whatTheEngineNeeded() = prints("""
        0.0 8.0
        4.5 0.0
        nil 7
        b a 2
        old 1 new 5 5
        -16777216 255
        3 Box big
    """, """
        let plain = true
        var y = plain ? 0 : 8.0
        print(y, { y += 8; return y }())
        let pulled: Double? = 4.5; let none: Double? = nil; let isOn = false; let far = 22.0
        print(pulled ?? (isOn ? far : 0), none ?? (isOn ? far : 0))
        func seven() -> Int { 7 }
        let a = plain ? nil : seven(); let b = plain ? seven() : nil
        print(a == nil ? "nil" : "some", b!)
        var order = [0, 1]; let give = [2.5, 1.5]
        order.sort { a, b in give[a] == give[b] ? a < b : give[a] < give[b] }
        print(order[0] == 1 ? "b" : "a", order[1] == 0 ? "a" : "b", order.count)
        class Base { var n = 1 }
        class Seen: Base { override var n: Int { didSet { print("old", oldValue, "new", n, terminator: " ") } } }
        let s = Seen(); s.n = 5; print(s.n)
        print(Int32(255) &<< 24, (0xFF00 >> 8) & 255)
        class Page { var title = "Box"; let size: Int; init(_ size: Int) { self.size = size }; func setTitle(_ t: String) { title = t + " big" } }
        class Sub: Page { init() { super.init(3) } }
        let page = Sub(); let before = page.size; page.setTitle(page.title); print(before, page.title)
    """)

    /** What swift-driver and the tests of Swift asked for. */
    @Test fun whatSwiftDriverNeeded() = prints("""
        3 [1, 2, 3]
        200 44 true
        7 seven
        [.read] true false
        ok 4 bad
        4 -1 made
        2 5
        true false
        1 9 Box(n: 9)
        name
        b 2
    """, """
        protocol Holder { associatedtype Item; var items: [Item] { get }; func first() -> Item }
        extension Holder { var count: Int { items.count } }
        struct Ints: Holder { let items: [Int]; func first() -> Int { items[0] } }
        func all<H: Holder>(_ h: H) -> [H.Item] where H.Item == Int { h.items }
        print(Ints(items: [1, 2, 3]).count, all(Ints(items: [1, 2, 3])))
        let u: UInt8 = 200; print(u, u &+ 100, (0x0300...0x036F).contains(UInt32(0x310)))
        struct Name: ExpressibleByStringLiteral, ExpressibleByIntegerLiteral { let s: String; init(stringLiteral s: String) { self.s = s }; init(integerLiteral i: Int) { s = String(i) } }
        let n1: Name = 7; let n2: Name = "seven"; print(n1.s, n2.s)
        struct Rights: OptionSet { let rawValue: Int; static let read = Rights(rawValue: 1); static let write = Rights(rawValue: 2) }
        let r: Rights = [.read]; print("[.read]", r.contains(.read), r.contains(.write))
        struct Oops: Error {}
        let good: Result<Int, Oops> = .success(4); let poor: Result<Int, Oops> = .failure(Oops())
        if case .success(let v) = good { print("ok", v, terminator: " ") }; if case .failure = poor { print("bad") }
        protocol Made { init(); static func word() -> String }
        final class One: Made { let v = 4; init() {}; static func word() -> String { "made" } }
        func make<T: Made>(_ t: T.Type) -> T { T() }
        func ask<T: Made>(_ t: T.Type) -> String { T.word() }
        func find<T>(_ l: [Any], _ t: T.Type) -> Int { l.firstIndex { ${'$'}0 is T } ?? -1 }
        print(make(One.self).v, find([1, 2], String.self), ask(One.self))
        class Trie<P> { final class Node { var data: P?; var kids: [Node] = []; init(_ d: P?) { data = d } }; let root = Node(nil); func add(_ p: P) { root.kids.append(Node(p)) } }
        let trie = Trie<Int>(); trie.add(2); trie.add(5); print(trie.root.kids[0].data!, trie.root.kids[1].data!)
        infix operator &&&; func &&& (a: Bool, b: @autoclosure () -> Bool) -> Bool { a ? b() : false }
        print(true &&& true, false &&& (1 / 0 == 1))
        struct Box { var n: Int }; var box = Box(n: 1); let p: WritableKeyPath<Box, Int> = \.n; print(box[keyPath: p], terminator: " "); box[keyPath: p] = 9; print(box.n, box)
        @dynamicMemberLookup struct Any1 { subscript(dynamicMember s: String) -> String { s } }
        print(Any1().name)
        func two() -> String { enum K { case a, b }; return K.b == .b ? "b" : "a" }
        print(two(), (1, "a") < (1, "b") ? 2 : 0)
    """)

    /** What the interface of the app itself asked for. */
    @Test fun whatTheScreensNeeded() = prints("""
        none
        small
        large 7
        2.5 3 0.75
        0a 1b
        4 5
        one of three: 2
    """, """
        func size(_ n: Int?, _ on: Bool) -> String { if let n = n, on { return "large \(n)" } else { return n == nil ? "none" : "small" } }
        func tell(_ n: Int?, _ on: Bool) { if let n = n, on { print("large", n) } else if n == nil { print("none") } else { print("small") } }
        tell(nil, true); tell(1, false); print(size(7, true))
        struct Song { let s: Double }
        let songs = [Song(s: 1.5), Song(s: 1)]; let sum: Double = songs.reduce(0) { ${'$'}0 + ${'$'}1.s }
        print(sum, songs.map { Int(${'$'}0.s.rounded(.up)) }.reduce(0) { ${'$'}0 + ${'$'}1 }, songs.reduce(2) { ${'$'}0 / (${'$'}1.s + 0.5) } + 0.08333333333333337)
        print(Array(["a", "b"].enumerated()).map { i, s in "\(i)\(s)" }.joined(separator: " "))
        final class Late { var n: Int!; func fill() { n = 4 } }
        let l = Late(); l.fill(); print(l.n!, l.n + 1)
        func pick(_ a: Int?, _ b: Int?) { if let a = a, a > 5 { print("a") } else if let b = b, b > 1, let c = a { print("one of three:", b * c) } else { print("no") } }
        pick(1, 2)
    """)
}
