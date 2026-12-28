enum Result<Success, Failure> {
    case success(Success)
    case failure(Failure)
    init(catching body: () throws -> Success) { do { self = .success(try body()) } catch { self = .failure(_as(error)) } }
    func get() throws -> Success { switch self { case .success(let v): return v; case .failure(let e): throw _as(e) } }
    func map<R>(_ f: (Success) -> R) -> Result<R, Failure> { switch self { case .success(let v): return .success(f(v)); case .failure(let e): return .failure(e) } }
    func mapError<E>(_ f: (Failure) -> E) -> Result<Success, E> { switch self { case .success(let v): return .success(v); case .failure(let e): return .failure(f(e)) } }
    func flatMap<R>(_ f: (Success) -> Result<R, Failure>) -> Result<R, Failure> { switch self { case .success(let v): return f(v); case .failure(let e): return .failure(e) } }
}
extension Result: Equatable where Success: Equatable, Failure: Equatable {}
