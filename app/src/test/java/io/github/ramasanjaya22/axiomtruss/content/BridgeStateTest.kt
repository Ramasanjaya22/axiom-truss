package io.github.ramasanjaya22.axiomtruss.content

import io.github.ramasanjaya22.axiomtruss.reinforce.AddMember
import io.github.ramasanjaya22.axiomtruss.reinforce.Attempt
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.Patch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val attempts = listOf(Attempt("fake", true, "ok"))
private val restore = Outcome(true, Patch(add = listOf(AddMember(0, 10, 12.0))), attempts)

class BridgeStateTest {
    private val start = BridgeState()
    private val damaged = start.sever(9)

    @Test
    fun severDropsTheMemberAndIgnoresStaleTaps() {
        assertEquals(start.truss.members.size - 1, damaged.truss.members.size)
        assertEquals(damaged, damaged.sever(9))
    }

    @Test
    fun appliesAPatchThatPassesTheLocalCheck() {
        val next = damaged.receive(restore, asked = damaged)
        assertEquals(damaged.truss.members.size + 1, next.truss.members.size)
        assertTrue("fake" in next.message)
    }

    @Test
    fun refusesAPatchThatFailsTheLocalCheck() {
        val weak = Outcome(true, Patch(add = listOf(AddMember(0, 99, 12.0))), attempts)
        val next = damaged.receive(weak, asked = damaged)
        assertEquals(damaged.truss, next.truss)
        assertTrue("unknown node" in next.message)
    }

    @Test
    fun ignoresAnAnswerForAStructureThatChanged() {
        val now = damaged.sever(10)
        val next = now.receive(restore, asked = damaged)
        assertEquals(now.truss, next.truss)
        assertTrue("changed" in next.message)
    }

    @Test
    fun showsFailureAndErrorAsTheyAre() {
        val rejected = Outcome(false, attempts = listOf(Attempt("fake", false, "safety factor is 1.20")))
        assertTrue("safety factor is 1.20" in damaged.receive(rejected, damaged).message)
        assertTrue("no network" in damaged.receive(Outcome(false, error = "no network"), damaged).message)
    }
}
