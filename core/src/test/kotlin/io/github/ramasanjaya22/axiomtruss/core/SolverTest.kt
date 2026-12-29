package io.github.ramasanjaya22.axiomtruss.core

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val AREA = 1.2e-3

private fun pinned(id: Int, x: Double, y: Double, z: Double) =
    Node(id, Vec3(x, y, z), fixX = true, fixY = true, fixZ = true)

private fun free(id: Int, x: Double, y: Double, z: Double) = Node(id, Vec3(x, y, z))

/** Two bars meeting at a 45 degree apex, held in the XY plane. */
private fun apex(holdZ: Boolean = true) =
    Truss(
        listOf(pinned(0, 0.0, 0.0, 0.0), pinned(1, 2.0, 0.0, 0.0), Node(2, Vec3(1.0, 1.0, 0.0), fixZ = holdZ)),
        listOf(Member(0, 0, 2, AREA), Member(1, 1, 2, AREA)),
    )

private val down = mapOf(2 to Vec3(0.0, -1000.0, 0.0))

class SolverTest {
    @Test
    fun axialBarMatchesForceAndElongation() {
        val truss =
            Truss(
                listOf(pinned(0, 0.0, 0.0, 0.0), Node(1, Vec3(2.0, 0.0, 0.0), fixY = true, fixZ = true)),
                listOf(Member(0, 0, 1, 1e-3)),
            )
        val report = analyze(truss, mapOf(1 to Vec3(1000.0, 0.0, 0.0)))
        assertFalse(report.collapsed)
        assertEquals(1000.0, report.members.single().force, 1e-6)
        assertEquals(1000.0 * 2.0 / (200e9 * 1e-3), report.displacements.getValue(1).x, 1e-12)
        assertEquals(250.0, report.safetyFactor, 1e-6) // 250 kN yield / 1 kN
    }

    @Test
    fun twoBarApexIsInCompression() {
        val report = analyze(apex(), down)
        report.members.forEach { assertEquals(-1000.0 / sqrt(2.0), it.force, 1e-6) }
    }

    @Test
    fun tripodSharesLoadInThreeDimensions() {
        // Height 3, base radius 4, so each leg is 5 long and carries P*L/(3h).
        val r = 4.0
        val truss =
            Truss(
                listOf(
                    pinned(0, r, 0.0, 0.0),
                    pinned(1, -r / 2, 0.0, r * sqrt(3.0) / 2),
                    pinned(2, -r / 2, 0.0, -r * sqrt(3.0) / 2),
                    free(3, 0.0, 3.0, 0.0),
                ),
                (0..2).map { Member(it, it, 3, AREA) },
            )
        val report = analyze(truss, mapOf(3 to Vec3(0.0, -900.0, 0.0)))
        report.members.forEach { assertEquals(-900.0 * 5.0 / 9.0, it.force, 1e-6) }
    }

    @Test
    fun bucklingGovernsSlenderAndYieldGovernsStocky() {
        assertEquals(300_000.0, capacityTension(AREA), 1e-6)
        assertEquals(86_200.0, capacityCompression(AREA, 5.0), 500.0)
        assertEquals(300_000.0, capacityCompression(AREA, 0.5), 1e-6)
    }

    @Test
    fun mechanismIsReportedAsCollapse() {
        val report = analyze(apex(holdZ = false), down)
        assertTrue(report.collapsed)
        assertEquals(0.0, report.safetyFactor, 0.0)
    }

    @Test
    fun nodeWithoutMembersOnlyCollapsesWhenLoaded() {
        val truss = apex().let { it.copy(nodes = it.nodes + free(3, 5.0, 5.0, 5.0)) }
        assertFalse(analyze(truss, down).collapsed)
        assertTrue(analyze(truss, down + (3 to Vec3(0.0, -1.0, 0.0))).collapsed)
    }

    @Test
    fun noLoadMeansInfiniteSafetyFactor() {
        assertEquals(Double.POSITIVE_INFINITY, analyze(apex(), emptyMap()).safetyFactor, 0.0)
    }

    @Test
    fun severRemovesTheMember() {
        assertEquals(listOf(1), apex().sever(0).members.map { it.id })
        assertTrue(analyze(apex().sever(0), down).collapsed)
        assertThrows(IllegalArgumentException::class.java) { apex().sever(9) }
    }

    @Test
    fun invalidInputIsRejected() {
        val ok = apex()
        val bad =
            listOf(
                ok.copy(nodes = ok.nodes + ok.nodes.first()),
                ok.copy(members = ok.members + Member(0, 0, 1, AREA)),
                ok.copy(members = ok.members + Member(5, 0, 7, AREA)),
                ok.copy(members = ok.members + Member(5, 0, 0, AREA)),
                ok.copy(members = ok.members + Member(5, 0, 1, -1.0)),
            )
        bad.forEach { assertThrows(IllegalArgumentException::class.java) { analyze(it, down) } }
        assertThrows(IllegalArgumentException::class.java) { analyze(ok, mapOf(9 to Vec3(0.0, 1.0, 0.0))) }
        assertThrows(IllegalArgumentException::class.java) {
            analyze(ok, mapOf(2 to Vec3(0.0, Double.NaN, 0.0)))
        }
    }
}
