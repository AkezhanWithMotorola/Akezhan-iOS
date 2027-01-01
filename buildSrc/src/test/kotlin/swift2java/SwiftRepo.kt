package swift2java

import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Runs the executable tests of the repository of Swift itself (test/Interpreter and others) through the translator and compares what they print
 * with their CHECK lines. By hand: swift2java.SwiftRepoKt files…; with -v the reasons are shown in full.
 */
object SwiftRepo {
    /** What StdlibUnittest offers, as far as it can be said in the Swift the translator knows. */
    val unittest = """
        final class TestSuite {
            let name: String
            var tests: [(String, () throws -> Void)] = []
            init(_ name: String) { self.name = name; suites.append(self) }
            func test(_ name: String, _ body: @escaping () throws -> Void) { tests.append((name, body)) }
        }
        var suites: [TestSuite] = []
        var wrong = 0
        func bad(_ what: String) { wrong += 1; print("WRONG " + what) }
        func expectEqual<T: Equatable>(_ a: T, _ b: T, _ message: String = "") { if a != b { bad("\(a) != \(b) " + message) } }
        func expectNotEqual<T: Equatable>(_ a: T, _ b: T, _ message: String = "") { if a == b { bad("\(a) == \(b) " + message) } }
        func expectTrue(_ a: Bool, _ message: String = "") { if !a { bad("not true " + message) } }
        func expectFalse(_ a: Bool, _ message: String = "") { if a { bad("not false " + message) } }
        func expectNil<T>(_ a: T?, _ message: String = "") { if a != nil { bad("not nil " + message) } }
        func expectNotNil<T>(_ a: T?, _ message: String = "") { if a == nil { bad("nil " + message) } }
        func expectLT<T: Comparable>(_ a: T, _ b: T) { if !(a < b) { bad("\(a) !< \(b)") } }
        func expectGT<T: Comparable>(_ a: T, _ b: T) { if !(a > b) { bad("\(a) !> \(b)") } }
        func expectLE<T: Comparable>(_ a: T, _ b: T) { if !(a <= b) { bad("\(a) !<= \(b)") } }
        func expectGE<T: Comparable>(_ a: T, _ b: T) { if !(a >= b) { bad("\(a) !>= \(b)") } }
        func expectEqualSequence<T: Equatable>(_ a: [T], _ b: [T], _ message: String = "") { if a != b { bad("\(a) != \(b) " + message) } }
        func expectType<T>(_ t: T.Type, _ v: inout T) {}
        func expectPrinted<T>(_ wanted: String, _ v: T) { let s = "\(v)"; if s != wanted { bad(s + " is not " + wanted) } }
        func checkHashable<T: Hashable>(_ all: [T], equalityOracle same: (Int, Int) -> Bool, allowBrokenTransitivity: Bool = false) {
            for i in 0..<all.count { for j in 0..<all.count {
                if (all[i] == all[j]) != same(i, j) { bad("\(all[i]) and \(all[j])") }
                if all[i] == all[j] && all[i].hashValue != all[j].hashValue { bad("the hashes of \(all[i]) and \(all[j])") }
            } }
        }
        func _opaqueIdentity<T>(_ v: T) -> T { return v }
        func _blackHole<T>(_ v: T) {}
        func expectUnreachable(_ message: String = "") { bad("reached " + message) }
        func runAllTests() {
            for s in suites { for (n, t) in s.tests { do { try t() } catch { bad("\(s.name).\(n) threw \(error)") } } }
            print(wrong == 0 ? "ALL FINE" : "WRONG: \(wrong)")
        }
    """.trimIndent()

    class Result(val file: File, val stage: String, val why: String)

    fun run(file: File): Result {
        val text = file.readText(); val unit = "StdlibUnittest" in text
        val made = try { Translator("demo").run(if (unit) mapOf("main.swift" to text, "unittest.swift" to unittest) else mapOf("main.swift" to text)) }
            catch (e: SwiftProblem) { return Result(file, "translate", e.toString()) } catch (e: Throwable) { return Result(file, "crash", "$e ${e.stackTrace.take(3)}") }
        val loader = try { Runner.compiled(made) } catch (e: IllegalStateException) { return Result(file, "javac", e.message.orEmpty().lines().filter { ": error:" in it }.take(3).joinToString(" | ") { it.substringAfterLast('/') } + "\n" + e.message.orEmpty().substringBefore("---- ")) }
        val b = StringBuffer()
        loader.loadClass("com.akezhan.swift.Rt").getField("out").set(null, java.util.function.Consumer<String> { b.append(it) })
        var thrown: Throwable? = null
        val t = Thread(null, { try { loader.loadClass("demo.Main").getMethod("main", Array<String>::class.java).invoke(null, arrayOf<String>()) } catch (e: java.lang.reflect.InvocationTargetException) { thrown = e.targetException } }, "test", 64L shl 20)
        t.isDaemon = true; t.start(); t.join(10_000)
        if (t.isAlive) return Result(file, "endless", "")
        thrown?.let { return Result(file, "run", "$it ${it.stackTrace.take(3)}") }
        if (unit) return if (b.endsWith("ALL FINE\n")) Result(file, "ok", "") else Result(file, "wrong", b.toString().lines().filter { "WRONG" in it }.take(6).joinToString("\n"))
        return check(text, b.toString())?.let { Result(file, "wrong", it) } ?: Result(file, "ok", "")
    }

    /** As much of FileCheck as the tests use. */
    fun check(test: String, printed: String): String? {
        val out = printed.lines().map { it.replace(Regex("[ \\t]+"), " ") }; var at = 0; val known = HashMap<String, String>(); val not = ArrayList<String>()
        fun pattern(p: String): Pair<Regex, List<String>> {
            val names = ArrayList<String>(); val s = StringBuilder(); var i = 0
            while (i < p.length) when {
                p.startsWith("{{", i) -> { var e = p.indexOf("}}", i); while (e + 2 < p.length && p[e + 2] == '}') e++; s.append("(?:" + p.substring(i + 2, e) + ")"); i = e + 2 }
                p.startsWith("[[", i) && p.indexOf("]]", i) > 0 && Regex("\\[\\[[A-Za-z_][A-Za-z0-9_]*(:.*?)?]]").matchesAt(p, i) -> { val m = Regex("\\[\\[([A-Za-z_][A-Za-z0-9_]*)(:(.*?))?]]").matchAt(p, i)!!
                    if (m.groupValues[2].isEmpty()) s.append(Regex.escape(known[m.groupValues[1]].orEmpty())) else { names += m.groupValues[1]; s.append("(" + m.groupValues[3].replace(Regex("(?<!\\\\)\\((?!\\?)"), "(?:") + ")") }; i = m.range.last + 1 }
                else -> { s.append(Regex.escape(p[i].toString())); i++ }
            }
            return Regex(s.toString()) to names
        }
        val lines = Regex("//\\s*CHECK(-NEXT|-NOT|-DAG|-LABEL|-SAME|-EMPTY)?:(.*)").findAll(test).toList()
        if (lines.isEmpty()) return "no CHECK lines"
        for (l in lines) {
            val how = l.groupValues[1]; val want = l.groupValues[2].trim().replace(Regex("[ \\t]+"), " ")
            if (how == "-NOT") { not += want; continue }
            val (r, names) = pattern(want); val from = if (how == "-SAME") at - 1 else if (how == "-DAG") 0 else at
            val hit = (from.coerceAtLeast(0) until out.size).firstOrNull { if (how == "-EMPTY") out[it].isEmpty() else r.containsMatchIn(out[it]) }
            if (hit == null || how == "-NEXT" && at > 0 && hit != at) return "wanted$how '$want' after line $at: " + out.drop(at).take(3)
            for (n in not) { val x = pattern(n).first; (at until hit).firstOrNull { x.containsMatchIn(out[it]) }?.let { return "unwanted '$n'" } }
            not.clear(); r.find(out[hit])?.let { m -> names.forEachIndexed { i, n -> known[n] = m.groupValues[i + 1] } }; if (how != "-DAG") at = hit + 1
        }
        return null
    }
}

fun main(args: Array<String>) {
    val loud = "-v" in args; val pool = Executors.newFixedThreadPool(3)
    val all = args.filter { !it.startsWith("-") }.map { f -> pool.submit(Callable { try { SwiftRepo.run(File(f)) } catch (e: Throwable) { SwiftRepo.Result(File(f), "crash", e.toString()) } }) }.map { it.get() }
    pool.shutdown(); pool.awaitTermination(1, TimeUnit.SECONDS)
    for (r in all) if (r.stage != "ok") println("${r.stage}\t${r.file.name}\t" + if (loud) r.why else r.why.lines().first().take(230))
    println(all.groupingBy { it.stage }.eachCount()); System.exit(0)
}
