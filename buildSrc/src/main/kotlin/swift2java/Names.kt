package swift2java

/** Where a name is looked up: the type around it and the types which stand for its generic parameters. */
class Place(val type: TypeInfo?, val named: Map<String, T>, val up: Place? = null) {
    fun find(name: String): T? = named[name] ?: up?.find(name)
}

class Found(val member: Member, val with: Map<Par, T>)

/** Types and members: what there is, what fits where. */
abstract class Names(protected val pkg: String, protected val main: String) {
    protected val types = HashMap<String, TypeInfo>()
    protected val aliases = HashMap<String, AliasD>()
    protected val globals = TypeInfo(main, "enum", null, Pos("", 0, 0), false)
    protected val libraryGlobals = TypeInfo("Rt", "enum", null, Pos("", 0, 0), true)
    protected val all = ArrayList<TypeInfo>()

    fun fail(pos: Pos, why: String): Nothing = throw SwiftProblem(pos, why)

    // ---- the types of the library which the translator itself needs ----

    private fun lib(n: String, vararg a: T) = Nom(types[n]!!, a.toList())
    protected val INT by lazy { lib("Int") }
    protected val DOUBLE by lazy { lib("Double") }
    protected val BOOL by lazy { lib("Bool") }
    protected val STRING by lazy { lib("String") }
    protected val CHAR by lazy { lib("Character") }
    protected val ANY by lazy { lib("Any") }
    protected val NEVER by lazy { lib("Never") }
    protected val ERROR by lazy { lib("Error") }
    protected val VIEW by lazy { lib("View") }
    protected val CONTENT by lazy { lib("Content") }
    protected fun array(t: T) = lib("Array", t)
    protected fun seq(t: T) = lib("Seq", t)
    protected fun binding(t: T) = lib("Binding", t)
    protected fun stateOf(t: T) = lib("State", t)
    protected fun dict(k: T, v: T) = lib("Dictionary", k, v)
    protected fun lib2(n: String, a: T) = lib(n, a)

    protected fun T.isA(n: String) = real().let { it is Nom && it.decl.library && it.decl.name == n }
    protected fun T.never() = isA("Never")
    protected fun T.void() = real().let { it is Tup && it.parts.isEmpty() }
    protected fun T.whole() = isA("Int") || isA("Int64") || isA("Int32")
    protected fun T.number() = whole() || isA("Double") || isA("Float")
    protected fun T.primitive() = number() || isA("Bool") || isA("Duration") || isA("Index")
    /** A Java string or number: changing it means putting another one in its place. */
    protected fun T.solid() = real().let { it is Nom && (it.primitive() || it.decl.java == "String" || (it.decl.kind == "enum" && !it.decl.library)) }

    // ---- names of types ----

    protected fun resolve(r: TypeRef, at: Place): T = when (r) {
        is OptRef -> resolve(r.of, at).let { if (it.real() is Opt) fail(r.pos, "an optional of an optional is not supported") else Opt(it) }
        is FnRef -> Fn(r.params.map { resolve(it, at) }, resolve(r.ret, at), r.shares)
        is TupRef -> Tup(r.parts.map { resolve(it.second, at) }, r.parts.map { it.first }).let { if (it.parts.size > 6) fail(r.pos, "a tuple may have six parts at most") else it }
        is NameRef -> resolveName(r, at)
    }

    private fun resolveName(r: NameRef, at: Place): T {
        val args = r.args.map { resolve(it, at) }
        if (r.outer != null) {
            val o = resolve(r.outer, at) as? Nom ?: fail(r.pos, "'${r.name}' is not a type here")
            return typeIn(o.decl, r.name, args, r.pos) ?: fail(r.pos, "'${o.show()}' has no type '${r.name}'")
        }
        when (r.name) {
            "Void" -> return VOID
            "Self" -> return at.type?.self ?: fail(r.pos, "'Self' has no type around it")
            "Optional" -> return Opt(args.single())
        }
        if (args.isEmpty()) at.find(r.name)?.let { return it }
        var t = at.type
        while (t != null) { typeIn(t, r.name, args, r.pos)?.let { return it }; t = t.outer }
        // `Configuration` within a ButtonStyle
        t = at.type
        while (t != null) { t.supers.forEach { s -> (s as? Nom)?.decl?.takeIf { it.kind == "protocol" && it.aliases[r.name] != null }?.let { return typeIn(it, r.name, args, r.pos)!! } }; t = t.outer }
        aliases[r.name]?.let { return alias(it, args, Place(null, emptyMap())) }
        val found = types[r.name] ?: fail(r.pos, "the type '${r.name}' is not known")
        return Nom(found, fill(found, args, r.pos))
    }

    protected fun typeIn(t: TypeInfo, name: String, args: List<T>, pos: Pos): T? {
        var x: TypeInfo? = t
        while (x != null) {
            x.types[name]?.let { return Nom(it, fill(it, args, pos)) }
            x.aliases[name]?.let { a -> return alias(a, args, Place(x, x!!.generics.associateBy { it.name })) }
            x = x.supers.firstNotNullOfOrNull { s -> (s as? Nom)?.decl?.takeIf { it.kind == "class" } }
        }
        return null
    }

    private fun alias(a: AliasD, args: List<T>, at: Place): T =
        resolve(a.to ?: fail(a.pos, "associated types are not supported; use a generic type"), Place(at.type, a.generics.mapIndexed { i, g -> g.name to args[i] }.toMap(), at))

    private fun fill(t: TypeInfo, args: List<T>, pos: Pos): List<T> = when {
        args.size == t.generics.size -> args
        args.isEmpty() -> t.generics.map { Hole() }
        else -> fail(pos, "'${t.name}' takes ${t.generics.size} types")
    }

    // ---- which type fits which ----

    private val bound = ArrayList<Hole>()
    protected fun note() = bound.size
    protected fun undo(to: Int) { while (bound.size > to) bound.removeAt(bound.size - 1).to = null }
    private fun Hole.bind(t: T): Boolean {
        val r = t.real(); if (r === this) return true
        if (r.has { it === this }) return false
        to = r; bound += this; return true
    }

    protected fun supers(t: Nom): List<T> = if (t.decl.supers.isEmpty()) emptyList() else { val w = t.decl.generics.zip(t.args).toMap(); t.decl.supers.map { it.with(w) } }
    protected fun T.with(w: Map<Par, T>): T = if (w.isEmpty()) this else map { if (it is Par) w[it] else null }

    /** How far [from] is from [to]: 0 is the same, -1 does not fit. Holes are filled on the way. */
    protected fun fits(from: T, to: T): Int {
        val a = from.real(); val b = to.real()
        if (a === b) return 0
        if (b is Hole) return if (b.bind(a)) 0 else -1
        if (a is Hole) return if (a.bind(b)) 0 else -1
        if (a.never()) return 0
        if (b is Opt) { val n = if (a is Opt) fits(a.of, b.of) else fits(a, b.of).let { if (it < 0) it else it + 1 }; return n }
        if (b.isA("Any")) return 4
        if (a is Opt) return -1
        if (a is Tup && b is Tup) return if (a.parts.size != b.parts.size) -1 else sum(a.parts, b.parts)
        if (a is Fn && b is Fn) {
            if (a.params.size != b.params.size) return -1
            val p = sum(b.params, a.params); val r = if (b.ret.void() && a.ret.void()) 0 else fits(a.ret, b.ret)
            return if (p < 0 || r < 0) -1 else p + r
        }
        if (a is Meta && b is Meta) return fits(a.of, b.of)
        if (b is Nom) {
            if (b.decl.library && b.decl.name in TRAITS) return if (conforms(a, b.decl.name)) 2 else -1
            if (b.decl.library && b.decl.name == "AnyHashable") return if (conforms(a, "Hashable")) 2 else -1
            if (a is Par) return a.bounds.firstNotNullOfOrNull { t -> fits(t, b).takeIf { it >= 0 } }?.plus(1) ?: -1
            if (a is Nom) {
                if (a.decl === b.decl) return sum(a.args, b.args)
                for (s in supers(a)) { val at = note(); val n = fits(s, b); if (n >= 0) return n + 1; undo(at) }
            }
        }
        return -1
    }

    private fun sum(a: List<T>, b: List<T>): Int { var n = 0; for (i in a.indices) { val x = fits(a[i], b[i]); if (x < 0) return -1; n += x }; return n }

    protected fun conforms(t: T, trait: String): Boolean = when (val a = t.real()) {
        is Hole -> true
        is Opt -> trait in setOf("Equatable", "Hashable") && conforms(a.of, trait)
        is Tup -> trait == "Equatable" && a.parts.all { conforms(it, trait) }
        is Par -> a.bounds.any { conforms(it, trait) }
        is Nom -> when {
            trait == "Sendable" || trait == "Codable" -> true
            trait == "AnyObject" -> a.decl.kind == "class" || a.decl.supers.any { it is Nom && it.decl.kind == "protocol" && conforms(it, trait) } || (a.decl.library && a.decl.name == "AnyObject")
            a.decl.name == trait && a.decl.library -> true
            a.decl.library && a.args.isNotEmpty() && trait in setOf("Equatable", "Hashable") -> a.args.all { conforms(it, trait) }
            trait in setOf("Equatable", "Hashable") && a.decl.kind == "enum" && a.decl.members.values.none { l -> l.any { it.enumCase && it.params.isNotEmpty() } } -> true
            else -> a.decl.supers.any { conforms(it, trait) }
        }
        else -> false
    }

    // ---- members ----

    /** All members with this name, the nearest first. */
    protected fun lookup(t: T, name: String, out: ArrayList<Found> = ArrayList(), seen: HashSet<TypeInfo> = HashSet()): List<Found> {
        when (val a = t.real()) {
            is Par -> a.bounds.forEach { lookup(it, name, out, seen) }
            is Nom -> if (seen.add(a.decl)) {
                val w = a.decl.generics.zip(a.args).toMap()
                a.decl.members[name]?.sortedBy { if (it.requirement) 0 else 1 }?.filter { holds(it, w) }?.forEach { out += Found(it, w) }
                supers(a).forEach { lookup(it, name, out, seen) }
            }
            else -> {}
        }
        return out
    }

    /** Whether the types meet what an extension or a function asks for with `where`. */
    protected fun holds(m: Member, w: Map<Par, T>): Boolean = m.needs.all { (a, b) ->
        val x = a.with(w).real(); val y = b.with(w).real()
        if (x is Hole) { if (y !is Hole && !y.has { it is Par && it in m.generics } && !(y is Nom && y.decl.kind == "protocol")) fits(x, y); true }
        else if (y is Nom && y.decl.kind == "protocol") (y.decl.library && y.decl.name in TRAITS && conforms(x, y.decl.name)) || run { val at = note(); val n = fits(x, y); undo(at); n >= 0 }
        else { val at = note(); val n = fits(x, y); if (n != 0) undo(at); n == 0 }
    }

    // ---- as Java writes them ----

    protected fun jt(t: T, box: Boolean = false): String = when (val a = t.real()) {
        is Nom -> when {
            a.decl.library && a.decl.java.contains('<') -> a.decl.java
            a.never() -> "RuntimeException"
            else -> (if (!a.decl.library) a.decl.javaPath else if (box) a.decl.box else a.decl.java) + if (a.args.isEmpty()) "" else a.args.joinToString(", ", "<", ">") { jt(it, true) }
        }
        is Opt -> jt(a.of, true)
        is Fn -> if (a.builder) "Content${a.params.size}" + (if (a.params.isEmpty()) "" else a.params.joinToString(", ", "<", ">") { jt(it, true) })
            else "F${a.params.size}<" + (a.params.mapIndexed { i, p -> if (a.shares.getOrElse(i) { false }) "Ref<${jt(p, true)}>" else jt(p, true) } + jt(a.ret, true)).joinToString(", ") + ">"
        is Tup -> if (a.parts.isEmpty()) (if (box) "Void" else "void") else "Tup.${COUNT[a.parts.size]}<" + a.parts.joinToString(", ") { jt(it, true) } + ">"
        is Par -> a.name
        is Hole -> "Object"
        is Meta -> "Class<?>"
    }

    /** What instanceof can ask for. */
    protected fun raw(t: T) = jt(t, true).substringBefore('<')

    protected companion object {
        val COUNT = arrayOf("", "", "Two", "Three", "Four", "Five", "Six")
        val TRAITS = setOf("Equatable", "Hashable", "Comparable", "Numeric", "AdditiveArithmetic", "BinaryInteger", "FloatingPoint", "Identifiable", "CustomStringConvertible", "Sendable", "Codable", "AnyObject", "CaseIterable", "RawRepresentable")
    }
}
