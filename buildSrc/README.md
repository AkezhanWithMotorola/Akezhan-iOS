# swift2java

Translates Swift, SwiftUI screens included, into Java while the app is being built. No Swift code runs on the phone: `app/src/main/swift/*.swift` becomes
`com.akezhan.screens.*` (Java). What draws them is Swift as well: `app/src/main/swiftui/*.swift`, an open SwiftUI of about 5 300 lines, becomes `com.akezhan.ui.*`. Layout, letters, backgrounds,
blur, glass, buttons, lists, pages, sheets, springs and touches are all in there. The phone gives it an empty canvas, the width of letters, touches, the keyboard and the clock, no look of anything.

    app/src/main/swift/*.swift    →  translateSwiftDebug / …Release    →  app/build/generated/java/…/com/akezhan/screens/*.java
    app/src/main/swiftui/*.swift  →  translateSwiftUiDebug / …Release  →  app/build/generated/java/…/com/akezhan/ui/*.java

| Part | Where |
| --- | --- |
| Lexer, parser, types, translator | `src/main/kotlin/swift2java` |
| What the standard library and SwiftUI look like (declarations in Swift) | `src/main/resources/swift2java/*.swift` |
| The library itself, in Java | `app/src/main/java/com/akezhan/swift` |
| What draws the screens, in Swift | `app/src/main/swiftui` |
| What it asks of the phone (declarations: `phone.swift`) | `app/src/main/java/com/akezhan/swift/ui/{Phone,Paper}.java` |
| The phone's answer: a view with a canvas | `app/src/main/java/com/lormusic/app/swiftui/SwiftScreen.kt` |
| Tests of the interface without a phone | `app/src/test/java/com/lormusic/app/swiftui/SwiftEngineTest.kt` |
| Tests | `src/test/kotlin/swift2java`: Swift is translated, compiled by javac and run, and what it prints is compared |

## What it understands

Structs with value semantics, classes, enums with payloads and raw values, protocols with extensions and default implementations, generics, closures (trailing ones, `$0`), optionals
(`if let`, `guard let`, `??`, `?.`, `!`), `switch` with patterns, tuples, `inout`, `throws`/`try`/`catch`/`defer`, computed and lazy properties, observers, subscripts, operators, string
interpolation, ranges, `Array`/`Set`/`Dictionary` with the usual functions, type inference across all of that.

SwiftUI: stacks, grids, `List`, `ScrollView`, `NavigationStack`, `TabView`, sheets, alerts, menus, `Toggle`, `Slider`, `Stepper`, `Picker`, `TextField`, `GeometryReader`, `@State`, `@Binding`,
`@Observable`, `@Environment`, animations, transitions, view modifiers and button styles of one's own.

What it does not understand is an error of the build with the file and the line, never silently wrong code.

## Where the interface comes from

The rules of layout, the springs and curves, the system colours, the switch, the slider and the bordered button follow [OpenSwiftUI](https://github.com/OpenSwiftUIProject/OpenSwiftUI) (MIT). It cannot be
translated as it stands: it is built on a C++ attribute graph and on Apple's own frameworks for letters, materials, glass, lists and pages. Those parts are written anew in Swift.

`SwiftRepoKt` (test sources) runs the translator over files of the tests of [swiftlang/swift](https://github.com/swiftlang/swift): of 238 chosen ones 27 print exactly what they should, 197 are refused with the
line which is not understood (Foundation, reference counting, associated types and the like), 10 print something else and 4 give Java that does not compile.

## Limits

- All rows of a `LazyVStack` are laid out at once. Rows of a list cannot be put in another order by hand (`onMove`).

- No Swift compiler was at hand when this was written: the expected output in the tests was worked out by hand from the language's documentation.
- `async`/`await` runs straight through; there are no actors.
- No macros but `@Observable`, no Objective-C, no UIKit. Of Foundation only what the prelude declares.
- A view of one's own that contains a `Section` is one row of a `List`, not several.

By hand: `swift2java.TryKt [-p package] [-d folder] files…` (test sources) prints the Java, or writes it.
