package io.github.ramasanjaya22.axiomtruss.render

import io.github.ramasanjaya22.axiomtruss.core.Vec3
import kotlin.math.sqrt

/** A unit quaternion. */
data class Rotation(val x: Double, val y: Double, val z: Double, val w: Double)

/** Where to put a box of [length] along +X so that it spans two points. */
data class Segment(val centre: Vec3, val length: Double, val rotation: Rotation)

fun segment(a: Vec3, b: Vec3): Segment {
    val d = b - a
    val length = d.length
    val (dx, dy, dz) = d * (1 / length)
    // Shortest arc from +X to d: axis = X x d, w = 1 + X . d.
    val w = 1 + dx
    val rotation =
        if (w < 1e-9) {
            Rotation(0.0, 0.0, 1.0, 0.0) // half turn about Z
        } else {
            val n = sqrt(dz * dz + dy * dy + w * w)
            Rotation(0.0, -dz / n, dy / n, w / n)
        }
    return Segment((a + b) * 0.5, length, rotation)
}

data class Rgb(val r: Float, val g: Float, val b: Float)

val GREY = Rgb(0.55f, 0.57f, 0.60f)
val AMBER = Rgb(1.00f, 0.70f, 0.10f)
val VERMILION = Rgb(0.94f, 0.27f, 0.12f)

private fun mix(a: Rgb, b: Rgb, t: Float) =
    Rgb(a.r * (1 - t) + b.r * t, a.g * (1 - t) + b.g * t, a.b * (1 - t) + b.b * t)

/** Heat map over utilization: grey when idle, amber at half capacity, vermilion at capacity. */
fun heat(utilization: Double): Rgb {
    val u = utilization.toFloat().coerceIn(0f, 1f)
    return if (u <= 0.5f) mix(GREY, AMBER, u * 2) else mix(AMBER, VERMILION, u * 2 - 1)
}
