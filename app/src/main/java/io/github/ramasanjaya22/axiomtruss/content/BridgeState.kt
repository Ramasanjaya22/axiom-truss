package io.github.ramasanjaya22.axiomtruss.content

import io.github.ramasanjaya22.axiomtruss.core.DEMO_LOAD_NEWTON
import io.github.ramasanjaya22.axiomtruss.core.Member
import io.github.ramasanjaya22.axiomtruss.core.Truss
import io.github.ramasanjaya22.axiomtruss.core.analyze
import io.github.ramasanjaya22.axiomtruss.core.deckLoads
import io.github.ramasanjaya22.axiomtruss.core.demoBridge
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.Patch
import io.github.ramasanjaya22.axiomtruss.reinforce.REQUIRED_SAFETY_FACTOR
import io.github.ramasanjaya22.axiomtruss.reinforce.evaluate
import java.util.Locale
import kotlin.math.roundToInt

enum class Status { STABLE, AT_RISK, OVERLOADED, COLLAPSED }

/** How [BridgeState.message] should read. */
enum class Tone { INFO, SUCCESS, FAILURE }

private fun Member.ends() = setOf(a, b)

private fun describe(patch: Patch) =
    listOfNotNull(
            patch.add.takeIf { it.isNotEmpty() }?.let { add -> "added " + add.joinToString { "${it.a}-${it.b}" } },
            patch.enlarge.takeIf { it.isNotEmpty() }?.let { big -> "thickened " + big.joinToString { "#${it.member}" } },
        )
        .joinToString("; ")

/** Everything the volume shows. Every number on screen is derived from [report]. */
data class BridgeState(
    val truss: Truss = demoBridge(),
    val loadNewton: Double = DEMO_LOAD_NEWTON,
    val message: String = "",
    val tone: Tone = Tone.INFO,
    private val cuts: List<Member> = emptyList(),
) {
    val loads = deckLoads(truss, loadNewton)
    val report = analyze(truss, loads)

    val status =
        when {
            report.collapsed -> Status.COLLAPSED
            report.failed.isNotEmpty() -> Status.OVERLOADED
            report.safetyFactor < REQUIRED_SAFETY_FACTOR -> Status.AT_RISK
            else -> Status.STABLE
        }

    /** Severed members whose two nodes are still not joined again, oldest first. */
    val openCuts: List<Member>
        get() {
            val joined = truss.members.map { it.ends() }.toSet()
            return cuts.filter { it.ends() !in joined }
        }

    val needsReinforcement
        get() = status != Status.STABLE

    /** What the person can do next. */
    fun hint(severMode: Boolean, busy: Boolean): String =
        when {
            busy -> "Asking Claude for a reinforcement. This can take a few minutes."
            needsReinforcement -> "Press Reinforce to ask Claude for a fix, or Reset to start over."
            openCuts.isNotEmpty() ->
                "Still holding. ${if (severMode) "Tap" else "Turn Sever on"} to cut another, or press Reset."
            severMode -> "Tap a member to cut it."
            else -> "Turn Sever on, then tap a member to cut it."
        }

    fun sever(memberId: Int): BridgeState {
        val member = truss.members.find { it.id == memberId } ?: return this
        val next =
            copy(truss = truss.sever(memberId), cuts = cuts.filter { it.ends() != member.ends() } + member)
        val effect =
            if (next.report.collapsed) "The bridge collapses."
            else "Safety factor %.2f to %.2f.".format(Locale.ROOT, report.safetyFactor, next.report.safetyFactor)
        return next.copy(message = "Cut #$memberId. $effect", tone = Tone.INFO)
    }

    /** The load in whole kilonewtons. A slider that did not move keeps the message. */
    fun withLoad(kiloNewton: Float): BridgeState {
        val newton = kiloNewton.roundToInt() * 1000.0
        return if (newton == loadNewton) this else copy(loadNewton = newton, message = "", tone = Tone.INFO)
    }

    private fun failure(text: String) = copy(message = text, tone = Tone.FAILURE)

    /** Takes the proxy's answer for the structure [asked] about, checking it again here. */
    fun receive(outcome: Outcome, asked: BridgeState): BridgeState {
        if (asked.truss != truss || asked.loadNewton != loadNewton) {
            return copy(message = "The structure changed while waiting; answer ignored.", tone = Tone.INFO)
        }
        val who = outcome.attempts.lastOrNull()?.provider ?: "proxy"
        outcome.error?.let { return failure("Reinforce failed: $it") }
        val patch = outcome.patch
        if (!outcome.accepted || patch == null) {
            val why = outcome.attempts.lastOrNull()?.reason ?: "no patch"
            return failure("No reinforcement from $who: $why")
        }
        val verdict = evaluate(truss, loads, patch)
        if (!verdict.accepted) return failure("Patch from $who rejected here: ${verdict.reason}")
        return copy(
            truss = verdict.truss!!,
            message = "Reinforced by $who: ${describe(patch)}. Now ${verdict.reason}.",
            tone = Tone.SUCCESS,
        )
    }
}
