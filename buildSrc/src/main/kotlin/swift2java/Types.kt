package swift2java

sealed class T
class Nom(val decl: TypeInfo, val args: List<T>) : T() {
    override fun equals(other: Any?) = other is Nom && other.decl === decl && other.args == args
    override fun hashCode() = decl.name.hashCode()
}
data class Opt(val of: T) : T() {
    /** `T!`: whoever needs a T gets it without asking. */
    var sure = false
}
data class Fn(val params: List<T>, val ret: T, val shares: List<Boolean> = params.map { false }, val builder: Boolean = false) : T() {
    override fun equals(other: Any?) = other is Fn && params == other.params && ret == other.ret
    override fun hashCode() = params.size
}
class Tup(val parts: List<T>, val labels: List<String?>) : T() {
    override fun equals(other: Any?) = other is Tup && parts == other.parts
    override fun hashCode() = parts.size
}
/** A type which a generic function or type is given. */
class Par(val name: String, val bounds: MutableList<T> = ArrayList()) : T() {
    /** `where C.Item == Int`: it is only another name for this. */
    var same: T? = null
    /** `Item` of a `C: Holder`: a generic type of its own, C\$Item, which nobody has to write. */
    val assoc = LinkedHashMap<String, T>()
    /** Of a function within a function: Java does not know its name. */
    var erased = false
    /** Of several protocols at once: `A & B`. */
    var both = false
    /** The function which asks for it. */
    var of: Member? = null
    /** `Self` of this protocol. */
    var selfOf: TypeInfo? = null
}
/** A type which is still to be found out. */
class Hole(var to: T? = null) : T()
/** The type itself as a value: `Color` in `Color.red`. */
data class Meta(val of: T) : T()

val VOID = Tup(emptyList(), emptyList())

fun T.real(): T = when (this) { is Hole -> to?.real() ?: this; is Par -> same?.let { if (it === this) this else it.real() } ?: this; else -> this }

fun T.map(f: (T) -> T?): T {
    val a = real()
    f(a)?.let { return it }
    return when (a) {
        is Nom -> if (a.args.isEmpty()) a else Nom(a.decl, a.args.map { it.map(f) })
        is Opt -> Opt(a.of.map(f))
        is Fn -> Fn(a.params.map { it.map(f) }, a.ret.map(f), a.shares, a.builder)
        is Tup -> if (a.parts.isEmpty()) a else Tup(a.parts.map { it.map(f) }, a.labels)
        is Meta -> Meta(a.of.map(f))
        else -> a
    }
}

fun T.has(f: (T) -> Boolean): Boolean { var r = false; map { if (f(it)) r = true; null }; return r }
val T.open get() = has { it is Hole }

fun T.show(): String = when (val a = real()) {
    is Nom -> when { a.decl.name == "Array" -> "[${a.args[0].show()}]"; a.decl.name == "Dictionary" -> "[${a.args[0].show()}: ${a.args[1].show()}]"; a.args.isEmpty() -> a.decl.path; else -> a.decl.path + a.args.joinToString(", ", "<", ">") { it.show() } }
    is Opt -> a.of.show() + "?"
    is Fn -> a.params.joinToString(", ", "(", ")") { it.show() } + " -> " + a.ret.show()
    is Tup -> if (a.parts.isEmpty()) "Void" else a.parts.joinToString(", ", "(", ")") { it.show() }
    is Par -> a.name
    is Hole -> "_"
    is Meta -> a.of.show() + ".Type"
}

class ParamInfo(val label: String?, val name: String, val type: T, val default: Expr?, val many: Boolean, val shared: Boolean, val builder: Boolean, val auto: Boolean = false)

/** A property, function, initializer, subscript or case. */
class Member(val name: String, val owner: TypeInfo?, val pos: Pos) {
    var fixed = false // static
    var function = false
    var generics: List<Par> = emptyList()
    var params: List<ParamInfo> = emptyList()
    var changes = false // mutating
    var settable = false
    var computed = false
    var observed = false
    var wrapper: String? = null
    var code: String? = null
    var setCode: String? = null
    /** Gives Long and not long, because a protocol speaks of a type of its own there. */
    var boxes = false
    /** Belongs to a type of the library or a protocol: a static method which is given `self`. */
    var outside = false
    var requirement = false
    var enumCase = false
    var failable = false
    var needs: List<Pair<T, T>> = emptyList() // where: type, protocol
    var holder = "" // the class with the static methods
    var decl: Decl? = null
    var unit: TypeD? = null
    var self: T? = null
    private var typeNow: T? = null
    var lazyType: (() -> T)? = null
    private var busy = false
    /** Type of a property, or what a function gives back. */
    var type: T
        get() = typeNow ?: run {
            if (busy) throw SwiftProblem(pos, "the type of '$name' depends on itself; write it down")
            busy = true
            try { lazyType!!().also { typeNow = it } } finally { busy = false }
        }
        set(v) { typeNow = v }
    val java get() = javaName(name, params.map { it.label }) + apart
    /** For Java two functions are one when only the types within their generics differ. */
    var apart = ""
}

class TypeInfo(val name: String, val kind: String, val outer: TypeInfo?, val pos: Pos, val library: Boolean) {
    var generics: List<Par> = emptyList()
    /** `Content: View`: which view it is does not matter, so it is simply a View. */
    val plain = HashMap<String, T>()
    val supers = ArrayList<T>()
    val members = LinkedHashMap<String, ArrayList<Member>>()
    val types = HashMap<String, TypeInfo>()
    val aliases = HashMap<String, AliasD>()
    val parts = ArrayList<TypeD>() // the declaration and its extensions
    var java = name
    var box = name
    var helper: String? = null
    /** @face: an interface of the library which Swift may fill in; @base("…"): a class which it may build on, and what that is made with. */
    var face = false
    var base: String? = null
    var raw: T? = null
    var observable = false
    val path: String get() = if (outer == null) name else outer.path + "." + name
    val javaPath: String get() = if (outer == null) java else outer.javaPath + "." + java
    /** How many of [generics] are written; the others belong to them: `C.Item`. */
    var visible = 0
    /** Those of the type around it, which a type within it knows, too. */
    var captured: List<Par> = emptyList()
    val assocs = LinkedHashMap<String, AliasD>() // of a protocol
    /** A protocol which types of the library have, too: Long is no Java interface, so its values are simply Objects. */
    var loose = false
    val friends = ArrayList<TypeInfo>() // those types
    val selfPar by lazy { Par("Self", arrayListOf(Nom(this, generics))).also { it.selfOf = this } }
    val self: T by lazy { Nom(this, generics) }
    val isValue get() = kind == "struct" || kind == "enum"
    fun add(m: Member) { members.getOrPut(m.name) { ArrayList() } += m }
    override fun toString() = name
}

private val JAVA_WORDS = setOf("abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null", "var", "yield", "record", "_")
private val OBJECT = setOf("notify", "notifyAll", "wait", "getClass", "hashCode", "toString", "finalize", "clone", "equals")
private val SIGNS = mapOf('+' to "plus", '-' to "minus", '*' to "times", '/' to "div", '%' to "rem", '=' to "eq", '<' to "less", '>' to "more", '!' to "not", '&' to "and", '|' to "or", '^' to "xor", '~' to "tilde", '?' to "ask", '.' to "dot")

fun javaWord(s: String) = if (s in JAVA_WORDS) s + "_" else s.map { if (Character.isJavaIdentifierPart(it)) it.toString() else "u" + it.code.toString(16) }.joinToString("")

fun javaName(name: String, labels: List<String?>): String {
    if (name[0] in SIGNS) return "op$" + name.map { SIGNS[it] }.joinToString("$")
    val n = name + labels.filterNotNull().joinToString("") { l -> l.replaceFirstChar { it.uppercase() } }
    return if (n in OBJECT) n + "_" else javaWord(n)
}

fun String.cap() = replaceFirstChar { it.uppercase() }

/** The text of a Java string. */
fun quote(s: String): String = buildString {
    append('"')
    for (c in s) when { c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c == '\n' -> append("\\n"); c == '\r' -> append("\\r"); c == '\t' -> append("\\t"); c.code < 32 -> append("\\u%04x".format(c.code)); else -> append(c) }
    append('"')
}
