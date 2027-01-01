package com.lormusic.app.checkers

import kotlin.math.abs
import kotlin.math.sign

/** A move from square to square; several of them when more than one is taken. Squares are counted from the upper left, row by row. */
internal class Move(val squares: IntArray, val taken: IntArray) {
    val from get() = squares.first()
    val to get() = squares.last()
    override fun equals(other: Any?) = other is Move && squares.contentEquals(other.squares)
    override fun hashCode() = squares.contentHashCode()
    override fun toString() = squares.joinToString(if (taken.isEmpty()) "-" else "x") { "${'a' + it % 8}${8 - it / 8}" }
}

/**
 * The board and the rules, exactly those AlphaCheckers-Zero has learned (github.com/MadrasLe/AlphaCheckers-Zero, Apache-2.0): men go forward and take forward, a king goes one step any way,
 * whoever can take must, and only the longest chain counts. 1 and 2 are a man and a king of the player below, -1 and -2 those of the one above.
 */
internal class Board(val squares: ByteArray = start()) {
    operator fun get(i: Int) = squares[i].toInt()

    fun moves(player: Int): List<Move> {
        val chains = ArrayList<Move>()
        for (i in 0 until 64) if (squares[i] * player > 0) { val here = this[i]; squares[i] = 0; chain(i, here, intArrayOf(i), IntArray(0), chains); squares[i] = here.toByte() }
        if (chains.isNotEmpty()) { val most = chains.maxOf { it.taken.size }; return chains.filter { it.taken.size == most } }
        return buildList { for (i in 0 until 64) if (squares[i] * player > 0) for (d in ways(this@Board[i])) { val to = step(i, d); if (to >= 0 && squares[to].toInt() == 0) add(Move(intArrayOf(i, to), IntArray(0))) } }
    }

    private fun chain(at: Int, piece: Int, path: IntArray, taken: IntArray, out: MutableList<Move>) {
        var further = false
        for (d in ways(piece)) {
            val over = step(at, d); if (over < 0 || squares[over] * piece.sign >= 0) continue
            val to = step(over, d); if (to < 0 || squares[to].toInt() != 0) continue
            val victim = squares[over]; squares[over] = 0; further = true
            chain(to, piece, path + to, taken + over, out)
            squares[over] = victim
        }
        if (!further && taken.isNotEmpty()) out += Move(path, taken)
    }

    fun after(move: Move): Board {
        val next = squares.copyOf(); var piece = next[move.from].toInt(); next[move.from] = 0
        for (t in move.taken) next[t] = 0
        if (piece == 1 && move.to < 8) piece = 2 else if (piece == -1 && move.to >= 56) piece = -2
        next[move.to] = piece.toByte(); return Board(next)
    }

    /** What the one who has to move gets: -1 without a move, 1 when nobody is left on the other side, null as long as the game goes on. */
    fun over(player: Int): Float? = if (moves(player).isEmpty()) -1f else if (squares.none { it * player < 0 }) 1f else null
    fun count(player: Int) = squares.count { it * player > 0 }
    fun write() = squares.joinToString("") { "bmoMB"[2 + it].toString() }
    override fun equals(other: Any?) = other is Board && squares.contentEquals(other.squares)
    override fun hashCode() = squares.contentHashCode()

    companion object {
        /** Up left, up right, down left, down right. */
        private val ALL = intArrayOf(0, 1, 2, 3); private val UP = intArrayOf(0, 1); private val DOWN = intArrayOf(2, 3); private val KING_DOWN = intArrayOf(2, 3, 0, 1)
        private fun ways(piece: Int) = when (piece) { 1 -> UP; -1 -> DOWN; 2 -> ALL; else -> KING_DOWN }
        private fun step(i: Int, way: Int): Int { val r = i / 8 + if (way < 2) -1 else 1; val c = i % 8 + if (way % 2 == 0) -1 else 1; return if (r in 0..7 && c in 0..7) r * 8 + c else -1 }
        fun start() = ByteArray(64) { i -> val r = i / 8; if ((r + i % 8) % 2 == 1) (if (r < 3) -1 else if (r > 4) 1 else 0).toByte() else 0 }
        fun read(text: String): Board? = if (text.length != 64 || text.any { it !in "bmoMB" }) null else Board(ByteArray(64) { ("bmoMB".indexOf(text[it]) - 2).toByte() })
        fun dark(i: Int) = (i / 8 + i % 8) % 2 == 1
        fun distance(a: Int, b: Int) = maxOf(abs(a / 8 - b / 8), abs(a % 8 - b % 8))
    }
}

/** The network of AlphaCheckers-Zero: three layers of 64 pictures, and two heads which say what to look at and who is winning. Its normalisation is already multiplied into the weights. */
internal class CheckersNet(data: ByteArray) {
    private val all: FloatArray
    private var at = 0
    init {
        require(data.size % 2 == 0)
        all = FloatArray(data.size / 2) { half((data[2 * it].toInt() and 255) or (data[2 * it + 1].toInt() and 255 shl 8)) }
    }
    private fun take(n: Int) = all.copyOfRange(at, at + n).also { at += n }
    private val w1 = take(64 * 5 * 9); private val b1 = take(64); private val w2 = take(64 * 64 * 9); private val b2 = take(64); private val w3 = take(64 * 64 * 9); private val b3 = take(64)
    private val pw = take(4 * 64); private val pb = take(4); private val pl = take(64 * 256); private val plb = take(64)
    private val vw = take(2 * 64); private val vb = take(2); private val vl = take(64 * 128); private val vlb = take(64); private val v2 = take(64); private val v2b = take(1)
    init { require(at == all.size) { "${all.size - at} numbers too many" } }

    private fun half(h: Int): Float {
        val sign = if (h and 0x8000 != 0) -1f else 1f; val e = h shr 10 and 31; val m = h and 1023
        return sign * if (e == 0) m / 1024f / 16384f else java.lang.Float.intBitsToFloat((e + 112 shl 23) or (m shl 13))
    }

    /** With a frame of zeros around the board, so that the edge needs no questions. */
    private val a = FloatArray(64 * 100); private val b = FloatArray(64 * 100)
    private fun layer(from: FloatArray, many: Int, to: FloatArray, w: FloatArray, bias: FloatArray) {
        val sum = FloatArray(64)
        for (o in 0 until 64) {
            sum.fill(bias[o])
            for (i in 0 until many) for (k in 0 until 9) {
                val f = w[(o * many + i) * 9 + k]; val shift = i * 100 + (k / 3) * 10 + k % 3
                for (r in 0 until 8) { val row = shift + r * 10; val s = r * 8; for (c in 0 until 8) sum[s + c] += f * from[row + c] }
            }
            for (r in 0 until 8) for (c in 0 until 8) to[o * 100 + (r + 1) * 10 + c + 1] = sum[r * 8 + c].coerceAtLeast(0f)
        }
    }
    private fun head(from: FloatArray, w: FloatArray, bias: FloatArray): FloatArray {
        val out = FloatArray(bias.size * 64)
        for (o in bias.indices) for (s in 0 until 64) { var v = bias[o]; val p = (s / 8 + 1) * 10 + s % 8 + 1; for (i in 0 until 64) v += w[o * 64 + i] * from[i * 100 + p]; out[o * 64 + s] = v.coerceAtLeast(0f) }
        return out
    }
    private fun full(x: FloatArray, w: FloatArray, bias: FloatArray) = FloatArray(bias.size) { o -> var v = bias[o]; for (i in x.indices) v += w[o * x.size + i] * x[i]; v }

    /** How likely the move starts at each square, not yet made into parts of one. */
    val policy = FloatArray(64)
    /** Looks at the board with the eyes of [player], fills [policy] and says from -1 to 1 how good it is for them. */
    fun look(board: Board, player: Int): Float {
        a.fill(0f, 0, 500)
        for (s in 0 until 64) { val p = (s / 8 + 1) * 10 + s % 8 + 1; when (board[s] * player) { 1 -> a[p] = 1f; 2 -> a[100 + p] = 1f; -1 -> a[200 + p] = 1f; -2 -> a[300 + p] = 1f }; if (player == 1) a[400 + p] = 1f }
        layer(a, 5, b, w1, b1); layer(b, 64, a, w2, b2); layer(a, 64, b, w3, b3)
        full(head(b, pw, pb), pl, plb).copyInto(policy)
        val v = full(head(b, vw, vb), vl, vlb); for (i in v.indices) v[i] = v[i].coerceAtLeast(0f)
        a.fill(0f)
        return kotlin.math.tanh(full(v, v2, v2b)[0])
    }
}

/** The search of AlphaZero: it follows the lines which look best, and looks at each new board with the network. */
internal class Search(private val net: CheckersNet, private val curious: Float = 2f) {
    private class Node(val prior: Float) { var visits = 0; var sum = 0f; var moves: List<Move> = emptyList(); var next: Array<Node> = emptyArray(); val value get() = if (visits == 0) 0f else sum / visits }

    /**
     * The best move for [player], or null when there is none. @param looks how many boards are looked at. @param thought hears now and then which move seems best and how good the game looks, from -1 to 1.
     * @param going stops the search when it says no.
     */
    fun best(board: Board, player: Int, looks: Int, going: () -> Boolean = { true }, thought: (Move, Float) -> Unit = { _, _ -> }): Move? {
        val root = Node(1f); if (grow(root, board, player) == null) return null
        if (root.moves.size == 1) { thought(root.moves[0], 0f); return root.moves[0] }
        var last = -1
        for (n in 0 until looks) {
            if (!going()) break
            val path = arrayListOf(root); var node = root; var b = board; var p = player
            while (node.moves.isNotEmpty()) { val i = choose(node); b = b.after(node.moves[i]); p = -p; node = node.next[i]; path += node }
            var value = b.over(p) ?: if (node.visits == 0) grow(node, b, p) ?: -1f else node.value
            for (o in path.asReversed()) { o.visits++; o.sum += value; value = -value }
            val now = root.next.indices.maxBy { root.next[it].visits }
            if (now != last || n % 16 == 15) { last = now; thought(root.moves[now], -root.next[now].value) }
        }
        val most = root.next.maxOf { it.visits }
        // Of two moves which were looked at equally often, the one which looks better.
        return root.moves[root.next.indices.filter { root.next[it].visits == most }.minBy { root.next[it].value }]
    }

    private fun choose(node: Node): Int {
        val all = kotlin.math.sqrt(node.visits.toFloat()); var best = 0; var most = Float.NEGATIVE_INFINITY
        for (i in node.next.indices) { val c = node.next[i]; val score = -c.value + curious * c.prior * all / (1 + c.visits); if (score > most) { most = score; best = i } }
        return best
    }

    private fun grow(node: Node, board: Board, player: Int): Float? {
        val moves = board.moves(player); if (moves.isEmpty()) return null
        val value = net.look(board, player); val top = net.policy.max()
        val weights = FloatArray(moves.size) { kotlin.math.exp(net.policy[moves[it].from] - top) }; val sum = weights.sum()
        node.moves = moves; node.next = Array(moves.size) { Node(if (sum > 0) weights[it] / sum else 1f / moves.size) }
        return value
    }
}
