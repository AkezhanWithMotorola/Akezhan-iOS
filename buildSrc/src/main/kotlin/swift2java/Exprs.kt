package swift2java

/**
 * An expression in Java. [stored]: it lies in a variable, so a struct has to be copied before somebody else may keep it;
 * [shifting]: this variable may change later; [boxed]: Long and not long; [calm]: it may be read at any time, even twice.
 */
class V(val code: String, val type: T, val stored: Boolean = false, val shifting: Boolean = true, val boxed: Boolean = false, val calm: Boolean = false)

/** A local variable; [ref]: it lies in a box. */
class Local(val java: String, val type: T, val ref: Boolean, val mutable: Boolean, val function: Member? = null, val computed: Boolean = false)

/** What a function or closure gives back; found out by its first `return` when nobody has said it. */
class Result(var type: T, val builder: String? = null)

/** Something which can be changed: [direct] when a struct can be changed where it lies. */
class Spot(val type: T, val get: String, val direct: Boolean, val set: (String) -> Unit)

abstract class Exprs(pkg: String, main: String) : Names(pkg, main) {
    // ---- where the translation stands ----
    protected var lines = ArrayList<String>()
    protected var used = HashSet<String>()
    protected var locals: List<HashMap<String, Local>> = listOf(HashMap())
    protected var at = Place(null, emptyMap())
    protected var me: V? = null // self
    protected var meMutable = false
    protected var meRef: String? = null // the box with self in a method which changes a number, a string or an enum
    protected var building = false // in an init
    /** `where` of the member which is being translated. */
    protected var says: List<Pair<T, T>> = emptyList()
    override fun more(p: Par): List<T> = if (says.isEmpty()) emptyList() else says.filter { (a, b) -> a.real() === p && b.real().let { it is Nom && it.decl.kind != "struct" } }.map { it.second }
    /** A lambda gives back null for Void, a method nothing. */
    protected var inMethod = false
    protected var making = false // in an init of an enum or of a type of the library: self is made as a whole
    protected var result: Result? = null
    protected var dollars: List<V>? = null
    protected var post = ArrayList<() -> Unit>()
    private var chain: Int? = null
    protected var binds = 0

    protected fun line(s: String) { lines += s }
    protected fun <R> into(f: () -> R): Pair<List<String>, R> { val s = lines; lines = ArrayList(); try { val r = f(); return lines to r } finally { lines = s } }
    protected fun <R> scope(f: () -> R): R { val s = locals; locals = locals + HashMap(); try { return f() } finally { locals = s } }

    /** Tries something and forgets it again. */
    protected fun <R> trial(f: () -> R): R? {
        val u = HashSet(used); val n = note(); val r = result; val rt = r?.type; val c = chain; val p = post; val b = binds
        post = ArrayList()
        try { return into(f).second } catch (_: SwiftProblem) { return null } finally { used = u; undo(n); result = r; r?.type = rt!!; chain = c; post = p; binds = b }
    }

    protected fun fresh(name: String): String {
        val n = javaWord(name)
        if (used.add(n)) return n
        var i = 2; while (!used.add("$n$i")) i++
        return "$n$i"
    }

    protected fun local(name: String): Local? { for (i in locals.indices.reversed()) locals[i][name]?.let { return it }; return null }

    protected fun T.valued(): Boolean = when (val a = real()) {
        is Nom -> when {
            a.decl.library -> a.decl.name in setOf("Array", "ArraySlice", "Dictionary", "Set", "IndexSet", "Seq")
            a.decl.kind == "struct" -> a.decl.members.values.any { l -> l.any { !it.function && !it.computed && !it.fixed && !it.enumCase && it.wrapper == null && (it.settable || it.type.let { t -> t.real() !== a && !(t is Nom && t.decl === a.decl) && t.valued() }) } }
            a.decl.kind == "protocol" -> !conforms(a, "AnyObject")
            else -> false
        }
        is Opt -> a.of.valued()
        is Par -> !conforms(a, "AnyObject")
        else -> false
    }

    /** The value for a new owner. */
    protected fun own(v: V, mutable: Boolean): String = when {
        !v.stored || !(v.shifting || mutable) || !v.type.valued() -> v.code
        v.type.real().let { it is Nom && it.decl.kind == "struct" } -> v.code + ".copy()"
        else -> "Rt.copy(${v.code})"
    }

    protected fun convert(v: V, to: T, pos: Pos, mutable: Boolean = true): String {
        val a = v.type.real(); val b = to.real()
        val n = fits(a, b)
        if (n < 0) fail(pos, "'${a.show()}' cannot be used as '${b.show()}'")
        if (a.never() && !b.never()) return "Rt.<${jt(b, true)}>never(${v.code})"
        val code = own(v, mutable)
        if (a is Opt && b.isA("Any")) return "Rt.optional($code)"
        if (a.unsigned64() && (b.isA("Any") || b.isA("AnyHashable"))) return "Numbers.box($code)"
        if (a.isA("String") && (if (b is Opt) b.of.real() else b).isA("Seq")) return "Str.letters($code)"
        if (b is Opt && a !is Opt && b.of.primitive()) return if (v.boxed || code[0].isDigit() || code[0] == '-') code else "(${jt(b)}) $code"
        // List<Dog> is no List<Animal> for Java
        val x = if (a is Opt) a.of.real() else a; val y = if (b is Opt) b.of.real() else b
        if (hasArgs(y) && y !is Hole && jt(x, true).substringAfter('<', "") != jt(y, true).substringAfter('<', "") && !(x is Nom && y is Nom && x.decl !== y.decl && x.args.isEmpty())) return "Rt.<${jt(b, true)}>cast($code)"
        return code
    }

    private fun hasArgs(t: T) = (t is Nom && t.args.isNotEmpty()) || t is Fn || (t is Tup && t.parts.isNotEmpty())

    protected fun evTo(e: Expr, to: T, mutable: Boolean = true): String = convert(ev(e, to), to, e.pos, mutable)
    protected fun test(e: Expr): String { val v = ev(e, BOOL); if (fits(v.type, BOOL) != 0) fail(e.pos, "a condition is Bool, this is '${v.type.show()}'"); return bare(v.code) }

    /** Without the brackets around the whole of it. */
    protected fun bare(s: String): String {
        if (!s.startsWith("(") || !s.endsWith(")")) return s
        var deep = 0; var i = 0; var text = false
        while (i < s.length) { val c = s[i]; if (text) { if (c == '\\') i++ else if (c == '"') text = false } else when (c) { '"' -> text = true; '(' -> deep++; ')' -> { deep--; if (deep == 0 && i < s.length - 1) return s } }; i++ }
        return s.substring(1, s.length - 1)
    }

    /** A name for a value, so that it is worked out once and now. */
    protected fun hold(v: V, name: String = "t"): V {
        if (v.calm) return v
        val n = fresh(name)
        line("final ${jt(v.type, v.boxed)} $n = ${bare(v.code)};")
        return V(n, v.type, v.stored, v.shifting, v.boxed || v.type.real() is Opt, true)
    }

    /** Several expressions in their order: what stands before is worked out first when a later one needs lines of its own. */
    protected inner class Row {
        val all = ArrayList<V>()
        fun add(f: () -> V): V {
            val from = lines.size
            val v = f()
            if (lines.size > from) {
                val rest = ArrayList(lines.subList(from, lines.size)); while (lines.size > from) lines.removeAt(lines.size - 1)
                for (i in all.indices) if (!all[i].calm && !all[i].type.void()) all[i] = hold(all[i])
                lines.addAll(rest)
            }
            all += v
            return v
        }
        /** Takes the turn of a value already there. */
        fun swap(i: Int, v: V) { all[i] = v }
    }

    // ---- expressions ----

    protected fun ev(e: Expr, want: T? = null): V {
        if (chain == null && hasChain(e)) return inChain(want) { ev(e, want) }
        ownLiteral(e, want)?.let { return it }
        return now(e, want).let { v -> if (want == null || want.real().let { it is Opt || it is Hole || it.isA("Any") }) v else v.sure() }
    }

    /** What a `T!` holds. */
    private fun V.sure(): V { val o = type.real(); return if (o is Opt && o.sure) V("Rt.force($code)", o.of, stored, shifting, true) else this }
    private fun Spot.sure(): Spot { val o = type.real(); return if (o is Opt && o.sure) Spot(o.of, "Rt.force($get)", direct, set) else this }

    private fun now(e: Expr, want: T?): V {
        return when (e) {
            is IntE -> number(e.value, false, want)
            is RealE -> number(e.value, true, want)
            is BoolE -> V(e.value.toString(), BOOL, calm = true)
            is NilE -> { val w = want?.real(); if (w != null && w !is Opt && w !is Hole) fail(e.pos, "nil cannot be used as '${w.show()}'"); V("null", if (w is Opt) w else Opt(Hole()), boxed = true, calm = true) }
            is TextE -> text(e, want)
            is NameE -> name(e, want)
            is DollarE -> dollar(e)
            is DotE -> dot(e, want)
            is CallE -> call(e, want)
            is IndexE -> index(e)
            is ChainE -> link(e)
            is ForceE -> { val v = ev(e.of, want?.let { Opt(it) }); val o = v.type.real() as? Opt ?: fail(e.pos, "'!' follows an optional, this is '${v.type.show()}'"); V("Rt.force(${v.code})", o.of, v.stored, v.shifting, true) }
            is PrefixE -> prefix(e, want)
            is InfixE -> infix(e, want)
            is SetE -> { assign(e); V("", VOID) }
            is PickE -> pick(e, want)
            is CastE -> cast(e)
            is ListE -> list(e, want)
            is MapE -> map(e, want)
            is TupE -> tuple(e, want)
            is FuncE -> closure(e, want)
            is TryE -> attempt(e, want)
            is PathE -> path(e, want)
            is InoutE -> fail(e.pos, "'&' belongs to an argument for an inout parameter")
            is TypeE -> { val t = resolve(e.type, at); V(if (t.real() is Par) classOf(t, e.pos) else raw(t) + ".class", Meta(t), calm = true) }
            is IfE -> { val t = want ?: Hole(); val n = fresh("t"); val (l, _) = into { choose(e.stmt, n, t) }; line("${jt(t)} $n;"); lines.addAll(l); V(n, t) }
        }
    }

    /** `if` and `switch` which give a value to [name]. */
    protected abstract fun choose(s: Stmt, name: String, type: T)
    protected abstract fun body(all: List<Stmt>): Boolean
    protected abstract fun build(all: List<Stmt>, b: String)

    /** `let v: Version = "1.2"`: a type of one's own may say what a literal means for it. */
    private fun ownLiteral(e: Expr, want: T?): V? {
        val w = want?.real().let { if (it is Opt && e !is NilE) it.of.real() else it } as? Nom ?: return null
        if (w.decl.library || w.decl.kind == "protocol") return null
        val e = if (e is PrefixE && e.op == "-" && e.of is IntE) IntE(e.pos, "-" + e.of.value) else if (e is PrefixE && e.op == "-" && e.of is RealE) RealE(e.pos, "-" + e.of.value) else e
        fun make(kind: String, label: String, args: List<Expr>): V? = if (!conforms(w, "ExpressibleBy${kind}Literal")) null else construct(w, args.mapIndexed { i, a -> Arg(if (i == 0) label else null, a) }, null, e.pos)
        return when (e) {
            is IntE -> make("Integer", "integerLiteral", listOf(e)).takeIf { conforms(w, "ExpressibleByIntegerLiteral") && lookup(w, "init").any { it.member.params.firstOrNull()?.label == "integerLiteral" } } ?: make("Float", "floatLiteral", listOf(RealE(e.pos, e.value + ".0")))
            is RealE -> make("Float", "floatLiteral", listOf(e))
            is BoolE -> make("Boolean", "booleanLiteral", listOf(e))
            is NilE -> make("Nil", "nilLiteral", listOf(TupE(e.pos, emptyList())))
            is TextE -> make("String", "stringLiteral", listOf(e)) ?: make("ExtendedGraphemeCluster", "extendedGraphemeClusterLiteral", listOf(e)) ?: make("UnicodeScalar", "unicodeScalarLiteral", listOf(e))
            is ListE -> make("Array", "arrayLiteral", e.items) ?: if (e.items.isEmpty() && conforms(w, "ExpressibleByArrayLiteral")) construct(w, emptyList(), null, e.pos) else null
            is MapE -> make("Dictionary", "dictionaryLiteral", e.items.map { (k, v) -> TupE(e.pos, listOf(Arg(null, k), Arg(null, v))) })
            else -> null
        }
    }

    private fun number(text: String, real: Boolean, want: T?): V {
        var t = want?.real()
        if (t is Opt) t = t.of.real()
        if (t is Nom && t.number()) when {
            t.isA("Double") -> return V(if (real) realText(text) else "$text.0", t, calm = true)
            t.isA("Float") -> return V(text + (if (real) "f" else ".0f"), t, calm = true)
            !real && t.isA("Int32") -> return V(text, t, calm = true)
            !real && t.whole() -> return V(java.math.BigInteger(text).toLong().toString() + "L", t, calm = true)
            !real -> return V(text + "L", t, calm = true)
        }
        return if (real) V(realText(text), DOUBLE, calm = true) else V(text + "L", INT, calm = true)
    }

    private fun realText(s: String) = if (s.any { it == '.' || it == 'e' || it == 'E' }) s else "$s.0"

    private fun text(e: TextE, want: T?): V {
        if (e.parts.size == 1) {
            val s = e.parts[0] as String
            val w = want?.real().let { if (it is Opt) it.of.real() else it }
            val t = if (w != null && w.isA("Character")) CHAR else if (w != null && w.isA("UnicodeScalar")) w else STRING
            return V(quote(s), t, calm = true)
        }
        taught(e)?.let { return it }
        val row = Row(); val out = ArrayList<String>()
        val shape = ArrayList<Any>()
        for (p in e.parts) when (p) {
            is String -> if (p.isNotEmpty() || shape.isEmpty()) shape += quote(p)
            is List<*> -> {
                val a = p.map { it as Arg }
                val form = a.getOrNull(1)
                shape += row.all.size
                row.add {
                    val v = ev(a[0].value)
                    if (form != null) { if (form.label != "specifier" && form.label != "format") fail(e.pos, "'${form.label}:' in a string is not supported"); V("Str.format(${ev(form.value, STRING).code}, SwiftArray.<Object>of(${v.code}))", STRING) }
                    else if (v.type.isA("String")) v
                    else V("Rt.str(${convert(v, ANY, e.pos, false)})", STRING)
                }
            }
        }
        shape.forEach { out += if (it is Int) row.all[it].code else it as String }
        if (out.size > 1 && out[0] == "\"\"" && (shape[1] as? Int) != null) out.removeAt(0)
        return V(if (out.size == 1) out[0] else out.joinToString(" + ", "(", ")"), STRING)
    }

    /** An extension of DefaultStringInterpolation knows `"\\(x, or: y)"`. */
    private fun taught(e: TextE): V? {
        val on = types["DefaultStringInterpolation"]?.self ?: return null
        val own = lookup(on, "appendInterpolation").filter { it.member.owner?.library != true || it.member.outside }
        if (own.isEmpty()) return null
        if (e.parts.none { p -> p is List<*> && (p.size > 1 || labelled(own, p.map { it as Arg }).isNotEmpty()) }) return null
        val b = V(fresh("text"), on, calm = true)
        line("final StringBuilder ${b.code} = new StringBuilder();")
        for (p in e.parts) if (p is String) { if (p.isNotEmpty()) line("${b.code}.append(${quote(p)});") } else {
            val a = (p as List<*>).map { it as Arg }
            val c = labelled(own, a).ifEmpty { null }
            if (c == null) line("${b.code}.append(${text(TextE(e.pos, listOf("", p)), null).code});") else line(call(c, a, null, e.pos, b, "appendInterpolation").code + ";")
        }
        return V("${b.code}.toString()", STRING)
    }

    private fun dollar(e: DollarE): V {
        val i = e.name.toIntOrNull()
        if (i == null) return projected(NameE(e.pos, e.name), e.pos)
        return (dollars ?: fail(e.pos, "\$$i belongs to a closure")).getOrNull(i) ?: fail(e.pos, "this closure has no \$$i")
    }

    private fun list(e: ListE, want: T?): V {
        var w = want?.real(); if (w is Opt) w = w.of.real()
        val set = w != null && w.isA("Set")
        val item = if (w is Nom && w.args.size == 1) w.args[0] else Hole()
        val row = Row()
        val order = e.items.filter { !literal(it) } + e.items.filter { literal(it) }
        if (item.open && order.size > 1 && literal(e.items[0]) && !literal(order[0])) trial { ev(order[0], item).type }?.let { if (!it.open) fits(it, item) }
        for (x in e.items) row.add {
            val v = ev(x, item)
            val h = item.real()
            if (h is Hole || fits(v.type, h) >= 0) { fits(v.type, h); V(convert(v, item, x.pos), item, calm = v.calm) }
            else fail(x.pos, "'${v.type.show()}' is not like the ones before, '${h.show()}'")
        }
        val t = if (set) lib2("Set", item) else array(item)
        return V("${if (set) "SwiftSet" else "SwiftArray"}.<${jt(item, true)}>of(${row.all.joinToString(", ") { it.code }})", t)
    }

    private fun map(e: MapE, want: T?): V {
        var w = want?.real(); if (w is Opt) w = w.of.real()
        val (k, v) = if (w is Nom && w.isA("Dictionary")) w.args else listOf(Hole(), Hole())
        val row = Row()
        for ((a, b) in e.items) { row.add { V(evTo(a, k), k) }; row.add { V(evTo(b, v), v) } }
        return V("new SwiftDictionary<${jt(k, true)}, ${jt(v, true)}>()" + row.all.chunked(2).joinToString("") { ".with(${it[0].code}, ${it[1].code})" }, dict(k, v))
    }

    private fun tuple(e: TupE, want: T?): V {
        if (e.items.size == 1) { val v = ev(e.items[0].value, want); return if (v.code.startsWith("(") || v.calm) v else V("(${v.code})", v.type, v.stored, v.shifting, v.boxed) }
        if (e.items.isEmpty()) return V("null", VOID, calm = true)
        val w = want?.real().let { if (it is Opt) it.of.real() else it } as? Tup
        val row = Row()
        e.items.forEachIndexed { i, a -> row.add { val t = w?.parts?.getOrNull(i); val v = ev(a.value, t); val to = if (t != null && t.real() !is Hole) t else { if (t != null) fits(v.type, t); v.type }; V(convert(v, to, a.value.pos), to, calm = v.calm) } }
        return make(row.all.map { it.code }, Tup(row.all.map { it.type }, e.items.mapIndexed { i, a -> a.label ?: w?.labels?.getOrNull(i) }))
    }

    protected fun make(codes: List<String>, t: Tup) = V("new ${jt(t)}(${codes.joinToString(", ")})", t)

    // ---- operators ----

    protected fun literal(e: Expr): Boolean = when (e) { is IntE, is RealE -> true; is PrefixE -> e.op == "-" && literal(e.of); is InfixE -> e.op in SUMS && literal(e.a) && literal(e.b); is TupE -> e.items.size == 1 && literal(e.items[0].value); else -> false }
    /** `5 / 2.0` is a Double altogether. */
    private fun real(e: Expr): Boolean = when (e) { is RealE -> true; is PrefixE -> real(e.of); is InfixE -> real(e.a) || real(e.b); is TupE -> real(e.items[0].value); else -> false }
    /** Needs to be told its type. */
    private fun vague(e: Expr): Boolean = literal(e) || e is NilE || (e is DotE && (e.base == null || vague(e.base))) || (e is CallE && vague(e.of)) || (e is ListE && e.items.isEmpty()) || (e is TextE && e.parts.size == 1) || (e is ListE && e.items.all(::vague)) || (e is TupE && e.items.any { vague(it.value) })

    private fun prefix(e: PrefixE, want: T?): V {
        when (e.op) {
            "!" -> { val c = ev(e.of, BOOL); if (!c.type.isA("Bool")) fail(e.pos, "'!' stands before a Bool, this is '${c.type.show()}'"); return V("!" + if (c.code.contains(" ")) "(${bare(c.code)})" else c.code, BOOL) }
            "from..." -> { val v = ev(e.of, INT); return V("SwiftRange.from(${v.code})", lib2("PartialRange", v.type)) }
            "all" -> { val w = (want?.real() as? Nom)?.takeIf { it.isA("PartialRange") } ?: lib2("PartialRange", Hole()); return V("SwiftRange.<${jt(w.args[0], true)}>all()", w) }
            "..<", "..." -> { val v = ev(e.of, INT); return V("SwiftRange.to(${v.code}, ${e.op == "..."})", lib2("PartialRange", v.type)) }
        }
        val v = ev(e.of, want)
        if (v.type.number()) return when (e.op) {
            "-" -> V(if (v.type.whole()) "Math.negateExact(${v.code})" else "(-${v.code})", v.type)
            "+" -> v
            "~" -> KINDS[v.type.kind()].let { k -> if (k.isNullOrEmpty()) V("(~${v.code})", v.type) else V("Numbers.w$k(~${v.code})", v.type) }
            else -> fail(e.pos, "the operator '${e.op}' is not known here")
        }
        val c = lookup(v.type, e.op) + lookup(globals.self, e.op)
        return call(c.filter { it.member.params.size == 1 }, listOf(Arg(null, e.of)), want, e.pos, null, e.op)
    }

    private val SUMS = setOf("+", "-", "*", "/", "%", "&+", "&-", "&*", "&", "|", "^", "<<", ">>", "&<<", "&>>")

    private fun infix(e: InfixE, want: T?): V = globals.members[e.op]?.filter { it.params.size == 2 && it.params[1].auto }?.takeIf { it.isNotEmpty() }?.let { call(it.map { m -> Found(m, emptyMap()) }, listOf(Arg(null, e.a), Arg(null, e.b)), want, e.pos, null, e.op) } ?: when (e.op) {
        "&&", "||" -> logic(e)
        "??" -> orElse(e, want)
        "..<", "..." -> range(e, want)
        "===", "!==" -> { val r = Row(); r.add { ev(e.a) }; r.add { ev(e.b, r.all[0].type) }; V("(${r.all[0].code} ${if (e.op == "===") "==" else "!="} ${r.all[1].code})", BOOL) }
        else -> {
            val hint = want?.real()?.let { if (it is Opt) it.of.real() else it }?.takeIf { e.op in SUMS && (it.number() || it.isA("String") || it.isA("Array") || implicit(e.a) && (it as? Nom)?.decl?.members?.get(e.op) != null) }
                ?: DOUBLE.takeIf { e.op in SUMS && literal(e) && real(e) }
            val row = Row()
            if (e.op.endsWith("<<") || e.op.endsWith(">>")) { row.add { ev(e.a, want?.takeIf { literal(e.a) && it.number() }) }; row.add { ev(e.b, if (literal(e.b)) INT else null) } }
            // .now() + seconds: what is wanted says whose `now` it is, not the other side
            else if (vague(e.a) && !vague(e.b) && !(implicit(e.a) && (hint as? Nom)?.decl?.members?.get(e.op) != null)) { val b = ev(e.b, hint); val a = ev(e.a, plainOf(e.a, b.type)); row.all += a; row.all += b }
            else { val a = row.add { ev(e.a, hint) }; row.add { ev(e.b, plainOf(e.b, a.type)) } }
            binary(e.op, row.all[0], row.all[1], e.pos, want)
        }
    }

    /** nil and `.case` take the type of the other side as it is, a number the one within an optional. */
    private fun plainOf(e: Expr, t: T): T = if (e is NilE) t.real().let { if (it is Opt) it else Opt(it) } else t.real().let { if (it is Opt) it.of else it }

    protected fun binary(op: String, x0: V, y0: V, pos: Pos, want: T? = null): V {
        val a = if (op == "==" || op == "!=") x0 else x0.sure(); val b = if (op == "==" || op == "!=") y0 else y0.sure()
        val x = a.type.real(); val y = b.type.real()
        val own = userOperators(op, x, y)
        if (own.isNotEmpty()) return callWith(own, listOf(a, b), pos, op)
        when (op) {
            "==", "!=" -> {
                val not = if (op == "==") "" else "!"
                if (b.code == "null" || a.code == "null") return V("(${a.code} $op ${b.code})", BOOL)
                if (fits(x, y) < 0 && fits(y, x) < 0) fail(pos, "'${x.show()}' and '${y.show()}' cannot be compared")
                if (!conforms(x, "Equatable")) fail(pos, "'${x.show()}' is not Equatable")
                if (x.primitive() && y.primitive()) return V("(${if (a.boxed && b.boxed) "(${jt(x)}) " else ""}${a.code} $op ${b.code})", BOOL)
                return V("${not}Rt.eq(${boxed(a, y)}, ${boxed(b, x)})", BOOL)
            }
            "<", ">", "<=", ">=" -> {
                if (x.number() && y.number()) { same(x, y, op, pos); if (x.unsigned64()) return V("(Long.compareUnsigned(${a.code}, ${b.code}) $op 0)", BOOL); return V("(${a.code} $op ${b.code})", BOOL) }
                if (fits(x, y) != 0 || !conforms(x, "Comparable") && !(x is Tup && x.parts.all { conforms(it, "Comparable") })) fail(pos, "'${x.show()}' and '${y.show()}' cannot be compared with '$op'")
                return V("(Rt.compare(${a.code}, ${b.code}) $op 0)", BOOL)
            }
            "~=" -> return V("${a.code}.has(${b.code})", BOOL)
        }
        if (op == "+" && x.isA("String") && y.isA("String")) return V("(${a.code} + ${b.code})", STRING)
        if (op == "+" && (x.isA("Array") || x.isA("ArraySlice")) && fits(y, seq((x as Nom).args[0])) >= 0) return V("${a.code}.plus(${b.code})", array(x.args[0]))
        if (x is Par && conforms(x, "Numeric") && fits(x, y) == 0 && op in "+-*") return V("Rt.sum(\"$op\", ${a.code}, ${b.code})", x, boxed = true)
        if (x is Par && conforms(x, "AdditiveArithmetic") && fits(x, y) == 0 && op in "+-") return V("Rt.sum(\"$op\", ${a.code}, ${b.code})", x, boxed = true)
        if (!x.number() || !y.number()) fail(pos, "the operator '$op' is not known for '${x.show()}' and '${y.show()}'")
        same(x, y, op, pos)
        val k = KINDS[x.kind()].orEmpty()
        if (x.unsigned64()) when (op) {
            "+", "-", "*", "/", "%" -> return V("Numbers.${mapOf("+" to "add", "-" to "less", "*" to "times", "/" to "div", "%" to "rem")[op]}U(${a.code}, ${b.code})", x)
            "<<", ">>" -> return V("Numbers.shiftU(${a.code}, ${if (op == "<<") b.code else "-${b.code}"})", x)
            "&>>" -> return V("(${a.code} >>> ${b.code})", x)
        }
        else if (k.isNotEmpty()) when (op) {
            "+", "-", "*" -> return V("Numbers.$k(${a.code} $op ${b.code})", x)
            "&+", "&-", "&*" -> return V("Numbers.w$k(${a.code} ${op[1]} ${b.code})", x)
            "<<", ">>" -> return V("Numbers.w$k(Numbers.shift(${a.code}, ${if (op == "<<") b.code else "-${b.code}"}))", x)
            "&<<" -> return V("Numbers.w$k(${a.code} << (${b.code} & ${k.drop(1).toInt() - 1}L))", x)
            "&>>" -> return V("(${a.code} >> (${b.code} & ${k.drop(1).toInt() - 1}L))", x)
        }
        else if (x.whole()) when (op) {
            // Swift stops when a number grows too large, and so does this
            "+" -> return V("Math.addExact(${a.code}, ${b.code})", x)
            "-" -> return V("Math.subtractExact(${a.code}, ${b.code})", x)
            "*" -> return V("Math.multiplyExact(${a.code}, ${b.code})", x)
            "<<", ">>" -> return V("Numbers.shift(${a.code}, ${if (op == "<<") b.code else "-${b.code}"})", x)
        }
        if (op !in SUMS || (!x.whole() && op !in setOf("+", "-", "*", "/"))) fail(pos, "the operator '$op' is not known for '${x.show()}'")
        return V("(${a.code} ${op.removePrefix("&").ifEmpty { "&" }} ${b.code})", x)
    }

    private fun boxed(v: V, other: T): String { val t = v.type.real(); val o = other.real(); return if (t !is Opt && o is Opt && !v.boxed && t.primitive()) "(${jt(t, true)}) ${v.code}" else v.code }
    private fun same(x: T, y: T, op: String, pos: Pos) { if (op.endsWith("<<") || op.endsWith(">>")) return; if (fits(x, y) != 0) fail(pos, "'$op' takes two numbers of one kind, not '${x.show()}' and '${y.show()}'") }

    protected fun userOperators(op: String, x: T, y: T): List<Found> {
        val all = ArrayList<Found>()
        for (t in listOf(x, y)) { val n = t.real().let { if (it is Opt) it.of.real() else it }; if (n is Par || (n is Nom && !n.decl.library) || (n is Nom && (n.decl.kind == "struct" || n.decl.members[op] != null))) lookup(n, op).filter { (it.member.owner?.library != true || it.member.code != null) && !it.member.requirement }.forEach { f -> if (all.none { it.member === f.member }) all += f } }
        globals.members[op]?.forEach { all += Found(it, emptyMap()) }
        return all.filter { f -> f.member.params.size == 2 }.filter { f -> trial { val w = f.with + f.member.generics.associateWith { Hole() }; fits(x, f.member.params[0].type.with(w)) >= 0 && fits(y, f.member.params[1].type.with(w)) >= 0 } == true }
    }

    private fun logic(e: InfixE): V {
        val a = test(e.a)
        val (l, b) = into { test(e.b) }
        if (l.isEmpty()) return V("(${wrap(a, e.op)} ${e.op} ${wrap(b, e.op)})", BOOL)
        val t = fresh("ok")
        line("boolean $t = $a;"); line("if (${if (e.op == "&&") t else "!$t"}) {"); lines.addAll(l); line("$t = $b;"); line("}")
        return V(t, BOOL)
    }

    /** `a && b && c` needs no brackets, `(a || b) && c` does. */
    private fun wrap(s: String, op: String): String = if ((op == "&&" && s.contains(" || ")) || (op == "||" && s.contains(" && ")) || s.contains(" ? ") || s.contains(" = ")) "($s)" else s

    private fun orElse(e: InfixE, want: T?): V {
        val a = ev(e.a, want?.let { if (it.real() is Opt) it else Opt(it) })
        val o = a.type.real() as? Opt ?: fail(e.pos, "'??' follows an optional, this is '${a.type.show()}'")
        val whole = e.b is NilE || !vague(e.b) && trial { ev(e.b, o.of).type.real() !is Opt } != true && (trial { ev(e.b, a.type).type.real() is Opt } ?: false)
        val to = if (whole) a.type else o.of
        val (l, b) = into { val v = ev(e.b, to); V(convert(v, to, e.b.pos), to, calm = v.calm, boxed = whole) }
        val t = hold(a)
        if (l.isEmpty()) return V("(${t.code} != null ? ${if (whole) t.code else own(V(t.code, o.of, a.stored, a.shifting), true)} : ${if (whole && o.of.primitive()) "(${jt(to)}) " else ""}${b.code})", to, boxed = whole)
        val n = fresh("t")
        line("${jt(to)} $n;"); line("if (${t.code} != null) {"); line("$n = ${t.code};"); line("} else {"); lines.addAll(l); line("$n = ${b.code};"); line("}")
        return V(n, to, boxed = whole)
    }

    private fun range(e: InfixE, want: T?): V {
        val hint = (want?.real() as? Nom)?.takeIf { it.isA("Range") || it.isA("ClosedRange") }?.args?.get(0)
        val row = Row()
        if (literal(e.a) && !literal(e.b)) { val b = ev(e.b, hint); row.all += ev(e.a, b.type); row.all += b } else { row.add { ev(e.a, if (e.a is IntE && e.b is RealE) DOUBLE else hint) }; row.add { ev(e.b, row.all[0].type) } }
        val (a, b) = row.all
        if (fits(b.type, a.type) != 0) fail(e.pos, "a range runs from one '${a.type.show()}' to another, not to '${b.type.show()}'")
        return V("SwiftRange.${if (e.op == "...") "closed" else "open"}(${a.code}, ${b.code})", lib2(if (e.op == "...") "ClosedRange" else "Range", a.type))
    }

    private fun pick(e: PickE, want: T?): V {
        val c = test(e.test)
        val swap = vague(e.yes) && !vague(e.no)
        var hint = want?.takeIf { it.real() !is Hole }
        if (hint == null && swap) hint = trial { ev(e.no).type }
        if (hint != null && (e.yes is NilE || e.no is NilE) && hint.real() !is Opt) hint = Opt(hint)
        if (hint == null && literal(e.yes)) hint = trial { ev(e.no).type }?.takeIf { it.number() } // 0 in "x ? 0 : 1.5" is a Double
        if (hint == null && e.no is NilE) hint = trial { ev(e.yes).type }?.let { if (it.real() is Opt) it else Opt(it) }
        val (la, a) = into { ev(e.yes, hint) }
        val (lb, b) = into { ev(e.no, hint ?: a.type) }
        val t = if (hint != null && fits(a.type, hint) >= 0 && fits(b.type, hint) >= 0) hint else if (a.type.never()) b.type else if (b.type.real() is Opt && a.type.real() !is Opt) b.type.also { fits(Opt(a.type), it) } else if (trial { fits(b.type, a.type) >= 0 } == true) a.type else if (trial { fits(a.type, b.type) >= 0 } == true) b.type else if (trial { fits(a.type, VIEW) >= 0 && fits(b.type, VIEW) >= 0 } == true) VIEW else fail(e.pos, "'${a.type.show()}' and '${b.type.show()}' stand on the sides of one ':'")
        val x = convert(a, t, e.yes.pos); val y = convert(b, t, e.no.pos)
        val box = t.real() is Opt && (t.real() as Opt).of.primitive()
        if (la.isEmpty() && lb.isEmpty()) return V("(${wrap(c, "&&").let { if (it.startsWith("(")) it else if (it.contains(" ")) "($it)" else it }} ? ${if (box) "(${jt(t)}) " else ""}$x : ${if (box) "(${jt(t)}) " else ""}$y)", t, boxed = box)
        val n = fresh("t")
        line("${jt(t)} $n;"); line("if ($c) {"); lines.addAll(la); line("$n = $x;"); line("} else {"); lines.addAll(lb); line("$n = $y;"); line("}")
        return V(n, t, boxed = box)
    }

    private fun cast(e: CastE): V {
        val t = resolve(e.type, at)
        if (e.how == "as" && t.isA("AnyObject")) { val v = ev(e.of); return V(v.code, t, v.stored, v.shifting, true) } // whatever it is, it is an object
        if (e.how == "as") { val v = ev(e.of, t); return V(convert(v, t, e.pos, false), t, v.stored, v.shifting) }
        (t.real() as? Meta)?.let { fail(e.pos, "a cast to a type of types is not supported") }
        val v = ev(e.of)
        val o = if (v.type.real() is Opt) v.code else v.code
        if (t.open || (t.real() is Nom && (t.real() as Nom).args.isNotEmpty() && fits(v.type, ANY) >= 0 && e.how == "is")) { /* the types within a list are not looked at */ }
        return when (e.how) { "is" -> V("(${asked(o, t, false)} != null)", BOOL); "as?" -> V(castBack(asked(o, t, false), t), Opt(t), boxed = true); else -> V(castBack(asked(o, t, true), t), t, boxed = true) }
    }

    protected fun castBack(code: String, t: T) = if (hasArgs(t.real()) || t.real() is Par) "Rt.<${jt(t, true)}>cast($code)" else code

    private fun attempt(e: TryE, want: T?): V {
        if (e.how == "try") return ev(e.of, want)
        if (e.how == "try!") { val v = ev(e.of, want); return v }
        val (l, v) = into { ev(e.of, want) }
        val n = fresh("t"); val opt = v.type.real() is Opt
        val t = if (opt) v.type else Opt(v.type)
        if (v.type.void()) { line("try {"); lines.addAll(l); if (v.code.isNotEmpty()) line("${v.code};"); line("} catch (SwiftError e$) {"); line("}"); return V("", VOID) }
        line("${jt(t)} $n;"); line("try {"); lines.addAll(l); line("$n = ${bare(convert(v, t, e.pos))};"); line("} catch (SwiftError e$) {"); line("$n = null;"); line("}")
        return V(n, t, boxed = true)
    }

    // ---- optional chaining ----

    private fun hasChain(e: Expr): Boolean = when (e) { is ChainE -> true; is DotE -> e.base?.let(::hasChain) ?: false; is CallE -> hasChain(e.of); is IndexE -> hasChain(e.of); is ForceE -> hasChain(e.of); is SetE -> hasChain(e.to); else -> false }

    private fun inChain(want: T?, f: () -> V): V {
        chain = 0
        try {
            val (l, v) = into(f)
            val t = v.type.real().let { if (it is Opt || it.void()) it else Opt(it) }
            var name = ""
            if (!t.void()) { name = fresh("t"); line("${jt(t)} $name = null;") }
            lines.addAll(l)
            if (t.void()) { if (v.code.isNotEmpty()) line("${v.code};") } else line("$name = ${bare(v.code)};")
            repeat(chain!!) { line("}") }
            return V(if (t.void()) "" else name, t, v.stored, v.shifting, true)
        } finally { chain = null }
    }

    private fun <R> outside(f: () -> R): R { val c = chain; chain = null; try { return f() } finally { chain = c } }

    private fun link(e: ChainE): V {
        val v = ev(e.of); val o = v.type.real() as? Opt ?: fail(e.pos, "'?' follows an optional, this is '${v.type.show()}'")
        val t = hold(v)
        line("if (${t.code} != null) {"); chain = chain!! + 1
        return V(t.code, o.of, v.stored, v.shifting, true, true)
    }

    // ---- names and members ----

    private fun name(e: NameE, want: T?): V {
        if (e.name.isNotEmpty() && !e.name[0].isLetter() && e.name[0] != '_') return operatorValue(e, want)
        if (e.name == "self") return me ?: fail(e.pos, "there is no 'self' here")
        if (e.name == "super") return V("super", at.type?.supers?.firstOrNull { it is Nom && it.decl.kind == "class" } ?: fail(e.pos, "'${at.type?.name}' has no class above it"), calm = true)
        if (e.name == "Self") return at.type!!.self.let { V(raw(it) + ".class", Meta(it), calm = true) }
        local(e.name)?.let { l ->
            if (l.computed) return V("${l.java}.value.call()", l.type, boxed = true)
            if (l.function != null) return if (l.function.generics.isEmpty()) V("${l.java}.value", l.type, boxed = true) else functionValue(listOf(Found(l.function, emptyMap())), want, e.pos, null)
            return V(if (l.ref) "${l.java}.value" else l.java, l.type, true, l.mutable, l.type.real() is Opt || l.ref, !l.mutable && !l.ref)
        }
        if (e.name.startsWith("_") && me != null && e.name.length > 1) (at.type)?.members?.get(e.name.drop(1))?.firstOrNull { it.wrapper != null }?.let { return V("${me!!.code}.${it.java}$", wrapperType(it), calm = false) }
        around(e.name).takeIf { it.isNotEmpty() }?.let { (f, base) -> return member(f as List<Found>, base as V?, want, e.pos) }
        typeNamed(e.name, e.args, e.pos)?.let { return V(if (it.real() is Par) classOf(it, e.pos) else raw(it) + ".class", Meta(it), calm = true) }
        fail(e.pos, "'${e.name}' is not known here")
    }

    protected fun wrapperType(m: Member): T = if (m.wrapper == "Binding") binding(m.type) else stateOf(m.type)

    /** A member of the type around, of the ones around that, or something global. */
    private fun around(name: String): List<Any?> {
        var t = at.type; var first = true
        while (t != null) {
            val f = lookup(me?.type?.takeIf { first } ?: t.self, name).filter { !it.member.enumCase || it.member.fixed }
            if (f.isNotEmpty()) return listOf(f, if (first) me else null)
            t = t.outer; first = false
        }
        for (g in listOf(globals, libraryGlobals)) g.members[name]?.let { l -> return listOf(l.map { Found(it, emptyMap()) }, null) }
        return emptyList()
    }

    protected fun typeNamed(name: String, args: List<TypeRef>, pos: Pos): T? {
        val r = NameRef(pos, name, args)
        val n = note(); val l = loosely; loosely = true
        return try { resolve(r, at) } catch (x: SwiftProblem) { undo(n); if (args.isNotEmpty() && !x.reason.contains("is not known")) throw x; null } finally { loosely = l }
    }

    private fun dot(e: DotE, want: T?): V {
        if (e.base == null) {
            var w = want?.real(); if (w is Opt) { if (e.name == "none") return V("null", w, boxed = true, calm = true); w = w.of.real() }
            if (w !is Nom) fail(e.pos, "the type of '.${e.name}' is not known here")
            val f = lookup(w, e.name).filter { it.member.fixed }
            if (f.isEmpty()) fail(e.pos, "'${w.show()}' has no '${e.name}'")
            return member(f, null, w, e.pos)
        }
        if (e.base is DollarE && e.base.name.toIntOrNull() == null) return projectedMember(e)
        if (e.base is NameE && e.base.name in MODULES && local(e.base.name) == null && typeNamed(e.base.name, emptyList(), e.pos) == null) return name(NameE(e.pos, e.name, e.args, e.labels), want)
        val b = ev(e.base, want.takeIf { implicit(e.base) }).sure()
        val t = b.type.real()
        if (t is Meta) {
            if (e.name == "self") return b
            if (dynamic(b)) return lookup(t.of, e.name).filter { it.member.fixed }.ifEmpty { fail(e.pos, "'${t.of.show()}' has no '${e.name}'") }.let { f -> f.firstOrNull { !it.member.function }?.let { onType(it, b, sub(it, t.of), emptyList(), t.of) } ?: functionValue(f, want, e.pos, b, t.of) }
            val of = t.of.real() as? Nom ?: fail(e.pos, "'${t.of.show()}' has no '${e.name}'")
            if (e.name == "init") return functionValue(lookup(of, "init").filter { it.member.owner === of.decl }, want, e.pos, null, of)
            typeIn(of.decl, e.name, e.args.map { resolve(it, at) }, e.pos)?.let { return V(raw(it) + ".class", Meta(it), calm = true) }
            val f = lookup(of, e.name).filter { it.member.fixed }
            if (f.isEmpty()) fail(e.pos, "'${of.show()}' has no '${e.name}'")
            return member(f, null, want, e.pos)
        }
        if (e.name == "self") return b
        return ofValue(b, e.name, want, e.pos)
    }

    protected fun ofValue(b: V, name: String, want: T?, pos: Pos): V {
        val t = b.type.real()
        if (t is Tup) {
            val i = name.toIntOrNull() ?: t.labels.indexOf(name)
            if (i !in t.parts.indices) fail(pos, "'${t.show()}' has no '$name'")
            return V("${b.code}._$i", t.parts[i], true, b.shifting, true, b.calm)
        }
        if (t is Opt) fail(pos, "'${t.show()}' may be nil: unwrap it before '.$name'")
        val f = lookup(t, name).filter { !it.member.fixed }
        if (f.isEmpty()) {
            if (t is Nom && t.decl.library && t.decl.name == "String") return ofValue(V("Str.letters(${b.code})", array(CHAR)), name, want, pos)
            dynamicMember(t, name, pos)?.let { (c, a) -> return call(c, listOf(a), want, pos, b, "subscript").let { V(it.code, it.type, true, b.shifting, true) } }
            if (name == "hashValue" && conforms(t, "Hashable")) return V("Rt.hash(${b.code})", INT)
            if (name == "rawValue" && t is Nom) lookup(t, "rawValue").firstOrNull()?.let { return member(listOf(it), b, want, pos) }
            fail(pos, "'${t.show()}' has no '$name'")
        }
        return member(f, b, want, pos)
    }

    /** A type with `subscript(dynamicMember:)` has every name. */
    private fun dynamicMember(t: T, name: String, pos: Pos): Pair<List<Found>, Arg>? {
        val c = lookup(t, "subscript").filter { it.member.params.firstOrNull()?.label == "dynamicMember" }
        if (c.isEmpty()) return null
        val s = c.filter { it.member.params[0].type.isA("String") }
        return if (s.isNotEmpty()) s to Arg("dynamicMember", TextE(pos, listOf(name))) else c to Arg("dynamicMember", PathE(pos, null, listOf(name)))
    }

    /** A type which is only known when the program runs: `T.self`, `type(of: x)` and not the name of one. */
    private fun dynamic(v: V?) = v != null && v.type.real() is Meta && !v.code.endsWith(".class")

    /** Asks the class for a static function. */
    private fun onType(f: Found, on: V, s: Map<Par, T>, args: List<String>, of: T): V {
        val m = f.member; val t = resultType(m, s + (m.owner!!.selfPar to of), of)
        if (m.owner.library || m.outside || m.owner.loose || m.enumCase) fail(m.pos, "'${m.name}' cannot be asked of a type which is only known when the program runs")
        return V("Rt.<${jt(t, true)}>statics(${on.code}, \"${if (m.name == "init") "make" + m.java.removePrefix("init") else if (m.function) m.java else getter(m)}\"${args.joinToString("") { ", " + if (it == "null") "(Object) null" else it }})", t, boxed = true)
    }

    private fun member(f: List<Found>, base: V?, want: T?, pos: Pos): V {
        val p = f.firstOrNull { !it.member.function } ?: return functionValue(f, want, pos, base)
        return read(p, base, want, pos)
    }

    /** `Self` and `Item` of a protocol are what they stand for here, Java only knows what the interface says. */
    private fun known(m: Member, code: String, t: T): String = if (m.owner?.kind == "protocol" && !m.owner.library && !t.void() && (m.type.has { it is Par && it.selfOf != null } || m.owner.loose && t.real() !is Nom)) "Rt.<${jt(t, true)}>cast($code)" else code
    private fun spreads(m: Member) = m.requirement && m.owner!!.loose

    /** Java sees the first protocol only, or none when `where` says it later. */
    private fun recv(b: V, m: Member): V {
        val p = b.type.real() as? Par ?: return b; val o = m.owner ?: return b
        if (o.library || o.loose || m.outside || p.selfOf != null) return b
        fun reaches(t: T): Boolean = (t.real() as? Nom)?.let { it.decl === o || supers(it).any(::reaches) } == true
        if ((if (p.erased) p.bounds.filter { it is Nom && (!it.decl.library || it.decl.name == "Seq") }.take(1) else p.bounds).any(::reaches)) return b
        val by = (p.bounds + more(p)).firstOrNull(::reaches) ?: return b
        return V("Rt.<${jt(by, true)}>cast(${b.code})", b.type, b.stored, b.shifting, true)
    }

    protected fun read(f: Found, given: V?, want: T?, pos: Pos): V {
        val base = given?.let { recv(it, f.member) }
        val m = f.member; val t = m.type.with(f.with).let { t -> if (m.fixed && want != null && t.open) { val n = note(); if (fits(t, want) < 0) undo(n) }; t }
        val opt = t.real() is Opt
        if (m.fixed) {
            m.code?.let { return V(it, t, calm = true) }
            val o = m.owner!!
            val code = when { m.enumCase -> "${o.javaPath}.${m.java}".let { if (o.generics.isEmpty()) it else "Rt.<${jt(t, true)}>cast($it)" }; m.outside -> "${m.holder}.get${m.name.cap()}()"; else -> "${o.javaPath}.${getter(m)}()" }
            return V(code, t, !m.computed && !m.enumCase, m.settable, opt, m.enumCase)
        }
        val b = base ?: fail(pos, "'${m.name}' belongs to a value of '${m.owner?.name}', not to the type")
        if (building && b.code == me?.code && !m.computed && m.owner === at.type && m.wrapper == null) return V("${b.code}.${m.java}$", t, true, true, opt)
        val self = if (b.boxed || b.code[0] != '(' || !b.code.contains(" ")) b.code else b.code
        val code = m.code?.replace("\$self", self) ?: known(m, if (spreads(m)) "${m.owner!!.javaPath}.${getter(m)}\$d($self)" else if (m.outside) "${m.holder}.get${m.name.cap()}($self)" else "$self.${getter(m)}()", t)
        return V(code, t, !m.computed && !m.requirement || m.requirement, m.settable || b.shifting && b.stored, opt || m.boxes || m.owner?.kind == "protocol" && code.startsWith("Rt.<") || (m.code == null && t.real() !is Nom) || (f.with.isNotEmpty() && m.type.real() is Par), b.calm && !m.computed && !m.settable && m.code == null && !m.requirement)
    }

    /** A class says its name as well: static methods of a class and the one above it would hide each other. */
    protected fun maker(m: Member) = "make" + m.java.removePrefix("init") + if (m.owner!!.supers.any { it is Nom && it.decl.kind == "class" && !it.decl.library }) "$" + m.owner.java else ""
    protected fun getter(m: Member) = if (m.owner?.library == true) m.java else if (m.name == "class") "getClass_" else "get" + m.java.removeSuffix("_").cap()
    protected fun setter(m: Member) = "set" + m.java.removeSuffix("_").cap()

    // ---- $value ----

    private fun projected(e: NameE, pos: Pos): V {
        local(e.name)?.let { l -> if (l.type.isA("Binding")) return V(l.java, l.type) }
        val m = at.type?.members?.get(e.name)?.firstOrNull() ?: fail(pos, "'\$${e.name}' is not known here")
        return when (m.wrapper) {
            "Binding" -> V("${me!!.code}.${m.java}$", binding(m.type))
            "State", "AppStorage", "Published" -> V("${me!!.code}.${m.java}$.binding()", binding(m.type))
            else -> fail(pos, "'\$${e.name}' needs @State, @Binding or an observed object")
        }
    }

    /** `$model.name`, `$item.title`: a binding to a part. */
    private fun projectedMember(e: DotE): V {
        val n = (e.base as DollarE).name
        val m = at.type?.members?.get(n)?.firstOrNull()
        if (m != null && local(n) == null && m.wrapper in setOf(null, "StateObject", "ObservedObject", "EnvironmentObject", "Bindable")) return bindPart(ev(NameE(e.pos, n)), null, e.name, e.pos)
        val b = projected(NameE(e.pos, n), e.pos)
        val inner = (b.type.real() as Nom).args[0]
        if (lookup(b.type, e.name).isNotEmpty() && lookup(inner, e.name).isEmpty()) return ofValue(b, e.name, null, e.pos)
        return bindPart(V("${b.code}.get()", inner, true), b.code, e.name, e.pos)
    }

    private fun bindPart(of: V, whole: String?, name: String, pos: Pos): V {
        val f = lookup(of.type, name).firstOrNull { !it.member.function && it.member.settable } ?: fail(pos, "'${of.type.show()}' has no '$name' which can be changed")
        val t = f.member.type.with(f.with); val v = fresh("v")
        val get = read(f, of, null, pos).code
        val set = if (whole == null) "$v -> ${of.code}.${setter(f.member)}($v)" else { val s = fresh("s"); "$v -> { final ${jt(of.type)} $s = Rt.copy(${of.code}); $s.${setter(f.member)}($v); $whole.set($s); }" }
        return V("Binding.of(() -> $get, $set)", binding(t))
    }

    // ---- functions as values ----

    private fun operatorValue(e: NameE, want: T?): V {
        val w = want?.real() as? Fn ?: fail(e.pos, "the types for '${e.name}' are not known here")
        val names = w.params.map { fresh("x") }
        val t = w.params[0].real(); if (t is Hole) fail(e.pos, "the types for '${e.name}' are not known here")
        w.params.forEach { fits(it, t) }
        val v = binary(e.name, V(names[0], t, boxed = true), V(names[1], w.params[1], boxed = true), e.pos)
        fits(v.type, w.ret)
        return V("(${names.joinToString(", ")}) -> ${bare(v.code)}", w)
    }

    private fun functionValue(f: List<Found>, want: T?, pos: Pos, base: V?, of: T? = null): V {
        val w = want?.real()?.let { if (it is Opt) it.of.real() else it } as? Fn
        val fit = if (w == null) f else f.filter { x -> x.member.params.size == w.params.size && trial { val s = sub(x, of); x.member.params.indices.all { fits(w.params[it], x.member.params[it].type.with(s)) >= 0 } } == true }
        val x = fit.firstOrNull() ?: fail(pos, "'${f.firstOrNull()?.member?.name}' does not fit here")
        val s = sub(x, of); val m = x.member
        val t = Fn(m.params.map { it.type.with(s) }, resultType(m, s, of), m.params.map { it.shared })
        if (w != null) for (i in w.params.indices) fits(w.params[i], t.params[i])
        val names = m.params.map { fresh("x") }
        val b = if (base == null || base.calm) base else hold(base)
        val c = emit(x, s, names, b, of)
        if (w != null) fits(t.ret, w.ret)
        return V("(${names.joinToString(", ")}) -> " + if (t.ret.void()) "{ ${c.code}; return null; }" else c.code, if (w != null && !w.open) w else t)
    }

    private fun path(e: PathE, want: T?): V {
        ((want?.real() as? Nom)?.takeIf { it.isA("WritableKeyPath") })?.let { return change(e, it) }
        val w = want?.real() as? Fn
        val root = e.type?.let { resolve(it, at) } ?: w?.params?.getOrNull(0)?.real()?.takeIf { it !is Hole } ?: fail(e.pos, "the type of this key path is not known here")
        val x = fresh("x")
        var v = V(x, root, boxed = true, calm = true)
        for (s in e.steps) if (s == "?" || s.startsWith("[")) fail(e.pos, "this step of a key path is not supported") else if (s == "!") v = V("Rt.force(${v.code})", (v.type.real() as? Opt ?: fail(e.pos, "'!' follows an optional")).of, boxed = true) else if (s != "self") v = ofValue(v, s, null, e.pos)
        if (w != null) { fits(root, w.params[0]); fits(v.type, w.ret) }
        return V("$x -> ${v.code}", w ?: Fn(listOf(root), v.type))
    }

    /** A key path which can write, too. */
    private fun change(e: PathE, w: Nom): V {
        val root = e.type?.let { resolve(it, at) }?.also { fits(it, w.args[0]) } ?: w.args[0]
        if (root.real() is Hole) fail(e.pos, "the type of this key path is not known here")
        val get = path(e, Fn(listOf(root), w.args[1])).code
        val r = fresh("r"); val v = fresh("v")
        val (l, _) = scope { into { apart0 {
            locals.last()["${r}$"] = Local(r, root, true, true); locals.last()["${v}$"] = Local(v, w.args[1], false, false)
            assign(SetE(e.pos, "", e.steps.fold(NameE(e.pos, "${r}$") as Expr) { x, s -> if (s == "!") ForceE(e.pos, x) else DotE(e.pos, x, s) }, NameE(e.pos, "${v}$")))
        } } }
        return V("new Path<${jt(root, true)}, ${jt(w.args[1], true)}>($get, ($r, $v) -> {\n${l.joinToString("\n")}\nreturn null;\n})", w)
    }
    private fun <R> apart0(f: () -> R): R { val p = post; val c = chain; post = ArrayList(); chain = null; try { return f() } finally { post = p; chain = c } }

    // ---- closures ----

    private fun dollarsIn(all: List<Stmt>): Int { var n = 0; Reader { if (it is DollarE) it.name.toIntOrNull()?.let { i -> n = maxOf(n, i + 1) } }.all(all); return n }

    protected fun mayFit(e: FuncE, w: Fn): Boolean {
        val n = e.params?.size ?: dollarsIn(e.body)
        val k = w.params.size
        if (e.params == null && n == 0) return k == 0 || false
        return n == k || (k == 1 && w.params[0].real().let { it is Hole || it is Par }) || (e.params == null && n < k && n > 0) || (k == 1 && (w.params[0].real() as? Tup)?.parts?.size == n)
    }

    private fun closure(e: FuncE, want: T?): V {
        val w = want?.real()?.let { if (it is Opt) it.of.real() else it } as? Fn
        val shown = e.params?.size ?: dollarsIn(e.body)
        val types: List<T> = when {
            w != null -> w.params.mapIndexed { i, p -> e.params?.takeIf { it.size == w.params.size }?.get(i)?.type?.let { t -> resolve(t, at).also { r -> if (fits(p, r) < 0) fail(e.pos, "this closure takes '${r.show()}', '${p.show()}' is given") } } ?: p }
            e.params != null -> e.params.map { it.type?.let { t -> resolve(t, at) } ?: fail(it.pos, "the type of '${it.name}' is not known here") }
            shown == 0 -> emptyList()
            else -> fail(e.pos, "the types of this closure are not known here")
        }
        val apart = types.size == 1 && shown > 1 && types[0].real() is Tup // { key, value in … } for a pair
        if (e.params != null && !apart && e.params.size != types.size) fail(e.pos, "this closure takes ${e.params.size} values, ${types.size} are given")
        if (shown > types.size && !apart) fail(e.pos, "this closure is given ${types.size} values")
        if (e.params == null && shown == 0 && types.isNotEmpty() && w?.builder != true) fail(e.pos, "this closure is given ${types.size} values; name them or write '_ in'")
        types.forEach { if (it.real() is Hole) fail(e.pos, "the types of this closure are not known here; write them down") }

        val sLocals = locals; val sResult = result; val sDollars = dollars; val sChain = chain; val sPost = post; val sMe = me; val sBuilding = building
        val sIn = inMethod
        locals = locals + HashMap(); chain = null; post = ArrayList(); building = false; inMethod = false
        if (e.auto) { val seen = HashSet<String>(); Reader { x -> if (x is NameE && seen.add(x.name)) local(x.name)?.takeIf { it.mutable && !it.ref && it.function == null }?.let { l -> val n = fresh(x.name); line("final ${jt(l.type)} $n = ${own(V(l.java, l.type, true), true)};"); locals.last()[x.name] = Local(n, l.type, false, false) } }.all(e.body) }
        try {
            val pre = ArrayList<String>()
            for ((n, x) in e.holds) { val k = n.removePrefix("weak "); if (k == "self") continue; val v = ev(x ?: NameE(e.pos, k)); val j = fresh(k); pre += "final ${jt(v.type)} $j = ${own(v, true)};"; locals.last()[k] = Local(j, if (n != k && v.type.real() !is Opt) Opt(v.type) else v.type, false, false) }
            val weakSelf = e.holds.any { it.first == "weak self" }
            pre.forEach(::line)
            val names: List<String>; val head = ArrayList<String>()
            if (apart) {
                val tu = types[0].real() as Tup; val x = fresh("x"); names = listOf(x)
                if (e.params != null) e.params.forEachIndexed { i, p -> if (p.name != "_") { val j = fresh(p.name); head += "final ${jt(tu.parts[i])} $j = $x._$i;"; locals.last()[p.name] = Local(j, tu.parts[i], false, false) } }
                else dollars = tu.parts.mapIndexed { i, t -> V("$x._$i", t, true, false, true, true) }
            } else {
                names = types.indices.map { i -> fresh(e.params?.get(i)?.name?.takeIf { it != "_" } ?: "x") }
                val shares = types.indices.map { w?.shares?.getOrElse(it) { false } == true || e.params?.getOrNull(it)?.shared == true }
                if (e.params != null) e.params.forEachIndexed { i, p -> locals.last()[p.name] = Local(names[i], types[i], shares[i], shares[i]) }
                else dollars = types.mapIndexed { i, t -> V(if (shares[i]) "${names[i]}.value" else names[i], t, true, shares[i], true, true) }
                if (e.params == null) types.forEachIndexed { i, t -> locals.last()["$$i"] = Local(names[i], t, shares[i], shares[i]) }
            }
            if (weakSelf) locals.last()["self"] = Local("", VOID, false, false).also { }
            if (weakSelf) locals.last().remove("self")
            val ret: T = e.ret?.let { resolve(it, at) } ?: w?.ret ?: Hole()
            if (w?.builder == true) {
                val b = fresh("b")
                val (l, _) = into { build(e.body, b) }
                val args = (listOf(b) + names)
                return V((if (args.size == 1) b else args.joinToString(", ", "(", ")")) + " -> {\n" + (head + l).joinToString("\n") + "\n}", w)
            }
            result = Result(ret)
            val stmts = weak(e.body, weakSelf)
            val sig = if (names.size == 1) names[0] else names.joinToString(", ", "(", ")")
            val one = stmts.singleOrNull() as? ExprS
            val t = Fn(types, ret, w?.shares ?: e.params?.map { it.shared } ?: types.map { false })
            if (one != null && one.value !is SetE) {
                val (l, v) = into { val v = ev(one.value, ret.takeIf { !it.void() }); if (!ret.void() && !v.type.void()) V(convert(v, if (ret.real() is Hole) v.type.also { fits(it, ret) } else ret, one.pos), v.type) else v }
                if (ret.real() is Hole) fits(v.type, ret)
                val void = ret.void()
                if (!void && v.type.void()) fail(one.pos, "this closure has to give back '${ret.show()}'")
                if (l.isEmpty() && head.isEmpty() && !void) return V("$sig -> ${bare(v.code)}", t)
                val end = if (v.type.never()) listOf("throw ${v.code};") else if (void) (if (v.code.isEmpty()) emptyList() else listOf(statement(v.code))) + "return null;" else listOf("return ${bare(v.code)};")
                return V("$sig -> {\n" + (head + l + end).joinToString("\n") + "\n}", t)
            }
            val value = value(stmts, ret)
            val (l, done) = into { body(value) }
            if (ret.real() is Hole) fits(VOID, ret)
            if (!done && !ret.void()) fail(e.pos, "this closure does not always give back '${ret.show()}'")
            return V("$sig -> {\n" + (head + l + if (done) emptyList() else listOf("return null;")).joinToString("\n") + "\n}", t)
        } finally { locals = sLocals; result = sResult; dollars = sDollars; chain = sChain; post = sPost; me = sMe; building = sBuilding; inMethod = sIn }
    }

    /** Java keeps no cycles alive, so a weak self is simply self: `guard let self else { return }` is always true. */
    private fun weak(all: List<Stmt>, on: Boolean): List<Stmt> = if (!on) all else all.filterNot { s -> s is GuardS && s.tests.size == 1 && (s.tests[0] as? BindC)?.let { it.pat is VarP && it.pat.name in setOf("self", "strongSelf") && (it.value as? NameE)?.name == "self" } == true }
        .map { if (it is ExprS) ExprS(it.pos, unweak(it.value)) else it }
    private fun unweak(e: Expr): Expr = when (e) {
        is ChainE -> if ((e.of as? NameE)?.name == "self") e.of else ChainE(e.pos, unweak(e.of))
        is DotE -> DotE(e.pos, e.base?.let(::unweak), e.name, e.args, e.labels)
        is CallE -> CallE(e.pos, unweak(e.of), e.args)
        is SetE -> SetE(e.pos, e.op, unweak(e.to), e.value)
        else -> e
    }

    /** `if` and `switch` at the end give back their value. */
    protected fun value(all: List<Stmt>, ret: T): List<Stmt> {
        if (ret.void() || all.size != 1) return all
        fun last(b: List<Stmt>): List<Stmt>? = b.singleOrNull()?.let { when (it) { is ExprS -> listOf(ReturnS(it.pos, it.value)); is IfS -> value(listOf(it), ret).takeIf { x -> x[0] !== it }; is SwitchS -> value(listOf(it), ret).takeIf { x -> x[0] !== it }; is ThrowS -> b; else -> null } }
        return when (val s = all[0]) {
            is IfS -> { val y = last(s.yes); val n = s.no?.let(::last); if (y != null && n != null) listOf(IfS(s.pos, s.tests, y, n)) else all }
            is SwitchS -> { val c = s.cases.map { c -> last(c.body)?.let { Case(c.pos, c.pats, it) } }; if (c.all { it != null }) listOf(SwitchS(s.pos, s.label, s.on, c.map { it!! })) else all }
            else -> all
        }
    }

    protected fun statement(code: String, void: Boolean = false): String { val c = bare(code); return if (void) "$c;" else if (c.matches(Regex("[\\w$.]+"))) "Rt.ignore($c);" else if (c.startsWith("(") || c.contains(Regex("^[^(\"]* [-+*/%&|<>=!?]"))) "Rt.ignore($c);" else "$c;" }

    // ---- calls ----

    protected fun sub(f: Found, of: T?): Map<Par, T> {
        val m = f.member; val w = HashMap(f.with)
        if (of?.real() is Par && m.owner != null) w[m.owner.selfPar] = of
        if (of is Nom && m.owner === of.decl) of.decl.generics.zip(of.args).forEach { (p, t) -> w[p] = t }
        else m.owner?.generics?.forEach { if (it !in w) w[it] = Hole() }
        m.generics.forEach { w[it] = Hole() }
        return w
    }

    private fun resultType(m: Member, w: Map<Par, T>, of: T?): T = if (m.name == "init") { val s = (of ?: m.owner!!.self).with(w); if (m.failable) Opt(s) else s } else m.type.with(w)

    private fun call(e: CallE, want: T?): V {
        val f = e.of
        when {
            f is TypeE -> { val t = resolve(f.type, at); return construct(t, e.args, want, e.pos) }
            f is NameE && f.name == "super" -> fail(e.pos, "'super' is followed by a name")
            f is DotE && (f.base as? NameE)?.name == "super" -> return above(f, e.args, e.pos)
            f is DotE && f.name == "init" && f.base is NameE && f.base.name == "self" && making -> { val v = construct(at.type!!.self.let { s -> me!!.type }, e.args, null, e.pos); line("self.value = ${v.code};"); if (v.type.real() is Opt) line("if (self.value == null) return null;"); return V("", VOID) }
            f is DotE && f.name == "init" && f.base is NameE && f.base.name == "self" -> { val c = own("init"); return call(c, e.args, null, e.pos, me, "init", again = true) }
            f is NameE -> {
                val l = local(f.name)
                if (l?.function != null) return call(listOf(Found(l.function, emptyMap())), e.args, want, e.pos, null, f.name, through = l.java)
                if (l == null) {
                    if (f.name == "type" && e.args.singleOrNull()?.label == "of") return V("Rt.kind(${ev(e.args[0].value).code})", STRING)
                    val a = around(f.name)
                    if (a.isNotEmpty()) {
                        @Suppress("UNCHECKED_CAST") var c = a[0] as List<Found>
                        if (c.any { it.member.function }) {
                            c = c.filter { it.member.function }
                            val b = a[1] as V?
                            // stat(path, &s) is a function of C, stat() makes the struct of the same name
                            if (labelled(c, e.args).isEmpty() && types[f.name]?.library == true) typeNamed(f.name, f.args, f.pos)?.let { return construct(it, e.args, want, e.pos) }
                            // print of the library is still there when a type has its own one
                            if (labelled(c, e.args).isEmpty()) for (g in listOf(globals, libraryGlobals)) g.members[f.name]?.map { Found(it, emptyMap()) }?.let { if (labelled(it, e.args).isNotEmpty()) return call(it, e.args, want, e.pos, null, f.name) }
                            if (libraryGlobals.members[f.name] != null && c[0].member.owner?.library != true && labelled(libraryGlobals.members[f.name]!!.map { Found(it, emptyMap()) }, e.args).isNotEmpty() && trial { call(c, e.args, want, e.pos, b, f.name) } == null) return call(libraryGlobals.members[f.name]!!.map { Found(it, emptyMap()) }, e.args, want, e.pos, null, f.name)
                            return call(c, e.args, want, e.pos, b, f.name)
                        }
                    } else {
                        val t = typeNamed(f.name, f.args, f.pos)
                        if (t != null) return construct(t, e.args, want, e.pos)
                        fail(f.pos, "'${f.name}' is not known here")
                    }
                }
            }
            f is DotE && f.base == null -> {
                var w = want?.real(); if (w is Opt) { if (f.name == "some" && e.args.size == 1) return ev(e.args[0].value, w.of).let { v -> V(convert(v, w!!, e.pos), w!!, boxed = true) }; w = w.of.real() }
                if (w !is Nom) fail(e.pos, "the type of '.${f.name}' is not known here")
                if (f.name == "init") return construct(w, e.args, want, e.pos)
                val c = lookup(w, f.name).filter { it.member.fixed && it.member.function }
                if (c.isEmpty()) fail(e.pos, "'${w.show()}' has no '${f.name}'")
                return call(c, e.args, want, e.pos, null, f.name, of = w)
            }
            f is DotE -> {
                if (f.base is DollarE && f.base.name.toIntOrNull() == null) return invoke(projectedMember(f), e.args, e.pos)
                // Darwin.close(fd): the function of the module and not the one of this type
                if (f.base is NameE && f.base.name in MODULES && local(f.base.name) == null && typeNamed(f.base.name, emptyList(), e.pos) == null) {
                    val c = listOf(libraryGlobals, globals).flatMap { it.members[f.name].orEmpty() }.filter { it.function }.map { Found(it, emptyMap()) }
                    return if (c.isEmpty()) call(CallE(e.pos, NameE(f.pos, f.name, f.args, f.labels), e.args), want) else call(c, e.args, want, e.pos, null, f.name)
                }
                val b = f.base!!
                val type = staticType(b)
                if (type != null) {
                    if (f.name == "init") return construct(type, e.args, want, e.pos)
                    if (type.real() !is Nom) return call(lookup(type, f.name).filter { it.member.fixed && it.member.function }.ifEmpty { fail(f.pos, "'${type.show()}' has no '${f.name}'") }, e.args, want, e.pos, V(classOf(type, e.pos), Meta(type), calm = true), f.name, of = type.real())
                    typeIn((type.real() as Nom).decl, f.name, f.args.map { resolve(it, at) }, f.pos)?.let { return construct(it, e.args, want, e.pos) }
                    val c = lookup(type, f.name).filter { it.member.fixed && it.member.function }
                    if (c.isEmpty()) { val p = lookup(type, f.name).filter { it.member.fixed }; if (p.isEmpty()) fail(f.pos, "'${type.show()}' has no '${f.name}'"); return invoke(member(p, null, null, f.pos), e.args, e.pos) }
                    return call(c, e.args, want, e.pos, null, f.name, of = type.real())
                }
                return method(b, f, e.args, want, e.pos)
            }
        }
        return invoke(ev(f).sure(), e.args, e.pos)
    }

    private fun own(name: String) = lookup(at.type!!.self, name).filter { it.member.owner === at.type }

    /** `Color` in `Color.red`, not a value. */
    private fun staticType(e: Expr): T? = when (e) {
        is NameE -> if (e.name == "Self") at.type?.self else if ((e.name[0].isUpperCase() || types[e.name] != null) && local(e.name) == null && around(e.name).isEmpty()) typeNamed(e.name, e.args, e.pos) else null
        is DotE -> e.base?.let(::staticType)?.real()?.let { t -> (t as? Nom)?.let { typeIn(it.decl, e.name, e.args.map { a -> resolve(a, at) }, e.pos) } }
        is TypeE -> resolve(e.type, at)
        else -> null
    }

    /** `.title.bold()`: what is wanted at the end says where to look at the start. */
    private fun implicit(e: Expr): Boolean = when (e) { is DotE -> e.base == null || implicit(e.base); is CallE -> implicit(e.of); else -> false }

    private fun method(base: Expr, f: DotE, args: List<Arg>, want: T?, pos: Pos): V {
        // the type is looked at first: a method which changes its owner needs the place where that lies
        val hint = if (args.size == 1 && f.name == "contains" && fixedRange(base) && !literal(args[0].value)) trial { ev(args[0].value).type }?.takeIf { it.number() }?.let { lib2("ClosedRange", it) } else want.takeIf { implicit(base) }
        val quick = trial { ev(base, hint).sure().type.real() }
        if (quick != null && quick !is Opt && quick !is Tup && quick !is Fn) {
            var c = lookup(quick, f.name).filter { !it.member.fixed && it.member.function }
            if (c.isNotEmpty() && labelled(c, args).isNotEmpty() && labelled(c, args).all { it.member.changes } && !quick.let { it is Nom && it.decl.kind == "class" }) return changing(base, c, args, want, pos)
        }
        val b = ev(base, hint).sure(); val t = b.type.real()
        if (t is Opt) {
            if (f.name == "map" || f.name == "flatMap") {
                val h = hold(b); val r = Hole(); val to = if (f.name == "map") r else Opt(r)
                val g = ev(args[0].value, Fn(listOf(t.of), to)); val x = fresh("f")
                line("final ${jt(Fn(listOf(t.of), to))} $x = ${g.code};")
                return V("(${h.code} == null ? null : $x.call(${h.code}))", Opt(r), boxed = true)
            }
            fail(f.pos, "'${t.show()}' may be nil: unwrap it before '.${f.name}'")
        }
        if (t is Meta && dynamic(b)) return call(lookup(t.of, f.name).filter { it.member.fixed && it.member.function }.ifEmpty { fail(f.pos, "'${t.of.show()}' has no '${f.name}'") }, args, want, pos, b, f.name, of = t.of.real())
        var c = lookup(t, f.name).filter { !it.member.fixed }
        if (t is Nom && t.decl.library && t.decl.name == "String" && labelled(c.filter { it.member.function }, args).isEmpty()) {
            val l = array(CHAR); val d = lookup(l, f.name).filter { !it.member.fixed && it.member.function }
            if (labelled(d, args).isNotEmpty()) return call(d, args, want, pos, V("Str.letters(${b.code})", l), f.name)
        }
        if (c.isEmpty()) fail(f.pos, "'${t.show()}' has no '${f.name}'")
        if (c.any { it.member.function }) return call(c.filter { it.member.function }, args, want, pos, b, f.name)
        return invoke(read(c[0], b, null, pos), args, pos)
    }

    private fun fixedRange(e: Expr): Boolean = when (e) { is TupE -> e.items.size == 1 && fixedRange(e.items[0].value); is InfixE -> (e.op == "..." || e.op == "..<") && literal(e.a) && literal(e.b); else -> false }

    private fun changing(base: Expr, c: List<Found>, args: List<Arg>, want: T?, pos: Pos): V = changed {
        val s = spot(base).sure()
        val m = labelled(c, args)[0].member
        val ref = m.outside || s.type.solid()
        if (ref) {
            if (m.code != null && m.name == "append" && args[0].label == null) { val x = ev(args[0].value, m.params[0].type); if (x.type.isA("String") || x.type.isA("Character")) { s.set("${s.get} + ${x.code}"); return@changed V("", VOID) } }
            val r = fresh("r")
            line("final Ref<${jt(s.type, true)}> $r = new Ref<>(${s.get});")
            val v = call(c, args, want, pos, V(r, s.type, calm = true), m.name)
            val k = if (v.type.void()) { if (v.code.isNotEmpty()) line("${v.code};"); V("", VOID) } else hold(v)
            s.set("$r.value"); k
        } else if (s.direct) call(c, args, want, pos, V(s.get, s.type, calm = s.get.matches(Regex("[\\w$]+"))), m.name)
        else {
            val x = fresh("t")
            line("final ${jt(s.type)} $x = Rt.copy(${s.get});")
            val v = call(c, args, want, pos, V(x, s.type, calm = true), m.name)
            val k = if (v.type.void()) { if (v.code.isNotEmpty()) line("${v.code};"); V("", VOID) } else hold(v)
            s.set(x); k
        }
    }

    /** Runs [f] and then what puts copies back to where they came from. */
    protected fun changed(f: () -> V): V {
        val s = post; post = ArrayList()
        try {
            var v = f()
            if (post.isNotEmpty()) { if (v.type.void()) { if (v.code.isNotEmpty()) { line("${v.code};"); v = V("", VOID) } } else v = hold(v); post.asReversed().forEach { it() } }
            return v
        } finally { post = s }
    }

    private fun above(f: DotE, args: List<Arg>, pos: Pos): V {
        val s = at.type!!.supers.firstOrNull { it is Nom && it.decl.kind == "class" } ?: fail(pos, "'${at.type!!.name}' has no class above it")
        return call(lookup(s, f.name).filter { it.member.function }, args, null, pos, V("super", s, calm = true), f.name, again = true)
    }

    private fun invoke(v: V, args: List<Arg>, pos: Pos): V = if (args.any { it.value is InoutE }) changed { invokeNow(v, args, pos) } else invokeNow(v, args, pos)

    private fun invokeNow(v: V, args: List<Arg>, pos: Pos): V {
        val t = v.type.real()
        if (t is Nom) { val c = lookup(t, "callAsFunction"); if (c.isNotEmpty()) return call(c, args, null, pos, v, "callAsFunction") }
        if (t is Meta) return construct(t.of, args, null, pos)
        if (t !is Fn) fail(pos, "'${t.show()}' is no function")
        if (t.builder && args.size == t.params.size) return V(if (args.isEmpty()) "Views.of(${v.code})" else fresh("b").let { b -> val f = hold(v); "Views.of($b -> ${f.code}.build($b, ${args.indices.joinToString(", ") { evTo(args[it].value, t.params[it]) }}))" }, VIEW)
        if (args.size != t.params.size) fail(pos, "this function takes ${t.params.size} values, not ${args.size}")
        val row = Row(); row.add { if (v.code.contains("->")) hold(v, "f") else v }
        args.forEachIndexed { i, a -> row.add { if (t.shares.getOrElse(i) { false }) share(a.value, t.params[i]) else ev(a.value, t.params[i]).let { V(convert(it, t.params[i], a.value.pos), t.params[i], calm = it.calm) } } }
        return V("${row.all[0].code}.call(${row.all.drop(1).joinToString(", ") { it.code }})", t.ret, boxed = true)
    }

    protected fun construct(t: T, args: List<Arg>, want: T?, pos: Pos): V {
        number(t, args, pos)?.let { return it }
        (t.real() as? Par)?.let { p -> val c = lookup(p, "init"); if (c.isEmpty() || c.any { it.member.owner?.library == true }) fail(pos, "'${t.show()}()' of a generic type is not supported"); return call(c, args, want, pos, V(classOf(p, pos), Meta(p), calm = true), "init", of = p) }
        (t.real() as? Opt)?.let { o -> if (args.isEmpty()) return V("null", o, boxed = true, calm = true); if (args.size == 1 && (args[0].label == null)) { val v = ev(args[0].value, o.of); if (v.type.real() is Opt) return v; return V(convert(v, o.also { fits(v.type, o.of) }, pos), o, boxed = true) } }
        val n = t.real() as? Nom ?: fail(pos, "'${t.show()}' cannot be made here")
        val c = lookup(n, "init").filter { it.member.owner === n.decl }.ifEmpty { lookup(n, "init") }
        if (c.isEmpty()) fail(pos, "'${n.show()}' has no init")
        // Int("5") and the like of a String through its letters
        return call(c, args, want, pos, null, "init", of = n)
    }

    /** Every kind of number can be made from every other one. */
    private fun number(t: T, args: List<Arg>, pos: Pos): V? {
        val how = args.singleOrNull()?.label
        if (args.size != 1 || !t.number() || how !in setOf(null, "truncatingIfNeeded", "exactly", "clamping", "bitPattern")) return null
        val v = trial { ev(args[0].value, if (literal(args[0].value)) t else null).type } ?: return null
        val from = v.real(); val any = from is Par && conforms(from, "BinaryInteger")
        if (!from.number() && !any) return null
        val x = ev(args[0].value, if (literal(args[0].value)) t else null); val kind = t.kind(); val c = x.code
        if (x.type == t.real() && how != "exactly") return x
        if (how == "bitPattern") { if (from.isA("Double")) return V("Double.doubleToRawLongBits($c)", t); if (t.isA("Double")) return V("Double.longBitsToDouble($c)", t) }
        val long = if (any) "Numbers.any($c)" else if (from.isA("Double") || from.isA("Float")) (if (how == "exactly") "Numbers.exact($c)" else "Numbers.whole($c)") else if (from.isA("Int32")) "(long) $c" else c
        if (kind == null) {
            val d = if (from.unsigned64()) "Numbers.unsigned($c)" else if (any) long else c
            return if (how == "exactly") V("(${jt(t, true)}) (${jt(t)}) $d", Opt(t), boxed = true) else V("(${jt(t)}) $d", t)
        }
        if (how == "exactly") return V(if (kind == "Int32") "Numbers.exactly32($long)" else "Numbers.exactly(\"$kind\", $long, ${from.unsigned64()})", Opt(t), boxed = true)
        if (how == "clamping") return V((if (kind == "Int32") "(int) " else "") + "Numbers.clamp(\"$kind\", $long, ${from.unsigned64()})", t)
        val cut = how != null; val w = KINDS[kind]!!
        return V(when {
            kind == "Int32" -> if (cut) "(int) ($long)" else "Math.toIntExact($long)"
            w.isNotEmpty() -> "Numbers.${if (cut) "w" else ""}$w($long)"
            cut -> long
            t.unsigned64() != from.unsigned64() -> "Numbers.positive($long)"
            else -> long
        }, t)
    }

    /** Which argument belongs to which parameter; null when they do not fit together. */
    protected fun match(m: Member, args: List<Arg>): List<List<Int>>? {
        val out = m.params.map { ArrayList<Int>() }
        var a = 0
        for ((i, p) in m.params.withIndex()) {
            if (p.many) { if (a < args.size && args[a].label == p.label && !args[a].trailing) { do { out[i] += a++ } while (a < args.size && args[a].label == null && !args[a].trailing) }; continue }
            val x = args.getOrNull(a)
            val fn = p.type.real().let { it is Fn || (it is Opt && it.of.real() is Fn) || it is Hole }
            if (x != null && ((!x.trailing && x.label == p.label) || (x.trailing && fn && (x.label == null || x.label == p.label || x.label == p.name)))) { out[i] += a++; continue }
            if (p.default == null) return null
        }
        return if (a == args.size) out else null
    }

    private fun labelled(c: List<Found>, args: List<Arg>) = c.filter { f -> match(f.member, args)?.let { l -> l.withIndex().all { (i, x) -> x.all { n -> (args[n].value as? FuncE)?.let { g -> f.member.params[i].type.with(f.with).real().let { t -> val w = if (t is Opt) t.of.real() else t; w is Par || w is Hole || w.isA("Any") || (w is Fn && mayFit(g, w)) } } ?: true } } } ?: false }

    protected fun call(c: List<Found>, args: List<Arg>, want: T?, pos: Pos, base: V?, name: String, of: T? = null, again: Boolean = false, through: String? = null): V =
        if (args.any { it.value is InoutE }) changed { callNow(c, args, want, pos, base, name, of, again, through) } else callNow(c, args, want, pos, base, name, of, again, through)

    private fun dressed(f: Found, args: List<Arg>): List<Arg> {
        val m = f.member; if (m.params.none { it.auto }) return args
        val k = match(m, args) ?: return args; var new = false
        val l = args.mapIndexed { i, a -> if (m.params[k.indexOfFirst { i in it }].auto && (a.value as? FuncE)?.auto != true) { new = true; Arg(a.label, FuncE(a.value.pos, null, null, listOf(ExprS(a.value.pos, a.value)), emptyList(), true)) } else a }
        return if (new) l else args
    }

    /** The kind of the literals in this call is settled. */
    private var whole = false

    private fun callNow(c: List<Found>, given0: List<Arg>, want: T?, pos: Pos, base: V?, name: String, of: T?, again: Boolean, through: String?): V {
        if (c.any { f -> f.member.params.any { it.auto } }) {
            // each of them wants its arguments dressed in its own way
            val l = labelled(c, given0)
            if (l.isNotEmpty()) { val f = l.firstOrNull { x -> l.size == 1 || trial { callNow(listOf(x), dressed(x, given0), want, pos, base, name, of, again, through) } != null } ?: l[0]; if (dressed(f, given0) !== given0) return callNow(listOf(f), dressed(f, given0), want, pos, base, name, of, again, through) }
        }
        // reduce(0) { $0 + $1.seconds }: a whole number is a Double where only that fits
        if (!whole && given0.any { it.value is FuncE } && given0.any { it.value is IntE } && labelled(c, given0).singleOrNull()?.member?.let { m -> match(m, given0)?.withIndex()?.any { (i, l) -> l.any { given0[it].value is IntE } && m.params[i].type.let { it is Par || it is Nom && !it.number() } } } == true) {
            val real = given0.map { if (it.value is IntE) Arg(it.label, RealE(it.value.pos, it.value.value + ".0"), it.trailing) else it }
            fun goes(a: List<Arg>) = trial { whole = true; val v = try { callNow(c, a, want, pos, base, name, of, again, through) } finally { whole = false }; if (want != null && fits(v.type, want) < 0) throw SwiftProblem(pos, ""); v } != null
            val a = if (!goes(given0) && goes(real)) real else given0
            whole = true; return callNow(c, a, want, pos, base, name, of, again, through)
        }
        whole = false
        val args = given0
        val fit = labelled(c, args)
        if (fit.isEmpty()) {
            if (c.size == 1) {
                val g = c[0].member; val k = match(g, args)
                if (k != null) args.firstOrNull { it.value is FuncE }?.let { fail(it.value.pos, "this closure does not fit '${g.name}'") }
                fail(pos, "'${title(name, of)}' is called with ${sign(g.params.map { it.label })}, not ${sign(args.map { it.label })}")
            }
            fail(pos, "no '${title(name, of)}' fits ${sign(args.map { it.label })}")
        }
        val best = if (fit.size == 1) fit[0] else {
            var top: Found? = null; var least = Int.MAX_VALUE; var why: SwiftProblem? = null
            for (f in fit) {
                val n = trial {
                    val s = sub(f, of); var n = if (f.member.generics.isEmpty()) 0 else 1
                    val k = match(f.member, args)!!
                    // min(1, x): the 1 is what x is
                    for ((i, x) in k.withIndex().flatMap { (i, l) -> l.map { i to it } }.sortedBy { (_, x) -> literal(args[x].value) }) {
                        val a = args[x].value; val p = f.member.params[i].type.with(s)
                        if ((a is InoutE) != f.member.params[i].shared) throw SwiftProblem(pos, "")
                        if (a is InoutE) { val v = trial { ev(a.of) }; if (v != null && fits(v.type, p) < 0) throw SwiftProblem(pos, ""); continue }
                        if (a is FuncE) continue
                        val v = try { ev(a, p) } catch (z: SwiftProblem) { why = z; throw z }
                        val d = fits(v.type, p); if (d < 0) throw SwiftProblem(pos, "")
                        n += d * 2
                    }
                    n += k.indices.count { k[it].isEmpty() }.let { if (it > 0) 1 else 0 }
                    if (!holds(f.member, s)) throw SwiftProblem(pos, "")
                    if (want != null) { val d = fits(resultType(f.member, s, of), want); if (d < 0) n += 20 else n += d }
                    n
                } ?: continue
                if (n < least) { least = n; top = f }
            }
            top ?: why?.takeIf { it.reason.isNotEmpty() }?.let { throw it } ?: fail(pos, "no '${title(name, of)}' fits what is given")
        }
        val s = sub(best, of); val m = best.member
        val back = resultType(m, s, of)
        if (want != null && back.open && back.real() !is Hole && !(want.real() is Opt && back.real() !is Opt && (want.real() as Opt).of.real() is Hole)) { val n = note(); if (fits(back, want) < 0) undo(n) }
        else if (want != null && back.real() is Hole && want.real().let { it !is Hole && it !is Opt && !it.isA("Any") } && !want.open) { /* bound after the arguments, which know better */ }
        val k = match(m, args)!!
        val given = arrayOfNulls<V>(args.size); val row = Row()
        val order = args.indices.sortedBy { i -> val v = args[i].value; if (v is FuncE || v is PathE || (v is NameE && !v.name[0].isLetter())) 2 else if (literal(v)) 1 else 0 }
        val param = IntArray(args.size); k.forEachIndexed { i, l -> l.forEach { param[it] = i } }
        fun give(x: Int): V {
            val p = m.params[param[x]]; val t = p.type.with(s); val a = args[x].value
            if (p.shared) return share(a, t)
            val v = ev(a, t)
            if (t.real() is Hole && v.type.real() is Hole) fail(a.pos, "the type of this is not known here")
            if (fits(v.type, t) < 0) fail(a.pos, "'${v.type.show()}' cannot be given as '${t.show()}'")
            return V(convert(v, t, a.pos, mutable = m.owner?.library == true), t, calm = v.calm)
        }
        // literals learn their type from the others, closures theirs from both
        val straight = order == args.indices.toList() || order.none { literal(args[it].value) && m.params[param[it]].type.with(s).real() is Hole }
        val turn = if (straight) args.indices.filter { args[it].value.let { v -> v !is FuncE && v !is PathE && !(v is NameE && !v.name[0].isLetter()) } } else order.filter { args[it].value.let { v -> v !is FuncE && v !is PathE && !(v is NameE && !v.name[0].isLetter()) } }
        val slot = IntArray(args.size)
        for (x in turn) { slot[x] = row.all.size; row.add { give(x) } }
        // what the arguments say about C says something about C.Item, too: closures may need it
        for (g in m.generics) for (b in g.bounds) if (s[g]!!.real() !is Hole) { val y = b.with(s); if (y.open) fits(s[g]!!, y) }
        for (x in args.indices) if (x !in turn) { slot[x] = row.all.size; row.add { val v = give(x); V(v.code, v.type, calm = true) } }
        for (x in args.indices) given[x] = row.all[slot[x]]
        if (!holds(m, s)) { val (p, q) = m.needs.first { !holds(Member(m.name, m.owner, pos).also { n -> n.needs = listOf(it) }, s) }; fail(pos, "'$name' needs '${p.with(s).show()}' to be '${q.show()}'") }
        for (g in m.generics) for (b in g.bounds) if (s[g]!!.real() !is Hole && fits(s[g]!!, b.with(s)) < 0) fail(pos, "'${s[g]!!.show()}' is no '${b.show()}'")
        val codes = m.params.mapIndexed { i, p ->
            val l = k[i]; val t = p.type.with(s)
            when {
                p.many -> "SwiftArray.<${jt(t, true)}>of(${l.joinToString(", ") { given[it]!!.code }})"
                l.isEmpty() -> default(m, p, t)
                // Object... of Java does not know what a lambda is meant to be
                c.size > 1 && given[l[0]]!!.code == "null" && m.code == null -> "(${jt(t)}) null"
                given[l[0]]!!.code.contains("->") && m.code?.startsWith("Node.") == true -> "(${jt(t)}) ${given[l[0]]!!.code}"
                else -> given[l[0]]!!.code
            }
        }
        if (want != null && back.open) { val n = note(); if (fits(back, want) < 0) undo(n) }
        return emit(best, s, codes, base, of, again, through)
    }

    private fun title(name: String, of: T?) = if (name == "init" && of != null) of.show() else name
    private fun sign(l: List<String?>) = l.joinToString("", "(", ")") { (it ?: "_") + ":" }

    /** What a parameter is when nobody gives it; read where the function stands, not where it is called. */
    private fun default(m: Member, p: ParamInfo, t: T): String {
        val a = at; val l = locals; val s = me; val b = building
        at = Place(m.owner?.takeIf { it !== globals && it !== libraryGlobals }, emptyMap()); locals = listOf(HashMap()); me = null; building = false
        try { return evTo(p.default!!, t) } finally { at = a; locals = l; me = s; building = b }
    }

    private fun callWith(c: List<Found>, v: List<V>, pos: Pos, name: String): V {
        // the values are there already: they stand in as names
        val f = c.minByOrNull { f -> trial { val s = sub(f, null); v.indices.sumOf { fits(v[it].type, f.member.params[it].type.with(s)).let { n -> if (n < 0) 99 else n } } } ?: 99 }!!
        val s = sub(f, null)
        val codes = v.mapIndexed { i, x -> val t = f.member.params[i].type.with(s); if (fits(x.type, t) < 0) fail(pos, "'${x.type.show()}' cannot be given to '$name'"); convert(x, t, pos, false) }
        return emit(f, s, codes, null, null)
    }

    protected fun emit(f: Found, s: Map<Par, T>, given: List<String>, on: V?, of: T?, again: Boolean = false, through: String? = null): V {
        val m = f.member; val o = m.owner;
        if (dynamic(on) && (m.fixed || m.name == "init") && through == null) return onType(f, on!!, s, given, of ?: (on.type.real() as Meta).of)
        val base = on?.let { recv(it, m) }
        val args = if (m.code != null) given else kinds(m).map { g -> classOf(s[g] ?: Hole(), m.pos) } + given
         val t = resultType(m, s, of)
        val list = args.joinToString(", ")
        val box = m.generics.isNotEmpty() || t.real() is Opt || (o != null && o.generics.isNotEmpty() && m.type0() is Par)
        if (through != null) return V(if (m.generics.isEmpty() || t.void()) "$through.value.call($list)" else "Rt.<${jt(t, true)}>cast($through.value.call($list))", t, boxed = true)
        m.code?.let { c -> return V(fillIn(c, base?.code, args), t, boxed = box || c.contains(".get(")) }
        if (m.name == "init") {
            val n = maker(m)
            if (m.outside) return V("${m.holder}.${maker(m)}($list)", t, boxed = box)
            // a class of Android has been made already when its fields are
            if (again && base!!.code == "super" && o?.library == true && list.isEmpty()) return V("", VOID)
            if (again) return V("${if (base!!.code == "super") "super" else base.code}.${m.java}($list)", if (m.failable) BOOL else VOID)
            val w = o!!; val ty = (of ?: w.self).with(s)
            val g = (ty.real() as Nom).args
            return V("${(ty.real() as Nom).decl.javaPath}.${if (g.isEmpty() || g.any { it.real() is Hole }) "" else g.joinToString(", ", "<", ">") { jt(it, true) }}$n($list)", t)
        }
        if (m.enumCase) return V("${o!!.javaPath}.${(of?.real() as? Nom)?.args?.takeIf { a -> a.isNotEmpty() && a.none { it.real() is Hole } }?.joinToString(", ", "<", ">") { jt(it, true) } ?: ""}${m.java}($list)", t)
        if (m.fixed || o === globals) return V("${if (m.outside) m.holder else if (o === globals) main else o!!.javaPath}.${if (o === globals || o!!.generics.isEmpty()) said(m, s) else ""}${m.java}($list)", t, boxed = box)
        val b = base ?: throw SwiftProblem(m.pos, "'${m.name}' belongs to a value of '${o?.name}'")
        if (spreads(m)) return V(known(m, "${o!!.javaPath}.${m.java}\$d(${(listOf(b.code) + args).joinToString(", ")})", t), t, boxed = true)
        if (m.outside || (m.changes && b.type.solid())) return V("${m.holder.ifEmpty { o!!.javaPath }}.${m.java}(${(listOf(selfArg(b, m)) + args).joinToString(", ")})".let { known(m, it, t) }, t, boxed = box || o?.kind == "protocol")
        o?.helper?.let { return V("$it.${m.java}(${(listOf(b.code) + args).joinToString(", ")})", t, boxed = box) }
        return V(known(m, "${b.code}.${said(m, s)}${m.java}($list)", t), t, boxed = box || m.boxes || o?.kind == "protocol")
    }

    private fun Member.type0(): T = type.real()
    /** Of `T.self` alone Java does not learn what T is: it is told. */
    private fun said(m: Member, s: Map<Par, T>) = if (m.generics.isEmpty() || m.params.none { it.type.real() is Meta } || m.generics.any { g -> s[g].let { it == null || it.open } }) "" else m.generics.joinToString(", ", "<", ">") { jt(s[it]!!, true) }

    /** A method which changes self of its own type passes the box on. */
    private fun selfArg(b: V, m: Member) = if (m.changes && meRef != null && b.code == me?.code) meRef!! else b.code

    private fun fillIn(c: String, self: String?, args: List<String>): String = buildString {
        var i = 0
        while (i < c.length) {
            if (c[i] == '$' && i + 1 < c.length) {
                if (c.startsWith("\$self", i)) { append(self ?: "null"); i += 5; continue }
                if (c[i + 1].isDigit()) { append(args[c[i + 1] - '0']); i += 2; continue }
            }
            append(c[i++])
        }
    }

    // ---- places ----

    /** An argument for an inout parameter: a box which is emptied into its place afterwards. */
    private fun share(e: Expr, t: T): V {
        val of = (e as? InoutE)?.of ?: fail(e.pos, "an inout parameter is given with '&'")
        (of as? NameE)?.let { n -> local(n.name)?.takeIf { it.ref }?.let { fits(it.type, t); return V(it.java, t, calm = true) } }
        val s = spot(of)
        if (fits(s.type, t) != 0) fail(e.pos, "'${s.type.show()}' cannot be given as 'inout ${t.show()}'")
        val r = fresh("r")
        line("final Ref<${jt(s.type, true)}> $r = new Ref<>(${s.get});")
        post += { s.set("$r.value") }
        return V(r, t, calm = true)
    }

    protected fun spot(e: Expr): Spot { return place(e) }
    private fun place(e: Expr): Spot { return when (e) {
        is NameE -> {
            val l = local(e.name)
            when {
                l != null -> { val j = if (l.ref) "${l.java}.value" else l.java; Spot(l.type, j, true) { if (!l.mutable) fail(e.pos, "'${e.name}' is a constant"); line("$j = ${bare(it)};") } }
                e.name == "self" -> Spot(me!!.type, me!!.code, true) { if (meRef != null) line("$meRef.value = $it;") else if (building || meMutable) line("${me!!.code}.assign$($it);") else fail(e.pos, "'self' cannot be changed here") }
                else -> around(e.name).let { a ->
                    if (a.isEmpty()) fail(e.pos, "'${e.name}' is not known here")
                    @Suppress("UNCHECKED_CAST") val f = (a[0] as List<Found>).firstOrNull { !it.member.function } ?: fail(e.pos, "'${e.name}' is a function")
                    part(f, a[1] as V?, null, e.pos)
                }
            }
        }
        is DotE -> {
            val s = e.base?.let(::staticType)
            if (e.base == null) fail(e.pos, "'.${e.name}' cannot be changed")
            if (s == null && e.base !is DollarE) trial { ev(e.base).type.real() }?.let { t -> if (t is Nom && lookup(t, e.name).isEmpty()) dynamicMember(t, e.name, e.pos)?.let { (_, a) -> return spot(IndexE(e.pos, e.base, listOf(a))) } }
            if (s != null) part(lookup(s, e.name).firstOrNull { it.member.fixed } ?: fail(e.pos, "'${s.show()}' has no '${e.name}'"), null, null, e.pos)
            else {
                val t = trial { ev(e.base).sure().type.real() }
                if (t is Nom && (t.decl.kind == "class" || t.isA("Binding")) || e.base is DollarE) part(find(ev(e.base).sure(), e.name, e.pos), hold(ev(e.base).sure()).let { it }, null, e.pos)
                else {
                    val b = spot(e.base).sure(); val bt = b.type.real()
                    if (bt is Tup) {
                        val i = e.name.toIntOrNull() ?: bt.labels.indexOf(e.name)
                        if (i !in bt.parts.indices) fail(e.pos, "'${bt.show()}' has no '${e.name}'")
                        Spot(bt.parts[i], "${b.get}._$i", false) { x -> b.set(make(bt.parts.indices.map { if (it == i) x else "${b.get}._$it" }, bt).code) }
                    } else part(find(V(b.get, b.type), e.name, e.pos), V(b.get, b.type, true), b, e.pos)
                }
            }
        }
        is IndexE -> if (e.args.singleOrNull()?.label == "keyPath") {
            val t = trial { ev(e.of).type.real() }; val whole = t is Nom && t.decl.kind == "class"
            val b = if (whole) { val v = hold(ev(e.of)); Spot(v.type, v.code, true) {} } else spot(e.of)
            val w = types["WritableKeyPath"]!!.let { Nom(it, listOf(b.type, Hole())) }
            val p = hold(V(evTo(e.args[0].value, w), w), "p")
            Spot(w.args[1], "${p.code}.call(${b.get})", false) { x -> val r = fresh("r"); line("final Ref<${jt(b.type, true)}> $r = new Ref<>(${if (whole || !b.type.valued()) b.get else "Rt.copy(${b.get})"});"); line("${p.code}.set($r, ${bare(x)});"); if (!whole) b.set("$r.value") }
        } else {
            val t = trial { ev(e.of).sure().type.real() }
            val b = if (t is Nom && t.decl.kind == "class") { val v = hold(ev(e.of).sure()); Spot(v.type, v.code, true) {} } else spot(e.of).sure()
            val c = lookup(b.type, "subscript").filter { it.member.settable }
            if (c.isEmpty()) fail(e.pos, "'${b.type.show()}' has no subscript which can be changed")
            // the indexes are worked out once
            val f = labelled(c, e.args).firstOrNull { x -> trial { val w = x.with; e.args.indices.all { fits(ev(e.args[it].value, x.member.params[it].type.with(w)).type, x.member.params[it].type.with(w)) >= 0 } } == true } ?: fail(e.pos, "no subscript fits")
            val idx = e.args.mapIndexed { i, a -> val p = f.member.params[i].type.with(f.with); hold(ev(a.value, p).let { V(convert(it, p, a.value.pos), p, calm = it.calm) }, "i") }
            val m = f.member; val ty = m.type.with(f.with); val codes = idx.map { it.code }
            val own = if (b.direct) b.get else { val x = fresh("t"); line("final ${jt(b.type)} $x = Rt.copy(${b.get});"); post += { b.set(x) }; x }
            Spot(ty, m.code?.let { fillIn(it, own, codes) } ?: "$own.${m.java}(${codes.joinToString(", ")})", false) { x -> line((m.setCode?.replace("\$value", bare(x))?.let { fillIn(it, own, codes) } ?: "$own.set${m.java.cap()}(${(codes + bare(x)).joinToString(", ")})") + ";") }
        }
        is ForceE -> { val s = spot(e.of); val o = s.type.real() as? Opt ?: fail(e.pos, "'!' follows an optional"); Spot(o.of, "Rt.force(${s.get})", s.direct, s.set) }
        is ChainE -> {
            val s = spot(e.of); val o = s.type.real() as? Opt ?: fail(e.pos, "'?' follows an optional")
            val x = fresh("t")
            line("final ${jt(s.type)} $x = ${if (s.direct) s.get else "Rt.copy(${s.get})"};"); line("if ($x != null) {"); chain = chain!! + 1
            if (!s.direct && o.of.valued()) post += { s.set(x) }
            Spot(o.of, x, true, s.set)
        }
        is DollarE -> { val v = ev(e); if (!v.code.endsWith(".value")) fail(e.pos, "'$${e.name}' is a constant"); Spot(v.type, v.code, true) { line("${v.code} = ${bare(it)};") } }
        is TupE -> if (e.items.size == 1) spot(e.items[0].value) else fail(e.pos, "this cannot be changed")
        else -> { val v = ev(e); if (v.type.real().let { it is Nom && it.decl.kind == "class" }) Spot(v.type, hold(v).code, true) { fail(e.pos, "this cannot be changed") } else fail(e.pos, "this cannot be changed") }
    } }

    private fun find(v: V, name: String, pos: Pos) = lookup(v.type, name).firstOrNull { !it.member.function } ?: fail(pos, "'${v.type.show()}' has no '$name'")

    private fun part(f: Found, base: V?, of: Spot?, pos: Pos): Spot {
        val m = f.member; val t = m.type.with(f.with)
        val mine = base != null && base.code == me?.code
        val plain = !m.computed && m.wrapper == null && !m.observed && !m.requirement
        // in an init the values go to their fields, nobody watches yet
        if (mine && building && !m.computed && m.owner === at.type) {
            if (m.wrapper == null) return Spot(t, "${base!!.code}.${m.java}$", true) { line("${base.code}.${m.java}$ = ${bare(it)};") }
            return Spot(t, "${base!!.code}.${getter(m)}()", false) { line("${base.code}.${m.java}$ = ${if (m.wrapper == "Binding") it else "State.of(${bare(it)})"};") }
        }
        var b = base; var write: () -> Unit = {}
        if (of != null && !of.direct) { val x = fresh("t"); line("final ${jt(of.type)} $x = Rt.copy(${of.get});"); b = V(x, of.type, calm = true); if (!m.computed || m.settable) post += { of.set(x) } }
        val v = read(f, b, null, pos)
        return Spot(t, v.code, plain) { x ->
            if (!m.settable) fail(pos, "'${m.name}' is a constant or has no setter")
            val code = bare(x)
            m.setCode?.let { c -> line(c.replace("\$value", code).replace("\$self", b?.code ?: "") + ";") }
                ?: if (m.outside) line("${m.holder}.${setter(m)}(${if (m.fixed) "" else (if (meRef != null && mine) meRef!! else b!!.code) + ", "}$code);")
                else line("${if (m.fixed) m.owner!!.javaPath else b!!.code}.${setter(m)}($code);")
            write()
        }
    }

    protected fun assign(e: SetE) {
        if (e.to is NameE && e.to.name == "_") { val v = ev(e.value); if (v.code.isNotEmpty()) line(if (v.type.void()) "${v.code};" else statement(v.code)); return }
        if (e.to is TupE && e.to.items.size > 1) {
            // (a, b) = (b, a): all values are read before the first one is written
            changed { val parts = e.to.items.map { spot(it.value) }
            val values = if (e.value is TupE && e.value.items.size == parts.size) e.value.items.mapIndexed { i, a -> hold(V(evTo(a.value, parts[i].type), parts[i].type)).code } else { val v = hold(ev(e.value)); val t = v.type.real() as? Tup ?: fail(e.pos, "a tuple is expected here"); t.parts.indices.map { "${v.code}._$it" } }
            parts.forEachIndexed { i, s -> s.set(values[i]) }; V("", VOID) }
            return
        }
        // _count = State(initialValue: 1)
        ((e.to as? NameE)?.name ?: (e.to as? DotE)?.takeIf { (it.base as? NameE)?.name == "self" }?.name)?.takeIf { building && it.startsWith("_") && it.length > 1 && local(it) == null }?.let { n ->
            at.type?.members?.get(n.drop(1))?.firstOrNull { it.wrapper != null }?.let { m -> line("${me!!.code}.${m.java}$ = ${evTo(e.value, wrapperType(m))};"); return }
        }
        changed {
            if (e.op.isNotEmpty()) {
                val s = spot(e.to)
                val c = userOperators(e.op + "=", s.type, s.type).ifEmpty { trial { ev(e.value).type }?.let { userOperators(e.op + "=", s.type, it) } ?: emptyList() }
                if (c.isNotEmpty() && c[0].member.params[0].shared) { val r = fresh("r"); line("final Ref<${jt(s.type, true)}> $r = new Ref<>(${s.get});"); val x = c[0].member; line("${emit(c[0], sub(c[0], null), listOf(r, evTo(e.value, x.params[1].type)), null, null).code};"); s.set("$r.value"); return@changed V("", VOID) }
                val st = s.type.real()
                if (e.op == "+" && st.isA("Array")) {
                    val v = outside { evTo(e.value, seq((st as Nom).args[0])) }
                    if (s.direct) line("${s.get}.appendContentsOf($v);") else s.set("${s.get}.plus($v)")
                    return@changed V("", VOID)
                }
                val b = outside { ev(e.value, s.type) }
                val v = binary(e.op, V(s.get, s.type), b, e.pos)
                s.set(convert(v, s.type, e.pos))
            } else {
                val s = spot(e.to)
                s.set(outside { evTo(e.value, s.type) })
            }
            V("", VOID)
        }
    }

    private fun index(e: IndexE): V {
        val b = ev(e.of).sure(); val t = b.type.real()
        if (e.args.singleOrNull()?.label == "keyPath") {
            val r = Hole(); val p = ev(e.args[0].value, Fn(listOf(b.type), r)); val q = p.type.real()
            val to = if (q is Nom && q.isA("WritableKeyPath")) q.args[1] else (q as? Fn)?.ret ?: fail(e.pos, "a key path is expected here")
            val h = if (p.code.contains("->")) { val n = fresh("p"); line("final ${jt(Fn(listOf(b.type), to))} $n = ${p.code};"); n } else p.code
            return V("$h.call(${b.code})", to, true, b.shifting, true)
        }
        if (t is Opt) fail(e.pos, "'${t.show()}' may be nil: unwrap it before '['")
        var on = b
        var c = lookup(t, "subscript")
        if (t is Meta) c = lookup(t.of, "subscript").filter { it.member.fixed }
        if (c.isEmpty()) fail(e.pos, "'${t.show()}' has no subscript")
        val row = Row(); row.add { on }
        val v = run {
            val from = lines.size
            val r = call(c, e.args, null, e.pos, on, "subscript")
            if (lines.size > from && !on.calm) { while (lines.size > from) lines.removeAt(lines.size - 1); on = hold(on); call(c, e.args, null, e.pos, on, "subscript") } else r
        }
        return V(v.code, v.type, true, b.shifting, true)
    }
}

/** Visits every expression of a closure without going into the closures in it. */
class Reader(private val f: (Expr) -> Unit) {
    fun all(l: List<Stmt>) = l.forEach(::stmt)
    private fun conds(l: List<Cond>) = l.forEach { when (it) { is TestC -> expr(it.test); is BindC -> { expr(it.value); pat(it.pat) } } }
    private fun pat(p: Pat) { when (p) { is ExprP -> expr(p.value); is TupP -> p.parts.forEach(::pat); is CaseP -> p.parts?.forEach { pat(it.second) }; is SomeP -> pat(p.of); is AsP -> pat(p.of); else -> {} } }
    fun stmt(s: Stmt) {
        when (s) {
            is ExprS -> expr(s.value)
            is DeclS -> (s.decl as? VarD)?.init?.let(::expr)
            is IfS -> { conds(s.tests); all(s.yes); s.no?.let(::all) }
            is GuardS -> { conds(s.tests); all(s.no) }
            is WhileS -> { conds(s.tests); all(s.body) }
            is RepeatS -> { all(s.body); expr(s.test) }
            is ForS -> { expr(s.seq); s.where?.let(::expr); all(s.body) }
            is SwitchS -> { expr(s.on); s.cases.forEach { c -> c.pats.forEach { pat(it.first); it.second?.let(::expr) }; all(c.body) } }
            is ReturnS -> s.value?.let(::expr)
            is ThrowS -> expr(s.value)
            is DoS -> { all(s.body); s.catches.forEach { all(it.body) } }
            is DeferS -> all(s.body)
            is JumpS -> {}
        }
    }
    fun expr(e: Expr) {
        f(e)
        when (e) {
            is TextE -> e.parts.forEach { p -> if (p is List<*>) p.forEach { expr((it as Arg).value) } }
            is DotE -> e.base?.let(::expr)
            is CallE -> { expr(e.of); e.args.forEach { expr(it.value) } }
            is IndexE -> { expr(e.of); e.args.forEach { expr(it.value) } }
            is ChainE -> expr(e.of); is ForceE -> expr(e.of); is PrefixE -> expr(e.of); is TryE -> expr(e.of); is InoutE -> expr(e.of); is CastE -> expr(e.of)
            is InfixE -> { expr(e.a); expr(e.b) }
            is SetE -> { expr(e.to); expr(e.value) }
            is PickE -> { expr(e.test); expr(e.yes); expr(e.no) }
            is ListE -> e.items.forEach(::expr)
            is MapE -> e.items.forEach { expr(it.first); expr(it.second) }
            is TupE -> e.items.forEach { expr(it.value) }
            is IfE -> stmt(e.stmt)
            else -> {}
        }
    }
}
