# swift2java

Translates Swift, SwiftUI screens included, into Java while the app is being built. No Swift code runs on the phone: `app/src/main/swift/*.swift` becomes
`com.akezhan.screens.*` (Java). What draws them is Swift as well: `app/src/main/swiftui/*.swift`, an open SwiftUI of about 6 800 lines, becomes `com.akezhan.ui.*`. Layout, letters, backgrounds,
blur, glass, buttons, lists, pages, sheets, springs and touches are all in there, and so is the Android view it is drawn on, with its
keyboard, touches and screen reader. Kotlin only holds the door open: a few composables, because a composable cannot be called from anywhere else.

Swift draws in two places.

**In the usual interface**, piece by piece:

- the questions (`Ask.swift`): deleting, new playlists, keys, passwords, backups. They look the same in every style of the app,
- the sleep timer (`SleepTimer.swift`): two drums, the usual times, and a ring which runs down,
- the mixes on the first page (`ForYou.swift`),
- the words of a song, on their page and in the bar under the player (`app/src/main/swiftui/Lyrics.swift`).

Sheets, menus and all other pages there are Compose.

**With "iOS-свифтер" switched on** (Settings), Swift draws everything and Material 3 nothing: `App.swift` is the whole of it, with the pages
in `Home.swift`, `Library.swift`, `Search.swift`, `Settings.swift` and `Player.swift`. `Music.swift` says what the pages need, `Phone.swift`
gives it to them from the app. Kotlin (`SwiftApp.kt`) asks Android for permissions, for the word of the listener before a file goes, and passes
the way back on. The browser, Lorraine, checkers and the accounts are only in the usual interface. If the Swift interface should ever crash, the
switch goes off by itself, so the next start is in the usual one.

    app/src/main/swift/*.swift    →  translateSwiftDebug / …Release    →  app/build/generated/java/…/com/akezhan/screens/*.java
    app/src/main/swiftui/*.swift  →  translateSwiftUiDebug / …Release  →  app/build/generated/java/…/com/akezhan/ui/*.java
    app/src/main/media/*.swift    →  translateMediaDebug / …Release    →  app/build/generated/java/…/com/akezhan/media/*.java

| Part | Where |
| --- | --- |
| Lexer, parser, types, translator | `src/main/kotlin/swift2java` |
| What the standard library and SwiftUI look like (declarations in Swift) | `src/main/resources/swift2java/*.swift` |
| The library itself, in Java | `app/src/main/java/com/akezhan/swift` |
| What draws the screens, in Swift | `app/src/main/swiftui` |
| What it asks of the phone (declarations: `phone.swift`) | `app/src/main/java/com/akezhan/swift/ui/{Phone,Paper}.java` |
| The phone's answer: a view with a canvas, in Swift | `app/src/main/swiftui/Host.swift` |
| The way from the app to a view in Swift | `app/src/main/swift/Door.swift` |
| The composables of it | `app/src/main/java/com/lormusic/app/swiftui/SwiftDoor.kt` |
| Tests of the questions and the mixes without a phone | `app/src/test/java/com/lormusic/app/swiftui/SwiftEngineTest.kt` |
| Tests | `src/test/kotlin/swift2java`: Swift is translated, compiled by javac and run, and what it prints is compared |

## Calls of iOS

`import Darwin` (or `Glibc`), `Foundation`, `Dispatch` and `AVFoundation` bring names which are declared in `darwin.swift` and `avfoundation.swift` of the resources. Without the import they belong to the program.

| Swift | On the phone |
| --- | --- |
| `open`, `read`, `pread`, `write`, `pwrite`, `lseek`, `ftruncate`, `fsync`, `stat`, `fstat`, `access`, `unlink`, `rename`, `mkdir`, `pipe`, `poll`, `close`, `errno` | the calls of the Linux kernel, through `android.system.Os` (`com.akezhan.phone.AndroidKernel`) |
| `clock_gettime`, `usleep`, `nanosleep`, `sched_yield`, `getpid`, `gettid`, `setpriority`, `sysconf`, `getenv` | the same |
| `UnsafeMutableRawPointer`, `malloc`, `free`, `memcpy`, `memset` | memory outside of the heap; reading beside it is an error and no crash |
| `kqueue`, `kevent` with files, timers and calls of the program itself | `poll` for the files, the rest in `Kqueue.java`. Of a file it is only told that there is something, not how many bytes; processes, signals, folders and Mach ports are refused with `EINVAL` |
| `mach_absolute_time`, `mach_continuous_time`, `mach_timebase_info`, `mach_wait_until`, `os_unfair_lock`, `sysctlbyname` for `hw.*` and `kern.ostype`, `kern.osrelease` | the clocks and the numbers of Linux. `ask.c` in `src/test/xnu` asks a real XNU the same questions, `said.txt` is its answer |
| `Thread`, `NSLock`, `NSCondition`, `DispatchSemaphore`, `DispatchGroup`, `DispatchQueue` | threads of Linux as Java has them; the main queue is the main looper |
| `URL`, `NSTemporaryDirectory`, `ProcessInfo`, `NSLog` | `java.net.URI`, the cache of the app, the log |
| `AVPlayer`, `AVQueuePlayer`, `AVPlayerItem`, `AVAudioPlayer`, `AVAudioSession`, `CMTime` | the player below |

There is no `mmap`, no sockets, no signals, no `NotificationCenter` (`AVPlayer.didPlayToEnd` stands for the one of a song which has ended), and no `AVAudioEngine`.

## The player

`app/src/main/media/*.swift` becomes `com.akezhan.media.*`: a sound bus and a player on it, without Media3.

    file, network → MediaExtractor → MediaCodec → ring → effects → speed → resampling ─┐
    the other track …                                                                ─┴→ Bus: mix → limiter → AudioTrack

- `Bus.swift`: one thread mixes all tracks, 512 frames at a time. Two tracks run by the same clock, to the sample.
- `Track.swift`: a recording and the one which follows it without a gap; the position is that of the sound which is heard now.
- `Shapes.swift`: another speed at the same pitch, another rate. `Decoder.swift`, `Speaker.swift`: MediaExtractor, MediaCodec, AudioTrack.
- `Sources.swift`: files with `pread`; the network goes into an unlinked file with `pwrite` and is read from there.
- `Picture.swift`: the picture of a video, which keeps to the clock of the sound.
- `AVFoundation.swift`: the players of iOS over it.

The queue of the app (`OwnDeck.kt`) plays on it. Playlists of small pieces (HLS) and whatever the phone cannot open go to Media3, song by song; when the bus itself fails, everything does. The switch is in
"Звук и эффекты". Decoding is done by the codecs of the phone: no codec is written in Swift. Tests: `app/src/test/java/com/akezhan/media`. They run on a speaker made of numbers; no real phone was at hand.

## Classes of Android and of the app

A `.swiftinterface` file beside the Swift files declares what is not Swift: which Java class a name stands for (`@java`), and what a call becomes (`@code`). `@base` marks a class of the library which
may be subclassed, `@face` an interface which a Swift class may implement. `app/src/main/swiftui/Android.swiftinterface` declares the parts of Android in use, `app/src/main/swiftui/Lyrics.swiftinterface`
and `app/src/main/swift/AkeHook.swiftinterface` those of the app.

## What it understands

Structs with value semantics, classes, enums with payloads and raw values, protocols with extensions and default implementations, generics, closures (trailing ones, `$0`), optionals
(`if let`, `guard let`, `??`, `?.`, `!`), `switch` with patterns, tuples, `inout`, `throws`/`try`/`catch`/`defer`, computed and lazy properties, observers, subscripts, operators, string
interpolation, ranges, `Array`/`Set`/`Dictionary` with the usual functions, type inference across all of that. Associated types, `where` clauses, `Self`, metatypes (`T.self`, `T()`, `is T`), generic
types nested in generic ones, `OptionSet`, `Result`, key paths which write, `@dynamicMemberLookup`, autoclosures, operators of one's own, protocol compositions, `T!`.

SwiftUI: stacks, grids, `List`, `ScrollView`, `NavigationStack`, `TabView`, sheets, alerts, menus, `Toggle`, `Slider`, `Stepper`, `Picker`, `TextField`, `GeometryReader`, `@State`, `@Binding`,
`@Observable`, `@Environment`, animations, transitions, view modifiers and button styles of one's own.

What it does not understand is meant to be an error of the build with the file and the line. That does not always hold: see the 21 below.

## Where the interface comes from

The rules of layout, the springs and curves, the system colours, the switch, the slider and the bordered button follow [OpenSwiftUI](https://github.com/OpenSwiftUIProject/OpenSwiftUI) (MIT). It cannot be
translated as it stands: it is built on a C++ attribute graph and on Apple's own frameworks for letters, materials, glass, lists and pages. Those parts are written anew in Swift.

`SwiftRepoKt` (test sources) runs the translator over files of the tests of [swiftlang/swift](https://github.com/swiftlang/swift): of 238 chosen ones 46 print exactly what they should, 159 are refused with the
line which is not understood (Objective-C, Foundation, reference counting, C headers and the like), 21 print something else, 10 give Java that does not compile and 2 stop with an error.

`DriverRepoKt` does the same for modules of [swift-driver](https://github.com/swiftlang/swift-driver) with their own tests: `StringAdditions`, `PrefixTrie`, `Multidictionary` and
`PredictableRandomNumberGenerator` pass all 16 of them. `Triple`, `Options` and `TwoLevelMap` are still refused. Nothing of either repository is part of the app.

## Limits

- All rows of a `LazyVStack` are laid out at once. Rows of a list cannot be put in another order by hand (`onMove`).

- No Swift compiler was at hand when this was written: the expected output in the tests was worked out by hand from the language's documentation.
- No reference counting: `deinit` is never called. No optional of an optional.
- `async`/`await` runs straight through; there are no actors.
- No macros but `@Observable`, no Objective-C, no UIKit. Of Foundation only what the prelude declares.
- A view of one's own that contains a `Section` is one row of a `List`, not several.

By hand: `swift2java.TryKt [-p package] [-d folder] files…` (test sources) prints the Java, or writes it.
