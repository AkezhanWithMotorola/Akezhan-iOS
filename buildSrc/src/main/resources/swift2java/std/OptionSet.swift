extension TYPE {
    init() { self.init(rawValue: 0) }
    init(arrayLiteral all: TYPE...) { self.init(all) }
    init(_ all: [TYPE]) { var r: TYPE.RawValue = 0; for x in all { r = r | x.rawValue }; self.init(rawValue: r) }
    var isEmpty: Bool { rawValue == 0 }
    func contains(_ o: TYPE) -> Bool { rawValue & o.rawValue == o.rawValue }
    func isSuperset(of o: TYPE) -> Bool { contains(o) }
    func isSubset(of o: TYPE) -> Bool { o.contains(self) }
    func isDisjoint(with o: TYPE) -> Bool { rawValue & o.rawValue == 0 }
    func union(_ o: TYPE) -> TYPE { TYPE(rawValue: rawValue | o.rawValue) }
    func intersection(_ o: TYPE) -> TYPE { TYPE(rawValue: rawValue & o.rawValue) }
    func subtracting(_ o: TYPE) -> TYPE { TYPE(rawValue: rawValue & ~o.rawValue) }
    func symmetricDifference(_ o: TYPE) -> TYPE { TYPE(rawValue: rawValue ^ o.rawValue) }
    @discardableResult mutating func insert(_ o: TYPE) -> (inserted: Bool, memberAfterInsert: TYPE) { let had = contains(o); self = union(o); return (!had, o) }
    @discardableResult mutating func remove(_ o: TYPE) -> TYPE? { let had = intersection(o); self = subtracting(o); return had.isEmpty ? nil : had }
    mutating func formUnion(_ o: TYPE) { self = union(o) }
    mutating func formIntersection(_ o: TYPE) { self = intersection(o) }
    mutating func subtract(_ o: TYPE) { self = subtracting(o) }
}
