struct KeyValuePairs<Key, Value>: RandomAccessCollection, ExpressibleByDictionaryLiteral, CustomStringConvertible {
    private let all: [(key: Key, value: Value)]
    init(dictionaryLiteral elements: (Key, Value)...) { var a: [(key: Key, value: Value)] = []; for e in elements { a.append((key: e.0, value: e.1)) }; all = a }
    var startIndex: Int { 0 }
    var endIndex: Int { all.count }
    subscript(i: Int) -> (key: Key, value: Value) { all[i] }
    var description: String { "[" + all.map { "\(String(reflecting: $0.key)): \(String(reflecting: $0.value))" }.joined(separator: ", ") + "]" }
}
