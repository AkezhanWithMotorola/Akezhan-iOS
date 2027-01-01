package swift2java

data class Pos(val file: String, val line: Int, val column: Int) {
    override fun toString() = "$file:$line:$column"
}

class SwiftProblem(val pos: Pos, val reason: String) : Exception("$pos: error: $reason")

enum class K { Name, Int, Real, Text, Op, Mark, Dollar, Hash, At, End }

/** One token. [parts] belong to a string: text and, between them, the tokens of an interpolation. */
class Token(val kind: K, val text: String, val pos: Pos, val fresh: Boolean, val spaceBefore: Boolean, var spaceAfter: Boolean = false, val parts: List<Any> = emptyList(), val quoted: Boolean = false) {
    override fun toString() = if (kind == K.End) "end of the file" else "'$text'"
}

class Lexer(private val file: String, private val s: String, private var line: Int = 1, private var column: Int = 1) {
    private var i = 0
    private val out = ArrayList<Token>()
    private var fresh = true
    private var space = true

    private fun at(n: Int = 0) = if (i + n < s.length) s[i + n] else '\u0000'
    private fun step(): Char { val c = s[i++]; if (c == '\n') { line++; column = 1 } else column++; return c }
    private fun pos() = Pos(file, line, column)
    private fun fail(why: String): Nothing = throw SwiftProblem(pos(), why)

    private fun add(kind: K, text: String, pos: Pos, parts: List<Any> = emptyList(), quoted: Boolean = false) {
        out += Token(kind, text, pos, fresh, space, parts = parts, quoted = quoted)
        fresh = false; space = false
    }

    fun read(): List<Token> {
        while (i < s.length) {
            val c = at()
            when {
                c == '\n' -> { step(); fresh = true; gap() }
                c.isWhitespace() -> { step(); gap() }
                c == '/' && at(1) == '/' -> { while (i < s.length && at() != '\n') step(); gap() }
                c == '/' && at(1) == '*' -> comment()
                c.isLetter() || c == '_' || c.code > 0x2FFF -> name()
                c == '`' -> { val p = pos(); step(); val b = StringBuilder(); while (at() != '`') b.append(step()); step(); add(K.Name, b.toString(), p, quoted = true) }
                c.isDigit() -> number()
                c == '"' || (c == '#' && (at(1) == '"' || at(1) == '#')) -> string()
                c == '$' -> { val p = pos(); step(); val b = StringBuilder(); while (at().isLetterOrDigit() || at() == '_') b.append(step()); add(K.Dollar, b.toString(), p) }
                c == '#' -> { val p = pos(); step(); val b = StringBuilder(); while (at().isLetter() || at() == '_') b.append(step()); add(K.Hash, b.toString(), p) }
                c == '@' -> { val p = pos(); step(); val b = StringBuilder(); while (at().isLetterOrDigit() || at() == '_') b.append(step()); add(K.At, b.toString(), p) }
                c in "(){}[],;:\\" -> { val p = pos(); add(K.Mark, step().toString(), p) }
                c == '.' && at(1) != '.' -> { val p = pos(); step(); add(K.Mark, ".", p) }
                c in OPS -> { val p = pos(); val b = StringBuilder(); while (i < s.length && at() in OPS && !(at() == '/' && at(1) in "/*")) { if (at() == '.' && b.isNotEmpty() && b[0] != '.') break; b.append(step()) }; add(K.Op, b.toString(), p) }
                else -> fail("the character '$c' is not known")
            }
        }
        space = true
        add(K.End, "", pos())
        if (out.any { it.kind == K.Hash && it.text == "if" }) { val l = Choice(out).read(); out.clear(); out += l }
        for (n in 0 until out.size - 1) out[n].spaceAfter = out[n + 1].spaceBefore || out[n + 1].fresh
        return out
    }

    private fun gap() { space = true }

    private fun comment() {
        var deep = 0
        do {
            if (i >= s.length) fail("this comment has no end")
            if (at() == '/' && at(1) == '*') { deep++; step(); step() } else if (at() == '*' && at(1) == '/') { deep--; step(); step() } else step()
        } while (deep > 0)
        gap()
    }

    private fun name() {
        val p = pos(); val b = StringBuilder()
        while (at().isLetterOrDigit() || at() == '_' || at().code > 0x2FFF) b.append(step())
        add(K.Name, b.toString(), p)
    }

    private fun number() {
        val p = pos(); val b = StringBuilder(); var real = false
        val base = if (at() == '0') when (at(1)) { 'x' -> 16; 'b' -> 2; 'o' -> 8; else -> 10 } else 10
        if (base != 10) {
            step(); step()
            while (at() == '_' || Character.digit(at(), base) >= 0) { val c = step(); if (c != '_') b.append(c) }
            add(K.Int, java.math.BigInteger(b.toString().ifEmpty { "0" }, base).toString(), p); return
        }
        fun digits() { while (at().isDigit() || at() == '_') { val c = step(); if (c != '_') b.append(c) } }
        digits()
        if (at() == '.' && at(1).isDigit()) { real = true; b.append(step()); digits() }
        if (at() in "eE" && (at(1).isDigit() || (at(1) in "+-" && at(2).isDigit()))) { real = true; b.append(step()); b.append(step()); digits() }
        add(if (real) K.Real else K.Int, b.toString(), p)
    }

    private fun string() {
        val p = pos()
        var raw = 0
        while (at() == '#') { step(); raw++ }
        val sharp = "#".repeat(raw)
        val long = s.startsWith("\"\"\"", i)
        val close = (if (long) "\"\"\"" else "\"") + sharp
        repeat(if (long) 3 else 1) { step() }
        val parts = ArrayList<Any>(); val b = StringBuilder()
        if (long) { while (at() != '\n') if (at().isWhitespace()) step() else fail("the text of a multi-line string starts on the next line"); step() }
        var body = ""
        if (long) {
            val end = s.indexOf(close, i); if (end < 0) fail("this string has no end")
            body = s.substring(s.lastIndexOf('\n', end) + 1, end)
            if (body.isNotBlank()) fail("the closing quotes of a multi-line string stand on their own line")
        }
        var lineStart = long
        while (true) {
            if (i >= s.length) throw SwiftProblem(p, "this string has no end")
            if (lineStart) {
                lineStart = false
                if (s.startsWith(body, i) && !(s.startsWith(body + close, i))) repeat(body.length) { step() }
                else if (s.startsWith(body + close, i)) { repeat(body.length + close.length) { step() }; if (b.isNotEmpty() && b.last() == '\n') b.setLength(b.length - 1); break }
                else if (at() != '\n') fail("this line is indented less than the closing quotes")
                continue
            }
            if (!long && s.startsWith(close, i)) { repeat(close.length) { step() }; break }
            val c = at()
            if (c == '\n') { if (!long) throw SwiftProblem(p, "this string has no end"); b.append(step()); lineStart = true; continue }
            if (c == '\\' && s.startsWith("\\$sharp", i)) {
                step(); repeat(raw) { step() }
                when (val e = step()) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); '0' -> b.append('\u0000')
                    '"' -> b.append('"'); '\'' -> b.append('\''); '\\' -> b.append('\\')
                    'u' -> { step(); val h = StringBuilder(); while (at() != '}') h.append(step()); step(); b.appendCodePoint(h.toString().toInt(16)) }
                    '\n' -> lineStart = true
                    '(' -> {
                        val l = line; val col = column; val from = i; var deep = 1
                        while (deep > 0) {
                            if (i >= s.length) fail("this interpolation has no end")
                            when (at()) { '(' -> { deep++; step() }; ')' -> { deep--; step() }; '"' -> skipString(); else -> step() }
                        }
                        parts.add(b.toString()); b.setLength(0)
                        parts.add(Lexer(file, s.substring(from, i - 1), l, col).read())
                    }
                    else -> fail("the escape \\$e is not known")
                }
                continue
            }
            b.append(step())
        }
        parts.add(b.toString())
        add(K.Text, "\"…\"", p, parts)
    }

    private fun skipString() {
        step()
        while (at() != '"') {
            if (i >= s.length) fail("this string has no end")
            if (at() == '\\') { step(); if (at() == '(') { step(); var deep = 1; while (deep > 0) when (at()) { '(' -> { deep++; step() }; ')' -> { deep--; step() }; '"' -> skipString(); else -> step() }; continue } }
            step()
        }
        step()
    }

    private companion object { const val OPS = "+-*/%=<>!&|^~?." }
}

/** `#if`: only what holds for this translation stays. */
class Choice(private val all: List<Token>) {
    private var i = 0
    private val out = ArrayList<Token>()
    private fun fail(why: String, at: Token): Nothing = throw SwiftProblem(at.pos, why)
    fun read(): List<Token> { while (i < all.size) if (all[i].hash("if")) choose(true) else out += all[i++]; return out }
    private fun Token.hash(s: String) = kind == K.Hash && text == s

    private fun choose(on: Boolean) {
        val start = all[i]; var taken = false
        while (true) {
            val head = all[i++]
            val ok = if (head.hash("else")) true else { val from = i; while (!all[i].fresh && all[i].kind != K.End) i++; Test(all.subList(from, i)).any() }
            val here = on && !taken && ok
            if (ok) taken = true
            while (!(all[i].hash("else") || all[i].hash("elseif") || all[i].hash("endif"))) {
                if (all[i].kind == K.End) fail("this #if has no #endif", start)
                if (all[i].hash("if")) choose(here) else if (here) out += all[i++] else i++
            }
            if (all[i].hash("endif")) { i++; return }
        }
    }

    /** os(Android) && !DEBUG */
    private class Test(private val t: List<Token>) {
        private var n = 0
        private fun op(s: String) = (n < t.size && t[n].kind == K.Op && t[n].text == s).also { if (it) n++ }
        private fun mark(s: String) = (n < t.size && t[n].kind == K.Mark && t[n].text == s).also { if (it) n++ }
        fun any(): Boolean { var r = every(); while (op("||")) { val x = every(); r = r || x }; return r }
        private fun every(): Boolean { var r = one(); while (op("&&")) { val x = one(); r = r && x }; return r }
        private fun one(): Boolean {
            if (n < t.size && t[n].kind == K.Op && t[n].text.all { it == '!' }) { val k = t[n++].text.length; return one() != (k % 2 == 1) }
            if (mark("(")) return any().also { mark(")") }
            val name = t.getOrNull(n++)?.text ?: return false
            if (!mark("(")) return name == "true"
            val a = StringBuilder(); var deep = 1; var op = ""
            while (n < t.size) { val x = t[n++]; if (x.text == "(") deep++; if (x.text == ")" && --deep == 0) break; if (x.kind == K.Op) op = x.text else a.append(x.text) }
            return when (name) {
                "os" -> a.toString() == "Android"
                "arch" -> a.toString() == "arm64"
                "canImport" -> a.toString() in MODULES
                "swift", "compiler", "_compiler_version" -> version(a.toString()).let { v -> val c = compare(HERE, v); if (op == "<") c < 0 else c >= 0 }
                "_endian" -> a.toString() == "little"
                "_pointerBitWidth" -> a.toString() == "_64"
                "_runtime" -> a.toString() == "_Native"
                else -> false
            }
        }
        private fun version(s: String) = s.split('.').map { it.toIntOrNull() ?: 0 }
        private fun compare(a: List<Int>, b: List<Int>): Int { for (k in 0 until maxOf(a.size, b.size)) { val c = a.getOrElse(k) { 0 }.compareTo(b.getOrElse(k) { 0 }); if (c != 0) return c }; return 0 }
    }
    private companion object { val HERE = listOf(6, 2); val MODULES = setOf("Android", "Glibc", "Dispatch", "Bionic", "Foundation", "SwiftUI", "StdlibUnittest", "_Concurrency", "Observation") }
}

// ---- what the parser makes of it ----

sealed class TypeRef { abstract val pos: Pos }
class NameRef(override val pos: Pos, val name: String, val args: List<TypeRef>, val outer: TypeRef? = null) : TypeRef()
class OptRef(override val pos: Pos, val of: TypeRef, val sure: Boolean = false) : TypeRef()
class FnRef(override val pos: Pos, val params: List<TypeRef>, val ret: TypeRef, val shares: List<Boolean>) : TypeRef()
/** `T.Type` */
class MetaRef(override val pos: Pos, val of: TypeRef) : TypeRef()
class TupRef(override val pos: Pos, val parts: List<Pair<String?, TypeRef>>) : TypeRef()

class Mark(val name: String, val args: List<Arg>, val pos: Pos)

sealed class Expr { abstract val pos: Pos }
class IntE(override val pos: Pos, val value: String) : Expr()
class RealE(override val pos: Pos, val value: String) : Expr()
class BoolE(override val pos: Pos, val value: Boolean) : Expr()
class NilE(override val pos: Pos) : Expr()
/** Strings and, between them, the arguments of an interpolation. */
class TextE(override val pos: Pos, val parts: List<Any>) : Expr()
class NameE(override val pos: Pos, val name: String, val args: List<TypeRef> = emptyList(), val labels: List<String>? = null) : Expr()
class DollarE(override val pos: Pos, val name: String) : Expr()
/** A member; without [base] it is an implicit one, `.name`. */
class DotE(override val pos: Pos, val base: Expr?, val name: String, val args: List<TypeRef> = emptyList(), val labels: List<String>? = null) : Expr()
class Arg(val label: String?, val value: Expr, val trailing: Boolean = false)
class CallE(override val pos: Pos, val of: Expr, val args: List<Arg>) : Expr()
class IndexE(override val pos: Pos, val of: Expr, val args: List<Arg>) : Expr()
class ChainE(override val pos: Pos, val of: Expr) : Expr() // x?
class ForceE(override val pos: Pos, val of: Expr) : Expr() // x!
class PrefixE(override val pos: Pos, val op: String, val of: Expr) : Expr()
class InfixE(override val pos: Pos, val op: String, val a: Expr, val b: Expr) : Expr()
class SetE(override val pos: Pos, val op: String, val to: Expr, val value: Expr) : Expr()
class PickE(override val pos: Pos, val test: Expr, val yes: Expr, val no: Expr) : Expr()
class CastE(override val pos: Pos, val of: Expr, val how: String, val type: TypeRef) : Expr()
class ListE(override val pos: Pos, val items: List<Expr>) : Expr()
class MapE(override val pos: Pos, val items: List<Pair<Expr, Expr>>) : Expr()
class TupE(override val pos: Pos, val items: List<Arg>) : Expr()
/** [auto]: nobody wrote the brackets, the parameter is an @autoclosure. */
class FuncE(override val pos: Pos, val params: List<Param>?, val ret: TypeRef?, val body: List<Stmt>, val holds: List<Pair<String, Expr?>>, val auto: Boolean = false) : Expr()
class TryE(override val pos: Pos, val how: String, val of: Expr) : Expr()
class PathE(override val pos: Pos, val type: TypeRef?, val steps: List<String>) : Expr()
class InoutE(override val pos: Pos, val of: Expr) : Expr()
class TypeE(override val pos: Pos, val type: TypeRef) : Expr()
class IfE(override val pos: Pos, val stmt: Stmt) : Expr() // if and switch as an expression

sealed class Pat { abstract val pos: Pos }
class AnyP(override val pos: Pos) : Pat()
class VarP(override val pos: Pos, val name: String, val mutable: Boolean) : Pat() { var info: VarInfo? = null }
class TupP(override val pos: Pos, val parts: List<Pat>) : Pat()
class CaseP(override val pos: Pos, val type: TypeRef?, val name: String, val parts: List<Pair<String?, Pat>>?) : Pat()
class SomeP(override val pos: Pos, val of: Pat) : Pat()
class IsP(override val pos: Pos, val type: TypeRef) : Pat()
class AsP(override val pos: Pos, val of: Pat, val type: TypeRef) : Pat()
class ExprP(override val pos: Pos, val value: Expr) : Pat()

/** What the walk before the translation finds out about a local variable. */
class VarInfo(var held: Boolean = false, var changed: Boolean = false)

sealed class Cond { abstract val pos: Pos }
class TestC(override val pos: Pos, val test: Expr) : Cond()
class BindC(override val pos: Pos, val pat: Pat, val value: Expr, val optional: Boolean) : Cond()

sealed class Stmt { abstract val pos: Pos }
class ExprS(override val pos: Pos, val value: Expr) : Stmt()
class DeclS(override val pos: Pos, val decl: Decl) : Stmt()
class IfS(override val pos: Pos, val tests: List<Cond>, val yes: List<Stmt>, val no: List<Stmt>?) : Stmt()
class GuardS(override val pos: Pos, val tests: List<Cond>, val no: List<Stmt>) : Stmt()
class WhileS(override val pos: Pos, val label: String?, val tests: List<Cond>, val body: List<Stmt>) : Stmt()
class RepeatS(override val pos: Pos, val label: String?, val body: List<Stmt>, val test: Expr) : Stmt()
class ForS(override val pos: Pos, val label: String?, val pat: Pat, val seq: Expr, val where: Expr?, val body: List<Stmt>) : Stmt()
class Case(val pos: Pos, val pats: List<Pair<Pat, Expr?>>, val body: List<Stmt>) // no patterns: default
class SwitchS(override val pos: Pos, val label: String?, val on: Expr, val cases: List<Case>) : Stmt()
class ReturnS(override val pos: Pos, val value: Expr?) : Stmt()
class ThrowS(override val pos: Pos, val value: Expr) : Stmt()
class JumpS(override val pos: Pos, val how: String, val label: String?) : Stmt() // break, continue, fallthrough
class DoS(override val pos: Pos, val label: String?, val body: List<Stmt>, val catches: List<Case>) : Stmt()
class DeferS(override val pos: Pos, val body: List<Stmt>) : Stmt()

class Param(val label: String?, val name: String, val type: TypeRef?, val default: Expr?, val marks: List<Mark>, val shared: Boolean, val many: Boolean, val pos: Pos) { var info = VarInfo() }
class Generic(val name: String, val bounds: List<TypeRef>, val pos: Pos)
class Where(val left: TypeRef, val same: Boolean, val right: TypeRef)

sealed class Decl { abstract val pos: Pos; abstract val name: String; abstract val marks: List<Mark>; abstract val mods: Set<String> }
class Accessor(val param: String?, val body: List<Stmt>?)
class VarD(override val pos: Pos, override val name: String, val pat: Pat, val mutable: Boolean, val type: TypeRef?, val init: Expr?, val get: Accessor?, val set: Accessor?, val willSet: Accessor?, val didSet: Accessor?, override val marks: List<Mark>, override val mods: Set<String>) : Decl()
class FuncD(override val pos: Pos, override val name: String, val generics: List<Generic>, val params: List<Param>, val ret: TypeRef?, val throws: Boolean, val where: List<Where>, val body: List<Stmt>?, override val marks: List<Mark>, override val mods: Set<String>, val failable: Boolean = false) : Decl()
class IndexD(override val pos: Pos, val generics: List<Generic>, val where: List<Where>, val params: List<Param>, val ret: TypeRef, val get: Accessor?, val set: Accessor?, override val marks: List<Mark>, override val mods: Set<String>) : Decl() { override val name get() = "subscript" }
class EnumCase(val pos: Pos, val name: String, val parts: List<Param>, val raw: Expr?)
class CaseD(override val pos: Pos, val cases: List<EnumCase>) : Decl() { override val name get() = "case"; override val marks get() = emptyList<Mark>(); override val mods get() = emptySet<String>() }
/** struct, class, enum, protocol, actor or extension */
class TypeD(override val pos: Pos, val kind: String, override val name: String, val generics: List<Generic>, val supers: List<TypeRef>, val where: List<Where>, val members: List<Decl>, override val marks: List<Mark>, override val mods: Set<String>, val on: TypeRef? = null, val words: Set<String> = emptySet()) : Decl()
class AliasD(override val pos: Pos, override val name: String, val generics: List<Generic>, val to: TypeRef?, override val marks: List<Mark>, override val mods: Set<String>, val bound: TypeRef? = null, val where: List<Where> = emptyList()) : Decl()

class Unit_(val file: String, val stmts: List<Stmt>)
