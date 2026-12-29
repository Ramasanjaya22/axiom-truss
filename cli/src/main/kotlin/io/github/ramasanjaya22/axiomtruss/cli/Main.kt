package io.github.ramasanjaya22.axiomtruss.cli

import io.github.ramasanjaya22.axiomtruss.api.ApiProvider
import io.github.ramasanjaya22.axiomtruss.core.DEMO_LOAD_NEWTON
import io.github.ramasanjaya22.axiomtruss.core.Report
import io.github.ramasanjaya22.axiomtruss.core.analyze
import io.github.ramasanjaya22.axiomtruss.core.deckLoads
import io.github.ramasanjaya22.axiomtruss.core.demoBridge
import io.github.ramasanjaya22.axiomtruss.reinforce.evaluate
import io.github.ramasanjaya22.axiomtruss.reinforce.reinforce
import kotlin.system.exitProcess

private const val USAGE = "usage: cli [--load <kN>] [--cut <member id>]... [--retries 0-2]   (default: --cut 9)"

private fun Report.summary() =
    if (collapsed) "collapsed"
    else "safety factor %.2f, over capacity: %s".format(safetyFactor, failed.ifEmpty { "none" })

/** Loads the demo bridge, cuts members and asks a model to reinforce what is left. */
fun main(args: Array<String>) {
    var load = DEMO_LOAD_NEWTON
    var retries = 2
    val cuts = mutableListOf<Int>()
    val options = args.toList().chunked(2)
    for (option in options) {
        val value = option.getOrNull(1)
        when (option[0]) {
            "--load" -> load = (value?.toDoubleOrNull() ?: usage()) * 1000
            "--cut" -> cuts += value?.toIntOrNull() ?: usage()
            "--retries" -> retries = value?.toIntOrNull()?.takeIf { it in 0..2 } ?: usage()
            else -> usage()
        }
    }
    if (cuts.isEmpty()) cuts += 9

    val bridge = demoBridge()
    val loads = deckLoads(bridge, load)
    val damaged = cuts.fold(bridge) { truss, id -> truss.sever(id) }
    println("intact:  ${analyze(bridge, loads).summary()}")
    println("cut $cuts: ${analyze(damaged, loads).summary()}")

    val key = System.getenv("ANTHROPIC_API_KEY")?.takeIf { it.isNotBlank() }
    if (key == null) println("ANTHROPIC_API_KEY is not set: using the claude CLI.")
    val provider =
        FallbackProvider(key?.let { ApiProvider(it) }, ClaudeCliProvider()) { println(it) }

    val outcome = reinforce(damaged, loads, provider, retries)
    outcome.attempts.forEachIndexed { i, a ->
        println("attempt ${i + 1} [${a.provider}] ${if (a.accepted) "accepted" else "rejected"}: ${a.reason}")
    }
    outcome.error?.let { println("error: $it") }
    outcome.patch?.let {
        println("patch: $it")
        println("after:   ${evaluate(damaged, loads, it).report!!.summary()}")
    }
    if (!outcome.accepted) {
        println("No accepted reinforcement.")
        exitProcess(1)
    }
}

private fun usage(): Nothing {
    System.err.println(USAGE)
    exitProcess(2)
}
