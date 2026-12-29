package io.github.ramasanjaya22.axiomtruss.content

import io.github.ramasanjaya22.axiomtruss.core.DEMO_LOAD_NEWTON
import io.github.ramasanjaya22.axiomtruss.core.Truss
import io.github.ramasanjaya22.axiomtruss.core.analyze
import io.github.ramasanjaya22.axiomtruss.core.deckLoads
import io.github.ramasanjaya22.axiomtruss.core.demoBridge
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.evaluate

/** Everything the volume shows. Every number on screen is derived from [report]. */
data class BridgeState(
    val truss: Truss = demoBridge(),
    val loadNewton: Double = DEMO_LOAD_NEWTON,
    val message: String = "",
) {
    val loads = deckLoads(truss, loadNewton)
    val report = analyze(truss, loads)

    fun sever(memberId: Int): BridgeState =
        if (truss.members.none { it.id == memberId }) this
        else copy(truss = truss.sever(memberId), message = "Member $memberId severed.")

    /** Takes the proxy's answer for the structure [asked] about, checking it again here. */
    fun receive(outcome: Outcome, asked: BridgeState): BridgeState {
        if (asked.truss != truss || asked.loadNewton != loadNewton) {
            return copy(message = "The structure changed while waiting; answer ignored.")
        }
        val who = outcome.attempts.lastOrNull()?.provider ?: "proxy"
        outcome.error?.let { return copy(message = "Reinforce failed: $it") }
        val patch = outcome.patch
        if (!outcome.accepted || patch == null) {
            val why = outcome.attempts.lastOrNull()?.reason ?: "no patch"
            return copy(message = "No reinforcement from $who: $why")
        }
        val verdict = evaluate(truss, loads, patch)
        if (!verdict.accepted) return copy(message = "Patch from $who rejected here: ${verdict.reason}")
        return copy(truss = verdict.truss!!, message = "Reinforced by $who: ${verdict.reason}")
    }
}
