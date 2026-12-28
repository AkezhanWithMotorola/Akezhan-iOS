package swift2java

import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import javax.tools.ToolProvider

/** Translates, compiles with javac and runs. */
object Runner {
    private val runtime = File(System.getProperty("swift.runtime") ?: "../app/src/main/java")
    private val classes: File by lazy {
        val to = Files.createTempDirectory("swift-rt").toFile().also { it.deleteOnExit() }
        val files = File(runtime, "com/akezhan/swift").walk().filter { it.extension == "java" }.map { it.path }.toList()
        compile(files, to, null); to
    }

    private fun compile(files: List<String>, to: File, path: File?) {
        val err = java.io.ByteArrayOutputStream()
        val args = listOf("-nowarn", "-proc:none", "-encoding", "UTF-8", "-d", to.path) + (if (path == null) emptyList() else listOf("-cp", path.path)) + files
        val r = ToolProvider.getSystemJavaCompiler().run(null, null, err, *args.toTypedArray())
        check(r == 0) { "javac: $err\n" + if (path == null) "" else files.joinToString("\n") { "---- $it\n" + File(it).readLines().withIndex().joinToString("\n") { (i, l) -> "${i + 1}: $l" } } }
    }

    fun java(swift: String): Map<String, String> = Translator("demo").run(mapOf("main.swift" to swift))

    fun compiled(java: Map<String, String>): ClassLoader {
        val src = Files.createTempDirectory("swift-src").toFile(); val out = Files.createTempDirectory("swift-out").toFile()
        val files = java.map { (n, t) -> File(src, n).also { it.writeText(t) }.path }
        compile(files, out, classes)
        return URLClassLoader(arrayOf(classes.toURI().toURL(), out.toURI().toURL()), null)
    }

    /** What the program prints. */
    fun run(swift: String): String {
        val l = compiled(java(swift)); val b = StringBuilder()
        val f = l.loadClass("com.akezhan.swift.Rt").getField("out")
        f.set(null, java.util.function.Consumer<String> { b.append(it) })
        try { l.loadClass("demo.Main").getMethod("main", Array<String>::class.java).invoke(null, arrayOf<String>()) }
        catch (e: java.lang.reflect.InvocationTargetException) { b.append("!! ${e.targetException}\n") }
        return b.toString()
    }
}
