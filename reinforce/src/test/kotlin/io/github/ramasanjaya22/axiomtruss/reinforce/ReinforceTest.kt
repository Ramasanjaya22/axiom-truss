package io.github.ramasanjaya22.axiomtruss.reinforce

import io.github.ramasanjaya22.axiomtruss.core.DEMO_LOAD_NEWTON
import io.github.ramasanjaya22.axiomtruss.core.deckLoads
import io.github.ramasanjaya22.axiomtruss.core.demoBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Returns the scripted answers in order and keeps every prompt it was given. */
private class Scripted(vararg answers: String) : PatchProvider {
    private val queue = ArrayDeque(answers.toList())
    val prompts = mutableListOf<Prompt>()

    override fun propose(prompt: Prompt): Answer {
        prompts += prompt
        return Answer(queue.removeFirst(), "fake")
    }
}

private val bridge = demoBridge()
private val loads = deckLoads(bridge, DEMO_LOAD_NEWTON)

/** End post 9 (node 0 to node 10) cut: the safety factor drops to about 1.13. */
private val damaged = bridge.sever(9)

private const val GOOD = """{"add":[{"a":0,"b":10,"areaCm2":12}],"enlarge":[]}"""
private const val TOO_WEAK = """{"add":[],"enlarge":[{"member":30,"areaCm2":13}]}"""

class ReinforceTest {
    private fun rejection(json: String): String {
        val outcome = reinforce(damaged, loads, Scripted(json), maxRetries = 0)
        assertFalse(json, outcome.accepted)
        return outcome.attempts.single().reason
    }

    private fun assertRejected(json: String, because: String) {
        val reason = rejection(json)
        assertTrue("'$reason' does not mention '$because'", because in reason)
    }

    @Test
    fun acceptsAPatchThatRestoresTheMargin() {
        val outcome = reinforce(damaged, loads, Scripted(GOOD))
        assertTrue(outcome.attempts.single().reason, outcome.accepted)
        assertEquals("fake", outcome.attempts.single().provider)
        val verdict = evaluate(damaged, loads, outcome.patch!!)
        assertTrue(verdict.report!!.safetyFactor >= 1.5)
        assertTrue(verdict.addedMassFraction <= 0.15)
        assertEquals(damaged.members.size + 1, verdict.truss!!.members.size)
    }

    @Test
    fun rejectsBadAnswersWithAReason() {
        assertRejected("not json", "not a valid patch")
        assertRejected("""{"add":[],"enlarge":[]}""", "empty")
        assertRejected("""{"add":[{"a":0,"b":99,"areaCm2":12}],"enlarge":[]}""", "unknown node")
        assertRejected("""{"add":[{"a":3,"b":3,"areaCm2":12}],"enlarge":[]}""", "itself")
        assertRejected("""{"add":[{"a":1,"b":0,"areaCm2":12}],"enlarge":[]}""", "already")
        assertRejected("""{"add":[{"a":0,"b":10,"areaCm2":-2}],"enlarge":[]}""", "area")
        assertRejected("""{"add":[],"enlarge":[{"member":9,"areaCm2":20}]}""", "unknown member")
        assertRejected("""{"add":[],"enlarge":[{"member":30,"areaCm2":5}]}""", "larger")
        assertRejected("""{"add":[],"enlarge":[{"member":30,"areaCm2":1e999}]}""", "area")
        assertRejected("""{"add":[{"a":0,"b":10,"areaCm2":1e-323}],"enlarge":[]}""", "area")
    }

    @Test
    fun rejectsTooMuchWeightAndTooLittleMargin() {
        val everything = damaged.members.joinToString(",") { """{"member":${it.id},"areaCm2":30}""" }
        assertRejected("""{"add":[],"enlarge":[$everything]}""", "weight")
        assertRejected(TOO_WEAK, "safety factor")
    }

    @Test
    fun absurdAreasAreRejectedByWeightWithoutReachingTheSolver() {
        for (area in listOf("1e12", "1e300", "1e308")) {
            assertRejected("""{"add":[],"enlarge":[{"member":30,"areaCm2":$area}]}""", "weight")
        }
    }

    @Test
    fun feedsTheReasonBackAndSucceedsOnRetry() {
        val provider = Scripted(TOO_WEAK, GOOD)
        val outcome = reinforce(damaged, loads, provider)
        assertTrue(outcome.accepted)
        assertEquals(2, outcome.attempts.size)
        assertFalse("rejected" in provider.prompts[0].user)
        assertTrue(outcome.attempts[0].reason in provider.prompts[1].user)
        assertTrue(TOO_WEAK in provider.prompts[1].user)
    }

    @Test
    fun givesUpAfterTwoRetries() {
        val outcome = reinforce(damaged, loads, Scripted(TOO_WEAK, TOO_WEAK, TOO_WEAK, GOOD))
        assertFalse(outcome.accepted)
        assertEquals(3, outcome.attempts.size)
        assertEquals(null, outcome.patch)
    }

    @Test
    fun providerFailureIsReportedNotThrown() {
        val outcome = reinforce(damaged, loads, { throw ProviderException("no network") })
        assertFalse(outcome.accepted)
        assertEquals("no network", outcome.error)
    }

    @Test
    fun applyPatchThrowsForAnInvalidPatch() {
        assertThrows(PatchRejected::class.java) { applyPatch(damaged, Patch()) }
    }
}
