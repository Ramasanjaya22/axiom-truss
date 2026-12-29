package io.github.ramasanjaya22.axiomtruss.render

import io.github.ramasanjaya22.axiomtruss.core.Vec3
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Test

/** v' = q v q*, written out so the test does not depend on the code under test. */
private fun Rotation.apply(v: Vec3): Vec3 {
    val tx = 2 * (y * v.z - z * v.y)
    val ty = 2 * (z * v.x - x * v.z)
    val tz = 2 * (x * v.y - y * v.x)
    return Vec3(
        v.x + w * tx + (y * tz - z * ty),
        v.y + w * ty + (z * tx - x * tz),
        v.z + w * tz + (x * ty - y * tx),
    )
}

private fun assertVec(expected: Vec3, actual: Vec3) {
    assertEquals(expected.x, actual.x, 1e-9)
    assertEquals(expected.y, actual.y, 1e-9)
    assertEquals(expected.z, actual.z, 1e-9)
}

class GeometryTest {
    @Test
    fun segmentSitsBetweenItsEnds() {
        val s = segment(Vec3(1.0, 0.0, 0.0), Vec3(4.0, 4.0, 0.0))
        assertVec(Vec3(2.5, 2.0, 0.0), s.centre)
        assertEquals(5.0, s.length, 1e-12)
        assertVec(Vec3(0.6, 0.8, 0.0), s.rotation.apply(Vec3(1.0, 0.0, 0.0)))
    }

    @Test
    fun rotatesOntoAnyDirection() {
        for (d in listOf(Vec3(1.0, 0.0, 0.0), Vec3(-1.0, 0.0, 0.0), Vec3(0.0, -1.0, 0.0), Vec3(1.0, 2.0, -2.0))) {
            val length = sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
            val s = segment(Vec3(0.0, 0.0, 0.0), d)
            assertVec(d * (1 / length), s.rotation.apply(Vec3(1.0, 0.0, 0.0)))
        }
    }

    @Test
    fun heatRunsFromGreyThroughAmberToVermilion() {
        assertEquals(GREY, heat(0.0))
        assertEquals(AMBER, heat(0.5))
        assertEquals(VERMILION, heat(1.0))
        assertEquals(VERMILION, heat(3.0))
        assertEquals((GREY.r + AMBER.r) / 2, heat(0.25).r, 1e-6f)
    }
}
