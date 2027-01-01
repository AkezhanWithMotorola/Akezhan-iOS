// What `import AVFoundation` brings: the players of iOS. Behind them is the bus of the app, written in Swift itself: app/src/main/media.

@java("com.akezhan.media.CMTime", "com.akezhan.media.CMTime") struct CMTime: Hashable {
    @code("com.akezhan.media.CMTime.makeValueTimescale($0, $1)") init(value: Int, timescale: Int32)
    @code("com.akezhan.media.CMTime.makeSecondsPreferredTimescale($0, $1)") init(seconds: Double, preferredTimescale: Int32)
    @code("com.akezhan.media.CMTime.makeValueTimescale(0L, 1)") static var zero: CMTime { get }
    @code("com.akezhan.media.CMTime.makeValueTimescale(0L, 0)") static var invalid: CMTime { get }
    @code("$self.getValue()") var value: Int { get }
    @code("$self.getTimescale()") var timescale: Int32 { get }
    @code("$self.getSeconds()") var seconds: Double { get }
    @code("$self.getIsValid()") var isValid: Bool { get }
}
@code("com.akezhan.media.CMTime.makeValueTimescale($0, $1)") func CMTimeMake(value: Int, timescale: Int32) -> CMTime
@code("com.akezhan.media.CMTime.makeSecondsPreferredTimescale($0, $1)") func CMTimeMakeWithSeconds(_ seconds: Double, preferredTimescale: Int32) -> CMTime
@code("$0.getSeconds()") func CMTimeGetSeconds(_ t: CMTime) -> Double

@java("com.akezhan.media.AVPlayerItem", "com.akezhan.media.AVPlayerItem") final class AVPlayerItem: Hashable {
    @java("com.akezhan.media.AVPlayerItemStatus", "com.akezhan.media.AVPlayerItemStatus") struct Status: Hashable {
        @code("com.akezhan.media.AVPlayerItemStatus.unknown") static var unknown: Status { get }
        @code("com.akezhan.media.AVPlayerItemStatus.readyToPlay") static var readyToPlay: Status { get }
        @code("com.akezhan.media.AVPlayerItemStatus.failed") static var failed: Status { get }
    }
    @code("com.akezhan.media.AVPlayerItem.makeUrl($0)") init(url: URL)
    @code("$self.getStatus()") var status: Status { get }
    @code("$self.getDuration()") var duration: CMTime { get }
}
@java("com.akezhan.media.AVPlayer", "com.akezhan.media.AVPlayer") final class AVPlayer: Hashable {
    @java("com.akezhan.media.AVPlayerStatus", "com.akezhan.media.AVPlayerStatus") struct Status: Hashable {
        @code("com.akezhan.media.AVPlayerStatus.unknown") static var unknown: Status { get }
        @code("com.akezhan.media.AVPlayerStatus.readyToPlay") static var readyToPlay: Status { get }
        @code("com.akezhan.media.AVPlayerStatus.failed") static var failed: Status { get }
    }
    @java("com.akezhan.media.AVPlayerTimeControlStatus", "com.akezhan.media.AVPlayerTimeControlStatus") struct TimeControlStatus: Hashable {
        @code("com.akezhan.media.AVPlayerTimeControlStatus.paused") static var paused: TimeControlStatus { get }
        @code("com.akezhan.media.AVPlayerTimeControlStatus.waitingToPlayAtSpecifiedRate") static var waitingToPlayAtSpecifiedRate: TimeControlStatus { get }
        @code("com.akezhan.media.AVPlayerTimeControlStatus.playing") static var playing: TimeControlStatus { get }
    }
    @code("com.akezhan.media.AVPlayer.makeItemsBus(SwiftArray.of(), com.akezhan.media.Home.bus())") init()
    @code("com.akezhan.media.AVPlayer.makeItemsBus(SwiftArray.of(com.akezhan.media.AVPlayerItem.makeUrl($0)), com.akezhan.media.Home.bus())") init(url: URL)
    @code("com.akezhan.media.AVPlayer.makeItemsBus(SwiftArray.of($0), com.akezhan.media.Home.bus())") init(playerItem: AVPlayerItem)
    @code("com.akezhan.media.AVPlayer.makeItemsBus($0, com.akezhan.media.Home.bus())") init(items: [AVPlayerItem])
    @code("$self.play()") func play()
    @code("$self.pause()") func pause()
    @code("$self.getRate()", "$self.setRate($value)") var rate: Float { get set }
    @code("$self.getVolume()", "$self.setVolume($value)") var volume: Float { get set }
    @code("$self.getIsMuted()", "$self.setIsMuted($value)") var isMuted: Bool { get set }
    @code("$self.getStatus()") var status: Status { get }
    @code("$self.getTimeControlStatus()") var timeControlStatus: TimeControlStatus { get }
    @code("$self.getCurrentItem()") var currentItem: AVPlayerItem? { get }
    @code("$self.items()") func items() -> [AVPlayerItem]
    @code("$self.currentTime()") func currentTime() -> CMTime
    @code("$self.seekTo($0)") func seek(to: CMTime)
    @code("$self.seekToCompletionHandler($0, $1)") func seek(to: CMTime, completionHandler: (Bool) -> Void)
    @code("$self.replaceCurrentItemWith($0)") func replaceCurrentItem(with: AVPlayerItem?)
    @code("$self.insert($0)") func insert(_ item: AVPlayerItem, after: AVPlayerItem?)
    @code("$self.advanceToNextItem()") func advanceToNextItem()
    @code("$self.removeAllItems()") func removeAllItems()
    @code("$self.addPeriodicTimeObserverForIntervalUsing($0, $2)") func addPeriodicTimeObserver(forInterval: CMTime, queue: DispatchQueue?, using: (CMTime) -> Void) -> Int
    @code("$self.removeTimeObserver($0)") func removeTimeObserver(_ observer: Int)
    /** Not in iOS, which sends a notification: a song was heard to its end. */
    @code("$self.getDidPlayToEnd()", "$self.setDidPlayToEnd($value)") var didPlayToEnd: ((AVPlayerItem) -> Void)? { get set }
    /** Not in iOS, where a player ends when nobody holds it any more. */
    @code("$self.close()") func close()
}
typealias AVQueuePlayer = AVPlayer

@face @java("com.akezhan.media.AVAudioPlayerDelegate", "com.akezhan.media.AVAudioPlayerDelegate") protocol AVAudioPlayerDelegate: AnyObject {
    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool)
}
@java("com.akezhan.media.AVAudioPlayer", "com.akezhan.media.AVAudioPlayer") final class AVAudioPlayer: Hashable {
    @code("com.akezhan.media.AVAudioPlayer.makeContentsOfBus($0, com.akezhan.media.Home.bus())") init(contentsOf: URL)
    @code("$self.prepareToPlay()") func prepareToPlay() -> Bool
    @code("$self.play()") func play() -> Bool
    @code("$self.pause()") func pause()
    @code("$self.stop()") func stop()
    @code("$self.getIsPlaying()") var isPlaying: Bool { get }
    @code("$self.getCurrentTime()", "$self.setCurrentTime($value)") var currentTime: Double { get set }
    @code("$self.getDuration()") var duration: Double { get }
    @code("$self.getVolume()", "$self.setVolume($value)") var volume: Float { get set }
    @code("$self.getRate()", "$self.setRate($value)") var rate: Float { get set }
    @code("$self.getEnableRate()", "$self.setEnableRate($value)") var enableRate: Bool { get set }
    @code("$self.getNumberOfLoops()", "$self.setNumberOfLoops($value)") var numberOfLoops: Int { get set }
    @code("$self.getDelegate()", "$self.setDelegate($value)") var delegate: AVAudioPlayerDelegate? { get set }
    @code("$self.close()") func close()
}

/** Sound of an app for music: Android has one kind of it, so the category says nothing here. */
@java("com.akezhan.media.AVAudioSession", "com.akezhan.media.AVAudioSession") final class AVAudioSession {
    @words @java("String", "String") struct Category: Hashable {
        static var playback: Category { get }
        static var ambient: Category { get }
        static var soloAmbient: Category { get }
        static var playAndRecord: Category { get }
    }
    @code("com.akezhan.media.AVAudioSession.getShared()") static func sharedInstance() -> AVAudioSession
    @code("Rt.eq($0, $0)") func setCategory(_ c: Category)
    @code("$self.setActive($0)") func setActive(_ on: Bool)
    @code("$self.getInterruption()", "$self.setInterruption($value)") var interruption: ((Int) -> Void)? { get set }
}
