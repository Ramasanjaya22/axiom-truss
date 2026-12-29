package io.github.ramasanjaya22.axiomtruss.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeTest {
    private val bridge = demoBridge()
    private val loads = deckLoads(bridge, DEMO_LOAD_NEWTON)
    private val intact = analyze(bridge, loads)

    @Test
    fun intactBridgeStandsAtDefaultLoad() {
        assertFalse(intact.collapsed)
        assertTrue("SF ${intact.safetyFactor}", intact.safetyFactor >= 1.5)
    }

    @Test
    fun supportsCarryTheWholeLoad() {
        val force = intact.members.associate { it.id to it.force }
        val supports = bridge.nodes.filter { it.fixY }
        val reaction =
            supports.sumOf { node ->
                // Tension pulls the node towards the other end of the member.
                val pull =
                    bridge.members
                        .filter { it.a == node.id || it.b == node.id }
                        .sumOf { m ->
                            val other = bridge.node(if (m.a == node.id) m.b else m.a)
                            force.getValue(m.id) * (other.pos.y - node.pos.y) / bridge.length(m)
                        }
                -(pull + (loads[node.id]?.y ?: 0.0))
            }
        assertEquals(DEMO_LOAD_NEWTON, reaction, 1.0)
    }

    @Test
    fun severingSomeMemberRedistributesLoad() {
        val before = intact.members.associate { it.id to it.force }
        val redistributing =
            bridge.members.filter { cut ->
                val after = analyze(bridge.sever(cut.id), loads)
                !after.collapsed && after.members.any { abs(it.force - before.getValue(it.id)) > 10_000.0 }
            }
        assertTrue(redistributing.isNotEmpty())
    }

    @Test
    fun severingSomeMemberBreaksTheSafetyMargin() {
        assertTrue(bridge.members.any { analyze(bridge.sever(it.id), loads).safetyFactor < 1.5 })
    }
}
