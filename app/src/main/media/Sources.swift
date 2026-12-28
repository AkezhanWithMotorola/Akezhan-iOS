import Darwin
import Foundation

/** A file of the phone, read by the kernel: `pread` from where the sound is wanted. */
final class FileSource: MediaDataSource {
    private var fd: Int32 = -1
    private var length = -1

    init(path: String) {
        super.init()
        take(open(path, O_RDONLY | O_CLOEXEC), path)
    }
    /** A file which another app hands over. */
    init(number: Int32, name: String) {
        super.init()
        take(number, name)
    }

    private func take(_ n: Int32, _ name: String) {
        if n < 0 { fail("open \(name): \(strerror(errno))") }
        fd = n
        var s = stat()
        if fstat(n, &s) == 0 { length = s.st_size }
    }

    override func readAt(_ at: Int, _ into: Bytes, _ from: Int32, _ count: Int32) -> Int32 {
        if count == 0 { return 0 }
        let n = pread(fd, into, Int(from), Int(count), at)
        if n < 0 { fail("pread: \(strerror(errno))") }
        return n == 0 ? -1 : Int32(n)
    }
    override func getSize() -> Int { length }
    override func close() { if fd >= 0 { _ = Darwin.close(fd); fd = -1 } }
}

/** Where something in the network is now. Such addresses grow old. */
final class Address {
    let url: String
    let agent: String
    init(url: String, agent: String) { self.url = url; self.agent = agent }
}

/** Two places of a file with everything between them. */
struct Part { var from: Int; var to: Int }

/**
 * Something in the network. A thread writes it into a file with `pwrite`, and the decoder reads from there with `pread`: so what was loaded once is there when the listener goes
 * back, and a hole in the network is not heard as long as there is enough. [find] says where the sound is; it is asked again when the old address does not work any more.
 */
final class NetSource: MediaDataSource {
    private let find: () -> Address
    private let path: String
    private let gate = NSCondition()
    private var fd: Int32 = -1
    private var parts: [Part] = []
    private var length = -1
    /** Where the thread writes, and where it should. */
    private var front = 0
    private var wanted = -1
    private var closed = false
    private var trouble = ""
    private var address: Address?
    private var web: Web?
    /** No more than this is loaded ahead of what was read last. */
    private let ahead = 24_000_000
    private var last = 0
    /** Seconds between two attempts. */
    var patience = [0.5, 1.5, 4.0]

    init(path: String, find: () -> Address) {
        self.path = path
        self.find = find
        super.init()
        fd = open(path, O_RDWR | O_CREAT | O_TRUNC | O_CLOEXEC, 0o600)
        if fd < 0 { fail("open \(path): \(strerror(errno))") }
        // The kernel keeps the file until it is closed, but nobody else sees it: nothing is left behind, whatever happens.
        _ = unlink(path)
        let t = Thread { self.load() }
        t.name = "Loader"
        t.start()
    }

    /** How much of the file is there from [at] on. */
    private func there(_ at: Int) -> Int {
        for p in parts where p.from <= at && at < p.to { return p.to - at }
        return 0
    }
    /** From here on something is missing. */
    private func missing(_ at: Int) -> Int { at + there(at) }

    private func add(_ from: Int, _ to: Int) {
        var p = Part(from: from, to: to)
        var rest: [Part] = []
        for q in parts { if q.to < p.from || q.from > p.to { rest.append(q) } else { p.from = min(p.from, q.from); p.to = max(p.to, q.to) } }
        rest.append(p)
        parts = rest
    }

    /** Part of the whole which is here, 0 to 1: from the place that was read last. */
    var loaded: Double {
        gate.lock()
        defer { gate.unlock() }
        return length <= 0 ? 0 : min(1, Double(missing(last)) / Double(length))
    }

    override func readAt(_ at: Int, _ into: Bytes, _ from: Int32, _ count: Int32) -> Int32 {
        if count == 0 { return 0 }
        gate.lock()
        defer { gate.unlock() }
        while true {
            if closed { fail("closed") }
            if length >= 0 && at >= length { return -1 }
            let n = min(there(at), Int(count))
            if n > 0 {
                last = at
                gate.broadcast()
                let got = pread(fd, into, Int(from), n, at)
                if got <= 0 { fail("pread: \(strerror(errno))") }
                return Int32(got)
            }
            if !trouble.isEmpty { fail(trouble) }
            // What comes soon anyway is waited for; for everything else the thread goes there.
            if wanted < 0 && (at < front || at > front + 400_000) { wanted = at; web?.close() }
            last = at
            gate.broadcast()
            gate.wait()
        }
    }

    override func getSize() -> Int {
        gate.lock()
        defer { gate.unlock() }
        while length < 0 && !closed && trouble.isEmpty && parts.isEmpty { gate.wait() }
        return length
    }

    override func close() {
        gate.lock()
        defer { gate.unlock() }
        if closed { return }
        closed = true
        web?.close()
        _ = Darwin.close(fd)
        gate.broadcast()
    }

    private func load() {
        var failures = 0
        while true {
            gate.lock()
            if wanted >= 0 { front = missing(wanted); wanted = -1; failures = 0 }
            while !closed && wanted < 0 && (length >= 0 && front >= length || front > last + ahead) {
                // Everything behind is here. Perhaps there is a hole before it.
                if length >= 0 && front >= length { let hole = missing(last); if hole < length { front = hole; continue } }
                gate.wait()
            }
            let over = closed
            let again = wanted >= 0
            let from = front
            gate.unlock()
            if over { return }
            if again { continue }
            let what = tries { self.stretch(from) }
            guard let what else { failures = 0; continue }
            gate.lock()
            let stop = closed
            let moved = wanted >= 0
            if front > from { failures = 0 }
            gate.unlock()
            if stop { return }
            if moved { continue }
            address = nil
            if failures >= patience.count {
                gate.lock()
                trouble = what.text
                gate.broadcast()
                gate.unlock()
                return
            }
            Thread.sleep(forTimeInterval: patience[failures])
            failures += 1
        }
    }

    /** One answer of the server, until it ends or something else is wanted. */
    private func stretch(_ from: Int) {
        let a = address ?? find()
        address = a
        let w = Web.open(a.url, from, a.agent)
        defer { w.close() }
        if w.status == 416 { gate.lock(); length = from; gate.broadcast(); gate.unlock(); return }
        if w.status >= 300 { fail("HTTP \(w.status)") }
        gate.lock()
        web = w
        if w.whole >= 0 { length = w.whole }
        var at = w.from
        front = at
        gate.broadcast()
        gate.unlock()
        let some = Bytes(65536)
        while true {
            let n = w.read(some)
            gate.lock()
            defer { gate.unlock() }
            if closed || wanted >= 0 { return }
            if n < 0 {
                if length < 0 || at >= length { length = at; gate.broadcast(); return }
                fail("the connection ended at \(at) of \(length)")
            }
            if pwrite(fd, some, 0, n, at) != n { fail("pwrite: \(strerror(errno))") }
            add(at, at + n)
            at += n
            front = at
            gate.broadcast()
            // What comes now is here already, or it is enough for a while.
            if there(at) > 0 { front = missing(at); return }
            while !closed && wanted < 0 && at > last + ahead { gate.wait() }
        }
    }
}
