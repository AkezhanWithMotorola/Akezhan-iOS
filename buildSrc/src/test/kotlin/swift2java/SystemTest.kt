package swift2java

import org.junit.Assert.assertEquals
import org.junit.Test

/** Calls into Darwin and Foundation, as Swift for iOS writes them. Here they end in Java's own files and threads, in the app in the kernel of the phone. */
class SystemTest {
    private fun prints(swift: String, wanted: String) = assertEquals(wanted.trimIndent().trim(), Runner.run(swift.trimIndent()).trim())
    private val dir = java.nio.file.Files.createTempDirectory("calls").toFile().path

    @Test fun files() = prints("""
        import Darwin
        let path = "$dir/a.bin"
        let fd = open(path, O_RDWR | O_CREAT | O_TRUNC, 0o644)
        guard fd >= 0 else { fatalError("open: " + strerror(errno)) }
        let out = UnsafeMutableRawPointer.allocate(byteCount: 16, alignment: 8)
        out.storeBytes(of: 7, as: Int32.self)
        out.storeBytes(of: 1.5, toByteOffset: 4, as: Float.self)
        (out + 8).storeBytes(of: 258, as: Int.self)
        print(write(fd, out, 16), lseek(fd, 0, SEEK_CUR))
        var st = stat()
        print(fstat(fd, &st), st.st_size, st.st_mode & S_IFMT == S_IFREG)
        let back = UnsafeMutableRawPointer.allocate(byteCount: 16, alignment: 8)
        print(pread(fd, back, 8, 8), back.load(as: Int16.self), back.load(as: Int.self), back.load(fromByteOffset: 1, as: UInt8.self))
        print(lseek(fd, 0, SEEK_SET), read(fd, back, 16), back.load(as: Int32.self), back.load(fromByteOffset: 4, as: Float.self))
        print(read(fd, back, 16))
        var bytes = [UInt8](repeating: 0, count: 4)
        lseek(fd, 8, SEEK_SET)
        print(read(fd, &bytes, 4), bytes)
        print(ftruncate(fd, 5), stat(path, &st), st.st_size, close(fd))
        print(close(fd), errno == EBADF, strerror(errno))
        print(open(path + ".no", O_RDONLY), errno == ENOENT, access(path, F_OK), unlink(path), access(path, F_OK))
    """, """
        16 16
        0 16 true
        8 258 258 1
        0 16 7 1.5
        0
        4 [2, 1, 0, 0]
        0 0 5 0
        -1 true Bad file descriptor
        -1 true 0 0 -1
    """)

    @Test fun pipesAndThreads() = prints("""
        import Foundation
        var ends: [Int32] = [0, 0]
        print(pipe(&ends))
        var waited = [pollfd(fd: ends[0], events: Int16(POLLIN), revents: 0)]
        print(poll(&waited, 1, 10))
        let t = Thread { let b: [UInt8] = [104, 105]; usleep(20_000); _ = write(ends[1], b, 2) }
        t.name = "writer"
        t.start()
        print(poll(&waited, 1, 2000), waited[0].revents & POLLIN != 0)
        var got = [UInt8](repeating: 0, count: 8)
        print(read(ends[0], &got, 8), String(decoding: got.prefix(2), as: UTF8.self))
        close(ends[0]); close(ends[1])
        let gate = NSCondition()
        var ready = 0
        for i in 1...3 { DispatchQueue.global().async { gate.lock(); ready += i; gate.signal(); gate.unlock() } }
        gate.lock()
        while ready < 6 { gate.wait() }
        gate.unlock()
        print(ready)
        let q = DispatchQueue(label: "one")
        var order: [Int] = []
        for i in 0..<5 { q.async { order.append(i) } }
        print(q.sync { order.count }, order)
        let lock = NSLock()
        print(lock.withLock { ready * 2 }, Thread.isMainThread)
        let end = DispatchSemaphore(value: 0)
        let soon = 0.01
        DispatchQueue.main.asyncAfter(deadline: .now() + soon) { end.signal() }
        end.wait()
        var a = timespec(), b = timespec()
        clock_gettime(CLOCK_MONOTONIC, &a); usleep(2000); clock_gettime(CLOCK_MONOTONIC, &b)
        print((b.tv_sec - a.tv_sec) * 1_000_000_000 + b.tv_nsec - a.tv_nsec >= 2_000_000, getpid() > 0, sysconf(_SC_PAGESIZE) >= 4096)
    """, """
        0
        0
        1 true
        2 hi
        6
        5 [0, 1, 2, 3, 4]
        12 false
        true true true
    """)

    @Test fun numbersOfC() = prints("""
        let x: Float = 0.5
        print(max(-1, min(1, x * 4)), min(1, x), max(x, 2))
    """, "1.0 0.5 2.0")

    @Test fun addresses() = prints("""
        import Foundation
        let u = URL(string: "https://a.example/songs/one%20two.m4a?x=1")!
        print(u.scheme ?? "", u.host ?? "", u.path, u.lastPathComponent, u.pathExtension, u.query ?? "", u.isFileURL)
        let f = URL(fileURLWithPath: "/tmp/a b.mp3")
        print(f.isFileURL, f.path, f.lastPathComponent, URL(string: "") == nil, URL(string: "a b") == nil, NSTemporaryDirectory().hasSuffix("/"))
    """, """
        https a.example /songs/one two.m4a one two.m4a m4a x=1 false
        true /tmp/a b.mp3 a b.mp3 true true true
    """)

    /** The players of iOS become those of the app. What they do is tested there: PlayersTest. */
    @Test fun players() {
        val java = Runner.java("""
            import AVFoundation
            final class Clicks: NSObject, AVAudioPlayerDelegate {
                let queue = AVQueuePlayer(items: [AVPlayerItem(url: URL(fileURLWithPath: "/a"))])
                var sound: AVAudioPlayer?
                func start() throws {
                    try AVAudioSession.sharedInstance().setCategory(.playback)
                    try AVAudioSession.sharedInstance().setActive(true)
                    sound = try AVAudioPlayer(contentsOf: URL(fileURLWithPath: "/b"))
                    sound?.delegate = self
                    queue.seek(to: CMTime(seconds: 1.5, preferredTimescale: 600))
                    queue.play()
                }
                var plays: Bool { queue.timeControlStatus == .playing }
                func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) { sound = nil }
            }
        """.trimIndent())["Clicks.java"]!!
        for (x in listOf("implements com.akezhan.media.AVAudioPlayerDelegate", "com.akezhan.media.AVPlayer.makeItemsBus(", "com.akezhan.media.AVAudioPlayer.makeContentsOfBus(", ".seekTo(com.akezhan.media.CMTime.makeSecondsPreferredTimescale(1.5, 600))", "com.akezhan.media.AVPlayerTimeControlStatus.playing", "void audioPlayerDidFinishPlayingSuccessfully(")) org.junit.Assert.assertTrue("$x is not in\n$java", x in java)
    }

    /** Without an import the names of C belong to the program. */
    @Test fun onlyWhenImported() = prints("""
        func open(_ s: String) -> String { "open " + s }
        struct stat { var n = 1 }
        print(open("door"), stat().n)
    """, "open door 1")
}
