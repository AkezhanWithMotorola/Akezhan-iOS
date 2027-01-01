package swift2java

/**
 * Finds the local variables which a closure or a function inside a function uses, and those which are changed: a lambda of
 * Java takes only variables which stay the same, so one that is both goes into a box.
 */
class Walk {
    private class Seen(val info: VarInfo, val deep: Int)
    private var names: Array<HashMap<String, Seen>> = arrayOf(HashMap())
    private var deep = 0

    private fun find(n: String): Seen? { for (i in names.indices.reversed()) names[i][n]?.let { return it }; return null }
    private fun add(n: String, info: VarInfo) { names.last()[n] = Seen(info, deep) }
    private fun <R> scope(f: () -> R): R { val s = names; names = names + HashMap(); try { return f() } finally { names = s } }

    fun body(params: List<Param>, body: List<Stmt>) = scope { params.forEach { add(it.name, it.info) }; body.forEach(::stmt) }

    private fun use(n: String) { val s = find(n) ?: return; if (s.deep < deep) s.info.held = true }
    private fun change(n: String) { find(n)?.info?.changed = true }

    private fun block(all: List<Stmt>?) { if (all != null) scope { all.forEach(::stmt) } }

    private fun pat(p: Pat) {
        when (p) {
            is VarP -> add(p.name, VarInfo().also { p.info = it })
            is TupP -> p.parts.forEach(::pat)
            is CaseP -> p.parts?.forEach { pat(it.second) }
            is SomeP -> pat(p.of)
            is AsP -> pat(p.of)
            is ExprP -> expr(p.value)
            is AnyP, is IsP -> {}
        }
    }

    private fun conds(all: List<Cond>) = all.forEach { when (it) { is TestC -> expr(it.test); is BindC -> { expr(it.value); pat(it.pat) } } }

    fun stmt(s: Stmt) {
        when (s) {
            is ExprS -> expr(s.value)
            is DeclS -> decl(s.decl)
            is IfS -> { scope { conds(s.tests); block(s.yes) }; block(s.no) }
            is GuardS -> { conds(s.tests); block(s.no) }
            is WhileS -> scope { conds(s.tests); block(s.body) }
            is RepeatS -> scope { s.body.forEach(::stmt); expr(s.test) }
            is ForS -> { expr(s.seq); scope { pat(s.pat); s.where?.let(::expr); block(s.body) } }
            is SwitchS -> { expr(s.on); s.cases.forEach(::case) }
            is ReturnS -> s.value?.let(::expr)
            is ThrowS -> expr(s.value)
            is JumpS -> {}
            is DoS -> { block(s.body); s.catches.forEach { scope { add("error", VarInfo()); case(it) } } }
            is DeferS -> block(s.body)
        }
    }

    private fun case(c: Case) = scope { c.pats.forEach { (p, w) -> pat(p); w?.let(::expr) }; block(c.body) }

    private fun decl(d: Decl) {
        when (d) {
            is VarD -> {
                d.init?.let(::expr)
                if (d.get != null) { deep++; block(d.get.body); block(d.set?.body); deep-- }
                pat(d.pat)
                (d.pat as? VarP)?.info?.let { if (d.init == null && d.mutable && d.type is OptRef) it.changed = it.changed }
                for (a in listOf(d.willSet, d.didSet)) block(a?.body)
            }
            is ManyD -> d.all.forEach(::decl)
            is FuncD -> { add(d.name, VarInfo()); deep++; body(d.params, d.body ?: emptyList()); deep-- }
            is TypeD, is AliasD, is CaseD, is IndexD -> {}
        }
    }

    fun expr(e: Expr) {
        when (e) {
            is NameE -> use(e.name)
            is TextE -> e.parts.forEach { p -> if (p is List<*>) p.forEach { expr((it as Arg).value) } }
            is DotE -> e.base?.let(::expr)
            is CallE -> {
                ((e.of as? DotE)?.base as? NameE)?.let { change(it.name) }
                expr(e.of); e.args.forEach { expr(it.value) }
            }
            is IndexE -> { expr(e.of); e.args.forEach { expr(it.value) } }
            is ChainE -> expr(e.of)
            is ForceE -> expr(e.of)
            is PrefixE -> expr(e.of)
            is InfixE -> { expr(e.a); expr(e.b) }
            is SetE -> { root(e.to)?.let(::change); expr(e.to); expr(e.value) }
            is PickE -> { expr(e.test); expr(e.yes); expr(e.no) }
            is CastE -> expr(e.of)
            is ListE -> e.items.forEach(::expr)
            is MapE -> e.items.forEach { expr(it.first); expr(it.second) }
            is TupE -> e.items.forEach { expr(it.value) }
            is FuncE -> {
                e.holds.forEach { it.second?.let(::expr) }
                deep++
                scope { e.holds.forEach { h -> if (h.first.startsWith("weak ") || h.second != null) h.first.removePrefix("weak ").let { if (it != "self") add(it, VarInfo()) } }; body(e.params ?: emptyList(), e.body) }
                e.holds.forEach { use(it.first.removePrefix("weak ")) }
                deep--
            }
            is TryE -> expr(e.of)
            is InoutE -> { root(e.of)?.let(::change); expr(e.of) }
            is IfE -> stmt(e.stmt)
            is IntE, is RealE, is BoolE, is NilE, is DollarE, is PathE, is TypeE -> {}
        }
    }

    /** The variable which gets another value; `a.b = 1` changes `a` in its place when a struct lies there, a tuple is made anew. */
    private fun root(e: Expr): String? = when (e) { is NameE -> e.name; is TupE -> { e.items.forEach { root(it.value)?.let(::change) }; null }; is DotE -> if (e.name[0].isDigit()) e.base?.let(::root) else null; else -> null }
}
