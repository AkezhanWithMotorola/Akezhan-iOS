# swift2java

Translates Swift, SwiftUI screens included, into Java while the app is being built. No Swift code runs on the phone: `app/src/main/swift/*.swift` becomes
`com.akezhan.screens.*` (Java). What draws them is Swift as well: `app/src/main/swiftui/*.swift`, an open SwiftUI of about 6 800 lines, becomes `com.akezhan.ui.*`. Layout, letters, backgrounds,
blur, glass, buttons, lists, pages, sheets, springs and touches are all in there, and so is the Android view it is drawn on, with its
keyboard, touches and screen reader. Kotlin only holds the door open: a few composables, because a composable cannot be called from anywhere else.

There is no interface of its own in Swift. Swift moves into the app piece by piece; so far it draws

- the questions (`Ask.swift`): deleting, new playlists, keys, passwords, backups. They look the same in every style of the app,
- the mixes on the first page (`ForYou.swift`),
- the words of a song, on their page and in the bar under the player (`app/src/main/swiftui/Lyrics.swift`).

Sheets, menus and all other pages are still Compose.

    app/src/main/swift/*.swift    →  translateSwiftDebug / …Release    →  app/build/generated/java/…/com/akezhan/screens/*.java
    app/src/main/swiftui/*.swift  →  translateSwiftUiDebug / …Release  →  app/build/generated/java/…/com/akezhan/ui/*.java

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
