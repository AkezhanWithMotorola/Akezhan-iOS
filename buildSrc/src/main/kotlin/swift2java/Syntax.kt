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
                c == '#' -> { val p = pos(); step(); val b = StringBuilder(); while (at().isLetter()) b.append(step()); add(K.Hash, b.toString(), p) }
                c == '@' -> { val p = pos(); step(); val b = StringBuilder(); while (at().isLetterOrDigit() || at() == '_') b.append(step()); add(K.At, b.toString(), p) }
                c in "(){}[],;:\\" -> { val p = pos(); add(K.Mark, step().toString(), p) }
                c == '.' && at(1) != '.' -> { val p = pos(); step(); add(K.Mark, ".", p) }
                c in OPS -> { val p = pos(); val b = StringBuilder(); while (i < s.length && at() in OPS && !(at() == '/' && at(1) in "/*")) { if (at() == '.' && b.isNotEmpty() && b[0] != '.') break; b.append(step()) }; add(K.Op, b.toString(), p) }
                else -> fail("the character '$c' is not known")
            }
        }
        space = true
        add(K.End, "", pos())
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
            add(K.Int, java.lang.Long.parseUnsignedLong(b.toString(), base).toString(), p); return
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

// ---- what the parser makes of it ----

sealed class TypeRef { abstract val pos: Pos }
class NameRef(override val pos: Pos, val name: String, val args: List<TypeRef>, val outer: TypeRef? = null) : TypeRef()
class OptRef(override val pos: Pos, val of: TypeRef) : TypeRef()
class FnRef(override val pos: Pos, val params: List<TypeRef>, val ret: TypeRef, val shares: List<Boolean>) : TypeRef()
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
class FuncE(override val pos: Pos, val params: List<Param>?, val ret: TypeRef?, val body: List<Stmt>, val holds: List<Pair<String, Expr?>>) : Expr()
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
class IndexD(override val pos: Pos, val params: List<Param>, val ret: TypeRef, val get: Accessor?, val set: Accessor?, override val marks: List<Mark>, override val mods: Set<String>) : Decl() { override val name get() = "subscript" }
class EnumCase(val pos: Pos, val name: String, val parts: List<Param>, val raw: Expr?)
class CaseD(override val pos: Pos, val cases: List<EnumCase>) : Decl() { override val name get() = "case"; override val marks get() = emptyList<Mark>(); override val mods get() = emptySet<String>() }
/** struct, class, enum, protocol, actor or extension */
class TypeD(override val pos: Pos, val kind: String, override val name: String, val generics: List<Generic>, val supers: List<TypeRef>, val where: List<Where>, val members: List<Decl>, override val marks: List<Mark>, override val mods: Set<String>, val on: TypeRef? = null) : Decl()
class AliasD(override val pos: Pos, override val name: String, val generics: List<Generic>, val to: TypeRef?, override val marks: List<Mark>, override val mods: Set<String>) : Decl()

class Unit_(val file: String, val stmts: List<Stmt>)
