package swift2java

import java.io.File
import java.util.function.Consumer

/** By hand: translates files of swift-driver together with its own tests (package Testing) and runs those: DriverRepoKt [-v] files… */
object DriverRepo {
    /** #expect and #require of the package Testing. */
    val testing = """
        var wrongs = 0
        struct Unmet: Error {}
        func expect(_ ok: Bool, _ why: String = "") { if !ok { wrongs += 1; print("UNMET " + why) } }
        func require(_ ok: Bool, _ why: String = "") throws { if !ok { throw Unmet() } }
        func require<T>(_ v: T?, _ why: String = "") throws -> T { if let v { return v }; throw Unmet() }
    """.trimIndent()

    fun run(files: List<File>, loud: Boolean): String {
        val texts = LinkedHashMap(files.associate { it.name to it.readText() }); val calls = StringBuilder("var done = 0\n")
        for ((_, t) in texts) for (s in Regex("@Suite[^\\n]*?struct (\\w+)|@Suite\\s*(?:\\([^)]*\\))?\\s*struct (\\w+)").findAll(t)) {
            val n = s.groupValues[1].ifEmpty { s.groupValues[2] }
            for (f in Regex("@Test(?:\\([^)]*\\))? func (\\w+)\\(\\)").findAll(t.substring(s.range.first))) calls.append("do { try $n().${f.groupValues[1]}(); done += 1 } catch { wrongs += 1; print(\"$n.${f.groupValues[1]} threw \\(error)\") }\n")
        }
        texts["testing.swift"] = testing; texts["main.swift"] = calls.append("print(\"DONE \\(done), wrong \\(wrongs)\")\n").toString()
        val tr = Translator("demo")
        val java = try { tr.run(texts) } catch (e: SwiftProblem) { return tr.problems.ifEmpty { listOf(e) }.joinToString("\n") { it.message.orEmpty() } + "\n${tr.problems.size} problems" }
        System.getProperty("keep")?.let { k -> File(k).mkdirs(); java.forEach { (n, x) -> File(k, n).writeText(x) } }
        val loader = try { Runner.compiled(java) } catch (e: IllegalStateException) { val m = e.message.orEmpty(); return m.lines().filter { ": error:" in it }.joinToString("\n") { it.substringAfterLast('/') } }
        val b = StringBuffer()
        loader.loadClass("com.akezhan.swift.Rt").getField("out").set(null, Consumer<String> { b.append(it) })
        try { loader.loadClass("demo.Main").getMethod("main", Array<String>::class.java).invoke(null, arrayOf<String>()) } catch (e: java.lang.reflect.InvocationTargetException) { b.append("!! ${e.targetException} ${e.targetException.stackTrace.take(8).joinToString("\n   ")}") }
        return b.toString()
    }
}

fun main(args: Array<String>) = println(DriverRepo.run(args.filter { !it.startsWith("-") }.map(::File), "-v" in args))
