package com.lormusic.app.data

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest

/**
 * Small covers, drawn four times as large by a network (Real-ESRGAN, the compact one) on the phone itself. It takes some seconds, so every cover is done once and kept.
 */
internal object CoverUpscaler {
    private const val TIMES = 4
    private const val TILE = 128
    /** What a tile sees of its neighbours, so that no seams come out. */
    private const val EDGE = 16
    const val LARGE = 1200
    private const val KEPT = 150
    private const val PATIENCE = 45_000L
    private val one = Mutex()
    @Volatile private var tooSlow = false

    /** Whether a picture of this size gets better by it: large ones are sharp anyway, and out of a stamp nothing can be read. */
    fun wants(width: Int, height: Int) = maxOf(width, height) < 900 && minOf(width, height) >= 90

    /** Where the parts of a side of [length] begin. */
    fun tiles(length: Int): List<IntRange> = (0 until length step TILE).map { it until minOf(it + TILE, length) }

    private fun file(context: Context, key: String) = File(File(context.cacheDir, "covers").apply { mkdirs() }, MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".jpg")

    suspend fun kept(context: Context, key: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = file(context, key)
        if (!file.exists()) null else { file.setLastModified(System.currentTimeMillis()); BitmapFactory.decodeFile(file.path) }
    }

    suspend fun sharpen(context: Context, key: String, picture: Bitmap): Bitmap? {
        if (tooSlow || !wants(picture.width, picture.height)) return null
        return one.withLock {
            kept(context, key) ?: withContext(Dispatchers.Default) {
                val network = context.assets.open("cover/upscale.onnx").use { it.readBytes() }
                val large = draw(picture, network) ?: return@withContext null
                withContext(Dispatchers.IO) {
                    val file = file(context, key); val part = File(file.path + ".part")
                    if (runCatching { part.outputStream().use { large.compress(Bitmap.CompressFormat.JPEG, 93, it) } }.getOrDefault(false)) part.renameTo(file) else part.delete()
                    file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEPT)?.forEach { it.delete() }
                }
                large
            }
        }
    }

    internal suspend fun draw(picture: Bitmap, network: ByteArray): Bitmap? {
        val context = kotlin.coroutines.coroutineContext
        val from = if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        val wide = from.width; val high = from.height
        val environment = OrtEnvironment.getEnvironment()
        // Two threads: the music, the automix and the screen need the others.
        return OrtSession.SessionOptions().use { it.setIntraOpNumThreads(2); environment.createSession(network, it) }.use { session ->
            val full = Bitmap.createBitmap(wide * TIMES, high * TIMES, Bitmap.Config.ARGB_8888)
            val rows = tiles(high); val columns = tiles(wide); val began = System.currentTimeMillis(); var done = 0
            for (row in rows) for (column in columns) {
                context.ensureActive()
                val left = (column.first - EDGE).coerceAtLeast(0); val top = (row.first - EDGE).coerceAtLeast(0)
                val right = (column.last + 1 + EDGE).coerceAtMost(wide); val bottom = (row.last + 1 + EDGE).coerceAtMost(high)
                val w = right - left; val h = bottom - top; val n = w * h
                val pixels = IntArray(n); from.getPixels(pixels, 0, w, left, top, w, h)
                val input = FloatArray(3 * n)
                for (i in 0 until n) { val p = pixels[i]; input[i] = (p shr 16 and 255) / 255f; input[n + i] = (p shr 8 and 255) / 255f; input[2 * n + i] = (p and 255) / 255f }
                val output = FloatArray(3 * n * TIMES * TIMES)
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(input), longArrayOf(1, 3, h.toLong(), w.toLong())).use { x -> session.run(mapOf("x" to x)).use { (it[0] as OnnxTensor).floatBuffer.get(output) } }
                val W = w * TIMES; val N = n * TIMES * TIMES
                val outWide = (column.last + 1 - column.first) * TIMES; val outHigh = (row.last + 1 - row.first) * TIMES
                val out = IntArray(outWide * outHigh); val offX = (column.first - left) * TIMES; val offY = (row.first - top) * TIMES
                fun byte(v: Float) = (v * 255f + .5f).toInt().coerceIn(0, 255)
                for (y in 0 until outHigh) for (x in 0 until outWide) { val i = (y + offY) * W + x + offX; out[y * outWide + x] = (255 shl 24) or (byte(output[i]) shl 16) or (byte(output[N + i]) shl 8) or byte(output[2 * N + i]) }
                full.setPixels(out, 0, outWide, column.first * TIMES, row.first * TIMES, outWide, outHigh)
                if (++done == 1 && (System.currentTimeMillis() - began) * rows.size * columns.size > PATIENCE) { tooSlow = true; return null }
            }
            // The network likes to draw things anew, faces above all; some of the picture itself keeps them who they are.
            Canvas(full).drawBitmap(from, null, Rect(0, 0, full.width, full.height), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = if (minOf(wide, high) < 220) 105 else 65 })
            val longest = maxOf(full.width, full.height)
            if (longest <= LARGE) full else Bitmap.createScaledBitmap(full, full.width * LARGE / longest, full.height * LARGE / longest, true).also { if (it !== full) full.recycle() }
        }
    }
}
