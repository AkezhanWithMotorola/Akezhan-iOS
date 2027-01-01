package swift2java

class Parser(tokens: List<Token>, private val operators: MutableMap<String, Int> = HashMap()) {
    /** `@escaping`, `@convention(c)`; the brackets of `@escaping (Int) -> Void` belong to the type. */
    private fun skipMarks() { while (t.kind == K.At) { val m = next(); if (t.mark("(") && (!t.spaceBefore || m.text in setOf("convention", "isolated", "_opaqueReturnTypeOf"))) brackets() } }
    private fun brackets() { var d = 0; do { if (t.kind == K.End) fail("this bracket is not closed"); if (t.mark("(")) d++; if (t.mark(")")) d--; next() } while (d > 0) }
    /** `borrowing Klass`, `sending T` */
    private fun manners() { while (t.kind == K.Name && !t.quoted && t.text in MANNERS && (look(1).kind == K.Name || look(1).kind == K.At || look(1).mark("(") || look(1).mark("["))) { next(); if (t.mark("(") && look(1).word("nonsending")) brackets() } }
    /** async, throws, throws(E), rethrows; whether one of them throws. */
    private fun effects(): Boolean { var r = false; while (t.word("async") || t.word("throws") || t.word("rethrows") || t.word("reasync")) { val w = next(); if (w.text != "async" && w.text != "reasync") { r = true; if (w.text == "throws" && t.mark("(")) brackets() } }; return r }

    private val ts = ArrayList(tokens)
    private var i = 0
    /** In the condition of an `if` a brace opens its body and no closure. */
    private var noBrace = false

    /** A type within a function cannot see what is around it: it may as well stand outside. */
    private var hoisted = ArrayList<Stmt>()
    private val names = HashSet<String>()
    private var deep = 0

    private val t get() = ts[i]
    private fun look(n: Int) = ts[minOf(i + n, ts.size - 1)]
    private fun next() = ts[i].also { if (it.kind != K.End) i++ }
    private fun fail(why: String, at: Pos = t.pos): Nothing = throw SwiftProblem(at, why)

    private fun Token.mark(s: String) = kind == K.Mark && text == s
    private fun Token.op(s: String) = kind == K.Op && text == s
    private fun Token.word(s: String) = kind == K.Name && text == s && !quoted
    private fun eatMark(s: String) = t.mark(s).also { if (it) i++ }
    private fun eatOp(s: String) = t.op(s).also { if (it) i++ }
    private fun eatWord(s: String) = t.word(s).also { if (it) i++ }
    private fun mark(s: String) { if (!eatMark(s)) fail("'$s' is expected here, not $t") }
    private fun op(s: String) { if (!eatOp(s)) fail("'$s' is expected here, not $t") }
    private fun word(s: String) { if (!eatWord(s)) fail("'$s' is expected here, not $t") }
    private fun name(): String { if (t.kind != K.Name || (!t.quoted && t.text in RESERVED)) fail("a name is expected here, not $t"); return next().text }
    private fun anyName(): String { if (t.kind != K.Name) fail("a name is expected here, not $t"); return next().text }

    /** Takes one character of an operator: `>` of `>>`, `?` of `?>`. */
    private fun eatHead(c: Char): Boolean {
        val a = t
        if (a.kind != K.Op || a.text[0] != c) return false
        if (a.text.length == 1) i++ else ts[i] = Token(K.Op, a.text.drop(1), Pos(a.pos.file, a.pos.line, a.pos.column + 1), false, false, a.spaceAfter)
        return true
    }

    private fun <R : Any> attempt(f: () -> R?): R? {
        val d = deep; val h = hoisted.toList()
        val from = i; val saved = ArrayList(ts); val brace = noBrace
        val r = try { f() } catch (_: SwiftProblem) { null }
        if (r == null) { deep = d; hoisted = ArrayList(h); i = from; ts.clear(); ts.addAll(saved); noBrace = brace }
        return r
    }

    fun file(name: String): Unit_ {
        val all = ArrayList<Stmt>()
        while (t.kind != K.End) { if (eatMark(";")) continue; statement()?.let(all::add); all += hoisted; hoisted = ArrayList() }
        return Unit_(name, all)
    }

    fun interpolation(): List<Arg> {
        val all = ArrayList<Arg>()
        while (t.kind != K.End) { all += arg(); if (!eatMark(",")) break }
        if (t.kind != K.End) fail("$t is not expected here")
        return all
    }

    // ---- types ----

    fun type(): TypeRef {
        skipMarks(); manners(); skipMarks()
        val pos = t.pos
        if (eatWord("inout")) return type()
        if (t.word("some") || t.word("any")) next()
        if (t.kind == K.Op && t.text == "~") { next(); type(); return NameRef(pos, "Sendable", emptyList()) }
        var r: TypeRef = when {
            eatMark("[") -> { val a = type(); val r = if (eatMark(":")) NameRef(pos, "Dictionary", listOf(a, type())) else NameRef(pos, "Array", listOf(a)); mark("]"); r }
            eatMark("(") -> {
                val parts = ArrayList<Pair<String?, TypeRef>>(); val shares = ArrayList<Boolean>()
                while (!t.mark(")")) {
                    var label: String? = null
                    if (t.kind == K.Name && look(1).mark(":")) { label = next().text; next() } else if (t.word("_") && look(1).kind == K.Name) { next(); next(); mark(":") }
                    skipMarks()
                    shares += t.word("inout"); parts += label to type(); if (!eatMark(",")) break
                }
                mark(")")
                arrow(pos, parts, shares) ?: if (parts.size == 1) parts[0].second else TupRef(pos, parts)
            }
            else -> named()
        }
        while (true) {
            if (t.kind == K.Op && t.text[0] in "?!" && !t.spaceBefore) { val sure = t.text[0] == '!'; eatHead(t.text[0]); r = OptRef(pos, r, sure) }
            else if (t.mark(".") && look(1).kind == K.Name && look(1).text in setOf("Type", "Protocol")) { next(); next(); r = MetaRef(pos, r) }
            else if (t.op("&")) { next(); val b = type(); r = NameRef(pos, "&", ((r as? NameRef)?.takeIf { it.name == "&" }?.args ?: listOf(r)) + ((b as? NameRef)?.takeIf { it.name == "&" }?.args ?: listOf(b))) }
            else break
        }
        return r
    }

    private fun arrow(pos: Pos, parts: List<Pair<String?, TypeRef>>, shares: List<Boolean>): TypeRef? {
        var n = 0
        while (look(n).word("async") || look(n).word("throws") || look(n).word("rethrows")) { val e = look(n).word("throws"); n++; if (e && look(n).mark("(")) { var d = 0; do { if (look(n).mark("(")) d++; if (look(n).mark(")")) d--; n++ } while (d > 0 && look(n).kind != K.End) } }
        if (!look(n).op("->")) return null
        i += n + 1
        return FnRef(pos, parts.map { it.second }, type(), shares)
    }

    private fun named(): TypeRef {
        val pos = t.pos
        var r = NameRef(pos, name(), typeArgs())
        while (t.mark(".") && look(1).kind == K.Name) { if (look(1).text == "Type" || look(1).text == "Protocol") { next(); next(); return MetaRef(pos, r) }; next(); val n = anyName(); if (n == "self") return r; r = NameRef(pos, n, typeArgs(), r) }
        return r
    }

    private fun typeArgs(): List<TypeRef> {
        if (!t.op("<") && !(t.kind == K.Op && t.text[0] == '<' && t.text.length == 1)) return emptyList()
        next()
        val all = ArrayList<TypeRef>()
        while (true) { all += type(); if (!eatMark(",")) break }
        if (!eatHead('>')) fail("'>' is expected here, not $t")
        return all
    }

    // ---- expressions ----

    fun expr(): Expr = assignment()

    private fun <R> plain(brace: Boolean, f: () -> R): R { val b = noBrace; noBrace = brace; try { return f() } finally { noBrace = b } }

    private fun assignment(): Expr {
        val a = ternary()
        val o = t
        if (o.kind == K.Op && o.text in SETS && (o.spaceAfter || !o.spaceBefore)) { next(); return SetE(o.pos, o.text.dropLast(1), a, ternary()) }
        return a
    }

    private fun ternary(): Expr {
        val a = binary(0)
        if (t.op("?") && t.spaceBefore) {
            val p = next().pos
            val yes = plain(noBrace) { ternary() }
            mark(":")
            return PickE(p, a, yes, ternary())
        }
        return a
    }

    private fun group(g: String): Int = operators["group $g"] ?: when { g.startsWith("Mult") -> 80; g.startsWith("Add") -> 70; g.startsWith("Compar") -> 40; g.startsWith("Bitwise") -> 90; g.startsWith("Range") -> RANGE; g.startsWith("NilCo") -> 50; g.startsWith("LogicalC") -> 30; g.startsWith("LogicalD") -> 20; g.startsWith("Ternary") -> 15; g.startsWith("Assign") -> 5; else -> 55 }

    private fun power(o: Token): Int = operators[o.text] ?: POWERS[o.text] ?: -1

    private fun binary(least: Int): Expr {
        var a = unary()
        while (true) {
            val o = t
            if (o.word("is") || o.word("as")) {
                if (CAST < least) return a
                next()
                val how = if (o.text == "is") "is" else if (t.op("?")) { next(); "as?" } else if (t.op("!")) { next(); "as!" } else "as"
                a = CastE(o.pos, a, how, type()); continue
            }
            if (o.kind != K.Op || o.text in SETS || o.text == "?") return a
            if ((o.spaceBefore || o.fresh) && !o.spaceAfter) return a
            val p = power(o)
            if (p < 0) { if (o.text == "->" || o.text == ">") return a; fail("the operator '${o.text}' is not known") }
            if (p < least) return a
            next()
            // x... and ...x have only one side
            if ((o.text == "...") && (t.mark("]") || t.mark(")") || t.mark(":") || t.mark(",") || t.fresh)) { a = PrefixE(o.pos, "from...", a); continue }
            a = InfixE(o.pos, o.text, a, binary(if (o.text == "??" || operators["right ${o.text}"] != null) p else p + 1))
        }
    }

    private fun unary(): Expr {
        val o = t
        if (o.kind == K.Name && !o.quoted) when (o.text) {
            "try" -> { next(); val how = if (t.op("?")) { next(); "try?" } else if (t.op("!")) { next(); "try!" } else "try"; return TryE(o.pos, how, binaryOrTernary()) }
            "await" -> { next(); return unary() }
        }
        if (o.kind == K.Op) {
            if (o.text == "&") { next(); return InoutE(o.pos, unary()) }
            if (o.text == "..." && (look(1).mark("]") || look(1).mark(")"))) { next(); return PrefixE(o.pos, "all", NilE(o.pos)) }
            if (o.text == "..." || o.text == "..<") { next(); return PrefixE(o.pos, o.text, binary(RANGE + 1)) }
            if (o.text in setOf("-", "+", "!", "~", "!!", "--") && operators["prefix ${o.text}"] == null || operators["prefix ${o.text}"] != null) {
                next()
                if (o.text == "!!" || o.text == "--") return PrefixE(o.pos, o.text.take(1), PrefixE(o.pos, o.text.take(1), unary()))
                val of = unary()
                if (o.text == "-" && of is IntE) return IntE(o.pos, "-" + of.value)
                if (o.text == "-" && of is RealE) return RealE(o.pos, "-" + of.value)
                return PrefixE(o.pos, o.text, of)
            }
            fail("an expression is expected here, not $o")
        }
        return postfix(primary())
    }

    private fun binaryOrTernary() = ternary()

    private fun arg(): Arg {
        if (t.kind == K.Name && look(1).mark(":") ) { val l = next().text; next(); return Arg(l, operatorName() ?: expr()) }
        return Arg(null, operatorName() ?: expr())
    }

    /** `reduce(0, +)` */
    private fun operatorName(): Expr? {
        if (t.kind == K.Op && (look(1).mark(")") || look(1).mark(","))) return next().let { NameE(it.pos, it.text) }
        return null
    }

    private fun args(close: String): List<Arg> = plain(false) {
        val all = ArrayList<Arg>()
        while (!t.mark(close)) { all += arg(); if (!eatMark(",")) break }
        mark(close)
        all
    }

    /** `f(_:to:)` */
    private fun labels(): List<String>? {
        if (!t.mark("(") || look(1).kind != K.Name || !look(2).mark(":")) return null
        return attempt { next(); val all = ArrayList<String>(); while (!t.mark(")")) { all += anyName(); mark(":") }; next(); all }
    }

    private fun postfix(first: Expr): Expr {
        var a = first
        while (true) {
            val o = t
            a = when {
                o.mark(".") -> {
                    next()
                    if (t.kind == K.Int) DotE(o.pos, a, next().text)
                    else if (t.kind == K.Real) { val x = next(); val (m, n) = x.text.split("."); DotE(o.pos, DotE(o.pos, a, m), n) }
                    else { val n = anyName(); DotE(o.pos, a, n, exprTypeArgs(), labels()) }
                }
                o.mark("(") && !o.fresh -> { next(); trailing(CallE(o.pos, a, args(")"))) }
                o.mark("[") && !o.fresh -> { next(); IndexE(o.pos, a, args("]")) }
                o.mark("{") && !o.fresh && !noBrace && canCall(a) && !observers() -> trailing(CallE(o.pos, a, emptyList()))
                o.kind == K.Op && o.text[0] == '?' && !o.spaceBefore && !o.fresh && (o.text == "?") && (look(1).mark(".") || look(1).mark("[") || look(1).mark("(") || look(1).op("!") || (look(1).kind == K.Op && look(1).text in SETS)) -> { next(); ChainE(o.pos, a) }
                o.kind == K.Op && o.text[0] == '!' && !o.spaceBefore && !o.fresh && (o.text == "!" || o.text.all { it == '!' }) -> { eatHead('!'); ForceE(o.pos, a) }
                o.kind == K.Op && !o.spaceBefore && !o.fresh && operators["postfix ${o.text}"] != null && (o.spaceAfter || look(1).kind == K.Mark || look(1).kind == K.End) -> { next(); CallE(o.pos, NameE(o.pos, o.text), listOf(Arg(null, a))) }
                else -> return a
            }
        }
    }

    /** `var a = f() { didSet { … } }`: these braces belong to the variable. */
    private fun observers() = (look(1).word("didSet") || look(1).word("willSet")) && (look(2).mark("{") || look(2).mark("("))

    private fun canCall(a: Expr) = a is NameE || a is DotE || a is CallE

    private fun trailing(call: CallE): Expr {
        if (noBrace || !t.mark("{") || t.fresh || observers()) return call
        val all = ArrayList(call.args)
        all += Arg(null, closure(), true)
        while (t.kind == K.Name && look(1).mark(":") && look(2).mark("{") && !(t.fresh && t.text == "default")) { val l = next().text; next(); all += Arg(l, closure(), true) }
        return CallE(call.pos, call.of, all)
    }

    private fun exprTypeArgs(): List<TypeRef> {
        if (!t.op("<") || t.spaceBefore) return emptyList()
        return attempt { val a = typeArgs(); if (t.kind == K.End || t.mark("(") || t.mark(")") || t.mark(".") || t.mark(",") || t.mark("]") || t.mark(":") || t.mark("{") || t.mark("}") || t.fresh) a else null } ?: emptyList()
    }

    private fun primary(): Expr {
        val o = t
        when (o.kind) {
            K.Int -> { next(); return IntE(o.pos, o.text) }
            K.Real -> { next(); return RealE(o.pos, o.text) }
            K.Text -> { next(); return TextE(o.pos, o.parts.map { if (it is String) it else @Suppress("UNCHECKED_CAST") Parser(it as List<Token>, operators).interpolation() }) }
            K.Dollar -> { next(); return DollarE(o.pos, o.text) }
            K.Hash -> when (next().text) {
                "available", "unavailable" -> { mark("("); while (!eatMark(")")) next(); return BoolE(o.pos, o.text == "available") }
                "expect", "require" -> { if (!eatMark("(")) return CallE(o.pos, NameE(o.pos, t.pos.let { "expect" }), emptyList())
                    return CallE(o.pos, NameE(o.pos, o.text), args(")")) } // of the package Testing
                "_sourceLocation" -> return CallE(o.pos, NameE(o.pos, "SourceLocation"), emptyList())
                "column" -> return IntE(o.pos, o.pos.column.toString())
                "line" -> return IntE(o.pos, o.pos.line.toString())
                "file", "fileID", "filePath" -> return TextE(o.pos, listOf(o.pos.file))
                "function" -> return TextE(o.pos, listOf(""))
                else -> fail("#${o.text} is not supported", o.pos)
            }
            K.Mark -> when (o.text) {
                "(" -> {
                    next()
                    val a = args(")")
                    if (a.size == 1 && a[0].label == null) return a[0].value.let { if (it is TupE || it is InfixE || it is PickE || it is TryE || it is CastE) TupE(o.pos, a) else it }
                    return TupE(o.pos, a)
                }
                "[" -> return listOrMap()
                "{" -> return closure()
                "." -> { next(); val n = anyName(); return DotE(o.pos, null, n, exprTypeArgs(), labels()) }
                "\\" -> {
                    next()
                    val type = if (t.mark(".")) null else if (t.mark("[")) type() else named()
                    val steps = ArrayList<String>(); var root = type
                    // the first small letter ends the type: \Song.artist.name
                    if (type is NameRef) { val names = ArrayList<NameRef>(); var x: TypeRef? = type; while (x is NameRef) { names.add(0, x); x = x.outer }; val k = names.indexOfFirst { it.name[0].isLowerCase() }; if (k > 0) { root = names[k - 1]; names.drop(k).forEach { steps += it.name } } }
                    if (t.kind == K.Op && t.text.startsWith(".")) fail("this key path is not supported")
                    while (eatMark(".")) { if (t.kind == K.Int) steps += next().text else if (t.op("?") || t.op("!")) { } else steps += anyName(); while (t.kind == K.Op && !t.spaceBefore && t.text[0] in "?!") { steps += t.text[0].toString(); eatHead(t.text[0]) } }
                    return PathE(o.pos, root, steps)
                }
                else -> fail("an expression is expected here, not $o")
            }
            K.Name -> {
                if (!o.quoted) when (o.text) {
                    "true", "false" -> { next(); return BoolE(o.pos, o.text == "true") }
                    "nil" -> { next(); return NilE(o.pos) }
                    "any", "some" -> if (look(1).kind == K.Name && !look(1).fresh) return TypeE(o.pos, type())
                    "if" -> return IfE(o.pos, ifStatement())
                    "switch" -> return IfE(o.pos, switchStatement(null))
                    "self", "super", "Self", "init", "_" -> { next(); return NameE(o.pos, o.text) }
                    in RESERVED -> fail("an expression is expected here, not $o")
                }
                next()
                return NameE(o.pos, o.text, exprTypeArgs(), labels())
            }
            else -> fail("an expression is expected here, not $o")
        }
    }

    private fun listOrMap(): Expr = plain(false) {
        val p = next().pos
        if (eatMark("]")) return@plain ListE(p, emptyList())
        if (t.mark(":") && look(1).mark("]")) { next(); next(); return@plain MapE(p, emptyList()) }
        // [Int]() and [String: Int]() make an empty one
        val type = attempt { i--; val r = type(); if (t.mark("(") && !t.fresh) r else null }
        if (type != null) return@plain TypeE(p, type)
        val a = expr()
        if (eatMark(":")) {
            val all = arrayListOf(a to expr())
            while (eatMark(",")) { if (t.mark("]")) break; val k = expr(); mark(":"); all += k to expr() }
            mark("]"); MapE(p, all)
        } else {
            val all = arrayListOf(a)
            while (eatMark(",")) { if (t.mark("]")) break; all += expr() }
            mark("]"); ListE(p, all)
        }
    }

    private class Head(val params: List<Param>?, val ret: TypeRef?, val holds: List<Pair<String, Expr?>>)

    private fun closure(): FuncE = plain(false) {
        val p = t.pos
        mark("{")
        val head = attempt {
            val holds = ArrayList<Pair<String, Expr?>>()
            if (eatMark("[")) {
                while (!t.mark("]")) {
                    if ((t.word("weak") || t.word("unowned")) && look(1).kind == K.Name) { val weak = next().text == "weak"; val n = anyName(); holds += (if (weak) "weak $n" else n) to (if (eatOp("=")) expr() else null) }
                    else { val n = anyName(); holds += n to (if (eatOp("=")) expr() else null) }
                    if (!eatMark(",")) break
                }
                mark("]")
            }
            var params: List<Param>? = null; var ret: TypeRef? = null
            while (t.kind == K.At) next()
            if (eatMark("(")) {
                val all = ArrayList<Param>()
                while (!t.mark(")")) { val at = t.pos; val n = anyName(); val n2 = if (t.kind == K.Name) anyName() else n; var ty: TypeRef? = null; var shared = false; if (eatMark(":")) { shared = t.word("inout"); ty = type() }; all += Param(null, n2, ty, null, emptyList(), shared, false, at); if (!eatMark(",")) break }
                mark(")"); params = all
                effects()
                if (eatOp("->")) ret = type()
            } else if (t.kind == K.Name && !t.word("in")) {
                val all = ArrayList<Param>()
                while (true) { val at = t.pos; all += Param(null, anyName(), null, null, emptyList(), false, false, at); if (!eatMark(",")) break }
                params = all; effects()
                if (eatOp("->")) ret = type()
            }
            if (!eatWord("in")) null else Head(params, ret, holds)
        }
        val body = ArrayList<Stmt>()
        while (!t.mark("}")) { if (eatMark(";")) continue; if (t.kind == K.End) fail("this closure has no end", p); deep++; try { statement()?.let(body::add) } finally { deep-- } }
        next()
        FuncE(p, head?.params, head?.ret, body, head?.holds ?: emptyList())
    }

    // ---- patterns ----

    /** [binds]: null outside of let and var, or whether the names in it may change. */
    private fun pattern(binds: Boolean?, ofCase: Boolean): Pat {
        val o = t
        var p: Pat = when {
            o.word("_") -> { next(); AnyP(o.pos) }
            o.word("let") || o.word("var") -> { next(); pattern(o.text == "var", ofCase) }
            o.word("is") -> { next(); IsP(o.pos, type()) }
            o.mark("(") && (binds != null || attemptTuple()) -> {
                next(); val all = ArrayList<Pat>()
                while (!t.mark(")")) { if (t.kind == K.Name && look(1).mark(":")) { next(); next() }; all += pattern(binds, ofCase); if (!eatMark(",")) break }
                mark(")"); if (all.size == 1) all[0] else TupP(o.pos, all)
            }
            ofCase && (o.mark(".") || (o.kind == K.Name && o.text[0].isUpperCase() && look(1).mark("."))) -> enumPattern(binds) ?: ExprP(o.pos, plain(true) { binary(0) })
            binds != null && o.kind == K.Name -> VarP(o.pos, name(), binds)
            else -> ExprP(o.pos, plain(true) { binary(CAST + 1) })
        }
        while (true) {
            if (t.op("?") && !t.spaceBefore) { next(); p = SomeP(o.pos, p) }
            else if (t.word("as") && ofCase) { next(); p = AsP(o.pos, p, type()) }
            else return p
        }
    }

    private fun attemptTuple(): Boolean {
        // (.a, let b) is a pattern; (x + 1) * 2 is an expression
        val from = i; var deep = 0; var n = i; var comma = false
        while (n < ts.size) { val x = ts[n]; if (x.mark("(") || x.mark("[")) deep++; if (x.mark(")") || x.mark("]")) { deep--; if (deep == 0) break }; if (x.mark(",") && deep == 1) comma = true; n++ }
        i = from
        val after = ts.getOrNull(n + 1)
        return comma && (after == null || after.mark(":") || after.mark(",") || after.mark(")") || after.word("where") || after.op("="))
    }

    private fun enumPattern(binds: Boolean?): Pat? = attempt {
        val p = t.pos
        val type = if (t.mark(".")) { next(); null } else { var r: NameRef = NameRef(p, name(), emptyList()); mark("."); while (t.kind == K.Name && look(1).mark(".")) { r = NameRef(p, name(), emptyList(), r); next() }; r }
        val n = anyName()
        var parts: ArrayList<Pair<String?, Pat>>? = null
        if (t.mark("(") && !t.fresh) {
            next(); parts = ArrayList()
            while (!t.mark(")")) { var l: String? = null; if (t.kind == K.Name && look(1).mark(":")) { l = next().text; next() }; parts += l to pattern(binds, true); if (!eatMark(",")) break }
            mark(")")
        }
        // .a...b, .x.y and the like are expressions
        if (t.kind == K.Op && !t.op("=") && !(t.op("?") && !t.spaceBefore) || t.mark(".")) null else CaseP(p, type, n, parts)
    }

    private fun conditions(): List<Cond> = plain(true) {
        val all = ArrayList<Cond>()
        do {
            val o = t
            all += when {
                o.word("let") || o.word("var") -> {
                    next()
                    val mutable = o.text == "var"
                    val pat = pattern(mutable, false)
                    if (eatMark(":")) type()
                    if (eatOp("=")) BindC(o.pos, pat, expr(), true)
                    else BindC(o.pos, pat, NameE(o.pos, (pat as? VarP)?.name ?: fail("a value is expected here")), true)
                }
                o.word("case") -> { next(); val pat = pattern(null, true); op("="); BindC(o.pos, pat, expr(), false) }
                else -> TestC(o.pos, expr())
            }
        } while (eatMark(","))
        all
    }

    // ---- statements ----

    private fun block(): List<Stmt> = plain(false) {
        val p = t.pos
        mark("{"); deep++
        val all = ArrayList<Stmt>()
        while (!t.mark("}")) { if (eatMark(";")) continue; if (t.kind == K.End) fail("this block has no end", p); statement()?.let(all::add) }
        next(); deep--; all
    }

    private fun ifStatement(): IfS {
        val p = next().pos
        val tests = conditions(); val yes = block()
        val no = if (eatWord("else")) { if (t.word("if")) listOf(ifStatement()) else block() } else null
        return IfS(p, tests, yes, no)
    }

    private fun switchStatement(label: String?): SwitchS {
        val p = next().pos
        val on = plain(true) { expr() }
        mark("{")
        val cases = ArrayList<Case>()
        plain(false) { while (!eatMark("}")) cases += case(false) }
        return SwitchS(p, label, on, cases)
    }

    private fun case(catching: Boolean): Case {
        val p = t.pos
        val pats = ArrayList<Pair<Pat, Expr?>>()
        if (t.kind == K.At) next()
        if (!eatWord("default")) {
            word("case")
            do { val pat = pattern(null, true); pats += pat to (if (eatWord("where")) plain(false) { expr() } else null) } while (eatMark(","))
        }
        mark(":")
        val body = ArrayList<Stmt>()
        while (!t.word("case") && !t.word("default") && !t.mark("}") && !(t.kind == K.At && look(1).word("default"))) { if (eatMark(";")) continue; statement()?.let(body::add) }
        return Case(p, pats, body)
    }

    private fun statement(): Stmt? {
        val o = t
        if (o.kind == K.Hash) {
            when (o.text) {
                "Preview" -> { next(); if (t.mark("(")) { next(); args(")") }; closure(); return null }
                "if", "else", "endif", "elseif" -> fail("#${o.text} is not supported")
                "warning", "sourceLocation" -> { next(); if (t.mark("(")) brackets(); return null }
                "error" -> { next(); mark("("); fail((t.parts.firstOrNull() as? String) ?: "#error", o.pos) }
            }
        }
        // @testable import Driver, import struct Foundation.URL
        if (o.kind == K.At || o.kind == K.Name && o.text in MODS) { var n = 0; while (look(n).kind == K.At || look(n).kind == K.Name && look(n).text in MODS || look(n).mark("(") && n > 0) { if (look(n).mark("(")) { while (!look(n).mark(")") && look(n).kind != K.End) n++ }; n++ }; if (look(n).word("import")) i += n }
        if (t.word("import")) { next(); if (look(1).kind == K.Name && !look(1).fresh) next(); anyName(); while (eatMark(".")) next(); return null }
        if (o.kind == K.Name && !o.quoted) {
            if (o.text == "async" && look(1).word("let")) next()
            if (look(1).mark(":") && (look(2).word("for") || look(2).word("while") || look(2).word("repeat") || look(2).word("switch") || look(2).word("do"))) { next(); next(); return labelled(o.text) }
            when (o.text) {
                "if" -> return ifStatement()
                "guard" -> { next(); val c = conditions(); word("else"); return GuardS(o.pos, c, block()) }
                "for", "while", "repeat", "switch", "do" -> return labelled(null)
                "return" -> { next(); return ReturnS(o.pos, if (t.fresh || t.mark("}") || t.mark(";") || t.word("case") || t.word("default")) null else expr()) }
                "throw" -> { next(); return ThrowS(o.pos, expr()) }
                "break", "continue" -> { next(); return JumpS(o.pos, o.text, if (!t.fresh && t.kind == K.Name) name() else null) }
                "fallthrough" -> { next(); return JumpS(o.pos, o.text, null) }
                "defer" -> { next(); return DeferS(o.pos, block()) }
"precedencegroup" -> if (look(1).kind == K.Name) {
                    next(); val n = name(); mark("{"); var p = 55
                    while (!eatMark("}")) { val k = next().text; if (t.mark(":")) { next(); val v = next().text; while (eatMark(",")) next(); if (k == "higherThan") p = group(v) + 2; if (k == "lowerThan") p = group(v) - 2; if (k == "associativity" && v == "right") operators["right $n"] = 1 } }
                    operators["group $n"] = p; return null
                }
                "infix", "prefix", "postfix" -> if (look(1).word("operator")) {
                    next(); next(); val sign = next().text
                    if (o.text == "infix") { val g = if (eatMark(":")) name() else ""; operators[sign] = group(g); if (operators["right $g"] != null) operators["right $sign"] = 1 }
                    else { operators["${o.text} $sign"] = 1; if (eatMark(":")) name() }
                    return null
                }
            }
        }
        if (startsDecl()) { val d = decl(); if (d is TypeD && deep > 0) {
            if (d.kind == "extension" || names.add(d.name)) { hoisted += DeclS(o.pos, d); return null }
            // the second one with this name: both the function around it and the type itself know it by its old one
            var n = 2; while (!names.add("${d.name}$$n")) n++
            val other = AliasD(d.pos, d.name, emptyList(), NameRef(d.pos, "${d.name}$$n", emptyList()), emptyList(), emptySet())
            hoisted += DeclS(o.pos, TypeD(d.pos, d.kind, "${d.name}$$n", d.generics, d.supers, d.where, d.members + other, d.marks, d.mods, d.on, d.words))
            return DeclS(o.pos, other)
        }; if (d is TypeD && d.kind != "extension") names.add(d.name); return DeclS(o.pos, d) }
        return ExprS(o.pos, expr())
    }

    private fun labelled(label: String?): Stmt {
        val o = t
        when (o.text) {
            "switch" -> return switchStatement(label)
            "for" -> {
                next()
                if (t.word("try") || t.word("await")) next()
                val pat = if (eatWord("case")) pattern(null, true) else pattern(false, false)
                if (eatMark(":")) type()
                word("in")
                val seq = plain(true) { expr() }
                val where = if (eatWord("where")) plain(true) { expr() } else null
                return ForS(o.pos, label, pat, seq, where, block())
            }
            "while" -> { next(); val c = conditions(); return WhileS(o.pos, label, c, block()) }
            "repeat" -> { next(); val b = block(); word("while"); return RepeatS(o.pos, label, b, expr()) }
            else -> {
                next(); effects(); val b = block(); val catches = ArrayList<Case>()
                while (t.word("catch")) {
                    val p = next().pos
                    val pats = ArrayList<Pair<Pat, Expr?>>()
                    if (!t.mark("{")) do { val pat = pattern(null, true); pats += pat to (if (eatWord("where")) plain(true) { expr() } else null) } while (eatMark(","))
                    catches += Case(p, pats, block())
                }
                return DoS(o.pos, label, b, catches)
            }
        }
    }

    // ---- declarations ----

    private fun startsDecl(): Boolean {
        var n = 0
        while (true) {
            val x = look(n)
            if (x.kind == K.At) { n++; if (look(n).mark("(") && !look(n).spaceBefore) { var d = 0; do { if (look(n).mark("(")) d++; if (look(n).mark(")")) d--; n++ } while (d > 0 && look(n).kind != K.End) }; continue }
            if (x.kind != K.Name || x.quoted) return false
            if (x.text in DECLS) return x.text != "actor" || look(n + 1).kind == K.Name
            if (x.text == "init") return look(n + 1).mark("(") || look(n + 1).kind == K.Op && look(n + 1).text[0] in "?!<"
            if (x.text !in MODS) return false
            n++
            if (look(n).mark("(") && look(n + 1).kind == K.Name && look(n + 2).mark(")")) n += 3
        }
    }

    private fun decl(): Decl {
        val marks = ArrayList<Mark>(); val mods = LinkedHashSet<String>()
        while (true) {
            if (t.kind == K.At) { val a = next(); marks += Mark(a.text, if (t.mark("(") && !t.spaceBefore) { if (a.text in setOf("available", "backDeployed", "_silgen_name", "_opaqueReturnTypeOf", "convention")) { brackets(); emptyList() } else { next(); args(")") } } else emptyList(), a.pos); continue }
            if (t.kind == K.Name && !t.quoted && t.text in MODS && !(t.text == "class" && !(look(1).kind == K.Name && (look(1).text in setOf("func", "var", "let", "subscript") || look(1).text in MODS)))) {
                var m = next().text
                if (t.mark("(") && look(2).mark(")")) { next(); m += "(" + anyName() + ")"; next() }
                mods += m; continue
            }
            break
        }
        val o = t
        return when (if (o.kind == K.Name) o.text else "") {
            "let", "var" -> variable(marks, mods)
            "func" -> { next(); if (t.kind == K.Op && t.text.length > 1 && t.text.endsWith("<") && look(1).kind == K.Name) { val a = t; ts[i] = Token(K.Op, "<", a.pos, false, false); ts.add(i, Token(K.Op, a.text.dropLast(1), a.pos, a.fresh, a.spaceBefore)) }; val n = if (t.kind == K.Op) next().text else anyName(); function(o.pos, n, marks, mods) }
            "init" -> { next(); val failable = if (t.kind == K.Op && t.text[0] in "?!") { eatHead(t.text[0]); true } else false; function(o.pos, "init", marks, mods, failable) }
            "deinit" -> { next(); block(); AliasD(o.pos, "", emptyList(), null, marks, mods) }
            "subscript" -> {
                next(); val g = generics(); val ps = params(true); effects(); op("->"); val r = type(); val w = where()
                var get: Accessor? = null; var set: Accessor? = null
                if (t.mark("{")) accessors(false).let { get = it[0]; set = it[1] }
                IndexD(o.pos, g, w, ps, r, get, set, marks, mods)
            }
            "case" -> {
                next(); val all = ArrayList<EnumCase>()
                do {
                    val p = t.pos; val n = anyName(); val parts = ArrayList<Param>()
                    if (eatMark("(")) { while (!t.mark(")")) { val at = t.pos; var l: String? = null; if (t.kind == K.Name && look(1).kind == K.Name && look(2).mark(":")) next(); if (t.kind == K.Name && look(1).mark(":")) { l = next().text; next(); if (l == "_") l = null }; parts += Param(l, l ?: "_${parts.size}", type(), if (eatOp("=")) expr() else null, emptyList(), false, false, at); if (!eatMark(",")) break }; mark(")") }
                    all += EnumCase(p, n, parts, if (eatOp("=")) expr() else null)
                } while (eatMark(","))
                CaseD(o.pos, all)
            }
            "typealias", "associatedtype" -> {
                next(); val n = name(); val g = generics()
                val b = if (o.text == "associatedtype" && eatMark(":")) type() else null
                AliasD(o.pos, n, g, if (eatOp("=")) type() else null, marks, mods + o.text, b, where())
            }
            "struct", "class", "enum", "protocol", "extension", "actor" -> {
                val from = i
                next()
                val on = if (o.text == "extension") type() else null
                val n = on?.let { (it as? NameRef)?.name ?: "Optional" } ?: name()
                val g = if (on == null) generics() else emptyList()
                val supers = ArrayList<TypeRef>()
                if (eatMark(":")) do { if (t.word("class")) next() else supers += type() } while (eatMark(","))
                val w = where()
                mark("{")
                val members = ArrayList<Decl>()
                plain(false) { while (!eatMark("}")) { if (eatMark(";")) continue; if (!startsDecl()) fail("a declaration is expected here, not $t"); members += decl() } }
                TypeD(o.pos, if (o.text == "actor") "class" else o.text, n, g, supers, w, members, marks, mods, on, (from until i).mapNotNull { x -> ts[x].takeIf { it.kind == K.Name }?.text }.toSet())
            }
            else -> fail("a declaration is expected here, not $o")
        }
    }

    private fun generics(): List<Generic> {
        if (!eatOp("<")) return emptyList()
        val all = ArrayList<Generic>()
        while (true) { val p = t.pos; val n = name(); val b = ArrayList<TypeRef>(); if (eatMark(":")) { b += bounds() }; all += Generic(n, b, p); if (!eatMark(",")) break }
        if (!eatHead('>')) fail("'>' is expected here, not $t")
        return all
    }

    /** P & Q: both of them */
    private fun bounds(): List<TypeRef> { val all = ArrayList<TypeRef>(); do { val a = ArrayList<TypeRef>(); if (t.word("AnyObject") || t.kind == K.Name && look(1).op("&")) { a += named() } else a += type(); all += a } while (eatOp("&")); return all.filterNot { it is NameRef && it.name == "Sendable" && all.size > 1 } }

    private fun where(): List<Where> {
        if (!eatWord("where")) return emptyList()
        val all = ArrayList<Where>()
        do { val a = type(); if (eatOp("==")) all += Where(a, true, type()) else { mark(":"); bounds().forEach { all += Where(a, false, it) } } } while (eatMark(","))
        return all
    }

    private fun params(bare: Boolean = false): List<Param> = plain(false) {
        mark("(")
        val all = ArrayList<Param>()
        while (!t.mark(")")) {
            val marks = ArrayList<Mark>()
            while (t.kind == K.At) { val a = next(); marks += Mark(a.text, emptyList(), a.pos) }
            val p = t.pos; val a = anyName(); val b = if (t.kind == K.Name) anyName() else null
            mark(":")
            while (t.kind == K.At) { val m = next(); marks += Mark(m.text, emptyList(), m.pos); if (t.mark("(") && (!t.spaceBefore || m.text == "convention")) brackets() }
            manners(); val shared = t.word("inout"); val ty = type()
            val many = if (t.op("...")) { next(); true } else false
            all += Param(if (a == "_") null else if (bare && b == null) null else a, b ?: a, ty, if (eatOp("=")) expr() else null, marks, shared, many, p)
            if (!eatMark(",")) break
        }
        mark(")"); all
    }

    private fun function(p: Pos, name: String, marks: List<Mark>, mods: Set<String>, failable: Boolean = false): FuncD {
        val g = generics(); val ps = params()
        val throws = effects()
        val r = if (eatOp("->")) type() else null
        val w = where()
        return FuncD(p, name, g, ps, r, throws, w, if (t.mark("{")) block() else null, marks, mods, failable)
    }

    /** get, set, willSet, didSet */
    private fun accessors(observed: Boolean): Array<Accessor?> {
        val r = arrayOfNulls<Accessor>(4)
        val named = attempt {
            mark("{")
            var any = false
            while (!t.mark("}")) {
                while (t.kind == K.At || t.word("mutating") || t.word("nonmutating")) next()
                val at = listOf("get", "set", "willSet", "didSet").indexOf(t.text)
                if (at < 0 || t.kind != K.Name || !(look(1).mark("{") || look(1).mark("(") || look(1).mark("}") || look(1).word("set") || look(1).word("nonmutating") || look(1).word("throws") || look(1).word("async"))) return@attempt null
                next(); any = true
                val param = if (eatMark("(")) name().also { mark(")") } else null
                effects()
                r[at] = Accessor(param, if (t.mark("{")) block() else null)
            }
            next(); if (any) true else null
        }
        if (named == null) { r.fill(null); if (observed) fail("willSet or didSet is expected here"); r[0] = Accessor(null, block()) }
        return r
    }

    private fun variable(marks: List<Mark>, mods: Set<String>): Decl {
        val o = next(); val mutable = o.text == "var"
        val all = ArrayList<VarD>()
        do {
            val p = t.pos
            val pat = pattern(mutable, false)
            val ty = if (eatMark(":")) type() else null
            val init = if (eatOp("=")) expr() else null
            val a = if (t.mark("{") && !t.fresh) accessors(init != null) else arrayOfNulls(4)
            all += VarD(p, (pat as? VarP)?.name ?: "", pat, mutable, ty, init, a[0], a[1], a[2], a[3], marks, mods)
        } while (eatMark(","))
        // let a, b: Int gives its type to the ones before
        if (all.size == 1) return all[0]
        val last = all.last().type
        return ManyD(o.pos, all.map { if (it.type == null && it.init == null) VarD(it.pos, it.name, it.pat, it.mutable, last, null, null, null, null, null, marks, mods) else it })
    }

    companion object {
        const val RANGE = 65
        const val CAST = 60
        private val POWERS = mapOf("<<" to 90, ">>" to 90, "&<<" to 90, "&>>" to 90, "*" to 80, "/" to 80, "%" to 80, "&*" to 80, "&" to 80, "+" to 70, "-" to 70, "&+" to 70, "&-" to 70, "|" to 70, "^" to 70, "..." to RANGE, "..<" to RANGE, "??" to 50, "<" to 40, "<=" to 40, ">" to 40, ">=" to 40, "==" to 40, "!=" to 40, "===" to 40, "!==" to 40, "~=" to 40, "&&" to 30, "||" to 20)
        val SETS = setOf("=", "+=", "-=", "*=", "/=", "%=", "|=", "&=", "^=", "<<=", ">>=", "&+=", "&-=", "&*=")
        private val MANNERS = setOf("borrowing", "consuming", "sending", "isolated", "__owned", "__shared", "nonisolated", "_const")
        private val DECLS = setOf("let", "var", "func", "struct", "class", "enum", "protocol", "extension", "typealias", "associatedtype", "subscript", "case", "deinit", "actor")
        private val MODS = setOf("public", "private", "fileprivate", "internal", "open", "static", "class", "final", "override", "mutating", "nonmutating", "lazy", "weak", "unowned", "required", "convenience", "dynamic", "indirect", "prefix", "postfix", "infix", "nonisolated", "isolated", "package", "consuming", "borrowing", "__consuming", "distributed", "_resultDependsOnSelf")
        private val RESERVED = setOf("let", "var", "func", "struct", "class", "enum", "protocol", "extension", "if", "else", "guard", "switch", "case", "default", "for", "in", "while", "repeat", "return", "break", "continue", "fallthrough", "throw", "try", "do", "catch", "defer", "where", "is", "as", "import", "nil", "true", "false")
    }
}

/** `var a = 1, b = 2` */
class ManyD(override val pos: Pos, val all: List<VarD>) : Decl() { override val name get() = ""; override val marks get() = emptyList<Mark>(); override val mods get() = emptySet<String>() }
