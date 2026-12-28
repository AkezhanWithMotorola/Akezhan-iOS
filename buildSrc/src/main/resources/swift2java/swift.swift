// What the translator knows about the library of Swift. Only signatures: the work is done by com.akezhan.swift.
// @java(type, boxed type, class with static methods), @code(expression or getter, setter).

protocol Equatable {}
protocol Hashable: Equatable {}
protocol Comparable: Equatable {}
protocol Numeric: Equatable {}
protocol AdditiveArithmetic: Equatable {}
protocol BinaryInteger: Numeric, Comparable {}
protocol FloatingPoint: Numeric, Comparable {}
protocol Identifiable {}
protocol CustomStringConvertible {}
protocol CustomDebugStringConvertible {}
protocol CaseIterable {}
protocol RawRepresentable {}
protocol Sendable {}
@java("Object", "Object") protocol AnyObject {}
protocol Codable {}
protocol ObservableObject: AnyObject {}
@java("Object", "Object") protocol Any {}
@java("Object", "Object", "Errors") protocol Error { var localizedDescription: String { get } }
protocol LocalizedError: Error {}
@java("Void", "Void") struct Never {}

@java("boolean", "Boolean", "Rt") struct Bool: Hashable, CustomStringConvertible {
    @code("Rt.flip($self)") mutating func toggle()
    @code("Rt.parseBool($0)") init?(_ text: String)
    @code("Rt.chance()") static func random() -> Bool
    @code("Rt.str($self)") var description: String { get }
}

@java("long", "Long", "Numbers") struct Int: Hashable, BinaryInteger, CustomStringConvertible {
    @code("$0") init(_ v: Int)
    @code("(long) $0") init(_ v: Int32)
    @code("$0") init(_ v: Int64)
    @code("Numbers.whole($0)") init(_ v: Double)
    @code("Numbers.whole($0)") init(_ v: Float)
    @code("Numbers.parseInt($0, 10L)") init?(_ text: String)
    @code("Numbers.parseInt($0, $1)") init?(_ text: String, radix: Int)
    @code("Long.MAX_VALUE") static var max: Int { get }
    @code("Long.MIN_VALUE") static var min: Int { get }
    @code("0L") static var zero: Int { get }
    @code("Numbers.random($0)") static func random(in range: Range<Int>) -> Int
    @code("Numbers.random($0)") static func random(in range: ClosedRange<Int>) -> Int
    @code("Math.absExact($self)") var magnitude: Int { get }
    @code("(long) Long.signum($self)") func signum() -> Int
    @code("($self % $0 == 0L)") func isMultiple(of other: Int) -> Bool
    @code("new Tup.Two<>($self / $0, $self % $0)") func quotientAndRemainder(dividingBy other: Int) -> (quotient: Int, remainder: Int)
    @code("Rt.str($self)") var description: String { get }
    @code("(long) Long.bitCount($self)") var nonzeroBitCount: Int { get }
}

@java("long", "Long", "Numbers") struct Int64: Hashable, BinaryInteger, CustomStringConvertible {
    @code("$0") init(_ v: Int)
    @code("(long) $0") init(_ v: Int32)
    @code("Numbers.whole($0)") init(_ v: Double)
    @code("Long.MAX_VALUE") static var max: Int64 { get }
    @code("Rt.str($self)") var description: String { get }
}

@java("int", "Integer", "Numbers") struct Int32: Hashable, BinaryInteger, CustomStringConvertible {
    @code("Math.toIntExact($0)") init(_ v: Int)
    @code("Math.toIntExact($0)") init(_ v: Int64)
    @code("Math.toIntExact(Numbers.whole($0))") init(_ v: Double)
    @code("Integer.MAX_VALUE") static var max: Int32 { get }
    @code("Integer.MIN_VALUE") static var min: Int32 { get }
    @code("Rt.str($self)") var description: String { get }
}

@java("double", "Double", "Numbers") struct Double: Hashable, FloatingPoint, CustomStringConvertible {
    @code("(double) $0") init(_ v: Int)
    @code("(double) $0") init(_ v: Int32)
    @code("(double) $0") init(_ v: Int64)
    @code("(double) $0") init(_ v: Float)
    @code("$0") init(_ v: Double)
    @code("Numbers.parseDouble($0)") init?(_ text: String)
    @code("Math.PI") static var pi: Double { get }
    @code("Double.POSITIVE_INFINITY") static var infinity: Double { get }
    @code("Double.NaN") static var nan: Double { get }
    @code("0.0") static var zero: Double { get }
    @code("Double.MAX_VALUE") static var greatestFiniteMagnitude: Double { get }
    @code("Numbers.random($0)") static func random(in range: ClosedRange<Double>) -> Double
    @code("Numbers.random($0)") static func random(in range: Range<Double>) -> Double
    @code("Numbers.round($self)") func rounded() -> Double
    @code("Numbers.round($self, $0)") func rounded(_ rule: FloatingPointRoundingRule) -> Double
    @code("Math.sqrt($self)") func squareRoot() -> Double
    @code("($self % $0)") func truncatingRemainder(dividingBy other: Double) -> Double
    @code("Math.abs($self)") var magnitude: Double { get }
    @code("Double.isNaN($self)") var isNaN: Bool { get }
    @code("Double.isInfinite($self)") var isInfinite: Bool { get }
    @code("!Double.isInfinite($self) && !Double.isNaN($self)") var isFinite: Bool { get }
    @code("Rt.str($self)") var description: String { get }
}
typealias CGFloat = Double
typealias TimeInterval = Double
typealias Substring = String

@java("float", "Float", "Numbers") struct Float: Hashable, FloatingPoint, CustomStringConvertible {
    @code("(float) $0") init(_ v: Int)
    @code("(float) $0") init(_ v: Double)
    @code("(float) Math.PI") static var pi: Float { get }
    @code("(float) Numbers.round($self)") func rounded() -> Float
    @code("Rt.str($self)") var description: String { get }
}

@java("String", "String") struct FloatingPointRoundingRule: Hashable {
    @code("\"up\"") static var up: FloatingPointRoundingRule { get }
    @code("\"down\"") static var down: FloatingPointRoundingRule { get }
    @code("\"toward\"") static var towardZero: FloatingPointRoundingRule { get }
    @code("\"even\"") static var toNearestOrEven: FloatingPointRoundingRule { get }
    @code("\"away\"") static var toNearestOrAwayFromZero: FloatingPointRoundingRule { get }
}

@java("String", "String", "Str") struct Character: Hashable, Comparable, CustomStringConvertible {
    @code("$0") init(_ text: String)
    var isLetter: Bool { get }
    var isNumber: Bool { get }
    var isWhitespace: Bool { get }
    var isUppercase: Bool { get }
    var isLowercase: Bool { get }
    var isPunctuation: Bool { get }
    var isNewline: Bool { get }
    var wholeNumberValue: Int? { get }
    var asciiValue: Int? { get }
    func uppercased() -> String
    func lowercased() -> String
    @code("$self") var description: String { get }
}

@java("String", "String", "Str") struct CharacterSet {
    @code("\" \\t\"") static var whitespaces: CharacterSet { get }
    @code("\" \\t\\n\\r\"") static var whitespacesAndNewlines: CharacterSet { get }
    @code("\"\\n\\r\"") static var newlines: CharacterSet { get }
    @code("$0") init(charactersIn text: String)
}

/** Letters are what a reader takes for one: an emoji with its colour is one, too. */
@java("String", "String", "Str") @letters struct String: Hashable, Comparable, CustomStringConvertible {
    @java("long", "Long", "Str") struct Index: Hashable, Comparable {}
    @code("\"\"") init()
    @code("$0") init(_ text: String)
    @code("$0") init(_ letter: Character)
    @code("Str.join($0)") init(_ letters: Seq<Character>)
    @code("Rt.str($0)") init(_ v: Any)
    @code("Rt.str($0)") init(describing v: Any)
    @code("Rt.debug($0)") init(reflecting v: Any)
    @code("Str.repeat($0, $1)") init(repeating text: String, count: Int)
    @code("Str.radix($0, $1, false)") init(_ v: Int, radix: Int)
    @code("Str.radix($0, $1, $2)") init(_ v: Int, radix: Int, uppercase: Bool)
    @code("Str.format($0, $1)") init(format: String, _ values: Any...)
    var count: Int { get }
    @code("$self.isEmpty()") var isEmpty: Bool { get }
    var first: Character? { get }
    var last: Character? { get }
    var startIndex: String.Index { get }
    var endIndex: String.Index { get }
    func index(_ i: String.Index, offsetBy n: Int) -> String.Index
    func index(after i: String.Index) -> String.Index
    func index(before i: String.Index) -> String.Index
    func firstIndex(of letter: Character) -> String.Index?
    func lastIndex(of letter: Character) -> String.Index?
    @code("Str.at($self, $0)") subscript(i: String.Index) -> Character { get }
    @code("Str.part($self, $0)") subscript(r: Range<String.Index>) -> String { get }
    @code("Str.part($self, $0)") subscript(r: ClosedRange<String.Index>) -> String { get }
    @code("Str.part($self, $0)") subscript(r: PartialRange<String.Index>) -> String { get }
    @code("$self.toUpperCase(java.util.Locale.ROOT)") func uppercased() -> String
    @code("$self.toLowerCase(java.util.Locale.ROOT)") func lowercased() -> String
    var capitalized: String { get }
    @code("$self.startsWith($0)") func hasPrefix(_ text: String) -> Bool
    @code("$self.endsWith($0)") func hasSuffix(_ text: String) -> Bool
    @code("$self.contains($0)") func contains(_ text: String) -> Bool
    func localizedCaseInsensitiveContains(_ text: String) -> Bool
    func prefix(_ n: Int) -> String
    func suffix(_ n: Int) -> String
    func dropFirst(_ n: Int = 1) -> String
    func dropLast(_ n: Int = 1) -> String
    func reversed() -> [Character]
    func split(separator: Character) -> [String]
    func components(separatedBy text: String) -> [String]
    func replacingOccurrences(of text: String, with other: String) -> String
    func trimmingCharacters(in set: CharacterSet) -> String
    func filter(_ keep: (Character) throws -> Bool) rethrows -> String
    @code("$self") var description: String { get }
    @code("Str.append($self, $0)") mutating func append(_ text: String)
    @code("Str.append($self, $0)") mutating func append(_ letter: Character)
    @code("Str.append($self, Str.join($0))") mutating func append(contentsOf letters: Seq<Character>)
    @code("Str.removeLast($self)") mutating func removeLast() -> Character
    @code("Str.removeFirst($self)") mutating func removeFirst() -> Character
    @code("Str.clear($self)") mutating func removeAll()
}

@java("Seq", "Seq") struct Seq<Element> {
    var count: Int { get }
    var isEmpty: Bool { get }
    var first: Element? { get }
    func map<R>(_ f: (Element) throws -> R) rethrows -> [R]
    func compactMap<R>(_ f: (Element) throws -> R?) rethrows -> [R]
    func flatMap<R>(_ f: (Element) throws -> Seq<R>) rethrows -> [R]
    func filter(_ f: (Element) throws -> Bool) rethrows -> [Element]
    func forEach(_ f: (Element) throws -> Void) rethrows
    func reduce<R>(_ first: R, _ f: (R, Element) throws -> R) rethrows -> R
    func reduce<R>(into first: R, _ f: (inout R, Element) throws -> Void) rethrows -> R
    func contains(_ e: Element) -> Bool where Element: Equatable
    func contains(where f: (Element) throws -> Bool) rethrows -> Bool
    func allSatisfy(_ f: (Element) throws -> Bool) rethrows -> Bool
    func first(where f: (Element) throws -> Bool) rethrows -> Element?
    func sorted() -> [Element] where Element: Comparable
    func sorted(by f: (Element, Element) throws -> Bool) rethrows -> [Element]
    func min() -> Element? where Element: Comparable
    func max() -> Element? where Element: Comparable
    func min(by f: (Element, Element) throws -> Bool) rethrows -> Element?
    func max(by f: (Element, Element) throws -> Bool) rethrows -> Element?
    func enumerated() -> [(offset: Int, element: Element)]
    func reversed() -> [Element]
    func shuffled() -> [Element]
    func randomElement() -> Element?
    func prefix(_ n: Int) -> ArraySlice<Element>
    func prefix(while f: (Element) throws -> Bool) rethrows -> ArraySlice<Element>
    func suffix(_ n: Int) -> ArraySlice<Element>
    func dropFirst(_ n: Int = 1) -> ArraySlice<Element>
    func dropLast(_ n: Int = 1) -> ArraySlice<Element>
    func drop(while f: (Element) throws -> Bool) rethrows -> ArraySlice<Element>
    @code("Str.join($self)") func joined() -> String where Element == String
    @code("Str.join($self, $0)") func joined(separator: String) -> String where Element == String
    func count(where f: (Element) throws -> Bool) rethrows -> Int
    func elementsEqual(_ other: Seq<Element>) -> Bool where Element: Equatable
}

@java("SwiftArray", "SwiftArray") struct Array<Element>: Seq<Element>, Hashable, CustomStringConvertible {
    @code("new SwiftArray<>()") init()
    @code("SwiftArray.from($0)") init(_ all: Seq<Element>)
    @code("Str.letters($0)") init(_ text: String) where Element == Character
    @code("SwiftArray.repeat($0, $1)") init(repeating e: Element, count: Int)
    var last: Element? { get }
    var indices: Range<Int> { get }
    var startIndex: Int { get }
    var endIndex: Int { get }
    @code("$self.get($0)", "$self.set($0, $value)") subscript(i: Int) -> Element { get set }
    @code("$self.slice($0)") subscript(r: Range<Int>) -> ArraySlice<Element> { get }
    @code("$self.slice($0)") subscript(r: ClosedRange<Int>) -> ArraySlice<Element> { get }
    @code("$self.slice($0)") subscript(r: PartialRange<Int>) -> ArraySlice<Element> { get }
    mutating func append(_ e: Element)
    mutating func append(contentsOf all: Seq<Element>)
    mutating func insert(_ e: Element, at i: Int)
    mutating func insert(contentsOf all: Seq<Element>, at i: Int)
    mutating func remove(at i: Int) -> Element
    mutating func remove(atOffsets all: IndexSet)
    mutating func move(fromOffsets all: IndexSet, toOffset i: Int)
    mutating func removeFirst() -> Element
    mutating func removeLast() -> Element
    mutating func removeFirst(_ n: Int)
    mutating func removeLast(_ n: Int)
    mutating func popLast() -> Element?
    mutating func removeAll()
    @code("$self.removeAll()") mutating func removeAll(keepingCapacity: Bool)
    mutating func removeAll(where f: (Element) throws -> Bool) rethrows
    mutating func sort() where Element: Comparable
    mutating func sort(by f: (Element, Element) throws -> Bool) rethrows
    mutating func reverse()
    mutating func shuffle()
    mutating func swapAt(_ i: Int, _ j: Int)
    mutating func reserveCapacity(_ n: Int)
    func firstIndex(of e: Element) -> Int? where Element: Equatable
    func lastIndex(of e: Element) -> Int? where Element: Equatable
    func lastIndex(where f: (Element) throws -> Bool) rethrows -> Int?
    func firstIndex(where f: (Element) throws -> Bool) rethrows -> Int?
    func last(where f: (Element) throws -> Bool) rethrows -> Element?
    func split(separator e: Element) -> [ArraySlice<Element>] where Element: Equatable
    @code("Rt.str($self)") var description: String { get }
}
@java("SwiftArray", "SwiftArray") struct ArraySlice<Element>: Array<Element>, Hashable {}

@java("SwiftArray<Long>", "SwiftArray<Long>") struct IndexSet: Seq<Int>, Hashable {}

@java("SwiftDictionary", "SwiftDictionary") struct Dictionary<Key, Value>: Seq<(key: Key, value: Value)>, Hashable, CustomStringConvertible {
    @code("new SwiftDictionary<>()") init()
    @code("SwiftDictionary.unique($0)") init(uniqueKeysWithValues all: Seq<(Key, Value)>)
    @code("SwiftDictionary.unique($0, $1)") init(_ all: Seq<(Key, Value)>, uniquingKeysWith f: (Value, Value) throws -> Value)
    @code("SwiftDictionary.grouping($0, $1)") init<E>(grouping all: Seq<E>, by f: (E) throws -> Key) where Value == [E]
    var keys: [Key] { get }
    var values: [Value] { get }
    @code("$self.get($0)", "$self.set($0, $value)") subscript(k: Key) -> Value? { get set }
    @code("$self.get($0, $1)", "$self.set($0, $value)") subscript(k: Key, default d: Value) -> Value { get set }
    mutating func updateValue(_ v: Value, forKey k: Key) -> Value?
    mutating func removeValue(forKey k: Key) -> Value?
    mutating func removeAll()
    mutating func merge(_ other: [Key: Value], uniquingKeysWith f: (Value, Value) throws -> Value) rethrows
    func merging(_ other: [Key: Value], uniquingKeysWith f: (Value, Value) throws -> Value) rethrows -> [Key: Value]
    func mapValues<R>(_ f: (Value) throws -> R) rethrows -> [Key: R]
    func compactMapValues<R>(_ f: (Value) throws -> R?) rethrows -> [Key: R]
    @code("$self.filterPairs($0)") func filter(_ f: ((key: Key, value: Value)) throws -> Bool) rethrows -> [Key: Value]
    @code("Rt.str($self)") var description: String { get }
}

@java("SwiftSet", "SwiftSet") struct Set<Element>: Seq<Element>, Hashable, CustomStringConvertible {
    @code("new SwiftSet<>()") init()
    @code("SwiftSet.from($0)") init(_ all: Seq<Element>)
    mutating func insert(_ e: Element)
    mutating func remove(_ e: Element) -> Element?
    mutating func removeAll()
    mutating func formUnion(_ other: Seq<Element>)
    mutating func subtract(_ other: Seq<Element>)
    func union(_ other: Seq<Element>) -> Set<Element>
    func intersection(_ other: Seq<Element>) -> Set<Element>
    func subtracting(_ other: Seq<Element>) -> Set<Element>
    func symmetricDifference(_ other: Seq<Element>) -> Set<Element>
    func isSubset(of other: Set<Element>) -> Bool
    func isSuperset(of other: Set<Element>) -> Bool
    func isDisjoint(with other: Set<Element>) -> Bool
    @code("SwiftSet.from($self.filter($0))") func filter(_ f: (Element) throws -> Bool) rethrows -> Set<Element>
    @code("Rt.str($self)") var description: String { get }
}

@java("SwiftRange", "SwiftRange") struct Range<Bound>: Seq<Bound>, Hashable {
    var lowerBound: Bound { get }
    var upperBound: Bound { get }
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
    @code("$self.has($0)") static func ~=(r: Range<Bound>, e: Bound) -> Bool
}
@java("SwiftRange", "SwiftRange") struct ClosedRange<Bound>: Seq<Bound>, Hashable {
    var lowerBound: Bound { get }
    var upperBound: Bound { get }
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
}
@java("SwiftRange", "SwiftRange") struct PartialRange<Bound> {
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
}

@java("java.util.UUID", "java.util.UUID") struct UUID: Hashable {
    @code("java.util.UUID.randomUUID()") init()
    @code("$self.toString().toUpperCase(java.util.Locale.ROOT)") var uuidString: String { get }
}

@java("Object", "Object") struct AnyHashable: Hashable {}

@java("Rt.Job", "Rt.Job") class Task {
    @code("Rt.job($0)") init(_ f: () throws -> Void)
    @code("Rt.sleep($0 / 1.0e9)") static func sleep(nanoseconds: Int) throws
    @code("Rt.sleep($0)") static func sleep(for time: Duration) throws
    func cancel()
    @code("Rt.stopped()") static var isCancelled: Bool { get }
}
@java("double", "Double") struct Duration: Hashable {
    @code("$0") static func seconds(_ n: Double) -> Duration
    @code("$0 / 1000.0") static func milliseconds(_ n: Double) -> Duration
}

@code("Rt.print($0, \" \", \"\\n\")") func print(_ all: Any...)
@code("Rt.print($0, \" \", $1)") func print(_ all: Any..., terminator: String)
@code("Rt.print($0, $1, \"\\n\")") func print(_ all: Any..., separator: String)
@code("Rt.print($0, $1, $2)") func print(_ all: Any..., separator: String, terminator: String)
@code("Rt.fatal($0)") func fatalError(_ why: String = "") -> Never
@code("Rt.fatal($0)") func preconditionFailure(_ why: String = "") -> Never
@code("Rt.check($0, $1)") func precondition(_ ok: Bool, _ why: String = "")
@code("Rt.check($0, $1)") func assert(_ ok: Bool, _ why: String = "")
@code("Math.abs($0)") func abs(_ v: Int) -> Int
@code("Math.abs($0)") func abs(_ v: Double) -> Double
@code("Math.min($0, $1)") func min(_ a: Int, _ b: Int) -> Int
@code("Math.max($0, $1)") func max(_ a: Int, _ b: Int) -> Int
@code("Math.min($0, $1)") func min(_ a: Double, _ b: Double) -> Double
@code("Math.max($0, $1)") func max(_ a: Double, _ b: Double) -> Double
@code("Rt.min($0, $1)") func min<X>(_ a: X, _ b: X) -> X where X: Comparable
@code("Rt.max($0, $1)") func max<X>(_ a: X, _ b: X) -> X where X: Comparable
@code("Rt.min($0, Rt.min($1, $2))") func min<X>(_ a: X, _ b: X, _ c: X) -> X where X: Comparable
@code("Rt.max($0, Rt.max($1, $2))") func max<X>(_ a: X, _ b: X, _ c: X) -> X where X: Comparable
@code("Rt.swap($0, $1)") func swap<X>(_ a: inout X, _ b: inout X)
@code("SwiftArray.zip($0, $1)") func zip<X, Y>(_ a: Seq<X>, _ b: Seq<Y>) -> [(X, Y)]
@code("SwiftArray.stride($0, $1, $2, false)") func stride(from a: Int, to b: Int, by c: Int) -> [Int]
@code("SwiftArray.stride($0, $1, $2, true)") func stride(from a: Int, through b: Int, by c: Int) -> [Int]
@code("SwiftArray.stride($0, $1, $2, false)") func stride(from a: Double, to b: Double, by c: Double) -> [Double]
@code("SwiftArray.stride($0, $1, $2, true)") func stride(from a: Double, through b: Double, by c: Double) -> [Double]
@code("Math.sqrt($0)") func sqrt(_ v: Double) -> Double
@code("Math.pow($0, $1)") func pow(_ a: Double, _ b: Double) -> Double
@code("Math.sin($0)") func sin(_ v: Double) -> Double
@code("Math.cos($0)") func cos(_ v: Double) -> Double
@code("Math.tan($0)") func tan(_ v: Double) -> Double
@code("Math.atan2($0, $1)") func atan2(_ a: Double, _ b: Double) -> Double
@code("Math.exp($0)") func exp(_ v: Double) -> Double
@code("Math.log($0)") func log(_ v: Double) -> Double
@code("Math.log10($0)") func log10(_ v: Double) -> Double
@code("Math.floor($0)") func floor(_ v: Double) -> Double
@code("Math.ceil($0)") func ceil(_ v: Double) -> Double
@code("Numbers.round($0)") func round(_ v: Double) -> Double
@code("Numbers.hypot($0, $1)") func hypot(_ a: Double, _ b: Double) -> Double
@code("Rt.kind($0)") func type(of v: Any) -> String
