package io.github.ramasanjaya22.axiomtruss.core

import kotlin.math.abs
import org.ejml.data.DMatrixRMaj
import org.ejml.dense.row.factory.DecompositionFactory_DDRM

/** [force] is in newtons, tension positive. */
data class MemberResult(val id: Int, val force: Double, val capacity: Double) {
    val utilization
        get() = abs(force) / capacity
}

data class Report(
    val collapsed: Boolean,
    val displacements: Map<Int, Vec3>,
    val members: List<MemberResult>,
) {
    /** Smallest capacity over force across all members; zero once the structure is a mechanism. */
    val safetyFactor: Double
        get() =
            if (collapsed) 0.0
            else members.minOfOrNull { it.capacity / abs(it.force) } ?: Double.POSITIVE_INFINITY

    val failed: List<Int>
        get() = members.filter { it.utilization > 1.0 }.map { it.id }
}

private val COLLAPSED = Report(collapsed = true, displacements = emptyMap(), members = emptyList())

/** Eigenvalues this far below the largest one are treated as zero stiffness. */
private const val SINGULAR_TOLERANCE = 1e-9

/** Forces below this are round-off, not load. */
private const val ZERO_FORCE = 1e-6

private fun validate(truss: Truss, loads: Loads) {
    val ids = truss.nodes.map { it.id }.toSet()
    require(ids.size == truss.nodes.size) { "duplicate node id" }
    require(truss.nodes.all { it.pos.isFinite }) { "non-finite node position" }
    require(truss.members.map { it.id }.toSet().size == truss.members.size) { "duplicate member id" }
    truss.members.forEach {
        require(it.a in ids && it.b in ids) { "member ${it.id} uses an unknown node" }
        require(it.area > 0 && it.area.isFinite()) { "member ${it.id} needs a positive area" }
        require(truss.length(it) > 1e-9) { "member ${it.id} has zero length" }
    }
    require(loads.keys.all { it in ids }) { "load on an unknown node" }
    require(loads.values.all { it.isFinite }) { "non-finite load" }
}

/** Linear elastic Direct Stiffness Method for a pin-jointed 3D truss. */
fun analyze(truss: Truss, loads: Loads): Report {
    validate(truss, loads)

    // Nodes left with no members and no load (for example after a sever) take no part.
    val connected = truss.members.flatMap { listOf(it.a, it.b) }.toSet()
    val dofs = mutableMapOf<Int, IntArray>() // node id -> equation number per axis, -1 if held
    var n = 0
    for (node in truss.nodes) {
        val loaded = (loads[node.id]?.length ?: 0.0) > 0
        val active = node.id in connected || loaded
        val held = booleanArrayOf(node.fixX, node.fixY, node.fixZ)
        dofs[node.id] = IntArray(3) { if (held[it] || !active) -1 else n++ }
    }

    fun direction(m: Member): DoubleArray {
        val d = truss.node(m.b).pos - truss.node(m.a).pos
        val l = d.length
        return doubleArrayOf(d.x / l, d.y / l, d.z / l)
    }

    val displacement = DoubleArray(n)
    if (n > 0) {
        val stiffness = DMatrixRMaj(n, n)
        for (m in truss.members) {
            val c = direction(m)
            val k = YOUNGS_MODULUS * m.area / truss.length(m)
            val eq = dofs.getValue(m.a) + dofs.getValue(m.b)
            for (i in 0 until 6) for (j in 0 until 6) {
                if (eq[i] < 0 || eq[j] < 0) continue
                val sign = if ((i < 3) == (j < 3)) 1.0 else -1.0
                stiffness.add(eq[i], eq[j], sign * k * c[i % 3] * c[j % 3])
            }
        }
        val force = DoubleArray(n)
        for ((id, load) in loads) {
            val eq = dofs.getValue(id)
            doubleArrayOf(load.x, load.y, load.z).forEachIndexed { axis, value ->
                if (eq[axis] >= 0) force[eq[axis]] += value
            }
        }

        // The eigendecomposition both detects mechanisms and solves the system.
        val eigen = DecompositionFactory_DDRM.eig(n, true, true)
        check(eigen.decompose(stiffness)) { "eigendecomposition failed" }
        val values = DoubleArray(n) { eigen.getEigenvalue(it).real }
        val largest = values.maxOf { abs(it) }
        if (values.any { it <= largest * SINGULAR_TOLERANCE }) return COLLAPSED
        for (mode in 0 until n) {
            val vector = eigen.getEigenVector(mode)
            var projected = 0.0
            for (i in 0 until n) projected += vector[i] * force[i]
            for (i in 0 until n) displacement[i] += vector[i] * projected / values[mode]
        }
    }

    val moved =
        truss.nodes.associate { node ->
            val eq = dofs.getValue(node.id)
            val u = DoubleArray(3) { if (eq[it] < 0) 0.0 else displacement[eq[it]] }
            node.id to Vec3(u[0], u[1], u[2])
        }
    val members =
        truss.members.map { m ->
            val c = direction(m)
            val d = moved.getValue(m.b) - moved.getValue(m.a)
            val length = truss.length(m)
            val raw = YOUNGS_MODULUS * m.area / length * (c[0] * d.x + c[1] * d.y + c[2] * d.z)
            val force = if (abs(raw) < ZERO_FORCE) 0.0 else raw
            MemberResult(
                m.id,
                force,
                if (force >= 0) capacityTension(m.area) else capacityCompression(m.area, length),
            )
        }
    return Report(collapsed = false, displacements = moved, members = members)
}
