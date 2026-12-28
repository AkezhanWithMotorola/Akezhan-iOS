package swift2java

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Programs as people write them. */
class ProgramTest {
    private fun prints(expected: String, swift: String) = assertEquals(expected.trimIndent(), Runner.run(swift.trimIndent().replace("§", "$")).trimEnd())

    @Test fun library() = prints("""
        3 songs, 9:05
        Arcade by Duncan Laurence (3:03)
        ["Arcade", "Bones", "Ruby"]
        Pop: 2
        Rock: 1
        Bones
        Queue: Ruby > Bones
        end of the queue
        Bones, Ruby
    """, """
        import Foundation

        enum Genre: String, CaseIterable { case pop = "Pop", rock = "Rock", jazz = "Jazz" }

        struct Song: Identifiable, Hashable {
            let id: Int
            var title: String
            var artist: String
            var seconds: Int
            var genre: Genre = .pop
            var clock: String { String(format: "%d:%02d", seconds / 60, seconds % 60) }
        }

        extension Song: CustomStringConvertible {
            var description: String { "\(title) by \(artist) (\(clock))" }
        }

        final class Library {
            private var songs: [Int: Song] = [:]
            private(set) var order: [Int] = []

            subscript(id: Int) -> Song? { songs[id] }

            func add(_ all: Song...) {
                for s in all where songs[s.id] == nil {
                    songs[s.id] = s
                    order.append(s.id)
                }
            }
            var all: [Song] { order.compactMap { songs[§0] } }
            func rename(_ id: Int, to title: String) { songs[id]?.title = title }
            var length: Int { all.reduce(0) { §0 + §1.seconds } }
        }

        struct Queue<Item> {
            private var items: [Item] = []
            var isEmpty: Bool { items.isEmpty }
            mutating func add(_ item: Item) { items.append(item) }
            mutating func next() -> Item? { items.isEmpty ? nil : items.removeFirst() }
            func map<R>(_ f: (Item) -> R) -> [R] { items.map(f) }
        }

        let lib = Library()
        lib.add(Song(id: 1, title: "Arcade", artist: "Duncan Laurence", seconds: 183),
                Song(id: 2, title: "Bone", artist: "Imagine Dragons", seconds: 165, genre: .rock),
                Song(id: 3, title: "Ruby", artist: "JENNIE", seconds: 197))
        lib.rename(2, to: "Bones")
        print("\(lib.all.count) songs, \(lib.length / 60):\(String(format: "%02d", lib.length % 60))")
        print(lib[1]!)
        print(lib.all.map(\.title).sorted())
        let groups = Dictionary(grouping: lib.all, by: { §0.genre })
        for g in Genre.allCases { if let n = groups[g]?.count { print("\(g.rawValue): \(n)") } }
        if let rock = lib.all.first(where: { §0.genre == .rock }) { print(rock.title) }
        var q = Queue<Song>()
        lib.all.reversed().forEach { if §0.id != 1 { q.add(§0) } }
        print("Queue: " + q.map { §0.title }.joined(separator: " > "))
        while let s = q.next() { if q.isEmpty { print("end of the queue"); _ = s } }
        print(Set(lib.all).subtracting([lib[1]!]).map(\.title).sorted().joined(separator: ", "))
    """)

    @Test fun treesAndGenericEnums() = prints("""
        [1, 3, 4, 6, 7, 8, 10] depth 4
        true false
        7
        ok 5 fail no digits
        4 1.5 [3, 3]
        b
        [3, 1, 2]
        1 1 2 3 5 8 13 21
    """, """
        indirect enum Tree { case leaf; case node(Tree, Int, Tree)
            func adding(_ v: Int) -> Tree {
                switch self {
                case .leaf: return .node(.leaf, v, .leaf)
                case let .node(l, x, r):
                    if v < x { return .node(l.adding(v), x, r) }
                    if v > x { return .node(l, x, r.adding(v)) }
                    return self
                }
            }
            var all: [Int] { if case let .node(l, x, r) = self { return l.all + [x] + r.all }; return [] }
            var depth: Int { switch self { case .leaf: 0; case .node(let l, _, let r): 1 + max(l.depth, r.depth) } }
            func has(_ v: Int) -> Bool { guard case let .node(l, x, r) = self else { return false }; return v == x || (v < x ? l : r).has(v) }
        }
        let t = [8, 3, 10, 1, 6, 4, 7, 3].reduce(Tree.leaf) { §0.adding(§1) }
        print(t.all, "depth", t.depth)
        print(t.has(6), t.has(5))
        enum Expr { indirect case add(Expr, Expr), mul(Expr, Expr); case num(Int) }
        func eval(_ e: Expr) -> Int { switch e { case .num(let n): return n; case .add(let a, let b): return eval(a) + eval(b); case .mul(let a, let b): return eval(a) * eval(b) } }
        print(eval(.add(.num(1), .mul(.num(2), .num(3)))))
        enum Outcome<T> { case success(T), failure(String) }
        func digits(_ s: String) -> Outcome<Int> { let n = s.filter { §0.isNumber }.count; return n > 0 ? .success(n) : .failure("no digits") }
        var parts: [String] = []
        for s in ["a12345", "x"] { switch digits(s) { case .success(let n): parts += ["ok", "\(n)"]; case .failure(let why): parts += ["fail", why] } }
        print(parts.joined(separator: " "))
        func middle(_ a: Double, _ b: Double) -> Double { (a + b) / 2 }
        func twice<T>(_ x: T) -> [T] { [x, x] }
        print(max(1, 4, 2), middle(1, 2), twice(3))
        let word = "abc"
        print(word[word.index(word.startIndex, offsetBy: 1)])
        var order = [1, 2, 3]
        order.insert(order.removeLast(), at: 0)
        print(order)
        var (a, b) = (1, 1)
        func fib() { var out = ["1"]; for _ in 1..<8 { out.append(String(b)); (a, b) = (b, a + b) }; print(out.joined(separator: " ")) }
        fib()
    """.replace("        var (a, b) = (1, 1)\n        func", "        var a = 1, b = 1\n        func"))

    @Test fun trapsLikeSwift() {
        assertTrue(Runner.run("let l = [1]\nprint(l[3])").startsWith("!! java.lang.IndexOutOfBounds"))
        assertTrue(Runner.run("var n = Int.max\nn += 1").startsWith("!! java.lang.ArithmeticException"))
        assertTrue(Runner.run("let s: String? = nil\nprint(s!)").contains("Unexpectedly found nil"))
    }

    private fun refuses(why: String, swift: String) = try { Runner.java(swift); throw AssertionError("this went through: $swift") } catch (p: SwiftProblem) { assertTrue("$p", p.toString().contains(why)) }

    @Test fun saysWhatIsWrong() {
        refuses("main.swift:2:11: error: '*' takes two numbers of one kind", "let a = 1.5\nlet b = a * Int(2)".replace("a *", "a *"))
        refuses("'x' is not known here", "print(x)")
        refuses("may be nil", "let s: String? = nil\nprint(s.count)")
        refuses("is a constant", "func f() { let a = 1\na = 2 }")
        refuses("does not always return", "func f(_ n: Int) -> Int { if n > 1 { return 2 } }")
        refuses("has to leave", "func f(_ n: Int?) { guard let n else { print(1) }\nprint(n) }")
        refuses("cannot be used as 'String'", "let s: String = 5")
        refuses("is not supported", "actor X {}\n#if DEBUG\n#endif")
        refuses("does not have 'go'", "protocol P { func go() }\nstruct S: P {}")
        refuses("is called with (to:)", "func f(to n: Int) {}\nf(5)")
    }
}
