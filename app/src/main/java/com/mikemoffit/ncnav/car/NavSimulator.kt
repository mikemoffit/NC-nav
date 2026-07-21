package com.mikemoffit.ncnav.car

import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import androidx.car.app.navigation.model.Maneuver
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Drives a fake vehicle along the fixed Night City demo route and exposes the
 * live values both the map renderer (position, bearing) and the
 * NavigationTemplate (maneuver, distances, ETA) need.
 *
 * Route geometry lives in map-space: the same 1280x720 virtual coordinate
 * system the HTML concept uses, so the renderer and the concept stay in sync.
 */
class NavSimulator(private val onNavDataChanged: () -> Unit) {

    data class Turn(
        val maneuverType: Int,
        val road: String,
        val cue: String,
    )

    companion object {
        const val METERS_PER_UNIT = 3.6f
        const val DESTINATION_NAME = "AFTERLIFE"
        const val DESTINATION_ADDRESS = "Little China — Watson Dist."

        /** Route vertices, matching the concept's SVG route path. */
        val ROUTE = listOf(
            PointF(320f, 530f),
            PointF(320f, 420f),
            PointF(610f, 420f),
            PointF(610f, 240f),
            PointF(880f, 240f),
            PointF(880f, 140f),
        )

        /** Turn metadata for each interior vertex of ROUTE (and arrival at the last). */
        val TURNS = listOf(
            Turn(Maneuver.TYPE_TURN_NORMAL_RIGHT, "Corpo Plaza Blvd", "Turn right onto Corpo Plaza Blvd"),
            Turn(Maneuver.TYPE_TURN_NORMAL_LEFT, "City Center Expwy", "Turn left onto NC-1 / City Center Expwy"),
            Turn(Maneuver.TYPE_TURN_NORMAL_RIGHT, "Memorial Park Way", "Turn right onto Memorial Park Way"),
            Turn(Maneuver.TYPE_TURN_NORMAL_LEFT, "Little China Alley", "Turn left onto Little China Alley"),
            Turn(Maneuver.TYPE_DESTINATION, DESTINATION_NAME, "Arrive at Afterlife"),
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private val segmentLengths: List<Float> = ROUTE.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
    private val cumulativeLengths: List<Float> = segmentLengths.runningFold(0f) { acc, len -> acc + len }
    private val totalUnits: Float = cumulativeLengths.last()

    private var distAlongUnits = 0f
    private var running = false
    private val baseSpeedMps = 17.2f // ~62 km/h
    private var jitterMps = 0f

    // Last values pushed to the template, used to throttle invalidations.
    private var lastReportedManeuverMeters = -1
    private var lastReportedRemainingMinutes = -1

    var speedKmh: Int = 62
        private set

    private val tick = object : Runnable {
        override fun run() {
            step(0.1f)
            handler.postDelayed(this, 100L)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }

    private fun step(dtSeconds: Float) {
        if (Random.nextFloat() < 0.15f) {
            jitterMps = Random.nextFloat() * 3f - 1.5f
        }
        val speedMps = baseSpeedMps + jitterMps
        speedKmh = (speedMps * 3.6f).toInt()

        distAlongUnits += speedMps / METERS_PER_UNIT * dtSeconds
        if (distAlongUnits >= totalUnits) {
            // Demo loop: back to the start of the route.
            distAlongUnits = 0f
        }

        val maneuverMeters = (distanceToManeuverMeters() / 25).toInt()
        val remainingMinutes = remainingTimeSeconds().toInt() / 60
        if (maneuverMeters != lastReportedManeuverMeters || remainingMinutes != lastReportedRemainingMinutes) {
            lastReportedManeuverMeters = maneuverMeters
            lastReportedRemainingMinutes = remainingMinutes
            onNavDataChanged()
        }
    }

    /** Index of the route vertex the vehicle is heading toward. */
    private fun nextVertexIndex(): Int {
        for (i in 1 until cumulativeLengths.size) {
            if (cumulativeLengths[i] > distAlongUnits) return i
        }
        return cumulativeLengths.size - 1
    }

    fun position(): PointF {
        val next = nextVertexIndex()
        val segStart = cumulativeLengths[next - 1]
        val segLen = segmentLengths[next - 1]
        val t = if (segLen <= 0f) 0f else ((distAlongUnits - segStart) / segLen).coerceIn(0f, 1f)
        val a = ROUTE[next - 1]
        val b = ROUTE[next]
        return PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }

    /** Heading in degrees, 0 = up/north in map space, clockwise. */
    fun bearingDegrees(): Float {
        val next = nextVertexIndex()
        val a = ROUTE[next - 1]
        val b = ROUTE[next]
        return Math.toDegrees(atan2((b.x - a.x).toDouble(), -(b.y - a.y).toDouble())).toFloat()
    }

    fun currentTurn(): Turn = TURNS[(nextVertexIndex() - 1).coerceIn(0, TURNS.size - 1)]

    /** Map-space point of the upcoming turn, for the renderer's target brackets. */
    fun nextTurnPoint(): PointF = ROUTE[nextVertexIndex()]

    fun distanceToManeuverMeters(): Float =
        (cumulativeLengths[nextVertexIndex()] - distAlongUnits) * METERS_PER_UNIT

    fun remainingMeters(): Float = (totalUnits - distAlongUnits) * METERS_PER_UNIT

    fun remainingTimeSeconds(): Long =
        (remainingMeters() / baseSpeedMps).toLong().coerceAtLeast(0L)

    fun arrivalTimeMillis(): Long = System.currentTimeMillis() + remainingTimeSeconds() * 1000L
}
