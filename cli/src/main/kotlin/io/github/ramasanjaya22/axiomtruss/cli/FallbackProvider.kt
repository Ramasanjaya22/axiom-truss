package io.github.ramasanjaya22.axiomtruss.cli

import io.github.ramasanjaya22.axiomtruss.api.ApiUnavailable
import io.github.ramasanjaya22.axiomtruss.reinforce.Answer
import io.github.ramasanjaya22.axiomtruss.reinforce.PatchProvider
import io.github.ramasanjaya22.axiomtruss.reinforce.Prompt

/** [primary] (null without an API key) until it reports itself unavailable, then [fallback]. */
class FallbackProvider(
    private var primary: PatchProvider?,
    private val fallback: PatchProvider,
    private val notify: (String) -> Unit,
) : PatchProvider {
    override fun propose(prompt: Prompt): Answer {
        primary?.let {
            try {
                return it.propose(prompt)
            } catch (e: ApiUnavailable) {
                notify("${e.message}. Falling back to the claude CLI.")
                primary = null
            }
        }
        return fallback.propose(prompt)
    }
}
