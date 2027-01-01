package swift2java

import java.io.File

/** By hand: which files can be read at all, before anything is known about their types. */
object Census {
    @JvmStatic fun main(args: Array<String>) {
        var good = 0; val bad = ArrayList<String>()
        for (f in args.flatMap { a -> File(a).walk().filter { it.extension == "swift" }.toList() }) try { Parser(Lexer(f.name, f.readText()).read()).file(f.name); good++ } catch (e: SwiftProblem) { bad += e.toString() } catch (e: Throwable) { bad += "${f.name}: $e" }
        bad.forEach(::println); println("read $good of ${good + bad.size}")
    }
}
