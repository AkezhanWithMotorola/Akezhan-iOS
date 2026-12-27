package com.lormusic.app.checkers

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

class CheckersTest {
    private val net = CheckersNet((File("src/main/assets/checkers/net.bin").takeIf { it.exists() } ?: File("app/src/main/assets/checkers/net.bin")).readBytes())
    private fun board(vararg men: Pair<Int, Int>) = Board(ByteArray(64)).also { b -> men.forEach { (s, p) -> b.squares[s] = p.toByte() } }

    @Test fun `the first moves`() { val b = Board(); assertEquals(7, b.moves(1).size); assertEquals(7, b.moves(-1).size); assertEquals(12, b.count(1)); assertEquals(b, Board.read(b.write())) }

    @Test fun `whoever can take must, and as many as possible`() {
        // A man on row 6 may take one to the left or two in a row to the right.
        val b = board(51 to 1, 42 to -1, 44 to -1, 30 to -1, 63 to 1)
        val moves = b.moves(1); assertEquals(1, moves.size); assertEquals(listOf(51, 37, 23), moves[0].squares.toList()); assertEquals(setOf(44, 30), moves[0].taken.toSet())
        val after = b.after(moves[0]); assertEquals(1, after.count(-1)); assertEquals(1, after[23]); assertEquals(0, after[51])
    }

    @Test fun `men do not take backwards, kings do`() {
        assertEquals(0, board(26 to 1, 35 to -1).moves(1).count { it.taken.isNotEmpty() })
        assertEquals(1, board(26 to 2, 35 to -1).moves(1).count { it.taken.isNotEmpty() })
    }

    @Test fun `a man becomes a king at the end`() { val b = board(8 to 1, 60 to -1); val m = b.moves(1).single(); assertEquals(2, b.after(m)[m.to]) }
    @Test fun `without a move the game is lost`() { assertEquals(-1f, board(60 to -1).over(1)!!, 0f); assertNull(Board().over(1)) }

    @Test fun `the network says the same as in Python`() {
        val v = net.look(Board(), 1); assertEquals(-0.0276f, v, .02f)
        floatArrayOf(5.033f, 5.737f, 5.866f, 9.644f).forEachIndexed { i, want -> assertEquals(want, net.policy[intArrayOf(40, 42, 44, 46)[i]], .03f) }
        val b = Board(); b.squares[40] = 0; b.squares[33] = 1; b.squares[1] = -2
        assertEquals(0.1284f, net.look(b, -1), .02f)
        floatArrayOf(3.73f, -1.627f, -1.629f, -0.423f).forEachIndexed { i, want -> assertEquals(want, net.policy[intArrayOf(1, 8, 10, 12)[i]], .03f) }
    }

    @Test fun `the cat beats chance`() {
        val dice = Random(5); var won = 0
        for (game in 0 until 6) {
            var b = Board(); var p = 1; var turn = 0
            while (b.over(p) == null && turn++ < 150) { val all = b.moves(p); val m = if (p == -1) Search(net).best(b, -1, 40)!! else all[dice.nextInt(all.size)]; assertTrue(m in all); b = b.after(m); p = -p }
            if (b.over(p) == -1f && p == 1) won++
        }
        println("cat won $won of 6"); assertTrue(won >= 5)
    }

    @Test fun `sixty looks are quick`() { val s = Search(net); s.best(Board(), 1, 60); val t = System.nanoTime(); s.best(Board(), 1, 60); println("60 looks ${(System.nanoTime() - t) / 1_000_000} ms") }
}
