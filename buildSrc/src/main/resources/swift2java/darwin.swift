// What `import Darwin`, `Glibc`, `Android`, `Foundation` or `Dispatch` brings: the functions of C and what threads need. The work is done by com.akezhan.swift.sys, and there by the kernel of the phone.

@code("com.akezhan.swift.sys.Linux.errno()", "com.akezhan.swift.sys.Linux.errno($value)") var errno: Int32 { get set }
@code("com.akezhan.swift.sys.Linux.strerror($0)") func strerror(_ e: Int32) -> String
// The names are those of bsd/sys/errno.h of XNU, the numbers those of the kernel which answers: 35 is EAGAIN there and 11 here. What Linux never says is not here.
@code("1") var EPERM: Int32 { get }
@code("2") var ENOENT: Int32 { get }
@code("3") var ESRCH: Int32 { get }
@code("4") var EINTR: Int32 { get }
@code("5") var EIO: Int32 { get }
@code("6") var ENXIO: Int32 { get }
@code("7") var E2BIG: Int32 { get }
@code("8") var ENOEXEC: Int32 { get }
@code("9") var EBADF: Int32 { get }
@code("10") var ECHILD: Int32 { get }
@code("35") var EDEADLK: Int32 { get }
@code("12") var ENOMEM: Int32 { get }
@code("13") var EACCES: Int32 { get }
@code("14") var EFAULT: Int32 { get }
@code("15") var ENOTBLK: Int32 { get }
@code("16") var EBUSY: Int32 { get }
@code("17") var EEXIST: Int32 { get }
@code("18") var EXDEV: Int32 { get }
@code("19") var ENODEV: Int32 { get }
@code("20") var ENOTDIR: Int32 { get }
@code("21") var EISDIR: Int32 { get }
@code("22") var EINVAL: Int32 { get }
@code("23") var ENFILE: Int32 { get }
@code("24") var EMFILE: Int32 { get }
@code("25") var ENOTTY: Int32 { get }
@code("26") var ETXTBSY: Int32 { get }
@code("27") var EFBIG: Int32 { get }
@code("28") var ENOSPC: Int32 { get }
@code("29") var ESPIPE: Int32 { get }
@code("30") var EROFS: Int32 { get }
@code("31") var EMLINK: Int32 { get }
@code("32") var EPIPE: Int32 { get }
@code("33") var EDOM: Int32 { get }
@code("34") var ERANGE: Int32 { get }
@code("11") var EAGAIN: Int32 { get }
@code("115") var EINPROGRESS: Int32 { get }
@code("114") var EALREADY: Int32 { get }
@code("88") var ENOTSOCK: Int32 { get }
@code("89") var EDESTADDRREQ: Int32 { get }
@code("90") var EMSGSIZE: Int32 { get }
@code("91") var EPROTOTYPE: Int32 { get }
@code("92") var ENOPROTOOPT: Int32 { get }
@code("93") var EPROTONOSUPPORT: Int32 { get }
@code("94") var ESOCKTNOSUPPORT: Int32 { get }
@code("95") var ENOTSUP: Int32 { get }
@code("96") var EPFNOSUPPORT: Int32 { get }
@code("97") var EAFNOSUPPORT: Int32 { get }
@code("98") var EADDRINUSE: Int32 { get }
@code("99") var EADDRNOTAVAIL: Int32 { get }
@code("100") var ENETDOWN: Int32 { get }
@code("101") var ENETUNREACH: Int32 { get }
@code("102") var ENETRESET: Int32 { get }
@code("103") var ECONNABORTED: Int32 { get }
@code("104") var ECONNRESET: Int32 { get }
@code("105") var ENOBUFS: Int32 { get }
@code("106") var EISCONN: Int32 { get }
@code("107") var ENOTCONN: Int32 { get }
@code("108") var ESHUTDOWN: Int32 { get }
@code("109") var ETOOMANYREFS: Int32 { get }
@code("110") var ETIMEDOUT: Int32 { get }
@code("111") var ECONNREFUSED: Int32 { get }
@code("40") var ELOOP: Int32 { get }
@code("36") var ENAMETOOLONG: Int32 { get }
@code("112") var EHOSTDOWN: Int32 { get }
@code("113") var EHOSTUNREACH: Int32 { get }
@code("39") var ENOTEMPTY: Int32 { get }
@code("87") var EUSERS: Int32 { get }
@code("122") var EDQUOT: Int32 { get }
@code("116") var ESTALE: Int32 { get }
@code("66") var EREMOTE: Int32 { get }
@code("37") var ENOLCK: Int32 { get }
@code("38") var ENOSYS: Int32 { get }
@code("75") var EOVERFLOW: Int32 { get }
@code("125") var ECANCELED: Int32 { get }
@code("43") var EIDRM: Int32 { get }
@code("42") var ENOMSG: Int32 { get }
@code("84") var EILSEQ: Int32 { get }
@code("74") var EBADMSG: Int32 { get }
@code("72") var EMULTIHOP: Int32 { get }
@code("61") var ENODATA: Int32 { get }
@code("67") var ENOLINK: Int32 { get }
@code("63") var ENOSR: Int32 { get }
@code("60") var ENOSTR: Int32 { get }
@code("71") var EPROTO: Int32 { get }
@code("62") var ETIME: Int32 { get }
@code("95") var EOPNOTSUPP: Int32 { get }
@code("131") var ENOTRECOVERABLE: Int32 { get }
@code("130") var EOWNERDEAD: Int32 { get }
@code("11") var EWOULDBLOCK: Int32 { get }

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
@code("04000") var O_NONBLOCK: Int32 { get }
@code("02000000") var O_CLOEXEC: Int32 { get }
@code("0") var SEEK_SET: Int32 { get }
@code("1") var SEEK_CUR: Int32 { get }
@code("2") var SEEK_END: Int32 { get }
@code("0") var F_OK: Int32 { get }
@code("1") var X_OK: Int32 { get }
@code("2") var W_OK: Int32 { get }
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

// ---- kqueue: how programs for XNU wait for many things at once (bsd/sys/event.h). Here poll() of the kernel waits for the files, and Kqueue.java knows the timers and the calls of the program itself. ----

@java("com.akezhan.swift.sys.Kqueue.Event", "com.akezhan.swift.sys.Kqueue.Event") struct kevent {
    @code("new com.akezhan.swift.sys.Kqueue.Event()") init()
    @code("new com.akezhan.swift.sys.Kqueue.Event($0, $1, $2, $3, $4, $5)") init(ident: UInt, filter: Int16, flags: UInt16, fflags: UInt32, data: Int, udata: UnsafeMutableRawPointer?)
    @code("$self.ident", "$self.ident = $value") var ident: UInt { get set }
    @code("$self.filter", "$self.filter = $value") var filter: Int16 { get set }
    @code("$self.flags", "$self.flags = $value") var flags: UInt16 { get set }
    @code("$self.fflags", "$self.fflags = $value") var fflags: UInt32 { get set }
    @code("$self.data", "$self.data = $value") var data: Int { get set }
    @code("$self.udata", "$self.udata = $value") var udata: UnsafeMutableRawPointer? { get set }
}
@code("-1L") var EVFILT_READ: Int16 { get }
@code("-2L") var EVFILT_WRITE: Int16 { get }
@code("-7L") var EVFILT_TIMER: Int16 { get }
@code("-10L") var EVFILT_USER: Int16 { get }
@code("1L") var EV_ADD: UInt16 { get }
@code("2L") var EV_DELETE: UInt16 { get }
@code("4L") var EV_ENABLE: UInt16 { get }
@code("8L") var EV_DISABLE: UInt16 { get }
@code("16L") var EV_ONESHOT: UInt16 { get }
@code("32L") var EV_CLEAR: UInt16 { get }
@code("128L") var EV_DISPATCH: UInt16 { get }
@code("32768L") var EV_EOF: UInt16 { get }
@code("16777216L") var NOTE_TRIGGER: UInt32 { get }
@code("0L") var NOTE_FFNOP: UInt32 { get }
@code("1073741824L") var NOTE_FFAND: UInt32 { get }
@code("2147483648L") var NOTE_FFOR: UInt32 { get }
@code("3221225472L") var NOTE_FFCOPY: UInt32 { get }
@code("16777215L") var NOTE_FFLAGSMASK: UInt32 { get }
@code("1L") var NOTE_SECONDS: UInt32 { get }
@code("2L") var NOTE_USECONDS: UInt32 { get }
@code("4L") var NOTE_NSECONDS: UInt32 { get }
@code("com.akezhan.swift.sys.Kqueue.make()") func kqueue() -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, com.akezhan.swift.sys.Kqueue.one($1), $2, null, $4, -1L)") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ none: Int?, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, com.akezhan.swift.sys.Kqueue.one($1), $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ change: inout kevent, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1.value, $2, null, $4, -1L)") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ none: Int?, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1.value, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1.value, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1.value, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1.value, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1.value, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1.value, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ changes: inout [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1, $2, null, $4, -1L)") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ none: Int?, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, $1, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, $1, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ changes: [kevent], _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, null, $2, null, $4, -1L)") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ none: Int?, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, null, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, null, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.kevent($0, null, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ events: inout [kevent], _ most: Int32, _ time: timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, null, $2, $3, $4, -1L)") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: Int?) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, null, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5.value))") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: inout timespec) -> Int32
@code("com.akezhan.swift.sys.Kqueue.keventOne($0, null, $2, $3, $4, com.akezhan.swift.sys.Kqueue.span($5))") func kevent(_ kq: Int32, _ none: Int?, _ n: Int32, _ event: inout kevent, _ most: Int32, _ time: timespec) -> Int32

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

// ---- Mach: its time, its locks, and what the kernel tells about the machine (osfmk/mach, libkern/os, bsd/kern/kern_sysctl.c) ----

typealias kern_return_t = Int32
typealias mach_timebase_info_data_t = mach_timebase_info
@code("0") var KERN_SUCCESS: Int32 { get }
@java("com.akezhan.swift.sys.Mach.Base", "com.akezhan.swift.sys.Mach.Base") struct mach_timebase_info {
    @code("new com.akezhan.swift.sys.Mach.Base()") init()
    @code("$self.numer") var numer: UInt32 { get }
    @code("$self.denom") var denom: UInt32 { get }
}
/** A tick is a nanosecond here, and the program is told so. */
@code("com.akezhan.swift.sys.Mach.base($0)") func mach_timebase_info(_ into: inout mach_timebase_info) -> kern_return_t
/** Stands still while the phone sleeps. */
@code("com.akezhan.swift.sys.Linux.kernel.clock(1)") func mach_absolute_time() -> UInt64
/** Goes on while the phone sleeps. */
@code("com.akezhan.swift.sys.Linux.kernel.clock(7)") func mach_continuous_time() -> UInt64
@code("com.akezhan.swift.sys.Mach.until($0)") func mach_wait_until(_ deadline: UInt64) -> kern_return_t
@java("com.akezhan.swift.sys.Lock", "com.akezhan.swift.sys.Lock") struct os_unfair_lock { @code("new com.akezhan.swift.sys.Lock()") init() }
typealias os_unfair_lock_s = os_unfair_lock
/** Whoever has it already and asks again is stopped, as in XNU. */
@code("com.akezhan.swift.sys.Mach.lock($0.value)") func os_unfair_lock_lock(_ l: inout os_unfair_lock)
@code("com.akezhan.swift.sys.Mach.tryLock($0.value)") func os_unfair_lock_trylock(_ l: inout os_unfair_lock) -> Bool
@code("com.akezhan.swift.sys.Mach.unlock($0.value)") func os_unfair_lock_unlock(_ l: inout os_unfair_lock)
@code("com.akezhan.swift.sys.Mach.sysctlInt($0, $1, $2)") func sysctlbyname(_ name: String, _ into: inout Int32, _ size: inout Int, _ new: Int?, _ newSize: Int) -> Int32
@code("com.akezhan.swift.sys.Mach.sysctlLong($0, $1, $2)") func sysctlbyname(_ name: String, _ into: inout Int, _ size: inout Int, _ new: Int?, _ newSize: Int) -> Int32
@code("com.akezhan.swift.sys.Mach.sysctlLong($0, $1, $2)") func sysctlbyname(_ name: String, _ into: inout UInt64, _ size: inout Int, _ new: Int?, _ newSize: Int) -> Int32
@code("com.akezhan.swift.sys.Mach.sysctlText($0, $1, $2)") func sysctlbyname(_ name: String, _ into: inout [UInt8], _ size: inout Int, _ new: Int?, _ newSize: Int) -> Int32
@code("com.akezhan.swift.sys.Mach.sysctlText($0, null, $2)") func sysctlbyname(_ name: String, _ into: Int?, _ size: inout Int, _ new: Int?, _ newSize: Int) -> Int32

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
typealias OSAllocatedUnfairLock = NSLock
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
@java("com.akezhan.swift.sys.Group", "com.akezhan.swift.sys.Group") final class DispatchGroup: Hashable {
    @code("new com.akezhan.swift.sys.Group()") init()
    @code("$self.enter()") func enter()
    @code("$self.leave()") func leave()
    @code("$self.await()") func wait()
    @code("$self.then($0, $1)") func notify(queue: DispatchQueue, execute: () -> Void)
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
    @code("$0.runs($self, $1)") func async(group: DispatchGroup, execute: () -> Void)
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
