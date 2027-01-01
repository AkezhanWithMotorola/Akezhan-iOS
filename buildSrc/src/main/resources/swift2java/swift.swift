// What the translator knows about the library of Swift. Only signatures: the work is done by com.akezhan.swift.
// @java(type, boxed type, class with static methods), @code(expression or getter, setter).

protocol Equatable {}
protocol Hashable: Equatable {}
protocol Comparable: Equatable {}
protocol Numeric: Equatable {}
protocol AdditiveArithmetic: Equatable {}
protocol BinaryInteger: Numeric, Comparable {}
protocol FloatingPoint: Numeric, Comparable {}
protocol FixedWidthInteger: BinaryInteger {}
protocol SignedNumeric: Numeric {}
protocol SignedInteger: BinaryInteger, SignedNumeric {}
protocol UnsignedInteger: BinaryInteger {}
protocol BinaryFloatingPoint: FloatingPoint, SignedNumeric {}
protocol Strideable: Comparable {}
protocol LosslessStringConvertible {}
protocol ExpressibleByNilLiteral {}
protocol ExpressibleByBooleanLiteral {}
protocol ExpressibleByIntegerLiteral {}
protocol ExpressibleByFloatLiteral: ExpressibleByIntegerLiteral {}
protocol ExpressibleByUnicodeScalarLiteral {}
protocol ExpressibleByExtendedGraphemeClusterLiteral {}
protocol ExpressibleByStringLiteral {}
protocol ExpressibleByStringInterpolation: ExpressibleByStringLiteral {}
protocol ExpressibleByArrayLiteral {}
protocol ExpressibleByDictionaryLiteral {}
protocol OptionSet: Hashable, ExpressibleByArrayLiteral {}
protocol SetAlgebra: Equatable, ExpressibleByArrayLiteral {}
typealias KeyPath<Root, Value> = (Root) -> Value
/** Reads and writes. */
@java("Path", "Path") struct WritableKeyPath<Root, Value> {}
typealias ReferenceWritableKeyPath<Root, Value> = WritableKeyPath<Root, Value>
typealias Escapable = Sendable
typealias CVarArg = Any
typealias StringProtocol = String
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

@java("long", "Long", "Numbers") struct Int: Hashable, FixedWidthInteger, SignedNumeric, CustomStringConvertible {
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
    @code("Numbers.random($0, $1)") static func random<G>(in range: Range<Int>, using g: inout G) -> Int where G: RandomNumberGenerator
    @code("Numbers.random($0, $1)") static func random<G>(in range: ClosedRange<Int>, using g: inout G) -> Int where G: RandomNumberGenerator
    @code("Numbers.random($0)") static func random(in range: ClosedRange<Int>) -> Int
    @code("Math.absExact($self)") var magnitude: Int { get }
    @code("(long) Long.signum($self)") func signum() -> Int
    @code("($self % $0 == 0L)") func isMultiple(of other: Int) -> Bool
    @code("new Tup.Two<>($self / $0, $self % $0)") func quotientAndRemainder(dividingBy other: Int) -> (quotient: Int, remainder: Int)
    @code("Rt.str($self)") var description: String { get }
    @code("(long) Long.bitCount($self)") var nonzeroBitCount: Int { get }
    @code("0L") init()
    @code("$self") var littleEndian: Int { get }
    @code("Long.reverseBytes($self)") var bigEndian: Int { get }
    @code("Long.reverseBytes($self)") var byteSwapped: Int { get }
    @code("Numbers.wide(\"Int\", $self, $0)") func multipliedFullWidth(by other: Int) -> (high: Int, low: UInt)
    @code("64L") static var bitWidth: Int { get }
    @code("64L") var bitWidth: Int { get }
    @code("Numbers.leading($self, 64L)") var leadingZeroBitCount: Int { get }
    @code("Numbers.trailing($self, 64L)") var trailingZeroBitCount: Int { get }
    @code("Numbers.over(\"Int\", '+', $self, $0)") func addingReportingOverflow(_ other: Int) -> (partialValue: Int, overflow: Bool)
    @code("Numbers.over(\"Int\", '-', $self, $0)") func subtractingReportingOverflow(_ other: Int) -> (partialValue: Int, overflow: Bool)
    @code("Numbers.over(\"Int\", '*', $self, $0)") func multipliedReportingOverflow(by other: Int) -> (partialValue: Int, overflow: Bool)
    @code("($self + $0)") func advanced(by n: Int) -> Int
    @code("($0 - $self)") func distance(to other: Int) -> Int
    @code("Math.negateExact($0)") static prefix func -(v: Int) -> Int
}

@java("int", "Integer", "Numbers") struct Int32: Hashable, FixedWidthInteger, SignedNumeric, CustomStringConvertible {
    @code("Math.toIntExact($0)") init(_ v: Int)
    @code("Math.toIntExact($0)") init(_ v: Int64)
    @code("Math.toIntExact(Numbers.whole($0))") init(_ v: Double)
    @code("Integer.MAX_VALUE") static var max: Int32 { get }
    @code("Integer.MIN_VALUE") static var min: Int32 { get }
    @code("0") init()
    @code("0") static var zero: Int32 { get }
    @code("32L") static var bitWidth: Int { get }
    @code("(int) Numbers.random((long) $0.lowerBound(), (long) $0.upperBound())") static func random(in range: ClosedRange<Int32>) -> Int32
    @code("Math.absExact($self)") var magnitude: Int32 { get }
    @code("($self % $0 == 0)") func isMultiple(of other: Int32) -> Bool
    @code("Rt.str($self)") var description: String { get }
}

@java("double", "Double", "Numbers") struct Double: Hashable, BinaryFloatingPoint, CustomStringConvertible {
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
    @code("Double.doubleToRawLongBits($self)") var bitPattern: UInt64 { get }
    @code("Double.longBitsToDouble($0)") init(bitPattern v: UInt64)
    @code("0.0") init()
    @code("Double.MIN_NORMAL") static var leastNormalMagnitude: Double { get }
    @code("Double.MIN_VALUE") static var leastNonzeroMagnitude: Double { get }
    @code("Math.ulp(1.0)") static var ulpOfOne: Double { get }
    @code("Math.ulp($self)") var ulp: Double { get }
    @code("(Double.doubleToRawLongBits($self) < 0)") var isNegative: Bool { get }
    @code("($self == 0.0)") var isZero: Bool { get }
    @code("Math.min($0, $1)") static func minimum(_ a: Double, _ b: Double) -> Double
    @code("Math.max($0, $1)") static func maximum(_ a: Double, _ b: Double) -> Double
    @code("Math.fma($0, $1, $self)") func addingProduct(_ a: Double, _ b: Double) -> Double
    @code("Double.isNaN($self)") var isNaN: Bool { get }
    @code("Double.isInfinite($self)") var isInfinite: Bool { get }
    @code("!Double.isInfinite($self) && !Double.isNaN($self)") var isFinite: Bool { get }
    @code("Rt.str($self)") var description: String { get }
}
//@each Int64 64 Long.MIN_VALUE Long.MAX_VALUE, Int8 8 -128L 127L, Int16 16 -32768L 32767L, UInt8 8 0L 255L, UInt16 16 0L 65535L, UInt32 32 0L 4294967295L, UInt 64 0L -1L, UInt64 64 0L -1L
@java("long", "Long", "Numbers") struct #N: Hashable, FixedWidthInteger, SignedNumeric, CustomStringConvertible {
    @code("#MIN") init()
    @code("Numbers.parse(\"#N\", $0, 10L)") init?(_ text: String)
    @code("Numbers.parse(\"#N\", $0, $1)") init?(_ text: String, radix: Int)
    @code("#MAX") static var max: #N { get }
    @code("#MIN") static var min: #N { get }
    @code("0L") static var zero: #N { get }
    @code("#BL") static var bitWidth: Int { get }
    @code("#BL") var bitWidth: Int { get }
    @code("Numbers.random($0)") static func random(in range: Range<#N>) -> #N
    @code("Numbers.random($0)") static func random(in range: ClosedRange<#N>) -> #N
    @code("Math.abs($self)") var magnitude: #N { get }
    @code("(Long.remainderUnsigned($self, $0) == 0L)") func isMultiple(of other: #N) -> Bool
    @code("Numbers.str(\"#N\", $self)") var description: String { get }
    @code("Numbers.ones($self, #BL)") var nonzeroBitCount: Int { get }
    @code("Numbers.leading($self, #BL)") var leadingZeroBitCount: Int { get }
    @code("Numbers.trailing($self, #BL)") var trailingZeroBitCount: Int { get }
    @code("Numbers.swapped($self, #BL)") var byteSwapped: #N { get }
    @code("$self") var littleEndian: #N { get }
    @code("Numbers.swapped($self, #BL)") var bigEndian: #N { get }
    @code("Numbers.wide(\"#N\", $self, $0)") func multipliedFullWidth(by other: #N) -> (high: #N, low: #N)
    @code("Numbers.narrow(\"#N\", $self, $0)") func dividingFullWidth(_ v: (high: #N, low: #N)) -> (quotient: #N, remainder: #N)
    @code("Numbers.pair(\"#N\", $self, $0)") func quotientAndRemainder(dividingBy other: #N) -> (quotient: #N, remainder: #N)
    @code("Numbers.sign(\"#N\", $self)") func signum() -> #N
    @code("Numbers.over(\"#N\", '+', $self, $0)") func addingReportingOverflow(_ other: #N) -> (partialValue: #N, overflow: Bool)
    @code("Numbers.over(\"#N\", '-', $self, $0)") func subtractingReportingOverflow(_ other: #N) -> (partialValue: #N, overflow: Bool)
    @code("Numbers.over(\"#N\", '*', $self, $0)") func multipliedReportingOverflow(by other: #N) -> (partialValue: #N, overflow: Bool)
}
//@end
typealias CInt = Int32
typealias CLong = Int
typealias CChar = Int8
typealias CUnsignedInt = UInt32
typealias CBool = Bool
typealias CGFloat = Double
typealias TimeInterval = Double
typealias Substring = String

@java("float", "Float", "Numbers") struct Float: Hashable, BinaryFloatingPoint, CustomStringConvertible {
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
    @code("$0") init(_ scalar: UnicodeScalar)
    @code("($self.codePointAt(0) < 128)") var isASCII: Bool { get }
    @code("Str.scalars($self)") var unicodeScalars: [UnicodeScalar] { get }
    @code("$self") var debugDescription: String { get }
    var isHexDigit: Bool { get }
    var hexDigitValue: Int? { get }
    var isSymbol: Bool { get }
    var isLetter: Bool { get }
    var isNumber: Bool { get }
    var isWhitespace: Bool { get }
    var isUppercase: Bool { get }
    var isLowercase: Bool { get }
    var isPunctuation: Bool { get }
    var isNewline: Bool { get }
    var wholeNumberValue: Int? { get }
    var asciiValue: UInt8? { get }
    func uppercased() -> String
    func lowercased() -> String
    @code("$self") var description: String { get }
}

/** One code point; as text in Java like a letter. */
@java("String", "String", "Str") struct UnicodeScalar: Hashable, Comparable, CustomStringConvertible {
    @code("Str.scalar($0)") init(_ v: UInt8)
    @code("Str.scalarOrNil($0)") init?(_ v: UInt32)
    @code("Str.scalarOrNil($0)") init?(_ v: Int)
    @code("(long) $self.codePointAt(0)") var value: UInt32 { get }
    @code("($self.codePointAt(0) < 128)") var isASCII: Bool { get }
    @code("$self") var description: String { get }
}
struct Unicode { typealias Scalar = UnicodeScalar }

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
    @code("Str.radixU($0, $1, $2)") init(_ v: UInt, radix: Int, uppercase: Bool = false)
    @code("Str.radixU($0, $1, $2)") init(_ v: UInt64, radix: Int, uppercase: Bool = false)
    @code("Str.radix(Numbers.any($0), $1, $2)") init<N>(_ v: N, radix: Int, uppercase: Bool = false) where N: BinaryInteger
    @code("Str.format($0, $1)") init(format: String, _ values: Any...)
    @code("$0") init(_ scalar: UnicodeScalar)
    @code("Str.join($0)") init(_ scalars: Seq<UnicodeScalar>)
    @code("$0") init(stringLiteral text: String)
    @code("Str.fromBytes($0)") init(decoding all: Seq<UInt8>, as kind: Any)
    @code("Str.scalars($self)") var unicodeScalars: [UnicodeScalar] { get }
    @code("Str.bytes($self)") var utf8: [UInt8] { get }
    @code("Str.chars($self)") var utf16: [UInt16] { get }
    @code("Str.letters($self)") var characters: [Character] { get }
    @code("Rt.debug($self)") var debugDescription: String { get }
    func index(_ i: String.Index, offsetBy n: Int, limitedBy end: String.Index) -> String.Index?
    func distance(from a: String.Index, to b: String.Index) -> Int
    func firstIndex(where f: (Character) throws -> Bool) rethrows -> String.Index?
    func range(of text: String) -> Range<String.Index>?
    func split(separator: Character, maxSplits: Int = 9223372036854775807, omittingEmptySubsequences: Bool = true) -> [String]
    func split(maxSplits: Int = 9223372036854775807, omittingEmptySubsequences: Bool = true, whereSeparator f: (Character) throws -> Bool) rethrows -> [String]
    @code("Str.formIndexAfter($self, $0)") func formIndex(after i: inout String.Index)
    @code("Str.formIndexBefore($self, $0)") func formIndex(before i: inout String.Index)
    @code("Str.insertAt($self, $0, $1)") mutating func insert(_ c: Character, at i: String.Index)
    @code("Str.insertAt($self, Str.join($0), $1)") mutating func insert(contentsOf all: Seq<Character>, at i: String.Index)
    @code("Str.removeAt($self, $0)") mutating func remove(at i: String.Index) -> Character
    @code("Str.replace($self, $0, $1)") mutating func replaceSubrange(_ r: Range<String.Index>, with text: String)
    @code("Str.replace($self, $0, \"\")") mutating func removeSubrange(_ r: Range<String.Index>)
    @code("Str.write($self, $0)") mutating func write(_ text: String)
    @code("Str.removeFirst($self, $0)") mutating func removeFirst(_ n: Int)
    @code("Str.removeLast($self, $0)") mutating func removeLast(_ n: Int)
    @code("Str.popLast($self)") mutating func popLast() -> Character?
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
    typealias Iterator = AnyIterator<Element>
    typealias SubSequence = ArraySlice<Element>
    @code("Rt.steps($self)") func makeIterator() -> AnyIterator<Element>
    @code("$self") var lazy: Seq<Element> { get }
    @code("$self.count()") var underestimatedCount: Int { get }
    @code("$self.startsWith($0)") func starts(with other: Seq<Element>) -> Bool where Element: Equatable
    @code("Rt.joined($self)") func joined<E>() -> [E] where Element == [E]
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
    @code("Numbers.shuffled($self, $0)") func shuffled<G>(using g: inout G) -> [Element] where G: RandomNumberGenerator
    func randomElement() -> Element?
    @code("Numbers.one($self, $0)") func randomElement<G>(using g: inout G) -> Element? where G: RandomNumberGenerator
    @code("Rt.joined($self, $0)") func joined<E>(separator: Seq<E>) -> [E] where Element == [E]
    @code("$self.lexicographic($0)") func lexicographicallyPrecedes(_ other: Seq<Element>) -> Bool where Element: Comparable
    @code("SwiftArray.from($self).splitWhere($0)") func split(whereSeparator f: (Element) throws -> Bool) rethrows -> [ArraySlice<Element>]
    @code("$self.starts($0, $1)") func starts(with other: Seq<Element>, by f: (Element, Element) throws -> Bool) rethrows -> Bool
    @code("$self.elementsEqualBy($0, $1)") func elementsEqual<R>(_ other: Seq<R>, by f: (Element, R) throws -> Bool) rethrows -> Bool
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
    typealias Index = Int
    @code("$0") init(arrayLiteral all: Element...)
    @code("$self.count()") var capacity: Int { get }
    @code("Rt.str($self)") var debugDescription: String { get }
    @code("($0 + 1L)") func index(after i: Int) -> Int
    @code("($0 - 1L)") func index(before i: Int) -> Int
    @code("($0 + $1)") func index(_ i: Int, offsetBy n: Int) -> Int
    @code("($1 - $0)") func distance(from a: Int, to b: Int) -> Int
    @code("$0.value++") func formIndex(after i: inout Int)
    @code("$0.value--") func formIndex(before i: inout Int)
    mutating func popFirst() -> Element?
    @code("$self.replace($0, $1)") mutating func replaceSubrange(_ r: Range<Int>, with all: Seq<Element>)
    @code("$self.replace($0, $1)") mutating func replaceSubrange(_ r: ClosedRange<Int>, with all: Seq<Element>)
    @code("$self.replace($0, new SwiftArray<>())") mutating func removeSubrange(_ r: Range<Int>)
    @code("$self.replace($0, new SwiftArray<>())") mutating func removeSubrange(_ r: ClosedRange<Int>)
    mutating func partition(by f: (Element) throws -> Bool) rethrows -> Int
    @code("$self.splitSeparator($0, $1, $2)") func split(separator e: Element, maxSplits: Int = 9223372036854775807, omittingEmptySubsequences: Bool = true) -> [ArraySlice<Element>] where Element: Equatable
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
    @code("Rt.str($self)") var description: String { get }
}
typealias LazyFilterSequence<Base> = Seq<Base.Element>
typealias LazyMapSequence<Base, Element> = Seq<Element>
typealias StrideTo<Element> = Array<Element>
typealias StrideThrough<Element> = Array<Element>
typealias StrideToIterator<Element> = AnyIterator<Element>
typealias Repeated<Element> = Array<Element>
typealias Sequence<Element> = Seq<Element>
typealias Collection<Element> = Seq<Element>
typealias BidirectionalCollection<Element> = Seq<Element>
typealias RandomAccessCollection<Element> = Seq<Element>
typealias LazySequence<Element> = Seq<Element>
typealias AnySequence<Element> = Seq<Element>
typealias ContiguousArray<Element> = Array<Element>
/** next() gives one after the other, nil at the end. */
@java("Walker", "Walker") protocol IteratorProtocol<Element> { @code("$self.next()") mutating func next() -> Element? }
@java("Steps", "Steps") struct AnyIterator<Element>: IteratorProtocol<Element>, Seq<Element> {
    @code("Rt.walker($0)") init(_ f: () -> Element?)
    @code("Rt.steps($0)") init(_ i: IteratorProtocol<Element>)
}
typealias IndexingIterator<Element> = AnyIterator<Element>
/** Gives numbers which nobody can foretell, or those a test wants. */
@java("Dice", "Dice") protocol RandomNumberGenerator { @code("$self.next()") mutating func next() -> UInt64 }
@java("Dice.Real", "Dice.Real") struct SystemRandomNumberGenerator: RandomNumberGenerator { @code("new Dice.Real()") init() }
/** Which object of a class this is. */
@java("Identity", "Identity") struct ObjectIdentifier: Hashable, Comparable { @code("new Identity($0)") init(_ x: Any) }
@java("Hasher", "Hasher") struct Hasher { @code("new Hasher()") init(); @code("$self.combine($0)") mutating func combine(_ v: Any); @code("$self.end()") func finalize() -> Int }
@java("SwiftArray", "SwiftArray") struct ArraySlice<Element>: Array<Element>, Hashable {}

@java("SwiftArray<Long>", "SwiftArray<Long>") struct IndexSet: Seq<Int>, Hashable {}

@java("SwiftDictionary", "SwiftDictionary") struct Dictionary<Key, Value>: Seq<(key: Key, value: Value)>, Hashable, CustomStringConvertible {
    @code("new SwiftDictionary<>()") init()
    @code("SwiftDictionary.unique($0)") init(uniqueKeysWithValues all: Seq<(Key, Value)>)
    @code("SwiftDictionary.unique($0, $1)") init(_ all: Seq<(Key, Value)>, uniquingKeysWith f: (Value, Value) throws -> Value)
    @code("SwiftDictionary.grouping($0, $1)") init<E>(grouping all: Seq<E>, by f: (E) throws -> Key) where Value == [E]
    @java("long", "Long") struct Index: Hashable, Comparable {}
    typealias Keys = Array<Key>
    typealias Values = Array<Value>
    typealias Element = (key: Key, value: Value)
    @code("$self.withAll($0)") init(dictionaryLiteral all: (Key, Value)...)
    @code("new SwiftDictionary<>()") init(minimumCapacity: Int)
    @code("$self.count()") var capacity: Int { get }
    @code("Rt.str($self)") var debugDescription: String { get }
    @code("0L") var startIndex: Dictionary<Key, Value>.Index { get }
    @code("$self.count()") var endIndex: Dictionary<Key, Value>.Index { get }
    @code("($0 + 1L)") func index(after i: Dictionary<Key, Value>.Index) -> Dictionary<Key, Value>.Index
    @code("$0.value++") func formIndex(after i: inout Dictionary<Key, Value>.Index)
    @code("$self.indexOf($0)") func index(forKey k: Key) -> Dictionary<Key, Value>.Index?
    func firstIndex(where f: ((key: Key, value: Value)) throws -> Bool) rethrows -> Dictionary<Key, Value>.Index?
    @code("$self.at($0)") subscript(i: Dictionary<Key, Value>.Index) -> (key: Key, value: Value) { get }
    @code("$self.removeAt($0)") mutating func remove(at i: Dictionary<Key, Value>.Index) -> (key: Key, value: Value)
    @code("$self.removeAll()") mutating func removeAll(keepingCapacity: Bool)
    @code("$self.count()") mutating func reserveCapacity(_ n: Int)
    mutating func popFirst() -> (key: Key, value: Value)?
    @code("$self.mergePairs($0, $1)") mutating func merge(_ other: Seq<(Key, Value)>, uniquingKeysWith f: (Value, Value) throws -> Value) rethrows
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
    @java("long", "Long") struct Index: Hashable, Comparable {}
    @code("SwiftSet.from($0)") init(arrayLiteral all: Element...)
    @code("new SwiftSet<>()") init(minimumCapacity: Int)
    @code("Rt.str($self)") var debugDescription: String { get }
    mutating func insert(_ e: Element) -> (inserted: Bool, memberAfterInsert: Element)
    mutating func update(with e: Element) -> Element?
    @code("$self.removeAll()") mutating func removeAll(keepingCapacity: Bool)
    @code("$self.count()") mutating func reserveCapacity(_ n: Int)
    mutating func popFirst() -> Element?
    mutating func formIntersection(_ other: Seq<Element>)
    @code("($self.count() < $0.count() && $self.isSubsetOf($0))") func isStrictSubset(of other: Set<Element>) -> Bool
    @code("($self.count() > $0.count() && $self.isSupersetOf($0))") func isStrictSuperset(of other: Set<Element>) -> Bool
    mutating func remove(_ e: Element) -> Element?
    mutating func removeAll()
    mutating func formUnion(_ other: Seq<Element>)
    mutating func subtract(_ other: Seq<Element>)
    func union(_ other: Seq<Element>) -> Set<Element>
    func intersection(_ other: Seq<Element>) -> Set<Element>
    func subtracting(_ other: Seq<Element>) -> Set<Element>
    func symmetricDifference(_ other: Seq<Element>) -> Set<Element>
    func isSubset(of other: Seq<Element>) -> Bool
    func isSuperset(of other: Seq<Element>) -> Bool
    func isDisjoint(with other: Seq<Element>) -> Bool
    @code("SwiftSet.from($self.filter($0))") func filter(_ f: (Element) throws -> Bool) rethrows -> Set<Element>
    @code("Rt.str($self)") var description: String { get }
}

@java("SwiftRange", "SwiftRange") struct Range<Bound>: Seq<Bound>, Hashable {
    var lowerBound: Bound { get }
    var upperBound: Bound { get }
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
    @code("$self.count()") var count: Int { get }
    @code("$self.none()") var isEmpty: Bool { get }
    @code("$self.lowerBound()") var startIndex: Bound { get }
    @code("$self.upperBound()") var endIndex: Bound { get }
    @code("$self.overlaps($0)") func overlaps(_ o: Range<Bound>) -> Bool
    @code("$self.clamped($0)") func clamped(to o: Range<Bound>) -> Range<Bound>
    @code("SwiftRange.asOpen($0)") init(_ r: ClosedRange<Bound>)
    @code("$self.last()") var last: Bound? { get }
    @code("$self.toString()") var description: String { get }
    @code("$self.has($0)") static func ~=(r: Range<Bound>, e: Bound) -> Bool
}
typealias CountableRange<Bound> = Range<Bound>
typealias CountableClosedRange<Bound> = ClosedRange<Bound>
typealias PartialRangeFrom<Bound> = PartialRange<Bound>
typealias PartialRangeUpTo<Bound> = PartialRange<Bound>
typealias PartialRangeThrough<Bound> = PartialRange<Bound>
@java("SwiftRange", "SwiftRange") struct ClosedRange<Bound>: Seq<Bound>, Hashable {
    @code("false") var isEmpty: Bool { get }
    @code("$self.overlaps($0)") func overlaps(_ o: ClosedRange<Bound>) -> Bool
    @code("$self.clamped($0)") func clamped(to o: ClosedRange<Bound>) -> ClosedRange<Bound>
    @code("$self.last()") var last: Bound? { get }
    @code("$self.toString()") var description: String { get }
    var lowerBound: Bound { get }
    var upperBound: Bound { get }
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
}
@java("SwiftRange", "SwiftRange") struct PartialRange<Bound>: Seq<Bound> {
    @code("$self.has($0)") func contains(_ e: Bound) -> Bool
}

@java("Object", "Object") enum UTF8 {}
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
@code("Rt.printTo($0, $1)") func print(_ all: Any..., to text: inout String)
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
@code("Rt.cast($0)") func _as<R>(_ v: Any?) -> R
@code("Rt.cast($0)") func unsafeBitCast<R>(_ v: Any, to: R.Type) -> R
@code("Rt.series($0, $1)") func sequence<X>(first: X, next: (X) -> X?) -> Seq<X>
@code("SwiftArray.repeat($0, $1)") func repeatElement<X>(_ e: X, count: Int) -> [X]
@code("$1.call()") func withExtendedLifetime<X, R>(_ v: X, _ f: () throws -> R) rethrows -> R
@code("Rt.print(SwiftArray.<Object>of(Rt.debug($0)), \"\", \"\\n\")") func debugPrint(_ v: Any)
@code("true") func _isDebugAssertConfiguration() -> Bool
@code("$0.call()") func autoreleasepool<R>(_ f: () throws -> R) rethrows -> R
@code("$1.call($0)") func withoutActuallyEscaping<X, R>(_ v: X, do f: (X) throws -> R) rethrows -> R
@code("Rt.fatal($0)") func assertionFailure(_ why: String = "")
@code("Math.fma($0, $1, $2)") func fma(_ a: Double, _ b: Double, _ c: Double) -> Double
@code("Math.asin($0)") func asin(_ v: Double) -> Double
@code("Math.acos($0)") func acos(_ v: Double) -> Double
@code("Math.atan($0)") func atan(_ v: Double) -> Double
@code("(Math.log($0) / Math.log(2.0))") func log2(_ v: Double) -> Double
@code("Math.cbrt($0)") func cbrt(_ v: Double) -> Double
@code("($0 % $1)") func fmod(_ a: Double, _ b: Double) -> Double
@code("Numbers.truncated($0)") func trunc(_ v: Double) -> Double
/** `"\(a)"` puts its parts into this; extensions may teach it new ways to do so. */
@java("StringBuilder", "StringBuilder") class DefaultStringInterpolation {
    @code("new StringBuilder()") init(literalCapacity: Int, interpolationCount: Int)
    @code("$self.append($0)") func appendLiteral(_ text: String)
    @code("$self.append(Rt.str($0))") func appendInterpolation(_ v: Any)
    @code("$self.toString()") var description: String { get }
}
