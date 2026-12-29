package io.github.ramasanjaya22.axiomtruss.content

import io.github.ramasanjaya22.axiomtruss.reinforce.AddMember
import io.github.ramasanjaya22.axiomtruss.reinforce.Attempt
import io.github.ramasanjaya22.axiomtruss.reinforce.Enlarge
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.Patch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val attempts = listOf(Attempt("fake", true, "ok"))
private val restore = Outcome(true, Patch(add = listOf(AddMember(0, 10, 12.0))), attempts)

class BridgeStateTest {
    private val start = BridgeState()
    private val damaged = start.sever(9)

    /** Cutting every member at deck node 1 leaves its load with nowhere to go. */
    private val collapsed =
        start.truss.members.filter { it.a == 1 || it.b == 1 }.fold(start) { s, m -> s.sever(m.id) }

    @Test
    fun severDropsTheMemberAndSaysWhatChanged() {
        assertEquals(start.truss.members.size - 1, damaged.truss.members.size)
        assertEquals("Cut #9. Safety factor 2.18 to 1.13.", damaged.message)
        assertEquals(listOf(9), damaged.openCuts.map { it.id })
        assertEquals(damaged, damaged.sever(9))
    }

    @Test
    fun statusFollowsTheSolver() {
        assertEquals(Status.STABLE, start.status)
        assertEquals(Status.AT_RISK, damaged.status)
        assertEquals(Status.OVERLOADED, damaged.withLoad(800f).status)
        assertEquals(Status.COLLAPSED, collapsed.status)
        assertTrue("collapses" in collapsed.message)
    }

    @Test
    fun hintSaysWhatToDoNext() {
        assertTrue("Turn Sever on" in start.hint(severMode = false, busy = false))
        assertTrue("Tap a member" in start.hint(severMode = true, busy = false))
        assertTrue("Reinforce" in damaged.hint(severMode = true, busy = false))
        assertTrue("Reinforce" in collapsed.hint(severMode = false, busy = false))
        assertTrue("Asking Claude" in damaged.hint(severMode = false, busy = true))
        assertTrue("Reset" in start.sever(30).hint(severMode = false, busy = false))
    }

    @Test
    fun reinforceIsOfferedOnlyWhenTheMarginIsGone() {
        assertFalse(start.needsReinforcement)
        assertTrue(damaged.needsReinforcement)
        assertTrue(collapsed.needsReinforcement)
    }

    @Test
    fun loadIsKeptToWholeKilonewtonsAndAnUnchangedSliderKeepsTheMessage() {
        assertEquals(523_000.0, start.withLoad(523.4f).loadNewton, 0.0)
        assertEquals(damaged, damaged.withLoad(400.2f))
        assertEquals("", damaged.withLoad(500f).message)
    }

    @Test
    fun appliesAPatchThatPassesTheLocalCheck() {
        val next = damaged.receive(restore, asked = damaged)
        assertEquals(damaged.truss.members.size + 1, next.truss.members.size)
        assertEquals(Tone.SUCCESS, next.tone)
        assertTrue(next.message, "fake" in next.message && "added 0-10" in next.message)
        assertTrue(next.openCuts.isEmpty())
    }

    @Test
    fun namesThickenedMembers() {
        val patch = Patch(enlarge = listOf(Enlarge(51, 15.0)))
        val next = damaged.receive(Outcome(true, patch, attempts), asked = damaged)
        assertTrue(next.message, "thickened #51" in next.message)
    }

    @Test
    fun refusesAPatchThatFailsTheLocalCheck() {
        val weak = Outcome(true, Patch(add = listOf(AddMember(0, 99, 12.0))), attempts)
        val next = damaged.receive(weak, asked = damaged)
        assertEquals(damaged.truss, next.truss)
        assertEquals(Tone.FAILURE, next.tone)
        assertTrue("unknown node" in next.message)
    }

    @Test
    fun ignoresAnAnswerForAStructureThatChanged() {
        val now = damaged.sever(10)
        val next = now.receive(restore, asked = damaged)
        assertEquals(now.truss, next.truss)
        assertEquals(Tone.INFO, next.tone)
        assertTrue("changed" in next.message)
    }

    @Test
    fun showsFailureAndErrorAsTheyAre() {
        val rejected = Outcome(false, attempts = listOf(Attempt("fake", false, "safety factor is 1.20")))
        val failed = damaged.receive(rejected, damaged)
        assertEquals(Tone.FAILURE, failed.tone)
        assertTrue("safety factor is 1.20" in failed.message)
        assertTrue("no network" in damaged.receive(Outcome(false, error = "no network"), damaged).message)
    }
}
