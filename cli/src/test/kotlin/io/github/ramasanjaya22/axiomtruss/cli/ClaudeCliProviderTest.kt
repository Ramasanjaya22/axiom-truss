package io.github.ramasanjaya22.axiomtruss.cli

import io.github.ramasanjaya22.axiomtruss.api.ApiUnavailable
import io.github.ramasanjaya22.axiomtruss.reinforce.Answer
import io.github.ramasanjaya22.axiomtruss.reinforce.PATCH_SCHEMA
import io.github.ramasanjaya22.axiomtruss.reinforce.PatchProvider
import io.github.ramasanjaya22.axiomtruss.reinforce.Prompt
import io.github.ramasanjaya22.axiomtruss.reinforce.ProviderException
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private val prompt = Prompt("system text", "user text", PATCH_SCHEMA)

private val dirtyEnv =
    mapOf(
        "PATH" to System.getenv("PATH"),
        "HOME" to "/home/someone",
        "ANTHROPIC_API_KEY" to "bad-key",
        "ANTHROPIC_AUTH_TOKEN" to "bad-token",
        "ANTHROPIC_BASE_URL" to "http://elsewhere",
        "CLAUDE_CODE_USE_BEDROCK" to "1",
    )

class ClaudeCliProviderTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A shell script standing in for `claude`: it records what it got and prints [stdout]. */
    private fun fake(stdout: String, exit: Int = 0): ClaudeCliProvider {
        val out = tmp.newFile("stdout").apply { writeText(stdout) }
        val script =
            tmp.newFile("claude").apply {
                writeText(
                    """
                    #!/bin/sh
                    for a in "${'$'}@"; do printf '[%s]\n' "${'$'}a"; done > '${tmp.root}/args'
                    env > '${tmp.root}/env'
                    cat > '${tmp.root}/stdin'
                    cat '$out'
                    exit $exit
                    """
                        .trimIndent()
                )
                setExecutable(true)
            }
        return ClaudeCliProvider(listOf(script.path), dirtyEnv)
    }

    private fun recorded(name: String) = File(tmp.root, name).readText()

    @Test
    fun returnsTheStructuredOutput() {
        val answer =
            fake("""{"type":"result","is_error":false,"result":"ignored","structured_output":{"add":[],"enlarge":[]}}""")
                .propose(prompt)
        assertEquals("""{"add":[],"enlarge":[]}""", answer.json)
        assertEquals("claude CLI (your own login)", answer.provider)
        assertEquals("user text", recorded("stdin"))
    }

    @Test
    fun runsNonInteractivelyWithoutTools() {
        fake("""{"is_error":false,"result":"{}"}""").propose(prompt)
        val args = recorded("args")
        assertTrue("[-p]" in args)
        assertTrue("[--output-format]\n[json]" in args)
        assertTrue("[--tools]\n[]" in args)
        assertTrue("[--json-schema]\n[$PATCH_SCHEMA]" in args)
        assertTrue("[--strict-mcp-config]" in args)
        assertFalse("bypass" in args || "dangerously" in args)
    }

    @Test
    fun childDoesNotInheritApiCredentials() {
        fake("""{"is_error":false,"result":"{}"}""").propose(prompt)
        val env = recorded("env")
        assertFalse(env, "ANTHROPIC_" in env)
        assertFalse(env, "CLAUDE_CODE_USE_" in env)
        assertTrue("HOME=/home/someone" in env)
    }

    @Test
    fun failuresBecomeProviderExceptions() {
        assertThrows(ProviderException::class.java) { fake("boom", exit = 1).propose(prompt) }
    }

    @Test
    fun errorEnvelopeBecomesProviderException() {
        val e =
            assertThrows(ProviderException::class.java) {
                fake("""{"is_error":true,"result":"Not logged in"}""").propose(prompt)
            }
        assertTrue("Not logged in" in e.message!!)
    }

    @Test
    fun missingBinaryBecomesProviderException() {
        val provider = ClaudeCliProvider(listOf("${tmp.root}/nope"), dirtyEnv)
        assertThrows(ProviderException::class.java) { provider.propose(prompt) }
    }
}

class FallbackProviderTest {
    private var primaryCalls = 0
    private val notes = mutableListOf<String>()
    private val fallback = PatchProvider { Answer("{}", "fallback") }

    private fun primary(failure: () -> Exception?) = PatchProvider {
        primaryCalls++
        failure()?.let { throw it }
        Answer("{}", "primary")
    }

    private fun chain(p: PatchProvider?) = FallbackProvider(p, fallback) { notes += it }

    @Test
    fun usesTheFallbackWhenThereIsNoKey() {
        assertEquals("fallback", chain(null).propose(prompt).provider)
    }

    @Test
    fun keepsTheApiWhileItWorks() {
        assertEquals("primary", chain(primary { null }).propose(prompt).provider)
        assertTrue(notes.isEmpty())
    }

    @Test
    fun switchesOnceWhenTheApiIsUnavailable() {
        val chain = chain(primary { ApiUnavailable("429 slow down", RuntimeException()) })
        assertEquals("fallback", chain.propose(prompt).provider)
        assertEquals("fallback", chain.propose(prompt).provider)
        assertEquals(1, primaryCalls)
        assertTrue("429 slow down" in notes.single())
    }

    @Test
    fun otherApiErrorsDoNotFallBack() {
        assertThrows(ProviderException::class.java) {
            chain(primary { ProviderException("500") }).propose(prompt)
        }
    }
}
