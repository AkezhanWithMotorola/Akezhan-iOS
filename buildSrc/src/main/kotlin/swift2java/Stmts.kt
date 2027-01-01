package swift2java

/** Statements: each says whether Java can never get past it. */
abstract class Stmts(pkg: String, main: String) : Exprs(pkg, main) {
    private class Way(val name: String?, val java: String, val loop: Boolean) { var left = false; var named = false }
    private var ways: List<Way> = emptyList()
    private var picks: Pair<String, T>? = null // where `if` as an expression puts its value

    override fun body(all: List<Stmt>): Boolean = scope {
        var i = 0
        while (i < all.size) {
            val s = all[i]
            if (s is DeferS) {
                line("try {")
                val done = body(all.subList(i + 1, all.size))
                line("} finally {"); scope { body(s.body) }; line("}")
                return@scope done
            }
            if (stmt(s)) return@scope true
            i++
        }
        false
    }

    /** Runs [f] in a new method or lambda: jumps do not lead out of it. */
    protected fun <R> apart(f: () -> R): R { val w = ways; val p = picks; ways = emptyList(); picks = null; try { return f() } finally { ways = w; picks = p } }

    private fun value(e: Expr): Boolean {
        if (e is SetE) { ev(e); return false }
        val v = ev(e)
        if (v.type.never()) { line("throw ${v.code};"); return true }
        if (v.code.isNotEmpty() && v.code != "null") line(if (v.calm && !v.type.void()) "Rt.ignore(${v.code});" else statement(v.code, v.type.void()))
        return false
    }

    private fun stmt(s: Stmt): Boolean {
        when (s) {
            is ExprS -> {
                picks?.let { (n, t) -> if (s.value !is SetE) { val v = ev(s.value, t); if (v.type.never()) { line("throw ${v.code};"); return true }; if (!v.type.void()) { line("$n = ${bare(convert(v, t, s.pos))};"); return false } } }
                return value(s.value)
            }
            is DeclS -> { declare(s.decl); return false }
            is ReturnS -> return back(s)
            is ThrowS -> { val v = ev(s.value, ERROR); line("throw SwiftError.of(${v.code});"); return true }
            is JumpS -> return jump(s)
            is IfS -> { val p = picks; return branch(s.tests, { body(s.yes) }, s.no?.let { n -> { body(n) } }).also { picks = p } }
            is GuardS -> { guard(s); return false }
            is WhileS -> return loop(s)
            is RepeatS -> return again(s)
            is ForS -> { each(s); return false }
            is SwitchS -> return switch(s)
            is DoS -> return attempt(s)
            is DeferS -> error("in body")
        }
    }

    override fun choose(s: Stmt, name: String, type: T) { val p = picks; picks = name to type; try { stmt(s) } finally { picks = p } }

    private fun back(s: ReturnS): Boolean {
        val r = result ?: fail(s.pos, "'return' outside of a function")
        if (r.builder != null) fail(s.pos, "'return' does not go together with a view builder")
        if (s.value == null) { if (r.type.real() is Hole) fits(VOID, r.type); line(void()); return true }
        if (s.value is NilE && r.type.void()) { line("return null;"); return true }
        val v = ev(s.value, r.type.takeIf { !it.void() })
        if (v.type.never()) { line("throw ${v.code};"); return true }
        if (r.type.real() is Hole) fits(v.type, r.type)
        if (r.type.void()) { if (v.code.isNotEmpty()) line(statement(v.code, true)); line(void()); return true }
        line("return ${bare(convert(v, r.type, s.pos))};")
        return true
    }

    private fun void() = if (inMethod) "return;" else "return null;"

    // ---- declarations within a function ----

    protected fun keep(name: String, t: T, code: String?, mutable: Boolean, info: VarInfo?): Local {
        val j = fresh(name); val ref = info != null && info.held && info.changed && mutable
        val fixed = !mutable || info == null || !info.changed
        if (ref) line("final Ref<${jt(t, true)}> $j = new Ref<>(${code ?: if (t.real() is Opt) "null" else ""});")
        else if (code == null) line("${jt(t)} $j${if (t.real() is Opt && mutable) " = null" else ""};")
        else line("${if (fixed) "final " else ""}${jt(t)} $j = ${bare(code)};")
        return Local(j, t, ref, mutable).also { locals.last()[name] = it }
    }

    private fun declare(d: Decl) {
        when (d) {
            is ManyD -> d.all.forEach(::declare)
            is VarD -> {
                if (d.get != null) {
                    if (d.set != null) fail(d.pos, "a computed variable within a function cannot be set; use functions")
                    local(FuncD(d.pos, d.name, emptyList(), emptyList(), d.type, false, emptyList(), d.get.body, d.marks, d.mods))
                    locals.last()[d.name] = locals.last()[d.name]!!.let { Local(it.java, it.function!!.type, false, false, null, true) }; return
                }
                if (d.didSet != null || d.willSet != null) fail(d.pos, "observers of a local variable are not supported")
                val t = d.type?.let { resolve(it, at) }
                if (d.init == null) { keep(d.name, t ?: fail(d.pos, "the type of '${d.name}' is missing"), null, d.mutable || true, (d.pat as? VarP)?.info?.takeIf { d.mutable } ?: VarInfo(changed = !d.mutable, held = false)); return }
                val v = ev(d.init, t)
                val ty = (t ?: v.type).let { if (t != null && t.open) { fits(v.type, t); t } else it }
                if (ty.real().let { it is Hole || (it is Opt && it.of.real() is Hole) }) fail(d.pos, "the type of '${d.name}' is missing")
                if (ty.never()) fail(d.pos, "this never gives a value")
                if (d.pat is VarP) keep(d.name, ty, convert(v, ty, d.pos, d.mutable), d.mutable, d.pat.info)
                else apartFrom(d.pat, hold(V(convert(v, ty, d.pos), ty)))
            }
            is FuncD -> local(d)
            is AliasD -> if (d.name.isNotEmpty()) at = Place(at.type, mapOf(d.name to resolve(d.to!!, at)), at)
            is TypeD -> fail(d.pos, "a type within a function is not supported")
            else -> fail(d.pos, "this is not supported within a function")
        }
    }

    private fun apartFrom(p: Pat, v: V) {
        when (p) {
            is AnyP -> {}
            is VarP -> keep(p.name, v.type, own(v, p.mutable), p.mutable, p.info)
            is TupP -> { val t = v.type.real() as? Tup ?: fail(p.pos, "'${v.type.show()}' is no tuple"); if (t.parts.size != p.parts.size) fail(p.pos, "this tuple has ${t.parts.size} parts"); p.parts.forEachIndexed { i, x -> apartFrom(x, V("${v.code}._$i", t.parts[i], true, false, true, true)) } }
            else -> fail(p.pos, "this pattern does not fit always")
        }
    }

    /** A function in a function is a lambda in a box, so that it can call itself. */
    private fun local(d: FuncD) {
        val m = Member(d.name, null, d.pos); m.function = true
        val outer = at
        if (d.generics.isNotEmpty()) {
            // a lambda of Java has no generics: here they are what their protocol says or simply objects
            val own = d.generics.map { Par(it.name) }; own.forEach { it.erased = true }; val mine = ArrayList(own)
            at = Place(outer.type, own.associateBy { it.name }, outer)
            d.generics.forEachIndexed { i, g -> g.bounds.forEach { own[i].bounds += bound(bounded { resolve(it, at) }, own[i], mine) } }
            m.needs = wheres(d.where, mine, at); mine.forEach { it.erased = true }; m.generics = mine.filter { it.same == null }
        }
        m.params = d.params.map { ParamInfo(it.label, it.name, resolve(it.type!!, at), it.default, it.many, it.shared, false, it.marks.any { k -> k.name == "autoclosure" }) }
        m.type = d.ret?.let { resolve(it, at) } ?: VOID
        val j = fresh(d.name)
        val f = Fn(m.params.map { if (it.many) array(it.type) else it.type }, m.type, m.params.map { it.shared })
        line("final Ref<${jt(f, true)}> $j = new Ref<>(null);")
        locals.last()[d.name] = Local(j, f, false, false, m)
        scope {
            val names = d.params.mapIndexed { i, p -> fresh(p.name).also { locals.last()[p.name] = Local(it, f.params[i], p.shared, p.shared) } }
            val r = result; val i = inMethod; result = Result(m.type); inMethod = false
            val (l, done) = into { apart { body(value(d.body!!, m.type).let { b -> if (!m.type.void() && b.size == 1 && b[0] is ExprS) listOf(ReturnS(b[0].pos, (b[0] as ExprS).value)) else b }) } }
            result = r; inMethod = i
            if (!done && !m.type.void()) fail(d.pos, "'${d.name}' does not always return a value")
            line("$j.value = ${if (names.size == 1) names[0] else names.joinToString(", ", "(", ")")} -> {"); lines.addAll(l); if (!done) line("return null;"); line("};")
        }
        at = outer
    }

    // ---- patterns ----

    /** [test]: when it fits, null for always; [take]: puts the parts into variables afterwards. */
    private class Match(val test: String?, val take: (() -> Unit)?)

    private fun both(all: List<Match>): Match {
        val t = all.mapNotNull { it.test }; val k = all.mapNotNull { it.take }
        return Match(if (t.isEmpty()) null else t.joinToString(" && ") { if (it.contains("||")) "($it)" else it }, if (k.isEmpty()) null else ({ k.forEach { it() } }))
    }

    private fun match(p: Pat, v: V): Match = when (p) {
        is AnyP -> Match(null, null)
        is VarP -> Match(null) { keep(p.name, v.type, own(v, p.mutable), p.mutable, p.info) }
        is TupP -> { val t = v.type.real() as? Tup ?: fail(p.pos, "'${v.type.show()}' is no tuple"); if (t.parts.size != p.parts.size) fail(p.pos, "this tuple has ${t.parts.size} parts"); both(p.parts.mapIndexed { i, x -> match(x, V("${v.code}._$i", t.parts[i], true, false, true, true)) }) }
        is SomeP -> some(p.of, v, p.pos)
        is IsP -> { val t = resolve(p.type, at); Match("${asked(v.code, t, false)} != null", null) }
        is AsP -> {
            val t = resolve(p.type, at); val m = match(p.of, V(castBack(asked(v.code, t, true), t), t, true, false, true, true))
            val c = "${asked(v.code, t, false)} != null"
            Match(if (m.test == null) c else "$c && ${m.test}", m.take)
        }
        is CaseP -> case(p, v)
        is ExprP -> {
            if (p.value is NilE) Match("${v.code} == null", null)
            else {
                val t = v.type.real(); val of = if (t is Opt) t.of.real() else t
                val r = trial { ev(p.value, of).type.real() }
                val x: V = if (r is Nom && r.decl.library && r.decl.name in setOf("Range", "ClosedRange", "PartialRange")) ev(p.value, lib2(r.decl.name, of)) else ev(p.value, of)
                val inner = V(v.code, of, true, false, true, true)
                val c = if (x.type.real().let { it is Nom && it.decl.library && it.decl.name in setOf("Range", "ClosedRange", "PartialRange") }) "${x.code}.has(${v.code})"
                else { val o = userOperators("~=", x.type, of); if (o.isNotEmpty()) binary("~=", x, inner, p.pos).code else binary("==", v, x, p.pos).code }
                Match(if (t is Opt && !c.startsWith("Rt.eq")) "${v.code} != null && $c" else bare(c), null)
            }
        }
    }

    private fun some(p: Pat, v: V, pos: Pos): Match {
        val o = v.type.real() as? Opt ?: fail(pos, "'${v.type.show()}' is no optional")
        val m = match(p, V(v.code, o.of, true, false, true, true))
        return Match("${v.code} != null" + (m.test?.let { " && $it" } ?: ""), m.take)
    }

    private fun case(p: CaseP, v: V): Match {
        var t = v.type.real()
        if (p.type != null) { val w = resolve(p.type, at); if (fits(t.let { if (it is Opt) it.of else it }, w) < 0 || t.let { it is Nom && it.decl.kind == "protocol" }) { val m = case(CaseP(p.pos, null, p.name, p.parts), V(castBack(asked(v.code, w, true), w), w, true, false, true, true)); return Match("${asked(v.code, w, false)} != null" + (m.test?.let { " && $it" } ?: ""), m.take) } }
        var guard = ""
        if (t is Opt) {
            if (p.name == "none") return Match("${v.code} == null", null)
            if (p.name == "some") return some(p.parts?.single()?.second ?: AnyP(p.pos), v, p.pos)
            guard = "${v.code} != null && "; t = t.of.real()
        }
        val e = t as? Nom ?: fail(p.pos, "'${t.show()}' has no case '${p.name}'")
        val f = lookup(e, p.name).firstOrNull { it.member.fixed } ?: fail(p.pos, "'${e.show()}' has no case '${p.name}'")
        val m = f.member
        if (!m.enumCase) return Match(guard + bare(binary("==", V(v.code, e, true, false, true, true), ev(DotE(p.pos, null, p.name), e), p.pos).code), null)
        val n = m.owner!!.members.values.flatten().filter { it.enumCase }.indexOf(m)
        val c = "$guard${v.code}.tag == $n"
        if (p.parts == null || m.params.isEmpty()) return Match(c, null)
        val x = "((${m.owner.javaPath}.${caseClass(m)}${if (e.args.isEmpty()) "" else e.args.joinToString(", ", "<", ">") { jt(it, true) }}) ${v.code})"
        val parts = p.parts.let { q -> if (q.size == 1 && m.params.size > 1) (q[0].second as? TupP)?.parts?.map { null to it } ?: if (q[0].second is VarP || q[0].second is AnyP) { if (q[0].second is AnyP) return Match(c, null); fail(p.pos, "'${p.name}' has ${m.params.size} parts") } else q else q }
        if (parts.size != m.params.size) fail(p.pos, "'${p.name}' has ${m.params.size} parts")
        val all = both(parts.mapIndexed { i, (_, q) -> match(q, V("$x.v$i", m.params[i].type.with(f.with), true, false, m.params[i].type.with(f.with).real() is Opt || m.params[i].type.real() is Par, true)) })
        return Match(c + (all.test?.let { " && $it" } ?: ""), all.take)
    }

    protected fun caseClass(m: Member) = m.name.cap() + "Case"

    // ---- conditions ----

    private class Test(val pre: List<String>, val code: String?, val take: (() -> Unit)?)

    private fun test(c: Cond): Test = when (c) {
        is TestC -> { val (l, t) = into { test(c.test) }; Test(l, t.takeIf { it != "true" }, null) }
        is BindC -> {
            var m: Match? = null
            val (l, _) = into {
                val v = ev(c.value)
                if (c.optional) {
                    if (v.type.real() !is Opt) fail(c.pos, "'${v.type.show()}' is never nil, there is nothing to unwrap")
                    val h = hold(v, ((c.pat as? VarP)?.name ?: "t") + "$")
                    m = some(c.pat, V(h.code, h.type, v.stored, v.shifting, true, true), c.pos)
                } else m = match(c.pat, hold(v))
            }
            Test(l, m!!.test, m!!.take)
        }
    }

    /** Conditions one after the other; [yes] stands where all of them hold. */
    private fun branch(all: List<Cond>, yes: () -> Boolean, no: (() -> Boolean)?): Boolean = scope {
        // what the tests bind is known where they hold, not in `else`
        val around = locals.dropLast(1)
        fun other(f: () -> Boolean): Boolean { val l = locals; locals = around; try { return scope { f() } } finally { locals = l } }
        // simple ones are joined with &&
        val from = lines.size
        fun nest(i: Int, label: Way?): Boolean {
            val code = ArrayList<String>(); var n = i; var t: Test? = null
            while (n < all.size) { t = test(all[n]); if (t.pre.isNotEmpty() && n > i) { t = null; break }; lines.addAll(t.pre); t.code?.let { code += it }; n++; if (t.take != null) break; t = null }
            val rest = t != null && t.take == null
            val c = if (code.isEmpty()) "true" else if (code.size == 1) code[0] else code.joinToString(" && ") { if (it.contains("||") || it.contains(" ? ")) "($it)" else it }
            line("if ($c) {")
            t?.take?.takeIf { !rest }?.invoke()
            if (n < all.size) { nest(n, label); line("}"); return false }
            val y = yes()
            if (label != null) { if (!y) { label.left = true; line("break ${label.java};") }; line("}"); return y }
            if (no != null) { line("} else {"); val z = other(no); line("}"); return y && z }
            line("}")
            return false
        }
        // whatever takes something before the last test opens a block of its own: `else` belongs to all of them
        val deep = all.size > 1 && no != null && (trial { all.dropLast(1).any { test(it).take != null } || all.drop(1).any { test(it).pre.isNotEmpty() } } ?: true)
        if (!deep) nest(0, null)
        else {
            val w = Way(null, fresh("if"), false)
            line("${w.java}: {"); nest(0, w); val z = other(no!!); line("}")
            z && !w.left
        }
    }

    private fun guard(s: GuardS) {
        for (c in s.tests) {
            val t = test(c); lines.addAll(t.pre)
            if (t.code != null) {
                line("if (${not(t.code)}) {")
                if (!body(s.no)) fail(s.pos, "the body of a guard has to leave the function or loop")
                line("}")
            }
            t.take?.invoke()
        }
    }

    private fun not(c: String): String {
        if (c.startsWith("!") && !c.contains(" ")) return c.drop(1)
        Regex("([\\w$.()]+) (==|!=) null").matchEntire(c)?.let { return "${it.groupValues[1]} ${if (it.groupValues[2] == "==") "!=" else "=="} null" }
        return if (c.contains(" ")) "!($c)" else "!$c"
    }

    // ---- loops ----

    private fun <R> way(name: String?, loop: Boolean, f: (Way) -> R): R { val w = Way(name, fresh(name ?: if (loop) "loop" else "sw"), loop); val s = ways; ways = ways + w; try { return f(w) } finally { ways = s } }

    /** Puts the label before the loop only when somebody jumps to it. */
    private fun head(from: Int, w: Way) { if (w.named) lines[from] = "${w.java}: ${lines[from]}" }

    private fun jump(s: JumpS): Boolean {
        if (s.how == "fallthrough") { onward?.invoke() ?: fail(s.pos, "'fallthrough' leads to no case"); return true }
        val i = if (s.label != null) ways.indexOfLast { it.name == s.label } else ways.indexOfLast { it.loop || s.how == "break" }
        if (i < 0) fail(s.pos, "'${s.how}' leads nowhere")
        val w = ways[i]
        if (s.how == "break") w.left = true
        val plain = w.loop && ways.drop(i + 1).none { it.loop }
        if (!plain) w.named = true
        line("${s.how}${if (plain) "" else " ${w.java}"};")
        return true
    }

    private fun loop(s: WhileS): Boolean = way(s.label, true) { w ->
        scope {
            val from = lines.size
            val forever = s.tests.size == 1 && (s.tests[0] as? TestC)?.test.let { it is BoolE && it.value }
            val t = if (s.tests.size == 1) test(s.tests[0]) else trial { s.tests.map(::test).all { it.pre.isEmpty() && it.take == null } }?.takeIf { it }?.let { Test(emptyList(), s.tests.map(::test).mapNotNull { it.code }.joinToString(" && ") { if (it.contains("||")) "($it)" else it }, null) }
            if (t != null && t.pre.isEmpty()) {
                line("while (${t.code ?: "true"}) {"); t.take?.invoke(); body(s.body); line("}")
            } else {
                line("while (true) {")
                w.left = true
                for (c in s.tests) { val x = test(c); lines.addAll(x.pre); if (x.code != null) line("if (${not(x.code)}) break;"); x.take?.invoke() }
                body(s.body); line("}")
            }
            head(from, w)
            forever && !w.left
        }
    }

    private fun again(s: RepeatS): Boolean = way(s.label, true) { w ->
        val from = lines.size
        line("do {")
        scope {
            s.body.forEach { if (it is DeferS) fail(it.pos, "'defer' within 'repeat' is not supported"); stmt(it) }
            val (l, c) = into { test(s.test) }
            if (l.isEmpty()) line("} while ($c);") else { lines.addAll(l); line("if (${not(c)}) break;"); line("} while (true);") }
        }
        head(from, w); false
    }

    private fun each(s: ForS) = way(s.label, true) { w ->
        scope {
            val e = s.seq.let { if (it is TupE && it.items.size == 1) it.items[0].value else it }
            var from: Int
            val rng = e as? InfixE
            if (rng != null && (rng.op == "..<" || rng.op == "...") && trial { ev(e).type.real().let { it is Nom && it.args[0].isA("Int") } } == true && s.pat !is CaseP) {
                // 0..<n counts without a list
                val a = ev(rng.a, INT); val b = hold(ev(rng.b, INT), "end")
                val i = fresh((s.pat as? VarP)?.name ?: "i")
                from = lines.size
                line("for (long $i = ${bare(a.code)}; $i ${if (rng.op == "...") "<=" else "<"} ${b.code}; $i++) {")
                (s.pat as? VarP)?.let { p -> if (p.info?.held == true) keep(p.name, INT, i, false, p.info) else locals.last()[p.name] = Local(i, INT, false, false) }
            } else {
                val v = ev(s.seq); var t = v.type.real(); var code = v.code
                if (t.isA("String")) { code = "Str.letters($code)"; t = array(CHAR) }
                val q = Hole(); if (fits(t, seq(q)) < 0) fail(s.pos, "'${t.show()}' cannot be gone through")
                val x = fresh((s.pat as? VarP)?.name ?: "item")
                from = lines.size
                line("for (final ${jt(q)} $x : $code) {")
                when (s.pat) {
                    is VarP -> locals.last()[s.pat.name] = Local(x, q, false, false)
                    is AnyP -> {}
                    else -> { val m = match(s.pat, V(x, q, true, false, q.real() is Opt, true)); if (m.test != null) line("if (${not(m.test)}) continue;"); m.take?.invoke() }
                }
            }
            s.where?.let { val c = test(it); line("if (${not(c)}) continue;") }
            body(s.body); line("}")
            head(from, w)
        }
    }

    // ---- switch, do ----

    private var onward: (() -> Unit)? = null

    private fun switch(s: SwitchS): Boolean = way(s.label, false) { w -> cases(last(s), w) }

    /** `default` in the middle counts when nothing else fits, wherever it stands. */
    private fun last(s: SwitchS): SwitchS { val i = s.cases.indexOfFirst { it.pats.isEmpty() }; return if (i < 0 || i == s.cases.size - 1 || s.cases.any { c -> c.body.any { it is JumpS && it.how == "fallthrough" } }) s else SwitchS(s.pos, s.label, s.on, s.cases.filterIndexed { n, _ -> n != i } + s.cases[i]) }

    private fun cases(s: SwitchS, w: Way): Boolean {
        val p = picks
        val v = hold(ev(s.on), "on").let { V(it.code, it.type, it.stored, it.shifting, it.boxed, true) }
        line("${w.java}: {")
        var done = false
        fun run(i: Int): Boolean { val o = onward; onward = if (i + 1 < s.cases.size) ({ if (!run(i + 1)) { w.left = true; line("break ${w.java};") } }) else null; try { picks = p; return body(s.cases[i].body) } finally { onward = o } }
        for ((i, c) in s.cases.withIndex()) {
            if (c.pats.isEmpty()) { if (i != s.cases.size - 1) fail(c.pos, "'default' stands at the end here"); if (!run(i)) w.left = true; done = true; continue }
            val pats = c.pats
            // several patterns without variables are one condition
            val simple = pats.size > 1 && pats.all { it.second == null } && trial { pats.all { match(it.first, v).take == null } } == true
            val groups = if (simple) listOf(pats) else pats.map { listOf(it) }
            for (g in groups) scope {
                val m = g.map { match(it.first, v) }
                val t = if (m.any { it.test == null }) null else m.joinToString(" || ") { if (m.size > 1 && it.test!!.contains("&&")) "(${it.test})" else it.test!! }
                val end = { y: Boolean -> if (!y) { w.left = true; line("break ${w.java};") } }
                line(if (t == null) "{" else "if ($t) {")
                m[0].take?.invoke()
                val where = g[0].second
                if (where != null) { line("if (${test(where)}) {"); end(run(i)); line("}") } else end(run(i))
                line("}")
                if (t == null && where == null) done = true
            }
            if (done) break
        }
        if (!done) line("throw Rt.unreachable();")
        line("}")
        picks = p
        return !w.left
    }

    private fun attempt(s: DoS): Boolean {
        if (s.catches.isEmpty()) { return way(s.label, false) { w -> line("${w.java}: {"); val d = body(s.body); line("}"); d && !w.left } }
        val p = picks
        line("try {"); val a = body(s.body)
        val e = fresh("e")
        line("} catch (SwiftError $e) {")
        var all = false; var done = true
        val v = hold(V("$e.value", ERROR), "error")
        for (c in s.catches) {
            if (all) break
            val pats = c.pats.ifEmpty { listOf(AnyP(c.pos) to null) }
            for ((q, where) in pats) scope {
                val m = match(q, v)
                val open = m.test == null && where == null
                locals.last()["error"] = Local(v.code, ERROR, false, false)
                if (!open) {
                    if (m.test != null) line("if (${m.test}) {") else line("{")
                    m.take?.invoke()
                    if (where != null) line("if (${test(where)}) {")
                    picks = p
                    if (!body(c.body)) { done = false; val w = caught ?: fresh("caught").also { caught = it }; line("break $w;") }
                    if (where != null) line("}"); line("}")
                } else { m.take?.invoke(); picks = p; if (!body(c.body)) done = false; all = true }
            }
        }
        if (!all) line("throw $e;")
        line("}")
        caught?.let { w -> val i = lines.indexOfLast { it == "try {" && true }; lines.add(startOf(e), "$w: {"); line("}"); caught = null }
        picks = p
        return a && done
    }

    private var caught: String? = null

    /** The line with the `try` which belongs to this catch. */
    private fun startOf(e: String): Int {
        var i = lines.indexOfLast { it == "} catch (SwiftError $e) {" }; var deep = 1; i--
        while (i >= 0) { val l = lines[i]; if (l.startsWith("}")) deep++; if (l.endsWith("{")) deep--; if (deep == 0) return i; i-- }
        return 0
    }

    // ---- views ----

    /** The content of a view: what stands in it is added one after the other, `if` and `for` are those of Java. */
    override fun build(all: List<Stmt>, b: String) {
        val r = result; result = Result(VIEW, b)
        try { scope { all.forEach { view(it, b) } } } finally { result = r }
    }

    private fun view(s: Stmt, b: String) {
        when (s) {
            is ExprS -> {
                if (s.value is IfE) return view(s.value.stmt, b)
                val v = ev(s.value, VIEW)
                if (v.type.void() || fits(v.type, VIEW) < 0) fail(s.pos, "a view is expected here, not '${v.type.show()}'")
                line("$b.add(${++binds}, ${v.code});")
            }
            is DeclS -> declare(s.decl)
            is IfS -> branch(s.tests, { build(s.yes, b); false }, s.no?.let { n -> { build(n, b); false } })
            is SwitchS -> way(null, false) { w ->
                val v = hold(ev(s.on), "on"); line("${w.java}: {")
                var done = false
                for (c in s.cases) for ((p, where) in c.pats.ifEmpty { listOf(AnyP(c.pos) to null) }) scope {
                    if (done) return@scope
                    val m = match(p, v); line(if (m.test == null) "{" else "if (${m.test}) {"); m.take?.invoke()
                    if (where != null) line("if (${test(where)}) {")
                    build(c.body, b)
                    if (m.test == null && where == null) done = true else line("break ${w.java};")
                    if (where != null) line("}"); line("}")
                }
                line("}")
            }
            is ForS -> fail(s.pos, "views are repeated with ForEach")
            else -> fail(s.pos, "this does not belong into a view")
        }
    }
}
