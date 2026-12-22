package com.lormusic.app.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Snow lying on one dock element. All sizes are dp, [heights] is measured up from the element's top edge. */
class SnowDrift {
    val heights = FloatArray(COLUMNS)
    var width = 0f; private set
    var radius = 0f; private set

    fun resize(width: Float, height: Float) {
        this.width = width
        radius = minOf(width, height) / 2f
    }

    fun columnX(index: Int) = width * index / (COLUMNS - 1)

    /** How far the rounded top edge has dropped at [x]; the element is a capsule. */
    fun edge(x: Float): Float {
        val away = shoulder(x)
        return radius - sqrt((radius * radius - away * away).coerceAtLeast(0f))
    }

    /** Snow slides off the steep shoulders, so it only gets deep where the edge is close to flat. */
    fun capacity(x: Float): Float {
        if (radius <= 0f) return 0f
        val away = shoulder(x) / radius
        val flat = ((sqrt((1f - away * away).coerceAtLeast(0f)) - .6f) / .4f).coerceIn(0f, 1f)
        val uneven = .82f + .18f * sin(x * .071f) * sin(x * .023f + 1f)
        return MAX_DEPTH * flat * flat * (3f - 2f * flat) * uneven
    }

    fun height(x: Float): Float {
        if (width <= 0f) return 0f
        val at = (x / width * (COLUMNS - 1)).coerceIn(0f, COLUMNS - 1f)
        val left = at.toInt().coerceAtMost(COLUMNS - 2)
        return heights[left] + (heights[left + 1] - heights[left]) * (at - left)
    }

    /** Adds [area] square dp of snow around [x] as a soft mound; full places take less. */
    fun deposit(x: Float, area: Float) {
        if (width <= 0f) return
        val peak = area / (SPREAD * 2.5f)
        for (i in 0 until COLUMNS) {
            val column = columnX(i)
            val distance = (column - x) / SPREAD
            if (abs(distance) > 3f) continue
            val room = capacity(column)
            if (room <= 0f) continue
            val free = (1f - heights[i] / room).coerceIn(0f, 1f)
            heights[i] = (heights[i] + peak * exp(-distance * distance / 2f) * free).coerceAtMost(room)
        }
    }

    /** Evens out bumps and lets the snow settle very slowly. */
    fun relax(seconds: Float) {
        val flow = (seconds * .5f).coerceIn(0f, .25f)
        val keep = 1f - (seconds * .002f).coerceIn(0f, 1f)
        var previous = heights[0]
        for (i in 1 until COLUMNS - 1) {
            val current = heights[i]
            val evened = current + flow * (previous + heights[i + 1] - 2f * current)
            heights[i] = (evened * keep).coerceIn(0f, capacity(columnX(i)))
            previous = current
        }
    }

    /** Ready-made snow for when animations are switched off. */
    fun fill() { for (i in 0 until COLUMNS) heights[i] = capacity(columnX(i)) * .7f }

    private fun shoulder(x: Float) =
        maxOf(radius - x, x - (width - radius), 0f).coerceAtMost(radius)

    companion object {
        const val COLUMNS = 72
        const val MAX_DEPTH = 8.5f
        private const val SPREAD = 9f
    }
}

class Snowflake {
    var x = 0f
    var y = 0f
    var radius = 1f
    var alpha = 1f
    var speed = 0f
    var sway = 0f
    var phase = 0f
    /** The element this flake lands on; null falls past everything. Lets some snow reach the dock in front of the player. */
    var target: String? = null
    /** 0 while falling, then grows to 1 while the flake melts into the drift. */
    var landing = 0f
    /** Where the flake touched down, relative to its target. */
    var landedX = 0f
}

/** Flakes fall over the whole screen and turn into drifts on the registered elements. */
class SnowSimulation(seed: Int = 27) {
    class Surface(val left: Float, val top: Float)

    private val random = Random(seed)
    private val drifts = mutableMapOf<String, SnowDrift>()
    private val surfaces = mutableMapOf<String, Surface>()
    private val names = mutableListOf<String>()
    private var time = 0f
    private var width = 0f
    private var height = 0f
    var flakes: List<Snowflake> = emptyList(); private set

    /** Drifts outlive their element, so the snow is still there when the dock comes back. */
    fun drift(name: String): SnowDrift = drifts.getOrPut(name) { SnowDrift() }

    fun place(name: String, left: Float, top: Float) {
        if (surfaces.put(name, Surface(left, top)) == null) names += name
    }

    fun remove(name: String) { surfaces.remove(name); names.remove(name) }

    fun resize(width: Float, height: Float) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        val count = if (width <= 0f || height <= 0f) 0 else (width * height / 6500f).toInt().coerceIn(12, 60)
        flakes = List(count) { Snowflake().also { spawn(it); it.y = random.nextFloat() * height } }
    }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .1f)
        time += dt
        flakes.forEach { move(it, dt) }
        names.forEach { drift(it).relax(dt) }
    }

    private fun move(flake: Snowflake, dt: Float) {
        val target = flake.target
        val surface = target?.let(surfaces::get)
        if (flake.landing > 0f) {
            if (surface == null) { spawn(flake); return }
            val drift = drift(target)
            val step = minOf(dt / LANDING_SECONDS, 1f - flake.landing)
            drift.deposit(flake.landedX, FLAKE_AREA * flake.radius * flake.radius * step)
            flake.landing += step
            // Sink with the element, which may itself be moving.
            flake.x = surface.left + flake.landedX
            flake.y = surface.top + drift.edge(flake.landedX) - drift.height(flake.landedX)
            if (flake.landing >= .999f) spawn(flake)
            return
        }
        val before = flake.y
        flake.y += flake.speed * dt
        flake.x += flake.sway * sin(time * .9f + flake.phase) * dt
        if (surface != null) {
            val drift = drift(target)
            val x = flake.x - surface.left
            if (x in 0f..drift.width && drift.capacity(x) > .4f) {
                val ground = surface.top + drift.edge(x) - drift.height(x)
                if (before <= ground + 1f && flake.y >= ground) {
                    flake.landing = .001f
                    flake.landedX = x
                    flake.y = ground
                }
            }
        }
        if (flake.y > height + 4f) spawn(flake)
    }

    private fun spawn(flake: Snowflake) {
        val depth = random.nextFloat() // Near flakes are larger, brighter and faster.
        flake.radius = 1f + 1.6f * depth
        flake.alpha = .35f + .5f * depth
        flake.speed = 38f + 42f * depth
        flake.sway = 5f + 9f * random.nextFloat()
        flake.phase = random.nextFloat() * 2f * PI.toFloat()
        flake.landing = 0f
        flake.y = -4f - random.nextFloat() * 40f
        flake.target = if (names.isEmpty() || random.nextFloat() < .25f) null else pickTarget()
        val surface = flake.target?.let(surfaces::get)
        flake.x = if (surface == null) random.nextFloat() * width
            else surface.left + random.nextFloat() * drift(flake.target!!).width
    }

    /** Wider elements collect more flakes, so every drift grows at the same pace. */
    private fun pickTarget(): String {
        var at = random.nextFloat() * names.sumOf { drift(it).width.toDouble() }.toFloat()
        for (name in names) { at -= drift(name).width; if (at <= 0f) return name }
        return names.last()
    }

    companion object {
        private const val LANDING_SECONDS = .7f
        private const val FLAKE_AREA = 7f
    }
}
