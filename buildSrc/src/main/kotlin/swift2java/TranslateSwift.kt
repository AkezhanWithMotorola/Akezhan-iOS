package swift2java

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*

/** Turns the .swift files of [from] into Java classes of [packageName]. */
@CacheableTask
abstract class TranslateSwift : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val from: DirectoryProperty
    @get:Input abstract val packageName: Property<String>
    @get:OutputDirectory abstract val to: DirectoryProperty

    @TaskAction fun translate() {
        val root = from.get().asFile
        val files = root.walk().filter { it.extension == "swift" || it.extension == "swiftinterface" }.sortedBy { it.path }.associate { it.relativeTo(root).path to it.readText() }
        val java = try { Translator(packageName.get()).run(files) } catch (e: SwiftProblem) { throw GradleException("$root/$e") }
        val out = to.get().asFile.resolve(packageName.get().replace('.', '/'))
        out.deleteRecursively(); out.mkdirs()
        java.forEach { (name, text) -> out.resolve(name).writeText(text) }
        logger.lifecycle("swift2java: ${files.keys.count { it.endsWith(".swift") }} Swift files, ${java.size} Java classes")
    }
}
