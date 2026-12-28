package swift2java

/**
 * Turns Swift into Java. Every type becomes a class with getters and setters, what lies outside of them goes into [main].
 * The classes stand on the small library com.akezhan.swift.
 */
class Translator(pkg: String, main: String = "Main") : Stmts(pkg, main) {
    val problems = ArrayList<SwiftProblem>()
    private val out = LinkedHashMap<String, String>()
    private val outside = LinkedHashMap<String, ArrayList<String>>() // methods which extensions add to types of the library
    private val script = ArrayList<Stmt>()
    private val members = ArrayList<() -> Unit>()

    /** File name to Swift in, file name to Java out. Throws the first problem unless [collect]. */
    fun run(files: Map<String, String>): Map<String, String> {
        val signs = HashMap<String, Int>()
        for (n in PRELUDE) read(Parser(Lexer(n, javaClass.getResource("/swift2java/$n")!!.readText()).read()).file(n), true)
        settle()
        val units = files.map { (n, t) -> Lexer(n, t).read() }.let { l -> l.forEach { scan(it, signs) }; files.keys.zip(l).map { (n, t) -> Parser(t, signs).file(n) } }
        val loose = units.filter { u -> u.stmts.any { it !is DeclS } }
        units.forEach { read(it, false) }
        settle()
        for (t in all.filter { !it.library } + globals) for (l in t.members.values) if (l.size > 1) l.filter { it.function && !it.enumCase }.groupBy { m -> m.java + m.params.map { p -> if (p.many) "SwiftArray" else if (p.shared) "Ref" else jt(p.type).substringBefore('<') } }
            .values.forEach { same -> same.drop(1).forEachIndexed { i, m -> m.apart = "$${i + 2}" } }
        // func setTitle(_:) next to var title: the setter has that name, too
        for (t in all.filter { !it.library }) { val taken = t.members.values.flatten().filter { !it.function }.map { "set" + it.java.removeSuffix("_").cap() }.toSet(); t.members.values.flatten().filter { it.function && it.params.size == 1 && it.java in taken }.forEach { it.apart = "$" + "f" } }
        try {
            for (t in all) if (!t.library && t.outer == null) guarded { out["${t.name}.java"] = file(type(t)) }
            guarded { mainClass(loose) }
            for ((n, l) in outside) out["$n.java"] = file(listOf("public final class $n {") + l + "}")
        } catch (p: SwiftProblem) { problems += p }
        if (problems.isNotEmpty()) throw problems[0]
        return out
    }

    private fun guarded(f: () -> Unit) { try { f() } catch (p: SwiftProblem) { problems += p; lines = ArrayList() } }

    /** Operators may be used before the file which declares them. */
    private fun scan(t: List<Token>, signs: MutableMap<String, Int>) { for (i in 0 until t.size - 3) if (t[i].text == "infix" && t[i + 1].text == "operator") signs[t[i + 2].text] = 55 }

    // ---- what is there ----

    private fun read(u: Unit_, library: Boolean) {
        for (s in u.stmts) if (s is DeclS) declare(s.decl, null, library)
        for (s in u.stmts) if (s is DeclS && s.decl is TypeD && s.decl.kind == "extension") extensions += s.decl to library
        val g = if (library) libraryGlobals else globals
        for (s in u.stmts) if (s is DeclS) global(s.decl, g, library, u.stmts.any { it !is DeclS })
        for (s in u.stmts) if (!library && s !is DeclS) script += s
    }
    private val extensions = ArrayList<Pair<TypeD, Boolean>>()

    private fun global(d: Decl, g: TypeInfo, library: Boolean, loose: Boolean) {
        when (d) {
            is ManyD -> d.all.forEach { global(it, g, library, loose) }
            is VarD, is FuncD -> later { member(d, g, null, library)?.forEach { it.fixed = true; g.add(it) } }
            else -> {}
        }
    }

    private fun later(f: () -> Unit) { members += f }

    private fun declare(d: Decl, outer: TypeInfo?, library: Boolean) {
        when (d) {
            is AliasD -> if (d.name.isNotEmpty()) { if ("associatedtype" in d.mods) fail(d.pos, "associated types are not supported; use a generic type"); (outer?.aliases ?: aliases)[d.name] = d }
            is TypeD -> if (d.kind != "extension") {
                val t = TypeInfo(d.name, d.kind, outer, d.pos, library)
                t.java = javaWord(d.name); t.box = t.java
                d.marks.firstOrNull { it.name == "java" }?.let { m -> val a = m.args.map { (it.value as TextE).parts[0] as String }; t.java = a[0]; t.box = a[1]; t.helper = a.getOrNull(2) }
                if (d.marks.any { it.name == "node" }) { t.java = "Node"; t.box = "Node" }
                t.observable = d.marks.any { it.name == "Observable" }
                t.parts += d
                if (outer != null) outer.types[d.name] = t else { val old = types[d.name]; if (old != null && !old.library) fail(d.pos, "the type '${d.name}' is there twice"); types[d.name] = t }
                all += t
                d.members.forEach { declare(it, t, library) }
            }
            is CaseD, is FuncD, is IndexD, is VarD, is ManyD -> {}
        }
    }

    private var settled = 0
    private fun settle() {
        val new = all.subList(settled, all.size).toList(); settled = all.size
        for ((d, library) in extensions) {
            val t = (resolve(d.on!!, Place(null, emptyMap())) as? Nom)?.decl ?: fail(d.pos, "this type cannot be extended")
            t.parts += d
            val n = all.size
            d.members.filter { it is TypeD || it is AliasD }.forEach { declare(it, t, library) }
        }
        val fresh = new + all.subList(settled, all.size); settled = all.size
        for (t in fresh) { t.parts[0].generics.forEach { g -> plain(g)?.let { t.plain[g.name] = it } }; t.generics = t.parts[0].generics.filter { it.name !in t.plain }.map { Par(it.name) } }
        for (t in fresh) t.parts[0].generics.filter { it.name !in t.plain }.forEachIndexed { i, g -> g.bounds.forEach { t.generics[i].bounds += resolve(it, around(t)) } }
        val parts = fresh.map { it to it.parts[0] } + extensions.map { (d, _) -> (resolve(d.on!!, Place(null, emptyMap())) as Nom).decl to d }
        for ((t, d) in parts) for (s in d.supers) {
            if (s is NameRef && s.name in setOf("Codable", "Sendable", "Encodable", "Decodable", "Actor", "Preview", "PreviewProvider")) continue
            val x = resolve(s, around(t))
            if (d.kind == "enum" && x is Nom && x.decl.library && (x.isA("String") || x.isA("Int") || x.isA("Double") || x.isA("Character"))) { t.raw = x; continue }
            if (d.kind == "extension" && t.library && !library(d) && x is Nom && !x.decl.library) fail(s.pos, "'${t.name}' of the library cannot be given a protocol of your own; wrap it into a struct")
            t.supers += x
        }
        members.forEach { it() }; members.clear()
        for ((t, d) in parts) fill(t, d)
        for (t in fresh) finish(t)
        extensions.clear()
    }
    private fun plain(g: Generic): T? = (g.bounds.singleOrNull() as? NameRef)?.name?.takeIf { it in setOf("View", "Shape", "ShapeStyle", "ButtonStyle") && types[it]?.library == true }?.let { Nom(types[it]!!, emptyList()) }
    private fun library(d: TypeD) = d.pos.file in PRELUDE

    private fun around(t: TypeInfo, d: TypeD? = null): Place {
        val same = d?.where?.filter { it.same }?.associate { (it.left as NameRef).name to it.right } ?: emptyMap()
        var p = t.outer?.let { around(it) }
        p = Place(t, t.generics.associate { it.name to it } + t.plain, p)
        if (same.isNotEmpty()) p = Place(t, same.mapValues { resolve(it.value, p!!) }, p)
        return p
    }

    private fun fill(t: TypeInfo, d: TypeD) {
        val at = around(t, d)
        for (m in d.members) {
            if (m is ManyD) m.all.forEach { x -> member(x, t, d, t.library && library(d), at)?.forEach(t::add) }
            else member(m, t, d, library(d), at)?.forEach(t::add)
        }
    }

    private fun views(m: Member) = (m.decl as? FuncD)?.generics?.mapNotNull { g -> plain(g)?.let { g.name to it } }?.toMap() ?: emptyMap()
    private fun needs(w: List<Where>, at: Place) = w.map { resolve(it.left, at) to resolve(it.right, at) }

    private fun member(d: Decl, t: TypeInfo, part: TypeD?, library: Boolean, place: Place? = null): List<Member>? {
        val global = t === globals || t === libraryGlobals
        val at = place ?: Place(null, emptyMap())
        val ext = part != null && part.kind == "extension"
        val code = d.marks.firstOrNull { it.name == "code" }?.args?.map { (it.value as TextE).parts[0] as String }
        fun new(name: String): Member = Member(name, t, d.pos).also { m ->
            m.decl = d; m.unit = part
            m.fixed = global || "static" in d.mods || "class" in d.mods
            m.code = code?.get(0); m.setCode = code?.getOrNull(1)
            if (ext) { m.needs = part!!.where.map { w -> val p = Place(t, t.generics.associateBy { it.name }, t.outer?.let { around(it) }); resolve(w.left, p) to resolve(w.right, p) } }
            m.outside = !library && ext && (t.library || t.kind == "protocol")
            if (m.outside) m.holder = t.name + "Ext"
            m.requirement = t.kind == "protocol" && !ext
            if (library && t.library && m.code == null) shortcut(m, d, t)
        }
        when (d) {
            is VarD -> {
                val m = new(d.name); if (d.name.isEmpty()) { if (global) return null; fail(d.pos, "a pattern does not belong here") }
                val w = d.marks.firstOrNull { it.name in WRAPPERS }?.name
                d.marks.firstOrNull { it.name !in WRAPPERS && it.name !in SILENT }?.let { fail(it.pos, "@${it.name} is not supported") }
                m.computed = d.get != null; m.observed = d.didSet != null || d.willSet != null
                m.settable = if (d.get != null || (t.library && library)) d.set != null else d.mutable
                m.wrapper = when (w) { "StateObject" -> "StateObject"; "ObservationIgnored", null -> if (w == null && t.observable && d.mutable && !m.computed && !m.fixed) "Published" else null; "ObservedObject", "Bindable" -> null; else -> w }
                if (m.wrapper == "StateObject") m.settable = false
                m.lazyType = { d.type?.let { resolve(it, at) } ?: guess(d, m, t, at) }
                if (d.marks.any { it.name == "ViewBuilder" } && d.get == null) { val x = m.lazyType!!; m.lazyType = { val f = x(); if (f is Fn) Fn(f.params, CONTENT, f.shares, true) else f } }
                return listOf(m)
            }
            is FuncD -> {
                val m = new(d.name); m.function = true; m.failable = d.failable
                if (d.name == "init") m.fixed = true
                if (d.name[0].let { !it.isLetter() && it != '_' }) m.fixed = true
                val plain = if (library) emptyMap() else d.generics.mapNotNull { g -> plain(g)?.let { g.name to it } }.toMap()
                m.generics = d.generics.filter { it.name !in plain }.map { Par(it.name) }
                val p = Place(at.type, m.generics.associateBy { it.name } + plain, at)
                d.generics.filter { it.name !in plain }.forEachIndexed { i, g -> g.bounds.forEach { m.generics[i].bounds += resolve(it, p) } }
                val same = d.where.filter { it.same }
                m.needs = m.needs + needs(d.where, p)
                if (d.where.isNotEmpty()) d.where.filter { !it.same }.forEach { w -> val l = resolve(w.left, p); if (l is Par && l in m.generics) l.bounds += resolve(w.right, p) }
                m.changes = "mutating" in d.mods
                m.params = d.params.map { x ->
                    val b = x.marks.any { it.name == "ViewBuilder" }
                    val ty = resolve(x.type!!, p).let { r -> if (b && r is Fn) Fn(r.params, CONTENT, r.shares, true) else r }
                    ParamInfo(x.label, x.name, ty, x.default, x.many, x.shared, b)
                }
                m.type = d.ret?.let { resolve(it, p) } ?: VOID
                if (m.outside && !ext) m.outside = false
                return listOf(m)
            }
            is IndexD -> {
                val m = new("subscript"); m.function = true; m.settable = d.set != null
                m.params = d.params.map { ParamInfo(it.label, it.name, resolve(it.type!!, at), it.default, it.many, false, false) }
                m.type = resolve(d.ret, at)
                return listOf(m)
            }
            is CaseD -> return d.cases.map { c ->
                Member(c.name, t, c.pos).also { m -> m.fixed = true; m.enumCase = true; m.function = c.parts.isNotEmpty(); m.type = t.self; m.decl = d; m.params = c.parts.map { ParamInfo(it.label, it.name, resolve(it.type!!, at), it.default, false, false, false) } }
            }
            else -> return null
        }
    }

    /** Members of the library without @code go by the kind of their type. */
    private fun shortcut(m: Member, d: Decl, t: TypeInfo) {
        val marks = t.parts[0].marks.map { it.name }
        val mod = d.marks.any { it.name == "mod" }
        if ("words" in marks) m.code = "\"${m.name}\""
        else if (d is FuncD && (mod || "node" in marks)) {
            val n = (if (d.name == "init") t.name else d.name) + d.params.mapNotNull { it.label }.joinToString("") { it.cap() }.replaceFirstChar { it.lowercase() }
            val a = d.params.indices.joinToString("") { ", $$it" }
            m.code = if (d.name == "init") "Node.of(\"$n\"$a)" else "Node.mod(\$self, \"$n\"$a)"
        } else if (t.helper != null && d is VarD && "static" !in d.mods) m.code = "${t.helper}.${javaWord(d.name)}(\$self)"
    }

    /** The type of `let x = …`. */
    private fun guess(d: VarD, m: Member, t: TypeInfo, place: Place): T {
        (d.marks.firstOrNull { it.name == "Environment" }?.args?.singleOrNull()?.value as? PathE)?.let { p -> types["EnvironmentValues"]!!.members[p.steps[0]]?.firstOrNull()?.let { return it.type } ?: fail(p.pos, "\\.${p.steps[0]} is not supported") }
        val init = d.init ?: fail(d.pos, "the type of '${d.name}' is missing")
        val a = at; val s = me; val l = locals; val r = result; val b = building
        at = place; me = null; locals = listOf(HashMap()); building = false
        try { val v = into { ev(init) }.second; if (v.type.open) fail(d.pos, "the type of '${d.name}' is missing"); return v.type.real() } finally { at = a; me = s; locals = l; result = r; building = b }
    }

    /** Adds what Swift makes by itself: init, rawValue, allCases, id. */
    private fun finish(t: TypeInfo) {
        if (!finished.add(t)) return
        if (t.library) return
        fun add(n: String, f: Member.() -> Unit) { val m = Member(n, t, t.pos); m.f(); t.add(m) }
        val body = t.parts[0]
        for (l in t.members.values) for (m in l) if (m.wrapper == null && t.kind != "protocol" && conforms(t.self, "ObservableObject") && (m.decl as? VarD)?.marks?.any { it.name == "Published" } == true) m.wrapper = "Published"
        if (t.kind == "struct" && body.members.none { it is FuncD && it.name == "init" }) add("init") {
            fixed = true; function = true; type = VOID
            params = stored(t).filter { m -> val v = m.decl as VarD; m.wrapper !in setOf("Environment", "EnvironmentObject", "AppStorage") && !(v.init != null && !v.mutable) && "lazy" !in v.mods && !("private" in v.mods && v.init != null) }.map { m ->
                val v = m.decl as VarD
                ParamInfo(m.name, m.name, if (m.wrapper == "Binding") binding(m.type) else m.type, v.init ?: if (m.type.real() is Opt && v.mutable) NilE(v.pos) else null, false, false, false)
            }
        }
        if (t.kind == "class" && body.members.none { it is FuncD && it.name == "init" }) {
            val up = above(t)
            val from = up?.let { finishClass(it); it.members["init"] } ?: emptyList()
            if (from.isEmpty()) add("init") { fixed = true; function = true; type = VOID }
            else from.forEach { u -> add("init") { fixed = true; function = true; type = VOID; params = u.params; failable = u.failable; observed = true } }
        }
        if (t.kind == "enum") {
            val cases = t.members.values.flatten().filter { it.enumCase }
            if (t.raw != null) {
                add("rawValue") { type = t.raw!!; computed = true }
                add("init") { fixed = true; function = true; failable = true; type = VOID; params = listOf(ParamInfo("rawValue", "rawValue", t.raw!!, null, false, false, false)) }
            }
            if (cases.none { it.function }) add("allCases") { fixed = true; computed = true; type = array(t.self) }
        }
        for (m in t.members.values.flatten()) if (m.changes && t.kind == "enum") m.holder = t.javaPath
    }
    private val finished = HashSet<TypeInfo>()
    private fun finishClass(t: TypeInfo) { if (t.members["init"] == null) finish(t) }

    private fun above(t: TypeInfo) = t.supers.firstOrNull { it is Nom && it.decl.kind == "class" && !it.decl.library }?.let { (it as Nom).decl }

    private fun stored(t: TypeInfo) = t.members.values.flatten().filter { !it.function && !it.computed && !it.fixed && !it.enumCase && !it.outside && !it.watchesAbove() }
    /** `override var x: Int { didSet { … } }`: the value lies in the class above. */
    private fun Member.watchesAbove() = observed && (decl as? VarD)?.let { "override" in it.mods && it.init == null } == true

    // ---- classes ----

    private fun <R> inType(p: Place, self: V?, f: () -> R): R {
        val a = at; val s = me; val u = used; val l = locals; val r = result; val b = building; val m = meMutable; val e = meRef; val i = inMethod
        at = p; me = self; used = hashSetOf("self"); locals = listOf(HashMap()); building = false; meMutable = false; meRef = null; inMethod = true
        try { return apart(f) } finally { at = a; me = s; used = u; locals = l; result = r; building = b; meMutable = m; meRef = e; inMethod = i }
    }

    private fun pars(p: List<Par>): String = if (p.isEmpty()) "" else p.joinToString(", ", "<", "> ") { g -> val b = g.bounds.filter { !(it is Nom && it.decl.library) }; g.name + if (b.isEmpty()) "" else " extends " + b.joinToString(" & ") { jt(it) } }

    private fun type(t: TypeInfo): List<String> = into {
        val g = pars(t.generics).trim()
        val own = t.supers.filter { it is Nom && (!it.decl.library || it.decl.name in setOf("View", "ViewModifier", "ButtonStyle")) }
        val face = own.filter { (it as Nom).decl.kind == "protocol" }.map { val n = it as Nom; if (n.decl.name == "ButtonStyle" && n.decl.library) "ButtonStyle" else jt(n) }.toMutableList()
        val up = own.firstOrNull { (it as Nom).decl.kind == "class" }
        val self = t.self
        val nested = if (t.outer != null) "static " else ""
        if (t.kind == "protocol") {
            line("public ${nested}interface ${t.java}$g${if (face.isEmpty()) "" else " extends " + face.joinToString(", ")} {")
            for (m in t.members.values.flatten()) if (m.requirement) {
                if (m.fixed && !(m.name[0].isLetter())) continue
                if (m.fixed) fail(m.pos, "static requirements and init in a protocol are not supported")
                if (m.function) line("${pars(m.generics)}${jt(m.type)} ${m.java}(${signature(m, m.params.map { javaWord(it.name) })});")
                else { line("${jt(m.type)} ${getter(m)}();"); if (m.settable) line("void ${setter(m)}(${jt(m.type)} value);") }
            }
            t.types.values.forEach { lines.addAll(type(it)) }
            line("}")
            outsideOf(t)
            return@into
        }
        if (t.kind == "struct") face += "Value<${jt(self)}>"
        if (conforms(self, "Comparable") && t.members.containsKey("<")) face += "Ordered"
        val open = if (t.kind == "class" && "final" !in t.parts[0].mods || t.kind == "enum") "" else "final "
        line("public $nested$open" + "class ${t.java}$g${if (up == null) "" else " extends ${jt(up)}"}${if (face.isEmpty()) "" else " implements " + face.joinToString(", ")} {")
        if (t.kind == "enum") cases(t)
        val place = around(t)
        val fields = stored(t)
        for (m in fields) field(m)
        if (t.kind != "enum") line("${if (t.kind == "class") "protected " else ""}${t.java}() {}")
        for (m in t.members.values.flatten().toList()) guarded { val keep = lines; try { if (!m.outside && !m.enumCase) member(t, m, place) } catch (p: SwiftProblem) { lines = keep; throw p } }
        if (t.kind != "enum") defaults(t, fields, place)
        if (t.kind == "struct") value(t, fields)
        if (t.kind == "class") same(t, fields)
        if (conforms(self, "View") && fields.any { it.wrapper in STATES }) {
            line("@Override public void install$(Host h) {")
            fields.filter { it.wrapper in STATES }.forEachIndexed { i, m -> line(when (m.wrapper) {
                "EnvironmentObject" -> "${m.java}$ = h.object(${raw(m.type)}.class);"
                "Environment" -> { val key = ((m.decl as VarD).marks.first { it.name == "Environment" }.args[0].value as PathE).steps[0]; "${m.java}$ = ${if (hasBrackets(jt(m.type, true))) "Rt.<${jt(m.type, true)}>cast(h.environment(\"$key\"))" else "(${jt(m.type, true)}) h.environment(\"$key\")"};" }
                else -> "${m.java}$ = h.state($i, ${m.java}$);" }) }
            line("}")
        }
        bridges(t, place)
        t.types.values.forEach { lines.addAll(type(it)) }
        line("}")
        outsideOf(t)
    }.first

    private fun hasBrackets(s: String) = s.contains('<')

    private fun signature(m: Member, names: List<String>) = m.params.mapIndexed { i, p -> (if (p.shared) "Ref<${jt(p.type, true)}>" else if (p.many) "SwiftArray<${jt(p.type, true)}>" else jt(p.type)) + " " + names[i] }.joinToString(", ")

    private fun boxOf(m: Member) = when (m.wrapper) { "Binding" -> "Binding<${jt(m.type, true)}>"; "State", "Published", "AppStorage", "StateObject" -> "State<${jt(m.type, true)}>"; else -> jt(m.type) }

    private fun field(m: Member) {
        val v = m.decl as VarD
        if (m.wrapper != null && m.wrapper !in WRAPPERS) fail(m.pos, "@${m.wrapper} is not supported")
        if ("lazy" in v.mods) line("private boolean ${m.java}Made$;")
        line("${boxOf(m)} ${m.java}$;")
    }

    private fun member(t: TypeInfo, m: Member, place: Place) {
        val d = m.decl
        val at = if (m.unit != null && m.unit!!.where.any { it.same }) around(t, m.unit) else place
        val self = V("this", at.type!!.self, true, true, calm = true)
        when {
            d is VarD && m.fixed -> static(m, at, "${t.java}")
            d is VarD && m.computed -> { inType(at, self) { getter(m, d, "public ${jt(m.type)} ${getter(m)}()") }; if (d.set != null) inType(at, self) { meMutable = true; setter(m, d, "public void ${setter(m)}") } }
            d is VarD -> stored(t, m, d, at, self)
            m.name == "init" -> if (t.kind == "enum" && d == null) raws(t) else init(t, m, at)
            d is FuncD -> function(t, m, d, at)
            d is IndexD -> index(m, d, at, self)
            m.name == "rawValue" || m.name == "allCases" -> {}
        }
    }

    private fun getter(m: Member, d: VarD, head: String) {
        result = Result(m.type)
        val build = d.marks.any { it.name == "ViewBuilder" } || (m.name == "body" && m.type.isA("View"))
        val (l, done) = into { code(d.get!!.body ?: fail(d.pos, "'${d.name}' has no body"), m.type, build) }
        if (!done && !m.type.void()) fail(d.pos, "'${d.name}' does not always return a value")
        line("$head {"); lines.addAll(l); line("}")
    }

    private fun setter(m: Member, d: VarD, head: String, first: String = "") {
        val n = fresh(d.set!!.param ?: "newValue"); locals.last()[d.set.param ?: "newValue"] = Local(n, m.type, false, false)
        result = Result(VOID)
        Walk().body(emptyList(), d.set.body!!)
        line("$head($first${jt(m.type)} $n) {"); body(d.set.body); line("}")
    }

    /** The body of a function or getter. */
    private fun code(b: List<Stmt>, type: T, build: Boolean, params: List<Param> = emptyList()): Boolean {
        Walk().body(params, b)
        if (type.isA("View") && b.none { it is ReturnS } && (build || b.size != 1 || b[0] !is ExprS) && !(b.size == 1 && b[0] is ExprS && (b[0] as ExprS).value !is IfE)) {
            if (build) { val n = fresh("b"); val (l, _) = into { build(b, n) }; line("return Views.of($n -> {"); lines.addAll(l); line("});"); return true }
        }
        val s = value(b, type)
        val one = s.singleOrNull()
        if (one is ExprS && !type.void() && one.value !is SetE) return body(listOf(ReturnS(one.pos, one.value)))
        return body(s)
    }

    private fun static(m: Member, at: Place, on: String) {
        val d = m.decl as VarD; val g = getter(m)
        if (m.computed) { inType(at, null) { getter(m, d, "public static ${jt(m.type)} $g()") }; if (d.set != null) inType(at, null) { setter(m, d, "public static void ${setter(m)}") }; return }
        inType(at, null) {
            val (l, v) = into { d.init?.let { evTo(it, m.type) } }
            if (l.isEmpty()) line("static ${jt(m.type)} ${m.java}$${if (v == null) "" else " = ${bare(v)}"};")
            else { line("static ${jt(m.type)} ${m.java}$;"); line("static {"); lines.addAll(l); line("${m.java}$ = ${bare(v!!)};"); line("}") }
        }
        line("public static ${jt(m.type)} $g() { return ${m.java}$; }")
        if (m.settable) if (m.observed) inType(at, null) { observed(m, d, "public static void ${setter(m)}(${jt(m.type)} value)", "${m.java}$") } else line("public static void ${setter(m)}(${jt(m.type)} value) { ${m.java}$ = value; }")
    }

    private fun stored(t: TypeInfo, m: Member, d: VarD, at: Place, self: V) {
        val j = jt(m.type); val f = "${m.java}$"
        if (m.watchesAbove()) return inType(at, self) { observed(m, d, "@Override public void ${setter(m)}($j value)", "super.${getter(m)}()", "super.${setter(m)}(%s);") }
        val over = ""
        if ("lazy" in d.mods) {
            inType(at, self) { val (l, v) = into { evTo(d.init ?: fail(d.pos, "a lazy variable needs a value"), m.type) }; line("public $j ${getter(m)}() {"); line("if (!${m.java}Made$) {"); lines.addAll(l); line("$f = ${bare(v)};"); line("${m.java}Made$ = true;"); line("}"); line("return $f;"); line("}") }
            line("public void ${setter(m)}($j value) { $f = value; ${m.java}Made$ = true; }"); return
        }
        val boxed = m.wrapper in setOf("State", "Binding", "Published", "AppStorage", "StateObject")
        line("${over}public $j ${getter(m)}() { return $f${if (boxed) ".get()" else ""}; }")
        if (!m.settable) return
        val set = if (boxed) "$f.set(%s);" else "$f = %s;"
        if (m.observed) inType(at, self) { observed(m, d, "public void ${setter(m)}($j value)", if (boxed) "$f.get()" else f, set) }
        else line("public void ${setter(m)}($j value) { ${set.replace("%s", "value")} }")
    }

    private fun observed(m: Member, d: VarD, head: String, get: String, set: String = "$get = %s;") {
        val v = fresh("value"); result = Result(VOID); meMutable = true
        line("${head.replace(" value)", " $v)")} {")
        d.willSet?.let { a -> val n = a.param ?: "newValue"; Walk().body(emptyList(), a.body!!); locals.last()[n] = Local(v, m.type, false, false); line("{"); body(a.body); line("}") }
        if (d.didSet != null) { val o = fresh(d.didSet.param ?: "oldValue"); line("final ${jt(m.type)} $o = ${own(V(get, m.type, true), true)};"); line(set.replace("%s", v)); locals.last()[d.didSet.param ?: "oldValue"] = Local(o, m.type, false, false); Walk().body(emptyList(), d.didSet.body!!); body(d.didSet.body) } else line(set.replace("%s", v))
        line("}")
    }

    private fun params(m: Member, d: List<Param>?): List<String> = m.params.mapIndexed { i, p -> fresh(p.name).also { locals.last()[p.name] = Local(it, if (p.many) array(p.type) else p.type, p.shared, p.shared) } }

    private fun function(t: TypeInfo, m: Member, d: FuncD, place: Place) {
        val p = Place(place.type, m.generics.associateBy { it.name } + views(m), place)
        // an enum is what it is: a method which changes it is given the box in which it lies
        val apart = m.changes && t.kind == "enum"
        val self = if (m.fixed && d.name != "init") null else V(if (apart) "self.value" else "this", t.self, true, true, calm = true)
        inType(p, self) {
            meMutable = m.changes || t.kind == "class"; if (apart) meRef = "self"
            result = Result(m.type)
            val n = params(m, d.params)
            val (l, done) = into { code(d.body ?: fail(d.pos, "'${d.name}' has no body"), m.type, d.marks.any { it.name == "ViewBuilder" }, d.params) }
            if (!done && !m.type.void()) fail(d.pos, "'${d.name}' does not always return a value")
            val g = if (apart) t.generics + m.generics else if (m.fixed && t.generics.isNotEmpty()) t.generics + m.generics else m.generics
            line("public ${if (m.fixed || apart) "static " else ""}${pars(g)}${jt(m.type)} ${m.java}(${(if (apart) listOf("final Ref<${jt(t.self)}> self") else emptyList()).plus(signature(m, n).ifEmpty { null }).filterNotNull().joinToString(", ")}) {")
            lines.addAll(l); line("}")
        }
    }

    private fun index(m: Member, d: IndexD, at: Place, self: V) {
        inType(at, self) {
            result = Result(m.type); val n = params(m, d.params)
            val (l, done) = into { code(d.get!!.body!!, m.type, false, d.params) }
            if (!done) fail(d.pos, "this subscript does not always return a value")
            line("public ${jt(m.type)} ${m.java}(${signature(m, n)}) {"); lines.addAll(l); line("}")
        }
        if (d.set != null) inType(at, self) {
            meMutable = true; result = Result(VOID); val n = params(m, d.params)
            val v = fresh(d.set.param ?: "newValue"); locals.last()[d.set.param ?: "newValue"] = Local(v, m.type, false, false)
            Walk().body(d.params, d.set.body!!)
            line("public void set${m.java.cap()}(${signature(m, n)}, ${jt(m.type)} $v) {"); body(d.set.body); line("}")
        }
    }

    private fun init(t: TypeInfo, m: Member, place: Place) {
        val d = m.decl as? FuncD
        val p = Place(place.type, m.generics.associateBy { it.name } + views(m), place)
        val g = t.generics + m.generics
        inType(p, V("this", t.self, true, true, calm = true)) {
            val n = params(m, d?.params)
            val back = if (m.failable) "boolean" else "void"
            val self = jt(t.self)
            val pub = "public"
            line("$pub static ${pars(g)}$self ${maker(m)}(${signature(m, n)}) {")
            line("final $self self = new ${self}();")
            if (m.failable) line("return self.${m.java}(${n.joinToString(", ")}) ? self : null;") else { line("self.${m.java}(${n.joinToString(", ")});"); line("return self;") }
            line("}")
            line("$back ${m.java}(${signature(m, n)}) {")
            val up = above(t)
            if (d == null) {
                line("defaults$${t.java}();")
                if (t.kind == "struct") m.params.forEachIndexed { i, x -> val f = t.members[x.name]!![0]; line("${f.java}$ = ${if (f.wrapper in setOf("State", "Published", "StateObject")) "State.of(${n[i]})" else n[i]};") }
                else if (m.observed) line("${if (m.failable) "return " else ""}super.${m.java}(${n.joinToString(", ")});")
                line("}")
                return@inType
            }
            val on = d.body!!
            var again = false; var above = false
            Reader { e -> if (e is CallE && e.of is DotE && e.of.name == "init") when ((e.of.base as? NameE)?.name) { "self" -> again = true; "super" -> above = true } }.all(on)
            if (!again) line("defaults$${t.java}();")
            building = true; meMutable = true; result = Result(VOID)
            Walk().body(d.params, on)
            val done = if (m.failable) into { body(on) }.let { (l, x) ->
                // `return nil` says that there is nothing
                l.forEach { line(if (it == "return null;") "return false;" else if (it == "return;") "return true;" else it) }; x
            } else body(on)
            if (!done && !again && !above && up != null) line("super.init();")
            if (!done && m.failable) line("return true;")
            line("}")
        }
    }

    private fun defaults(t: TypeInfo, fields: List<Member>, place: Place) {
        line("private void defaults$${t.java}() {")
        for (m in fields) {
            val d = m.decl as VarD
            if ("lazy" in d.mods) continue
            val name = "${m.java}$"
            inType(place, null) {
                used += "h"
                if (m.wrapper == "AppStorage") { val k = d.marks.first { it.name == "AppStorage" }.args[0].value; line("$name = Stores.state(${ev(k, STRING).code}, ${d.init?.let { evTo(it, m.type) } ?: "null"});"); return@inType }
                if (d.init == null) { if (m.wrapper in setOf("State", "Published") && m.type.real() is Opt) line("$name = State.of(null);"); return@inType }
                val v = evTo(d.init, m.type)
                line("$name = ${if (m.wrapper == "State" || m.wrapper == "Published") "State.of(${bare(v)})" else if (m.wrapper == "StateObject") "State.later(() -> ${bare(v)})" else bare(v)};")
            }
        }
        line("}")
    }

    /** copy, assign, equals, hashCode and toString of a struct. */
    private fun value(t: TypeInfo, f: List<Member>) {
        val self = jt(t.self); val any = t.java + if (t.generics.isEmpty()) "" else t.generics.joinToString(", ", "<", ">") { "?" }
        fun dup(m: Member, from: String): String = if (m.wrapper == null && m.type.valued()) own(V("$from.${m.java}$", m.type, true), true) else "$from.${m.java}$"
        line("@Override public $self copy() {"); line("final $self r = new ${self}();"); line("r.assign$(this);"); line("return r;"); line("}")
        line("void assign$(final $self o) {"); f.forEach { m -> line("${m.java}$ = ${dup(m, "o")};"); if ("lazy" in (m.decl as VarD).mods) line("${m.java}Made$ = o.${m.java}Made$;") }; line("}")
        equal(t, f, any)
        if (conforms(t.self, "CustomStringConvertible") && t.members.containsKey("description")) line("@Override public String toString() { return getDescription(); }")
        else line("@Override public String toString() { return \"${t.name}(\"${f.withIndex().joinToString("") { (i, m) -> " + \"${if (i > 0) ", " else ""}${if (lazy(m)) "\$__lazy_storage_\$_" else ""}${m.name}: \" + ${if (lazy(m)) "Rt.debugOptional(${m.java}Made$ ? ${m.java}$ : null)" else "${if (m.type.real() is Opt) "Rt.debugOptional" else "Rt.debug"}(${m.java}$)"}" }} + \")\"; }")
    }
    private fun lazy(m: Member) = "lazy" in (m.decl as VarD).mods

    private fun equal(t: TypeInfo, f: List<Member>, any: String) {
        val own = t.members["=="]?.firstOrNull { it.function && !it.outside }
        if (own != null) line("@Override public boolean equals(Object o) { return o instanceof ${t.java} && ${own.java}(this, Rt.<${jt(t.self)}>cast(o)); }")
        else if (conforms(t.self, "Equatable")) line("@Override public boolean equals(Object x) { return x instanceof ${t.java}${if (f.isEmpty()) "" else " && " + f.joinToString(" && ") { "Rt.eq(${it.java}$, (($any) x).${it.java}$)" }}; }")
        if (own != null || conforms(t.self, "Hashable") || conforms(t.self, "Equatable")) {
            val h = t.members["hash"]?.firstOrNull { it.function }
            if (h != null) line("@Override public int hashCode() { final Ref<Hasher> h = new Ref<>(new Hasher()); ${h.java}(h); return h.value.hashCode(); }")
            else line("@Override public int hashCode() { return ${if (own != null) "0" else "java.util.Objects.hash(${f.joinToString(", ") { it.java + "$" }})"}; }")
        }
        if (conforms(t.self, "Comparable")) t.members["<"]?.firstOrNull { !it.outside }?.let { line("@Override public boolean isLess(Object o) { return ${it.java}(this, Rt.<${jt(t.self)}>cast(o)); }") }
    }

    private fun same(t: TypeInfo, f: List<Member>) {
        if (t.members["=="] != null) equal(t, f, t.java)
        if (t.members.containsKey("description") && conforms(t.self, "CustomStringConvertible")) line("@Override public String toString() { return getDescription(); }")
        else if (above(t) == null || true) line("@Override public String toString() { return \"$main.${t.path}\"; }")
    }

    // ---- enums ----

    private fun cases(t: TypeInfo) {
        val c = t.members.values.flatten().filter { it.enumCase }
        val g = t.generics.joinToString(", ") { it.name }.let { if (it.isEmpty()) "" else "<$it>" }
        val w = if (t.generics.isEmpty()) "" else t.generics.joinToString(", ", "<", ">") { "?" }
        line("public final int tag;"); line("private final String name$;")
        line("private ${t.java}(int tag, String name) { this.tag = tag; name$ = name; }")
        c.forEachIndexed { i, m ->
            if (!m.function) line("public static final ${t.java}$w ${m.java} = new ${t.java}${if (g.isEmpty()) "" else "<Object${", Object".repeat(t.generics.size - 1)}>"}($i, ${quote(m.name)});")
            else {
                val n = caseClass(m); val p = m.params
                line("public static final class $n$g extends ${t.java}$g {")
                p.forEachIndexed { j, x -> line("public final ${jt(x.type)} v$j;") }
                line("$n(${p.indices.joinToString(", ") { "${jt(p[it].type)} v$it" }}) { super($i, ${quote(m.name)}); ${p.indices.joinToString(" ") { "this.v$it = v$it;" }} }")
                line("@Override Object[] parts$() { return new Object[] { ${p.indices.joinToString(", ") { "v$it" }} }; }")
                line("@Override public String toString() { ${if (conforms(t.self, "CustomStringConvertible") && t.members.containsKey("description")) "return getDescription();" else "return ${quote(m.name + "(")}${p.withIndex().joinToString("") { (j, x) -> " + ${quote((if (j > 0) ", " else "") + (x.label?.let { "$it: " } ?: ""))} + ${if (x.type.real() is Opt) "Rt.debugOptional" else "Rt.debug"}(v$j)" }} + \")\";"} }")
                line("}")
                line("public static ${pars(t.generics)}${t.java}$g ${m.java}(${p.indices.joinToString(", ") { "${jt(p[it].type)} v$it" }}) { return new $n${if (g.isEmpty()) "" else "<>"}(${p.indices.joinToString(", ") { "v$it" }}); }")
            }
        }
        line("Object[] parts$() { return Rt.NONE; }")
        if (c.any { it.function }) {
            line("@Override public boolean equals(Object o) { return this == o || (o instanceof ${t.java} && ((${t.java}$w) o).tag == tag && java.util.Arrays.deepEquals(parts$(), ((${t.java}$w) o).parts$())); }")
            line("@Override public int hashCode() { return tag * 31 + java.util.Arrays.deepHashCode(parts$()); }")
        } else line("public static SwiftArray<${t.java}$w> getAllCases() { return SwiftArray.of(${c.joinToString(", ") { it.java }}); }")
        if (conforms(t.self, "CustomStringConvertible") && t.members.containsKey("description")) line("@Override public String toString() { return getDescription(); }") else line("@Override public String toString() { return name$; }")
        t.members["<"]?.firstOrNull()?.let { if (conforms(t.self, "Comparable")) line("@Override public boolean isLess(Object o) { return ${it.java}(this, (${t.java}) o); }") }
        t.raw?.let { r ->
            line("public ${jt(r)} getRawValue() {"); line("switch (tag) {")
            var next = 0L
            c.forEachIndexed { i, m ->
                val e = (m.decl as CaseD).cases.first { it.name == m.name }.raw
                val v = if (e != null) ev(e, r).code.also { x -> x.removeSuffix("L").toLongOrNull()?.let { next = it } } else if (r.isA("String")) quote(m.name) else if (r.isA("Int")) "${next}L" else "$next.0"
                next++
                line(if (i < c.size - 1) "case $i: return $v;" else "default: return $v;")
            }
            line("}"); line("}")
        }
    }

    private fun raws(t: TypeInfo) {
        line("public static ${t.java} makeRawValue(${jt(t.raw!!)} raw) {"); line("for (final ${t.java} c : getAllCases()) if (${if (t.raw!!.isA("String")) "c.getRawValue().equals(raw)" else "c.getRawValue() == raw"}) return c;"); line("return null;"); line("}")
    }

    // ---- extensions of protocols and of the library ----

    private fun outsideOf(t: TypeInfo) {}

    private fun extension(t: TypeInfo, m: Member) {
        val place = around(t, m.unit); val g = if (t.kind == "protocol") t.generics else t.generics
        val on = if (place.named.any { it.value !is Par }) t.self.map { if (it is Par) place.find(it.name).takeIf { x -> x !== it } else null } else t.self
        val p = Place(t, m.generics.associateBy { it.name } + views(m), place)
        val to = outside.getOrPut(m.holder) { ArrayList() }
        val free = g.filter { on.has { x -> x === it } }
        val ref = m.changes
        val self = V(if (ref) "self.value" else "self", on, true, true, calm = true)
        val arg = if (ref) "final Ref<${jt(on, true)}> self" else "final ${jt(on)} self"
        val (l, _) = into {
            when (val d = m.decl) {
                is VarD -> {
                    if (!m.computed) { if (!m.fixed) fail(d.pos, "an extension cannot store '${d.name}'"); static(m, p, ""); return@into }
                    inType(p, if (m.fixed) null else self) { getter(m, d, "public static ${pars(free)}${jt(m.type)} get${m.name.cap()}(${if (m.fixed) "" else arg})") }
                    if (d.set != null) inType(p, if (m.fixed) null else self) { setter(m, d, "public static ${pars(free)}void ${setter(m)}", if (m.fixed) "" else "$arg, ") }
                }
                is FuncD -> inType(p, if (m.fixed) null else self) {
                    if (d.name == "init") fail(d.pos, "an init in an extension of the library is not supported; use a static function")
                    if (ref) { meRef = "self"; meMutable = true }
                    result = Result(m.type); val n = params(m, d.params)
                    val (b, done) = into { code(d.body!!, m.type, d.marks.any { it.name == "ViewBuilder" }, d.params) }
                    if (!done && !m.type.void()) fail(d.pos, "'${d.name}' does not always return a value")
                    line("public static ${pars(free + m.generics)}${jt(m.type)} ${m.java}(${(if (m.fixed) emptyList() else listOf(arg)).plus(signature(m, n).ifEmpty { null }).filterNotNull().joinToString(", ")}) {"); lines.addAll(b); line("}")
                }
                else -> fail(m.pos, "a subscript in an extension of the library is not supported")
            }
        }
        to += l
    }

    /** What a protocol asks for and its extension gives: the class passes the call on. */
    private fun bridges(t: TypeInfo, at: Place) {
        val seen = HashSet<TypeInfo>()
        fun go(p: T) {
            val n = p as? Nom ?: return
            if (n.decl.kind == "protocol" && !n.decl.library && seen.add(n.decl)) {
                val w = n.decl.generics.zip(n.args).toMap()
                for (r in n.decl.members.values.flatten()) if (r.requirement && !(r.fixed)) {
                    val names = r.params.map { it.label }
                    val own = lookup(t.self, r.name).firstOrNull { !it.member.requirement && it.member.function == r.function && it.member.params.map { p -> p.label } == names } ?: fail(t.pos, "'${t.name}' does not have '${r.name}', which '${n.decl.name}' asks for")
                    if (r.function && !own.member.outside && r.params.indices.any { fits(own.member.params[it].type.with(own.with), r.params[it].type.with(w).map { x -> if (x is Nom && x.decl === n.decl) t.self else null }) != 0 }) fail(own.member.pos, "'${r.name}' takes other types than '${n.decl.name}' asks for")
                    if (!own.member.outside) continue
                    val m = own.member; val args = r.params.map { javaWord(it.name) }
                    if (r.function) line("@Override public ${pars(r.generics)}${jt(r.type.with(w))} ${r.java}(${signature(r, args)}) { ${if (r.type.void()) "" else "return "}${m.holder}.${m.java}(${(listOf(if (m.changes) "new Ref<>(this)" else "this") + args).joinToString(", ")}); }")
                    else line("@Override public ${jt(r.type.with(w))} ${getter(r)}() { return ${m.holder}.get${m.name.cap()}(this); }")
                }
            }
            supers(n).forEach(::go)
        }
        t.supers.forEach(::go)
    }

    // ---- what lies outside of all types ----

    private fun mainClass(loose: List<Unit_>) {
        for (t in all.toList()) for (m in t.members.values.flatten()) if (m.outside) guarded { extension(t, m) }
        val g = globals.members.values.flatten(); val place = Place(null, emptyMap())
        if (g.isEmpty() && script.isEmpty()) return
        val inOrder = loose.flatMap { u -> u.stmts.filterIsInstance<DeclS>().flatMap { s -> (s.decl as? ManyD)?.all ?: listOf(s.decl) } }.toSet()
        val l = into {
            line("public final class $main {"); line("private $main() {}")
            for (m in g) guarded {
                val d = m.decl
                if (d is FuncD) function(globals, m, d, place)
                else if (d is VarD && d in inOrder && !m.computed) {
                    line("static ${jt(m.type)} ${m.java}$;"); line("public static ${jt(m.type)} ${getter(m)}() { return ${m.java}$; }")
                    if (m.settable) if (m.observed) inType(place, null) { observed(m, d, "public static void ${setter(m)}(${jt(m.type)} value)", "${m.java}$") } else line("public static void ${setter(m)}(${jt(m.type)} value) { ${m.java}$ = value; }")
                } else static(m, place, main)
            }
            if (script.isNotEmpty()) inType(place, null) {
                result = Result(VOID)
                line("public static void main(String[] args$) {")
                val w = Walk()
                for (u in loose) for (s in u.stmts) {
                    if (s is DeclS) { val d = (s.decl as? ManyD)?.all ?: listOf(s.decl); for (x in d) if (x is VarD && x.get == null && x.init != null) { if (x.name.isEmpty()) fail(x.pos, "take a tuple apart within a function"); guarded { val m = globals.members[x.name]!!.first { it.decl === x }; line("${m.java}$ = ${bare(evTo(x.init, m.type))};") } }; continue }
                    w.stmt(s); body(listOf(s))
                }
                line("}")
            }
            line("}")
        }.first
        out["$main.java"] = file(l)
    }

    // ---- the look of a file ----

    private fun file(l: List<String>): String = buildString {
        append("// Made from Swift by swift2java. Change the .swift file, not this one.\npackage $pkg;\n\nimport com.akezhan.swift.*;\nimport com.akezhan.swift.ui.*;\n\n")
        append("@SuppressWarnings({\"unchecked\", \"rawtypes\", \"unused\", \"cast\", \"UnnecessaryLocalVariable\"})\n")
        var deep = 0
        for (x in l.flatMap { it.split("\n") }) {
            val s = x.trim(); if (s.isEmpty()) continue
            if (s.startsWith("}")) deep--
            append("    ".repeat(maxOf(deep, 0))).append(s).append('\n')
            if (s.endsWith("{")) deep++
            if (deep == 1 && s == "}") append('\n')
        }
    }

    companion object {
        /** What the translator knows from the start. */
        private val PRELUDE = listOf("swift.swift", "swiftui.swift", "phone.swift")
        private val WRAPPERS = setOf("State", "Binding", "Published", "StateObject", "ObservedObject", "EnvironmentObject", "Environment", "AppStorage", "Bindable", "ObservationIgnored")
        private val STATES = setOf("State", "StateObject", "EnvironmentObject", "Environment", "AppStorage")
        private val SILENT = setOf("ViewBuilder", "MainActor", "objc", "discardableResult", "available", "code", "mod", "inlinable", "FocusState")
    }
}
