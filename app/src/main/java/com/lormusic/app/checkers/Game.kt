package com.lormusic.app.checkers

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal enum class Level(val looks: Int) { EASY(6), MIDDLE(60), HARD(260) }
internal enum class Mood { CALM, THINKING, PLAYING, HAPPY, OUCH, WON, LOST, EVEN }

/** The state of one game, and how it is played: the person is the player below, the cat the one above. Everything which moves is measured in squares of the board. */
@Stable
internal class Game(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("checkers", Context.MODE_PRIVATE)
    var board by mutableStateOf(prefs.getString("board", null)?.let(Board::read) ?: Board()); private set
    /** 1 when the person has to move, -1 when the cat has. */
    var turn by mutableIntStateOf(prefs.getInt("turn", 1).let { if (it == -1) -1 else 1 }); private set
    var level by mutableStateOf(Level.entries.getOrElse(prefs.getInt("level", 1)) { Level.MIDDLE }); private set
    var loud by mutableStateOf(prefs.getBoolean("loud", true)); private set
    var won by mutableIntStateOf(prefs.getInt("won", 0)); private set
    var lost by mutableIntStateOf(prefs.getInt("lost", 0)); private set
    var even by mutableIntStateOf(prefs.getInt("even", 0)); private set
    /** Null as long as it goes on; 1 when the person has won, -1 for the cat, 0 for neither. */
    var result by mutableStateOf<Int?>(null); private set
    var chosen by mutableIntStateOf(-1)
    var mood by mutableStateOf(Mood.CALM); private set
    /** What the cat considers right now. */
    var idea by mutableStateOf<Move?>(null); private set
    var last by mutableStateOf<Move?>(null); private set
    var busy by mutableStateOf(false); private set
    /** The square whose man is in the air, and where that is. */
    var lifted by mutableIntStateOf(-1); private set
    val air = Animatable(Offset.Zero, Offset.VectorConverter)
    val height = Animatable(0f)
    /** Where the paw is, and how far it is stretched out: 0 is at rest. */
    val paw = Animatable(Offset(5f, -1f), Offset.VectorConverter)
    val reach = Animatable(0f)
    /** Men which have just been taken and fade away: their square and what they were. */
    val going = mutableStateMapOf<Int, Int>()
    val fade = Animatable(1f)
    var bell by mutableLongStateOf(0L); private set

    private val past = ArrayList<String>().apply { prefs.getString("past", null)?.split(',')?.filterTo(this) { Board.read(it) != null } }
    private val seen = HashMap<String, Int>()
    private var quiet = prefs.getInt("quiet", 0)
    private var net: CheckersNet? = null
    private val sound = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val tock = runCatching { context.assets.openFd("checkers/tock.ogg").use { sound.load(it, 1) } }.getOrDefault(0)

    init { finish() }

    val moves by derivedStateOf { if (result == null && turn == 1) board.moves(1) else emptyList() }
    val mayUndo get() = !busy && past.isNotEmpty()
    fun targets(from: Int) = moves.filter { it.from == from }

    fun close() = sound.release()
    private fun knock(rate: Float) { if (loud) sound.play(tock, .8f, .8f, 1, 0, rate) }
    fun level(l: Level) { level = l; prefs.edit().putInt("level", l.ordinal).apply() }
    fun loud(on: Boolean) { loud = on; prefs.edit().putBoolean("loud", on).apply() }

    fun again(first: Int) { if (busy) return; board = Board(); turn = first; result = null; chosen = -1; last = null; mood = Mood.CALM; past.clear(); seen.clear(); quiet = 0; keep() }

    /** Back to the board before the last move of the person. */
    fun undo() { if (busy) return; board = past.removeLastOrNull()?.let(Board::read) ?: return; turn = 1; result = null; last = null; chosen = -1; mood = Mood.CALM; quiet = 0; seen.clear(); keep() }

    private fun keep() = prefs.edit().putString("board", board.write()).putInt("turn", turn).putInt("quiet", quiet).putString("past", past.takeLast(60).joinToString(",")).apply()

    private fun place(square: Int) = Offset(square % 8 + .5f, square / 8 + .5f)

    /** The person moves. @param from where the man is in the air when a finger has carried it there. */
    suspend fun play(move: Move, from: Offset? = null) {
        if (busy || turn != 1 || move !in moves) return
        busy = true; chosen = -1; past += board.write()
        try {
            lifted = move.from; air.snapTo(from ?: place(move.from)); if (from == null) height.animateTo(1f, tween(90)) else height.snapTo(1f)
            // A finger which has brought it to the end does not need to see the way again.
            for (i in 1 until move.squares.size) if (from == null || i == move.squares.lastIndex) hop(move, i, if (from == null) 230 else 90) else take(move, i)
            land(move)
        } finally { lifted = -1; busy = false }
        if (result == null) react(if (move.taken.isNotEmpty()) Mood.OUCH else Mood.CALM)
    }

    /** The cat thinks and moves. */
    suspend fun answer() {
        if (busy || turn != -1 || result != null) return
        busy = true; var glad: Boolean? = null
        try {
            if (mood == Mood.OUCH) delay(850); mood = Mood.THINKING
            val now = board; val all = now.moves(-1); val ideas = java.util.Collections.synchronizedList(ArrayList<Move>()); val began = System.nanoTime()
            var move: Move? = null; var ready = false
            coroutineScope {
                val search = async(Dispatchers.Default) {
                    val n = net ?: CheckersNet(context.assets.open("checkers/net.bin").use { it.readBytes() }).also { net = it }
                    val best = Search(n).best(now, -1, level.looks, { isActive && System.nanoTime() - began < 6_000_000_000L }) { m, _ -> if (ideas.lastOrNull() != m) ideas += m }
                    // On the easy level the cat now and then plays with the first man it sees.
                    if (level == Level.EASY && Random.nextFloat() < .3f) all.random() else best
                }
                search.invokeOnCompletion { ready = true }
                // It looks from one possible move to the next, for as long as it thinks and long enough to be seen.
                var i = 0; val shortest = if (all.size == 1) 1 else 3
                while (!ready || i < shortest) { idea = synchronized(ideas) { ideas.getOrNull(i) } ?: all.random(); i++; delay(430) }
                move = search.await()
            }
            val m = move ?: return; idea = m; delay(260); mood = Mood.PLAYING
            paw.snapTo(Offset(5f, -1f)); bell = System.nanoTime()
            coroutineScope { launch { reach.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }; paw.animateTo(place(m.from), tween(420, easing = FastOutSlowInEasing)) }
            delay(90); lifted = m.from; air.snapTo(place(m.from)); height.animateTo(1f, tween(130))
            for (i in 1 until m.squares.size) hop(m, i, 340, true)
            land(m); lifted = -1; delay(110); idea = null
            coroutineScope { launch { delay(90); reach.animateTo(0f, tween(360, easing = FastOutSlowInEasing)) }; paw.animateTo(Offset(5f, -1f), tween(430, easing = FastOutSlowInEasing)) }
            if (result == null) glad = m.taken.isNotEmpty()
        } finally {
            // Closed in the middle of it: the board is either the old or the new one, never something in between.
            lifted = -1; idea = null; if (mood == Mood.THINKING || mood == Mood.PLAYING) mood = Mood.CALM
            withContext(kotlinx.coroutines.NonCancellable) { reach.snapTo(0f); height.snapTo(0f) }
            busy = false
        }
        glad?.let { react(if (it) Mood.HAPPY else Mood.CALM) }
    }

    private suspend fun hop(move: Move, i: Int, time: Int, withPaw: Boolean = false) = coroutineScope {
        val to = place(move.squares[i]); if (withPaw) launch { paw.animateTo(to, tween(time, easing = FastOutSlowInEasing)) }
        air.animateTo(to, tween(time, easing = FastOutSlowInEasing)); take(move, i); if (i < move.squares.lastIndex) { knock(1.15f); delay(60) }
    }

    private suspend fun take(move: Move, i: Int) { move.taken.getOrNull(i - 1)?.let { going[it] = board[it]; if (i == 1) fade.snapTo(1f) } }

    private suspend fun land(move: Move) {
        height.animateTo(0f, tween(110)); val man = kotlin.math.abs(board[move.from]) == 1; last = move
        val mover = turn; board = board.after(move); turn = -turn; lifted = -1
        quiet = if (man || move.taken.isNotEmpty()) 0 else quiet + 1; val key = "$turn${board.write()}"; seen[key] = (seen[key] ?: 0) + 1
        knock(if (mover == 1) 1f else .88f); finish(true); keep()
        if (move.taken.isNotEmpty()) { fade.animateTo(0f, tween(240)); going.clear() }
    }

    private fun finish(count: Boolean = false) {
        val end = board.over(turn); val r = when { end != null -> if (end < 0) -turn else turn; quiet >= 40 || seen.values.any { it >= 3 } -> 0; else -> return }
        result = r; mood = when (r) { 1 -> Mood.LOST; -1 -> Mood.WON; else -> Mood.EVEN }
        if (!count) return
        when (r) { 1 -> won++; -1 -> lost++; else -> even++ }
        prefs.edit().putInt("won", won).putInt("lost", lost).putInt("even", even).apply()
    }

    private suspend fun react(to: Mood) { if (to == Mood.CALM) { mood = Mood.CALM; return }; mood = to; bell = System.nanoTime(); delay(if (to == Mood.HAPPY) 1300 else 900); if (mood == to) mood = Mood.CALM }
}
