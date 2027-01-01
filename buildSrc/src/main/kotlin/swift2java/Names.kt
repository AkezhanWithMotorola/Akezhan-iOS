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
    protected fun T.whole() = kind() != null
    /** Int8 … UInt64; all but Int32 are a long of Java which is watched. */
    protected fun T.kind(): String? = real().let { if (it is Nom && it.decl.library && it.decl.name in KINDS) it.decl.name else null }
    protected fun T.unsigned64() = kind().let { it == "UInt" || it == "UInt64" }
    protected fun T.number() = whole() || isA("Double") || isA("Float")
    protected fun T.primitive() = number() || isA("Bool") || isA("Duration") || isA("Index")
    /** A Java string or number: changing it means putting another one in its place. */
    protected fun T.solid() = real().let { it is Nom && (it.primitive() || it.decl.java == "String" || (it.decl.kind == "enum" && !it.decl.library)) }

    // ---- names of types ----

    protected fun resolve(r: TypeRef, at: Place): T = when (r) {
        is MetaRef -> Meta(resolve(r.of, at))
        is OptRef -> resolve(r.of, at).let { if (it.real() is Opt) fail(r.pos, "an optional of an optional is not supported") else Opt(it).also { o -> o.sure = r.sure } }
        is FnRef -> Fn(r.params.map { resolve(it, at) }, resolve(r.ret, at), r.shares)
        is TupRef -> Tup(r.parts.map { resolve(it.second, at) }, r.parts.map { it.first }).let { if (it.parts.size > 6) fail(r.pos, "a tuple may have six parts at most") else it }
        is NameRef -> resolveName(r, at)
    }

    /** `Color.RawValue`: of an enum the type after the colon, of a struct the one its rawValue has. */
    private fun rawOf(t: T): T? { val d = (t.real() as? Nom)?.decl ?: return null; return d.raw ?: d.parts.flatMap { it.members }.filterIsInstance<VarD>().firstOrNull { it.name == "rawValue" }?.type?.let { resolve(it, Place(d, emptyMap())) } }

    private fun resolveName(r: NameRef, at: Place): T {
        val args = r.args.map { resolve(it, at) }
        if (r.outer != null) {
            if (r.outer is NameRef && r.outer.outer == null && r.outer.name in MODULES && types[r.outer.name] == null) return resolveName(NameRef(r.pos, r.name, r.args), at)
            val o = resolve(r.outer, at)
            return inner(o, r.name, args, r.pos) ?: rawOf(o).takeIf { r.name == "RawValue" } ?: fail(r.pos, "'${o.show()}' has no type '${r.name}'")
        }
        when (r.name) {
            "&" -> {
                val l = args.filter { !(it.real() is Nom && (it.real() as Nom).decl.let { d -> d.library && (d.name in TRAITS || d.name == "Any" || d.name == "AnyObject") }) }
                return if (l.size == 1) l[0] else if (l.isEmpty()) args[0] else Par(l.joinToString(" & ") { it.show() }, ArrayList(l)).also { it.erased = true; it.both = true }
            }
            "Void" -> return VOID
            "Self" -> return at.type?.let { if (it.kind == "protocol" && !it.library) it.selfPar else it.self } ?: fail(r.pos, "'Self' has no type around it")
            "Optional" -> return Opt(args.singleOrNull() ?: Hole())
        }
        if (args.isEmpty()) at.find(r.name)?.let { return it }
        var t = at.type
        while (t != null) { typeIn(t, r.name, args, r.pos)?.let { return it }; t = t.outer }
        // `Configuration` within a ButtonStyle
        t = at.type
        while (t != null) { t.supers.forEach { s -> (s as? Nom)?.decl?.takeIf { it.kind == "protocol" && it.aliases[r.name] != null }?.let { return typeIn(it, r.name, args, r.pos)!! } }; t = t.outer }
        aliases[r.name]?.let { return alias(it, args, Place(null, emptyMap())) }
        t = at.type
        while (t != null) { for (s in t.supers) inner(s, r.name, args, r.pos)?.let { return it }; t = t.outer }
        val found = types[r.name] ?: fail(r.pos, "the type '${r.name}' is not known")
        // `Node` within a Node<T> is this Node<T>
        if (args.isEmpty() && !loosely && found.generics.isNotEmpty()) { t = at.type; while (t != null) { if (t === found) return Nom(found, found.generics); t = t.outer } }
        return Nom(found, fill(found, args, r.pos))
    }
    protected var loosely = false

    /** `C.Item`, `[Int].Element`, `Outer.Inner` */
    protected fun inner(o: T, name: String, args: List<T>, pos: Pos): T? = when (val a = o.real()) {
        is Par -> a.assoc[name] ?: a.bounds.firstNotNullOfOrNull { inner(it, name, args, pos) }
        is Nom -> { val w = a.decl.generics.zip(a.args).toMap(); w.entries.firstOrNull { it.key.name == name }?.value ?: typeIn(a.decl, name, args, pos)?.with(w) ?: supers(a).firstNotNullOfOrNull { s -> if ((s.real() as? Nom)?.decl?.kind == "protocol" || (s.real() as? Nom)?.decl?.library == true) inner(s, name, args, pos) else null } }
        is Meta -> inner(a.of, name, args, pos)
        else -> null
    }

    protected fun typeIn(t: TypeInfo, name: String, args: List<T>, pos: Pos): T? {
        var x: TypeInfo? = t
        while (x != null) {
            x.types[name]?.let { n -> val own = fill(n, args, pos); return Nom(n, if (n.captured.isEmpty()) own else own.dropLast(n.captured.size) + n.captured) }
            x.aliases[name]?.let { a -> return alias(a, args, Place(x, x!!.generics.associateBy { it.name })) }
            x = x.supers.firstNotNullOfOrNull { s -> (s as? Nom)?.decl?.takeIf { it.kind == "class" } }
        }
        return null
    }

    private fun alias(a: AliasD, args: List<T>, at: Place): T =
        resolve(a.to ?: fail(a.pos, "associated types are not supported; use a generic type"), Place(at.type, a.generics.mapIndexed { i, g -> g.name to (args.getOrNull(i) ?: Hole()) }.toMap(), at))

    /** While what stands behind a colon is read: there the types which belong to a protocol are still open. */
    protected var bounding = false
    protected val pending = ArrayList<Pair<T, T>>()
    protected var ready = false

    private fun fill(t: TypeInfo, args: List<T>, pos: Pos): List<T> = when {
        args.size == t.generics.size -> args
        args.size == t.visible && args.isNotEmpty() -> {
            val all = args + t.generics.drop(args.size).map { Hole() }; val w = t.generics.zip(all).toMap()
            for ((g, a) in t.generics.zip(args)) for (b in g.bounds) { val x = b.with(w); if (x.open) if (ready) fits(a, x) else pending += a to x }
            all
        }
        args.isEmpty() && t.kind == "protocol" && !t.library && !bounding -> t.generics.map { ANY }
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
        if (b is Par && b.selfOf != null) return fits(a, b.bounds[0]) // the compiler of Swift has seen to it
        if (a.isA("String") && b.isA("Seq")) return if (fits(CHAR, (b as Nom).args[0]) < 0) -1 else 3
        if (b is Opt) { val n = if (a is Opt) fits(a.of, b.of) else fits(a, b.of).let { if (it < 0) it else it + 1 }; return n }
        if (b.isA("Any")) return 4
        if (b is Nom && b.decl.library && b.decl.name in TRAITS && (a is Opt || a is Tup || a is Fn)) return if (conforms(a, b.decl.name)) 2 else -1
        if (b is Par && b.both) return if (b.bounds.all { fits(a, it) >= 0 }) 1 else -1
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
            if (a is Par) return (a.bounds + more(a)).firstNotNullOfOrNull { t -> fits(t, b).takeIf { it >= 0 } }?.plus(1) ?: -1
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
        is Opt -> trait == "Sendable" || trait in setOf("Equatable", "Hashable") && conforms(a.of, trait)
        is Tup -> trait == "Sendable" || trait == "Equatable" && a.parts.all { conforms(it, trait) }
        is Fn -> trait == "Sendable"
        is Par -> (a.bounds + more(a)).any { conforms(it, trait) }
        is Meta -> trait == "Equatable" || trait == "Hashable"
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

    /** What `where` of the function or extension around says about a type of the ones around that. */
    protected open fun more(p: Par): List<T> = emptyList()

    // ---- members ----

    /** All members with this name, the nearest first. */
    protected fun lookup(t: T, name: String, out: ArrayList<Found> = ArrayList(), seen: HashSet<TypeInfo> = HashSet(), whose: T = t): List<Found> {
        when (val a = t.real()) {
            is Par -> (a.bounds + more(a)).forEach { lookup(it, name, out, seen, whose) }
            is Nom -> if (seen.add(a.decl)) {
                val w = a.decl.generics.zip(a.args).toMap().let { if (a.decl.kind == "protocol" && !a.decl.library) it + (a.decl.selfPar to whose.real()) else it }
                a.decl.members[name]?.sortedBy { if (it.requirement) 0 else 1 }?.filter { m -> val n = note(); holds(m, w).also { undo(n) } }?.forEach { out += Found(it, w) }
                supers(a).forEach { lookup(it, name, out, seen, whose) }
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
            a.decl.loose || a.decl.library && a.decl.name in TRAITS -> "Object"
            else -> (if (!a.decl.library) a.decl.javaPath else if (box) a.decl.box else a.decl.java) + if (a.args.isEmpty()) "" else a.args.joinToString(", ", "<", ">") { jt(it, true) }
        }
        is Opt -> jt(a.of, true)
        is Fn -> if (a.builder) "Content${a.params.size}" + (if (a.params.isEmpty()) "" else a.params.joinToString(", ", "<", ">") { jt(it, true) })
            else "F${a.params.size}<" + (a.params.mapIndexed { i, p -> if (a.shares.getOrElse(i) { false }) "Ref<${jt(p, true)}>" else jt(p, true) } + jt(a.ret, true)).joinToString(", ") + ">"
        is Tup -> if (a.parts.isEmpty()) (if (box) "Void" else "void") else "Tup.${COUNT[a.parts.size]}<" + a.parts.joinToString(", ") { jt(it, true) } + ">"
        is Par -> if (a.selfOf != null) jt(a.bounds[0], true) else if (a.erased) a.bounds.firstOrNull { it is Nom && (!it.decl.library || it.decl.name == "Seq") }?.let { jt(it, true) } ?: "Object" else a.name
        is Hole -> "Object"
        is Meta -> "Class<?>"
    }

    /** `as?` and `as!` */
    protected fun asked(code: String, t: T, must: Boolean): String {
        val n = t.real()
        if (n is Par && !n.both) return "Rt.${if (must) "must" else "as"}($code, (Class<${n.name}>) ${kindOf(n, Pos("", 0, 0))})"
        return if (n is Nom && n.decl.loose) "Rt.${if (must) "must" else "as"}($code, ${n.decl.javaPath}::is$)" else "Rt.${if (must) "must" else "as"}($code, ${raw(t)}.class)"
    }

    // ---- types as values ----

    /** Java forgets the types of generics: a function which asks for one is given its class by whoever calls it. Known by place and name. */
    protected val wanted = HashSet<String>()
    protected var grew = false
    protected fun kindOf(p: Par, pos: Pos): String {
        val m = p.of ?: fail(pos, "'${p.name}' is not known when the program runs: Java forgets the types of generics")
        if (wanted.add("${m.pos}${p.name}")) grew = true
        return p.name + "$"
    }
    protected fun kinds(m: Member) = if (wanted.isEmpty()) emptyList() else m.generics.filter { "${m.pos}${it.name}" in wanted }

    /** The class which stands for a type; types which are alike for Java have none. */
    protected fun classOf(t: T, pos: Pos): String = when (val a = t.real()) {
        is Par -> if (a.both) raw(a) + ".class" else kindOf(a, pos)
        is Nom -> if (a.decl.library && (a.decl.name in KINDS && a.decl.name != "Int" && a.decl.name != "Int32" || a.decl.name in setOf("Character", "UnicodeScalar", "Substring"))) fail(pos, "Java cannot tell '${a.show()}' from another type when the program runs") else raw(a) + ".class"
        else -> fail(pos, "Java has no class for '${a.show()}'")
    }

    /** What instanceof can ask for. */
    protected fun raw(t: T) = jt(t, true).substringBefore('<')

    // ---- types which belong to a protocol ----

    /** What stands behind the colon of [owner]; a type which nobody has named gets a name of its own in [hidden]. */
    protected fun bound(b: T, owner: Par, hidden: MutableList<Par>): T {
        val n = b as? Nom ?: return b
        if (n.args.isEmpty() || n.decl.library && n.decl.kind != "struct" && n.decl.kind != "protocol") return b
        val new = ArrayList<Pair<Par, Par>>()
        val args = n.decl.generics.zip(n.args).map { (g, a) ->
            if (a.real() is Hole) owner.assoc.getOrPut(g.name) { Par(owner.name + "$" + g.name).also { new += g to it; hidden += it } } else { owner.assoc[g.name] = a; a }
        }
        val w = n.decl.generics.zip(args).toMap() + if (n.decl.kind == "protocol" && !n.decl.library) mapOf(n.decl.selfPar to owner) else emptyMap()
        for ((g, p) in new) { g.bounds.forEach { p.bounds += it.with(w) }; g.assoc.forEach { (k, v) -> p.assoc.getOrPut(k) { v.with(w) } } }
        return Nom(n.decl, args)
    }

    protected fun <R> bounded(f: () -> R): R { val b = bounding; bounding = true; try { return f() } finally { bounding = b } }

    /** `where`: what is said about a type which is asked for here changes that; the rest is given back. */
    protected fun wheres(all: List<Where>, mine: MutableList<Par>, at: Place): List<Pair<T, T>> {
        val rest = ArrayList<Pair<T, T>>()
        for (w in all) if (w.same) {
            val a = resolve(w.left, at).real(); val b = resolve(w.right, at).real()
            if (a === b) continue
            if (a is Par && a in mine && !b.has { it === a }) a.same = b else if (b is Par && b in mine && !a.has { it === b }) b.same = a else rest += a to b
        } else {
            val a = resolve(w.left, at).real(); val b = bounded { resolve(w.right, at) }
            if (a is Par && a in mine) a.bounds += bound(b, a, mine) else rest += a to b
        }
        return rest
    }

    protected companion object {
        val MODULES = setOf("Swift", "Foundation", "SwiftUI", "TSCBasic", "Combine", "Darwin", "Glibc", "Dispatch", "AVFoundation")
        val KINDS = mapOf("Int" to "", "Int64" to "", "Int32" to "", "UInt" to "", "UInt64" to "", "Int8" to "i8", "Int16" to "i16", "UInt8" to "u8", "UInt16" to "u16", "UInt32" to "u32")
        val COUNT = arrayOf("", "", "Two", "Three", "Four", "Five", "Six")
        val TRAITS = setOf("Equatable", "Hashable", "Comparable", "Numeric", "AdditiveArithmetic", "BinaryInteger", "FloatingPoint", "Identifiable", "CustomStringConvertible", "Sendable", "Codable", "AnyObject", "CaseIterable", "RawRepresentable", "FixedWidthInteger", "SignedNumeric", "SignedInteger", "UnsignedInteger", "BinaryFloatingPoint", "Strideable", "LosslessStringConvertible", "OptionSet", "SetAlgebra", "CustomDebugStringConvertible") + listOf("Nil", "Boolean", "Integer", "Float", "UnicodeScalar", "ExtendedGraphemeCluster", "String", "Array", "Dictionary").map { "ExpressibleBy${it}Literal" }
    }
}
