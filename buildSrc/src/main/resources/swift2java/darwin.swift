// What `import Darwin`, `Glibc`, `Android`, `Foundation` or `Dispatch` brings: the functions of C and what threads need. The work is done by com.akezhan.swift.sys, and there by the kernel of the phone.

@code("com.akezhan.swift.sys.Linux.errno()", "com.akezhan.swift.sys.Linux.errno($value)") var errno: Int32 { get set }
@code("com.akezhan.swift.sys.Linux.strerror($0)") func strerror(_ e: Int32) -> String
@code("1") var EPERM: Int32 { get }
@code("2") var ENOENT: Int32 { get }
@code("4") var EINTR: Int32 { get }
@code("5") var EIO: Int32 { get }
@code("9") var EBADF: Int32 { get }
@code("11") var EAGAIN: Int32 { get }
@code("12") var ENOMEM: Int32 { get }
@code("13") var EACCES: Int32 { get }
@code("17") var EEXIST: Int32 { get }
@code("21") var EISDIR: Int32 { get }
@code("22") var EINVAL: Int32 { get }
@code("28") var ENOSPC: Int32 { get }
@code("29") var ESPIPE: Int32 { get }

// ---- files ----

typealias mode_t = UInt32
typealias off_t = Int
typealias size_t = Int
typealias ssize_t = Int
typealias pid_t = Int32
typealias id_t = UInt32
@code("0") var O_RDONLY: Int32 { get }
@code("1") var O_WRONLY: Int32 { get }
@code("2") var O_RDWR: Int32 { get }
@code("0100") var O_CREAT: Int32 { get }
@code("0200") var O_EXCL: Int32 { get }
@code("01000") var O_TRUNC: Int32 { get }
@code("02000") var O_APPEND: Int32 { get }
@code("02000000") var O_CLOEXEC: Int32 { get }
@code("0") var SEEK_SET: Int32 { get }
@code("1") var SEEK_CUR: Int32 { get }
@code("2") var SEEK_END: Int32 { get }
@code("0") var F_OK: Int32 { get }
@code("4") var R_OK: Int32 { get }
@code("0170000L") var S_IFMT: UInt32 { get }
@code("0040000L") var S_IFDIR: UInt32 { get }
@code("0100000L") var S_IFREG: UInt32 { get }

@code("com.akezhan.swift.sys.Linux.open($0, $1, 0)") func open(_ path: String, _ flags: Int32) -> Int32
@code("com.akezhan.swift.sys.Linux.open($0, $1, (int) (long) ($2))") func open(_ path: String, _ flags: Int32, _ mode: mode_t) -> Int32
@code("com.akezhan.swift.sys.Linux.close($0)") func close(_ fd: Int32) -> Int32
@code("com.akezhan.swift.sys.Linux.read($0, $1, $2)") func read(_ fd: Int32, _ into: UnsafeMutableRawPointer, _ count: Int) -> Int
@code("com.akezhan.swift.sys.Linux.read($0, $1, $2)") func read(_ fd: Int32, _ into: inout [UInt8], _ count: Int) -> Int
@code("com.akezhan.swift.sys.Linux.pread($0, $1, $2, $3)") func pread(_ fd: Int32, _ into: UnsafeMutableRawPointer, _ count: Int, _ at: off_t) -> Int
@code("com.akezhan.swift.sys.Linux.write($0, $1, $2)") func write(_ fd: Int32, _ from: UnsafeMutableRawPointer, _ count: Int) -> Int
@code("com.akezhan.swift.sys.Linux.write($0, $1, $2)") func write(_ fd: Int32, _ from: [UInt8], _ count: Int) -> Int
@code("com.akezhan.swift.sys.Linux.pwrite($0, $1, $2, $3)") func pwrite(_ fd: Int32, _ from: UnsafeMutableRawPointer, _ count: Int, _ at: off_t) -> Int
@code("com.akezhan.swift.sys.Linux.lseek($0, $1, $2)") func lseek(_ fd: Int32, _ to: off_t, _ from: Int32) -> off_t
@code("com.akezhan.swift.sys.Linux.ftruncate($0, $1)") func ftruncate(_ fd: Int32, _ size: off_t) -> Int32
@code("com.akezhan.swift.sys.Linux.fsync($0)") func fsync(_ fd: Int32) -> Int32
@code("com.akezhan.swift.sys.Linux.fstat($0, $1)") func fstat(_ fd: Int32, _ into: inout stat) -> Int32
@code("com.akezhan.swift.sys.Linux.stat($0, $1)") func stat(_ path: String, _ into: inout stat) -> Int32
@code("com.akezhan.swift.sys.Linux.access($0, $1)") func access(_ path: String, _ how: Int32) -> Int32
@code("com.akezhan.swift.sys.Linux.unlink($0)") func unlink(_ path: String) -> Int32
@code("com.akezhan.swift.sys.Linux.rename($0, $1)") func rename(_ from: String, _ to: String) -> Int32
@code("com.akezhan.swift.sys.Linux.mkdir($0, $1)") func mkdir(_ path: String, _ mode: mode_t) -> Int32
@code("com.akezhan.swift.sys.Linux.pipe($0)") func pipe(_ ends: inout [Int32]) -> Int32

@java("com.akezhan.swift.sys.Linux.Stat", "com.akezhan.swift.sys.Linux.Stat") struct stat {
    @code("new com.akezhan.swift.sys.Linux.Stat()") init()
    @code("$self.mode") var st_mode: UInt32 { get }
    @code("$self.size") var st_size: off_t { get }
    @code("$self.changed") var st_mtime: Int { get }
}
@code("1L") var POLLIN: Int16 { get }
@code("4L") var POLLOUT: Int16 { get }
@java("com.akezhan.swift.sys.Linux.Watched", "com.akezhan.swift.sys.Linux.Watched") struct pollfd {
    @code("new com.akezhan.swift.sys.Linux.Watched($0, $1, $2)") init(fd: Int32, events: Int16, revents: Int16)
    @code("$self.file") var fd: Int32 { get }
    @code("$self.wanted") var events: Int16 { get }
    @code("$self.got") var revents: Int16 { get }
}
@code("com.akezhan.swift.sys.Linux.poll($0, $1, $2)") func poll(_ files: inout [pollfd], _ count: Int, _ milliseconds: Int32) -> Int32

// ---- memory ----

@java("com.akezhan.swift.sys.Pointer", "com.akezhan.swift.sys.Pointer") final class UnsafeMutableRawPointer: Hashable {
    @code("com.akezhan.swift.sys.Pointer.allocate($0)") static func allocate(byteCount: Int, alignment: Int) -> UnsafeMutableRawPointer
    /** Java gives memory back by itself. */
    @code("$self.moved(0L)") func deallocate()
    @code("$self.moved($0)") func advanced(by: Int) -> UnsafeMutableRawPointer
    @code("$0.moved($1)") static func + (_ a: UnsafeMutableRawPointer, _ by: Int) -> UnsafeMutableRawPointer
    @code("com.akezhan.swift.sys.Pointer.copy($self, $0, $1)") func copyMemory(from: UnsafeMutableRawPointer, byteCount: Int)
    @code("$self.byteAt($0)") func load(fromByteOffset: Int = 0, as type: UInt8.Type) -> UInt8
    @code("$self.shortAt($0)") func load(fromByteOffset: Int = 0, as type: Int16.Type) -> Int16
    @code("$self.intAt($0)") func load(fromByteOffset: Int = 0, as type: Int32.Type) -> Int32
    @code("$self.longAt($0)") func load(fromByteOffset: Int = 0, as type: Int.Type) -> Int
    @code("$self.floatAt($0)") func load(fromByteOffset: Int = 0, as type: Float.Type) -> Float
    @code("$self.byteAt($1, $0)") func storeBytes(of v: UInt8, toByteOffset: Int = 0, as type: UInt8.Type)
    @code("$self.shortAt($1, $0)") func storeBytes(of v: Int16, toByteOffset: Int = 0, as type: Int16.Type)
    @code("$self.intAt($1, $0)") func storeBytes(of v: Int32, toByteOffset: Int = 0, as type: Int32.Type)
    @code("$self.longAt($1, $0)") func storeBytes(of v: Int, toByteOffset: Int = 0, as type: Int.Type)
    @code("$self.floatAt($1, $0)") func storeBytes(of v: Float, toByteOffset: Int = 0, as type: Float.Type)
}
@code("com.akezhan.swift.sys.Pointer.copy($0, $1, $2)") func memcpy(_ to: UnsafeMutableRawPointer, _ from: UnsafeMutableRawPointer, _ count: Int)
@code("com.akezhan.swift.sys.Pointer.fill($0, $1, $2)") func memset(_ to: UnsafeMutableRawPointer, _ with: Int32, _ count: Int)
@code("com.akezhan.swift.sys.Pointer.allocate($0)") func malloc(_ count: Int) -> UnsafeMutableRawPointer
@code("$0.moved(0L)") func free(_ p: UnsafeMutableRawPointer)

// ---- time, processes ----

@java("com.akezhan.swift.sys.Linux.Time", "com.akezhan.swift.sys.Linux.Time") struct timespec {
    @code("new com.akezhan.swift.sys.Linux.Time(0L, 0L)") init()
    @code("new com.akezhan.swift.sys.Linux.Time($0, $1)") init(tv_sec: Int, tv_nsec: Int)
    @code("$self.seconds") var tv_sec: Int { get }
    @code("$self.nanos") var tv_nsec: Int { get }
}
@code("0") var CLOCK_REALTIME: Int32 { get }
@code("1") var CLOCK_MONOTONIC: Int32 { get }
@code("7") var CLOCK_BOOTTIME: Int32 { get }
@code("com.akezhan.swift.sys.Linux.clock($0, $1)") func clock_gettime(_ which: Int32, _ into: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Linux.kernel.clock($0)") func clock_gettime_nsec_np(_ which: Int32) -> Int
@code("com.akezhan.swift.sys.Linux.usleep($0)") func usleep(_ micros: UInt32) -> Int32
@code("com.akezhan.swift.sys.Linux.usleep($0 * 1000000L)") func sleep(_ seconds: UInt32) -> Int32
@code("com.akezhan.swift.sys.Linux.usleep($0.seconds * 1000000L + $0.nanos / 1000L)") func nanosleep(_ time: timespec, _ rest: Int?) -> Int32
@code("com.akezhan.swift.sys.Linux.yielded()") func sched_yield() -> Int32
@code("com.akezhan.swift.sys.Linux.kernel.getpid()") func getpid() -> pid_t
@code("com.akezhan.swift.sys.Linux.kernel.gettid()") func gettid() -> pid_t
@code("0") var PRIO_PROCESS: Int32 { get }
/** Zero is the thread which asks. The less, the sooner it gets its turn. */
@code("com.akezhan.swift.sys.Linux.setpriority($0, $1, $2)") func setpriority(_ which: Int32, _ who: id_t, _ nice: Int32) -> Int32
@code("com.akezhan.swift.sys.Linux.kernel.sysconf($0)") func sysconf(_ what: Int32) -> Int
@code("39") var _SC_PAGESIZE: Int32 { get }
@code("97") var _SC_NPROCESSORS_ONLN: Int32 { get }
@code("System.getenv($0)") func getenv(_ name: String) -> String?

// ---- threads: Foundation and Dispatch ----

@java("com.akezhan.swift.sys.Worker", "com.akezhan.swift.sys.Worker") final class Thread: Hashable {
    @code("new com.akezhan.swift.sys.Worker($0)") init(block: () -> Void)
    @code("$self.start()") func start()
    @code("$self.cancel()") func cancel()
    @code("$self.isCancelled()") var isCancelled: Bool { get }
    @code("$self.isAlive()") var isExecuting: Bool { get }
    @code("$self.isDone()") var isFinished: Bool { get }
    @code("$self.getName()", "$self.setName($value)") var name: String { get set }
    @code("com.akezhan.swift.sys.Queue.isMain()") static var isMainThread: Bool { get }
    @code("com.akezhan.swift.sys.Linux.usleep((long) ($0 * 1e6))") static func sleep(forTimeInterval seconds: Double)
    @code("com.akezhan.swift.sys.Worker.detach($0)") static func detachNewThread(_ block: () -> Void)
}
@java("com.akezhan.swift.sys.Lock", "com.akezhan.swift.sys.Lock") class NSLock: Hashable {
    @code("new com.akezhan.swift.sys.Lock()") init()
    @code("$self.lock()") func lock()
    @code("$self.unlock()") func unlock()
    @code("$self.tryLock()") func `try`() -> Bool
    @code("$self.with($0)") func withLock<R>(_ body: () -> R) -> R
}
typealias NSRecursiveLock = NSLock
@java("com.akezhan.swift.sys.Lock", "com.akezhan.swift.sys.Lock") final class NSCondition: Hashable {
    @code("new com.akezhan.swift.sys.Lock()") init()
    @code("$self.lock()") func lock()
    @code("$self.unlock()") func unlock()
    @code("$self.await()") func wait()
    /** Swift takes a Date here; this one takes the seconds. False when nobody has called. */
    @code("$self.await($0)") func wait(for seconds: Double) -> Bool
    @code("$self.one()") func signal()
    @code("$self.all()") func broadcast()
}
@java("java.util.concurrent.Semaphore", "java.util.concurrent.Semaphore") final class DispatchSemaphore {
    @code("new java.util.concurrent.Semaphore((int) (long) ($0))") init(value: Int)
    @code("$self.release()") func signal()
    @code("$self.acquireUninterruptibly()") func wait()
}
@java("double", "Double") struct DispatchTime: Hashable {
    @code("0.0") static func now() -> DispatchTime
    @code("($0 + $1)") static func + (_ a: DispatchTime, _ seconds: Double) -> DispatchTime
}
@words @java("String", "String") struct DispatchQoS: Hashable {
    static var userInteractive: DispatchQoS { get }
    static var userInitiated: DispatchQoS { get }
    static var utility: DispatchQoS { get }
    static var background: DispatchQoS { get }
}
@java("com.akezhan.swift.sys.Queue", "com.akezhan.swift.sys.Queue") final class DispatchQueue: Hashable {
    @code("com.akezhan.swift.sys.Queue.MAIN") static var main: DispatchQueue { get }
    @code("com.akezhan.swift.sys.Queue.CROWD") static func global(qos: DispatchQoS = .utility) -> DispatchQueue
    @code("new com.akezhan.swift.sys.Queue($0)") init(label: String)
    @code("$self.async($0, 0)") func async(execute: () -> Void)
    @code("$self.async($1, $0)") func asyncAfter(deadline: DispatchTime, execute: () -> Void)
    @code("$self.sync($0)") func sync<R>(execute: () -> R) -> R
}
@java("com.akezhan.swift.sys.Queue", "com.akezhan.swift.sys.Queue") final class ProcessInfo {
    @code("com.akezhan.swift.sys.Queue.MAIN") static var processInfo: ProcessInfo { get }
    @code("(System.nanoTime() / 1e9)") var systemUptime: Double { get }
    @code("(long) Runtime.getRuntime().availableProcessors()") var processorCount: Int { get }
}
@code("Rt.print(SwiftArray.<Object>of($0), \"\", \"\\n\")") func NSLog(_ text: String)
/** An address of the network or of a file. */
@java("java.net.URI", "java.net.URI") struct URL: Hashable {
    @code("com.akezhan.swift.sys.Linux.url($0)") init?(string: String)
    @code("new java.io.File($0).toURI()") init(fileURLWithPath: String)
    @code("$self.getPath()") var path: String { get }
    @code("$self.toString()") var absoluteString: String { get }
    @code("$self.getScheme()") var scheme: String? { get }
    @code("$self.getHost()") var host: String? { get }
    @code("$self.getRawQuery()") var query: String? { get }
    @code("\"file\".equals($self.getScheme())") var isFileURL: Bool { get }
    @code("com.akezhan.swift.sys.Linux.last($self)") var lastPathComponent: String { get }
    @code("com.akezhan.swift.sys.Linux.ending($self)") var pathExtension: String { get }
}
/** The folder of the app for what it does not need for long. */
@code("com.akezhan.swift.sys.Linux.temporary()") func NSTemporaryDirectory() -> String
@base("()") @java("Object", "Object") class NSObject: Hashable { init() }
