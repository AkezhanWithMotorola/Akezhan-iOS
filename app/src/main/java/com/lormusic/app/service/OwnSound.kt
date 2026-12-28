package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.akezhan.media.Block
import com.akezhan.media.SoundChain
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The knobs of the app on the bus: the same ones which Media3 gets. As long as none of them is turned the sound passes untouched, with all bits it has.
 * @param sound the DJ's, null when the track is not mixed. @param busy whether somebody turns a knob now. @param heard gets what leaves here, for the bars on the screen.
 */
@OptIn(UnstableApi::class)
internal class OwnSound(private val sound: MixSound?, private val others: List<AudioProcessor>, private val busy: () -> Boolean, private val heard: ((FloatArray, Int, Int) -> Unit)?) : SoundChain {
    private val all = listOfNotNull(sound) + others
    private var active = emptyList<AudioProcessor>()
    private var rate = 44100
    private var on = false
    private var calm = 0
    private var came = 0L; private var gave = 0L
    private var input = ByteBuffer.allocateDirect(0)

    override fun shapeRate(newRate: Long) { rate = newRate.toInt(); on = false; calm = 0; came = 0; gave = 0; sound?.shift = 0 }
    override fun getHeld(): Long = if (on) came - gave else 0

    private fun begin() {
        var format = AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
        active = all.filter { p -> val made = runCatching { p.configure(format) }.getOrDefault(AudioProcessor.AudioFormat.NOT_SET); (p.isActive && made != AudioProcessor.AudioFormat.NOT_SET).also { if (it) format = made } }
        active.forEach { it.flush() }
        on = true; came = 0; gave = 0
    }

    override fun process(b: Block, end: Double) {
        val busy = sound?.script != null || busy()
        if (busy) { calm = 0; if (!on) begin() } else if (on) {
            // An echo is still ringing after the hand has left the knob.
            calm += b.frames.toInt()
            if (calm > rate * 15 && getHeld() == 0L) on = false
        }
        if (on && active.isNotEmpty()) {
            sound?.arrives(end * 1000)
            came += b.frames
            pass(b, false)
            gave += b.frames
        }
        if (b.frames > 0) heard?.invoke(b.data, b.frames.toInt(), rate)
    }

    override fun finish(b: Block) {
        b.setFrames(0)
        if (!on || active.isEmpty()) return
        pass(b, true); gave += b.frames
        on = false
        if (b.frames > 0) heard?.invoke(b.data, b.frames.toInt(), rate)
    }

    /** Through all of them; at the end each one gives what it has kept. */
    private fun pass(b: Block, last: Boolean) {
        var now = buffer(b.data, b.frames.toInt())
        for (p in active) {
            val parts = ArrayList<ByteBuffer>(1)
            while (now.hasRemaining()) { val before = now.remaining(); p.queueInput(now); val o = p.output; if (o.hasRemaining()) parts += kept(o); if (now.remaining() == before && !o.hasRemaining()) break }
            if (last) { p.queueEndOfStream(); repeat(64) { if (!p.isEnded) { val o = p.output; if (o.hasRemaining()) parts += kept(o) } } }
            now = if (parts.size == 1) parts[0] else ByteBuffer.allocate(parts.sumOf { it.remaining() }).order(ByteOrder.nativeOrder()).also { all -> parts.forEach { all.put(it) }; all.flip() }
        }
        val s = now.asShortBuffer(); val n = s.remaining() / 2
        b.room(n.toLong()); val d = b.data
        for (i in 0 until n * 2) d[i] = s.get(i) / 32768f
        b.setFrames(n.toLong())
    }

    /** A processor uses its buffer again for the next piece. */
    private fun kept(o: ByteBuffer): ByteBuffer { val c = ByteBuffer.allocate(o.remaining()).order(ByteOrder.nativeOrder()); c.put(o); c.flip(); return c }

    private fun buffer(d: FloatArray, frames: Int): ByteBuffer {
        if (input.capacity() < frames * 4) input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        input.clear()
        for (i in 0 until frames * 2) input.putShort(Math.round(d[i] * 32768f).coerceIn(-32768, 32767).toShort())
        input.flip(); return input
    }
}
