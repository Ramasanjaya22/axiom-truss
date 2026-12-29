package io.github.ramasanjaya22.axiomtruss.reinforce

import io.github.ramasanjaya22.axiomtruss.core.Loads
import io.github.ramasanjaya22.axiomtruss.core.Truss
import io.github.ramasanjaya22.axiomtruss.core.analyze
import java.util.Locale
import kotlinx.serialization.Serializable

/** [schema] is a JSON Schema for [Patch]; [system] and [user] are the two halves of the request. */
data class Prompt(val system: String, val user: String, val schema: String)

/** [provider] says who answered, so the user can see it. */
data class Answer(val json: String, val provider: String)

open class ProviderException(message: String, cause: Throwable? = null) : Exception(message, cause)

fun interface PatchProvider {
    fun propose(prompt: Prompt): Answer
}

@Serializable data class Attempt(val provider: String, val accepted: Boolean, val reason: String)

@Serializable
data class Outcome(
    val accepted: Boolean,
    val patch: Patch? = null,
    val attempts: List<Attempt> = emptyList(),
    val error: String? = null,
)

val PATCH_SCHEMA =
    """
    {"type":"object","additionalProperties":false,"required":["add","enlarge"],"properties":{
    "add":{"type":"array","items":{"type":"object","additionalProperties":false,
    "required":["a","b","areaCm2"],"properties":{"a":{"type":"integer"},"b":{"type":"integer"},
    "areaCm2":{"type":"number"}}}},
    "enlarge":{"type":"array","items":{"type":"object","additionalProperties":false,
    "required":["member","areaCm2"],"properties":{"member":{"type":"integer"},
    "areaCm2":{"type":"number"}}}}}}
    """
        .trimIndent()
        .replace("\n", "")

private val SYSTEM =
    """
    You reinforce a pin-jointed steel truss. You may only add members between existing nodes and
    enlarge the cross-section of existing members. The result is checked by a linear elastic solver:
    every member needs capacity / |force| >= $REQUIRED_SAFETY_FACTOR (tension: yield; compression: the lower of yield and
    Euler buckling of a round tube with D/t = 20), and the patch may add at most ${(MAX_ADDED_MASS_FRACTION * 100).toInt()}% weight.
    Answer with the JSON patch only.
    """
        .trimIndent()

private fun describe(truss: Truss, loads: Loads): String {
    val report = analyze(truss, loads)
    val results = report.members.associateBy { it.id }
    fun f(value: Double) = "%.2f".format(Locale.ROOT, value)
    return buildString {
        appendLine("nodes: id x y z (metres), held axes")
        for (n in truss.nodes) {
            val held = listOfNotNull("x".takeIf { n.fixX }, "y".takeIf { n.fixY }, "z".takeIf { n.fixZ })
            appendLine("${n.id} ${f(n.pos.x)} ${f(n.pos.y)} ${f(n.pos.z)} ${held.joinToString("")}")
        }
        appendLine("loads: node Fx Fy Fz (kN)")
        for ((id, load) in loads) appendLine("$id ${f(load.x / 1000)} ${f(load.y / 1000)} ${f(load.z / 1000)}")
        appendLine("members: id a b area_cm2 length_m force_kN(tension positive) capacity_kN")
        for (m in truss.members) {
            val r = results[m.id]
            val solved = r?.let { "${f(it.force / 1000)} ${f(it.capacity / 1000)}" } ?: "- -"
            appendLine("${m.id} ${m.a} ${m.b} ${f(m.area / 1e-4)} ${f(truss.length(m))} $solved")
        }
        appendLine(
            if (report.collapsed) "The structure is currently a mechanism (collapsed)."
            else "Current safety factor: ${f(report.safetyFactor)}."
        )
        appendLine("Current weight: ${f(truss.mass())} kg.")
    }
}

/** Asks [provider] for a patch and verifies it, telling it why each rejected one failed. */
fun reinforce(truss: Truss, loads: Loads, provider: PatchProvider, maxRetries: Int = 2): Outcome {
    val task = describe(truss, loads)
    var feedback = ""
    val attempts = mutableListOf<Attempt>()
    repeat(maxRetries + 1) {
        val answer =
            try {
                provider.propose(Prompt(SYSTEM, task + feedback, PATCH_SCHEMA))
            } catch (e: ProviderException) {
                return Outcome(accepted = false, attempts = attempts, error = e.message)
            }
        var patch: Patch? = null
        val verdict =
            try {
                patch = parsePatch(answer.json)
                evaluate(truss, loads, patch)
            } catch (e: PatchRejected) {
                Verdict(false, e.message!!)
            }
        attempts += Attempt(answer.provider, verdict.accepted, verdict.reason)
        if (verdict.accepted) return Outcome(true, patch, attempts)
        feedback += "\nYour patch ${answer.json} was rejected: ${verdict.reason}\n"
    }
    return Outcome(accepted = false, attempts = attempts)
}

/** What the app sends to the proxy. */
@Serializable data class ReinforceRequest(val truss: Truss, val loads: Loads)
