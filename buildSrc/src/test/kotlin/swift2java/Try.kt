package swift2java

import java.io.File

/** By hand: -p package -d where-to files; without -d the Java is shown. */
fun main(args: Array<String>) {
    val o = HashMap<String, String>(); val files = ArrayList<File>(); var i = 0
    while (i < args.size) if (args[i].startsWith("-")) { o[args[i]] = args[i + 1]; i += 2 } else files += File(args[i++])
    val java = try { Translator(o["-p"] ?: "demo").run(files.associate { it.name to it.readText() }) } catch (e: SwiftProblem) { return println(e) }
    java.forEach { (n, t) -> if (o["-d"] == null) println("// ---- $n\n$t") else File(o["-d"]!!, n).writeText(t) }
}
