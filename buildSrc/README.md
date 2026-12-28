# swift2java

Translates Swift, SwiftUI screens included, into Java while the app is being built. No Swift code runs on the phone: `app/src/main/swift/*.swift` becomes
`com.akezhan.screens.*` (Java), and `com.lormusic.app.swiftui` draws those screens with Compose in the look of iOS.

    app/src/main/swift/*.swift  →  translateSwiftDebug / translateSwiftRelease  →  app/build/generated/java/…/com/akezhan/screens/*.java

| Part | Where |
| --- | --- |
| Lexer, parser, types, translator | `src/main/kotlin/swift2java` |
| What the standard library and SwiftUI look like (declarations in Swift) | `src/main/resources/swift2java/*.swift` |
| The library itself, in Java | `app/src/main/java/com/akezhan/swift` |
| What draws the screens | `app/src/main/java/com/lormusic/app/swiftui` |
| Tests | `src/test/kotlin/swift2java`: Swift is translated, compiled by javac and run, and what it prints is compared |

## What it understands

Structs with value semantics, classes, enums with payloads and raw values, protocols with extensions and default implementations, generics, closures (trailing ones, `$0`), optionals
(`if let`, `guard let`, `??`, `?.`, `!`), `switch` with patterns, tuples, `inout`, `throws`/`try`/`catch`/`defer`, computed and lazy properties, observers, subscripts, operators, string
interpolation, ranges, `Array`/`Set`/`Dictionary` with the usual functions, type inference across all of that.

SwiftUI: stacks, grids, `List`, `ScrollView`, `NavigationStack`, `TabView`, sheets, alerts, menus, `Toggle`, `Slider`, `Stepper`, `Picker`, `TextField`, `GeometryReader`, `@State`, `@Binding`,
`@Observable`, `@Environment`, animations, transitions, view modifiers and button styles of one's own.

What it does not understand is an error of the build with the file and the line, never silently wrong code.

## Limits

- No Swift compiler was at hand when this was written: the expected output in the tests was worked out by hand from the language's documentation.
- `async`/`await` runs straight through; there are no actors.
- No macros but `@Observable`, no Objective-C, no UIKit. Of Foundation only what the prelude declares.
- A view of one's own that contains a `Section` is one row of a `List`, not several.

By hand: `swift2java.TryKt [-p package] [-d folder] files…` (test sources) prints the Java, or writes it.
