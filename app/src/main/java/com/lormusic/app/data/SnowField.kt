package com.lormusic.app.data

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** One snowflake. Its position depends only on time, so nothing is allocated or stored per frame. Units are dp. */
class SnowFlake(
    private val column: Float,
    private val phase: Float,
    private val speed: Float,
    private val sway: Float,
    val radius: Float,
    val alpha: Float,
) {
    fun x(seconds: Float, width: Float): Float =
        column * width + sway * sin(seconds * .9f + phase * 2f * PI.toFloat())

    /** Falls from just above the top edge to just below the bottom one, then starts over. */
    fun y(seconds: Float, height: Float): Float {
        val travel = height + 2f * radius
        return (phase * travel + seconds * speed) % travel - radius
    }
}

object SnowField {
    fun count(width: Float): Int = (width / 13f).roundToInt().coerceIn(5, 28)

    fun create(width: Float, seed: Int = 27): List<SnowFlake> {
        val random = Random(seed)
        val count = count(width)
        return List(count) { index ->
            val depth = random.nextFloat() // Near flakes are larger, brighter and faster.
            SnowFlake(
                column = (index + random.nextFloat()) / count,
                phase = random.nextFloat(),
                speed = 7f + 9f * depth,
                sway = 2f + 4f * random.nextFloat(),
                radius = .8f + 1.3f * depth,
                alpha = .35f + .5f * depth,
            )
        }
    }
}
