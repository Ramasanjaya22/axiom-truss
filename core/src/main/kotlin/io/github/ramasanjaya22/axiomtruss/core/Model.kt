package io.github.ramasanjaya22.axiomtruss.core

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/** SI units throughout: metres, newtons, pascals, kilograms. */
const val YOUNGS_MODULUS = 200e9
const val YIELD_STRESS = 250e6
const val STEEL_DENSITY = 7850.0

/** Outside diameter over wall thickness of the round tube every member is assumed to be. */
private const val DIAMETER_OVER_THICKNESS = 20.0

@Serializable
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)

    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)

    val length
        get() = sqrt(x * x + y * y + z * z)

    val isFinite
        get() = x.isFinite() && y.isFinite() && z.isFinite()
}

@Serializable
data class Node(
    val id: Int,
    val pos: Vec3,
    val fixX: Boolean = false,
    val fixY: Boolean = false,
    val fixZ: Boolean = false,
)

/** A pin-ended bar between nodes [a] and [b] with cross-section [area] in square metres. */
@Serializable data class Member(val id: Int, val a: Int, val b: Int, val area: Double)

/** Point loads in newtons, keyed by node id. */
typealias Loads = Map<Int, Vec3>

@Serializable
data class Truss(val nodes: List<Node>, val members: List<Member>) {
    fun node(id: Int): Node = nodes.first { it.id == id }

    fun length(member: Member): Double = (node(member.b).pos - node(member.a).pos).length

    fun mass(): Double = members.sumOf { it.area * length(it) * STEEL_DENSITY }

    fun sever(memberId: Int): Truss {
        require(members.any { it.id == memberId }) { "no member $memberId" }
        return copy(members = members.filter { it.id != memberId })
    }
}

fun capacityTension(area: Double): Double = area * YIELD_STRESS

/** Yield or Euler buckling of a pin-ended round tube, whichever comes first. */
fun capacityCompression(area: Double, length: Double): Double {
    // area = pi * t^2 * (D/t - 1)
    val t = sqrt(area / (PI * (DIAMETER_OVER_THICKNESS - 1)))
    val outer = DIAMETER_OVER_THICKNESS * t
    val inner = outer - 2 * t
    val secondMoment = PI / 64 * (outer * outer * outer * outer - inner * inner * inner * inner)
    val euler = PI * PI * YOUNGS_MODULUS * secondMoment / (length * length)
    return min(capacityTension(area), euler)
}
