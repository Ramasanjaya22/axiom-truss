package io.github.ramasanjaya22.axiomtruss.reinforce

import io.github.ramasanjaya22.axiomtruss.core.Loads
import io.github.ramasanjaya22.axiomtruss.core.Member
import io.github.ramasanjaya22.axiomtruss.core.Report
import io.github.ramasanjaya22.axiomtruss.core.Truss
import io.github.ramasanjaya22.axiomtruss.core.analyze
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val REQUIRED_SAFETY_FACTOR = 1.5
const val MAX_ADDED_MASS_FRACTION = 0.15
private const val CM2 = 1e-4

@Serializable data class AddMember(val a: Int, val b: Int, val areaCm2: Double)

@Serializable data class Enlarge(val member: Int, val areaCm2: Double)

/** The only two things a reinforcement may do: add members or thicken existing ones. */
@Serializable
data class Patch(val add: List<AddMember> = emptyList(), val enlarge: List<Enlarge> = emptyList())

class PatchRejected(message: String) : Exception(message)

fun parsePatch(json: String): Patch =
    try {
        Json.decodeFromString<Patch>(json)
    } catch (e: IllegalArgumentException) {
        throw PatchRejected("the answer is not a valid patch: ${e.message?.lineSequence()?.first()}")
    }

private fun reject(condition: Boolean, reason: () -> String) {
    if (condition) throw PatchRejected(reason())
}

private fun squareMetres(areaCm2: Double): Double {
    val area = areaCm2 * CM2 // a tiny enough input rounds to zero here
    reject(!(area > 0 && area.isFinite())) { "area must be a positive number" }
    return area
}

fun applyPatch(truss: Truss, patch: Patch): Truss {
    reject(patch.add.isEmpty() && patch.enlarge.isEmpty()) { "the patch is empty" }
    val members = truss.members.associateBy { it.id }.toMutableMap()
    for (change in patch.enlarge) {
        val old = members[change.member]
        reject(old == null) { "unknown member ${change.member}" }
        val area = squareMetres(change.areaCm2)
        reject(area <= old!!.area) { "member ${old.id} must get a larger area than it has" }
        members[old.id] = old.copy(area = area)
    }
    val nodes = truss.nodes.map { it.id }.toSet()
    val connected = members.values.map { setOf(it.a, it.b) }.toMutableSet()
    var nextId = (members.keys.maxOrNull() ?: -1) + 1
    for (new in patch.add) {
        reject(new.a !in nodes || new.b !in nodes) { "unknown node in ${new.a}-${new.b}" }
        reject(new.a == new.b) { "a member cannot join node ${new.a} to itself" }
        reject(!connected.add(setOf(new.a, new.b))) { "nodes ${new.a} and ${new.b} are already joined" }
        members[nextId] = Member(nextId, new.a, new.b, squareMetres(new.areaCm2))
        nextId++
    }
    return truss.copy(members = members.values.toList())
}

data class Verdict(
    val accepted: Boolean,
    val reason: String,
    val truss: Truss? = null,
    val report: Report? = null,
    val addedMassFraction: Double = 0.0,
)

/** Checks a patch with the same solver that drives the app. Added mass is relative to [before]. */
fun evaluate(before: Truss, loads: Loads, patch: Patch): Verdict {
    val after =
        try {
            applyPatch(before, patch)
        } catch (e: PatchRejected) {
            return Verdict(false, e.message!!)
        }
    val added = after.mass() / before.mass() - 1
    // Weight comes first: an overweight patch never reaches the solver, which huge areas can break.
    if (added > MAX_ADDED_MASS_FRACTION) {
        val percent = if (added > 10) "over 1000%" else "%.1f%%".format(Locale.ROOT, added * 100)
        val limit = (MAX_ADDED_MASS_FRACTION * 100).toInt()
        return Verdict(false, "adds $percent weight, limit is $limit%", addedMassFraction = added)
    }
    val report = analyze(after, loads)
    val problems = buildList {
        if (report.collapsed) add("the structure is still a mechanism")
        else if (report.safetyFactor < REQUIRED_SAFETY_FACTOR) {
            add(
                "safety factor is %.2f, needs %.2f"
                    .format(Locale.ROOT, report.safetyFactor, REQUIRED_SAFETY_FACTOR)
            )
        }
    }
    val reason =
        if (problems.isEmpty()) {
            "safety factor %.2f, +%.1f%% weight".format(Locale.ROOT, report.safetyFactor, added * 100)
        } else problems.joinToString("; ")
    return Verdict(problems.isEmpty(), reason, after, report, added)
}
