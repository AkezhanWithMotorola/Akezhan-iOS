import Darwin

/** AudioTrack: the mixer of the phone takes the sound of the bus from it. */
final class PhoneSpeaker: Speaker {
    private var track: AudioTrack?
    private var rate = 44100
    /** One number for all sound of the app, so that the equalizer of the phone finds it. */
    let session: Int
    private var device: AudioDevice?
    private let stamp = AudioTimestamp()
    private var known = false
    private var asked = 0
    private var begun = 0
    private var last = 0
    private var running = false

    init(session: Int) { self.session = session }

    func open(rate: Int) -> Int {
        self.rate = rate
        // A third of a second: enough for a phone which is busy, and little enough for the knobs of the mix.
        let what = tries { self.track = AudioTrack.open(rate, rate / 3, self.session) }
        if what != nil { track = nil }
        reset()
        guard let t = track else { return 0 }
        if let device { _ = t.prefer(device) }
        return t.room
    }
    private func reset() { known = false; last = 0; running = false; asked = 0 }

    func write(_ s: Samples, _ from: Int, _ frames: Int) -> Int {
        guard let t = track else { return -1 }
        let n = t.write(s, from * 2, frames * 2)
        return n < 0 ? -1 : n / 2
    }

    func start() {
        begun = clock_gettime_nsec_np(CLOCK_MONOTONIC)
        known = false
        asked = begun
        running = true
        if let t = track { _ = tries { t.play() } }
    }
    func hold() {
        _ = heard
        running = false
        if let t = track { _ = tries { t.pause() } }
    }
    func clear() { track?.flush(); reset() }
    func shut() { track?.release(); track = nil; reset() }

    func prefer(_ d: AudioDevice?) { device = d; _ = track?.prefer(d) }

    /** AudioTrack says when which frame was heard, delay of the headphones included; until it knows, what it has taken has to do. */
    var heard: Int {
        guard let t = track, running else { return last }
        let now = clock_gettime_nsec_np(CLOCK_MONOTONIC)
        if now - asked > (known ? 1_000_000_000 : 100_000_000) {
            asked = now
            if t.stamp(stamp) && stamp.nanos > begun && stamp.frame > 0 { known = true }
        }
        let at = known ? stamp.frame + (now - stamp.nanos) * rate / 1_000_000_000 : t.head
        if at > last { last = at }
        return last
    }
}
